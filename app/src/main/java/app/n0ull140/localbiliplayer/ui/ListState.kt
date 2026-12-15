package app.n0ull140.localbiliplayer.ui

import android.net.Uri
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import app.n0ull140.localbiliplayer.cache.CachePlayability
import app.n0ull140.localbiliplayer.cache.CacheRepository
import app.n0ull140.localbiliplayer.cache.ScanResult
import app.n0ull140.localbiliplayer.cache.ScanResultStore
import app.n0ull140.localbiliplayer.model.VideoItem
import app.n0ull140.localbiliplayer.player.MissingVideoAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

internal enum class LibraryStatus { NEEDS_DIRECTORY, LOADING_RESULTS, NEEDS_SCAN, SCANNING, READY, SCAN_FAILED }

internal data class RefreshCompletedNotice(
    val id: Int,
    val videoCount: Int,
)

internal sealed interface VideoOpenCheckResult {
    data object Open : VideoOpenCheckResult

    data class Missing(
        val removedFromCache: Boolean,
        val removedCount: Int,
        val groupStillHasParts: Boolean,
    ) : VideoOpenCheckResult
}

internal data class VideoListItem(val video: VideoItem) {
    val key = "${video.aid}_${video.cid}"
    val durationText = if (video.durationMs > 0) formatDuration(video.durationMs) else null
}

internal class ListState internal constructor(
    private val savedTreeUri: () -> Uri?,
    private val hasReadAccess: (Uri) -> Boolean,
    private val loadSavedVideos: (Uri) -> List<VideoItem>?,
    private val saveVideos: (Uri, List<VideoItem>) -> Unit,
    private val scanDirectory: suspend (Uri) -> ScanResult,
    private val checkPlayability: suspend (VideoItem) -> CachePlayability,
    private val scope: CoroutineScope,
) {
    constructor(
        repository: CacheRepository,
        store: ScanResultStore,
        scope: CoroutineScope,
    ) : this(
        savedTreeUri = repository::savedTreeUri,
        hasReadAccess = repository::hasReadAccess,
        loadSavedVideos = store::load,
        saveVideos = store::save,
        scanDirectory = repository::scan,
        checkPlayability = repository::checkPlayability,
        scope = scope,
    )

    val scrollState = LazyListState()
    var items by mutableStateOf<List<VideoListItem>>(emptyList())
        private set
    var filter by mutableStateOf(LibraryFilter.ALL)
        private set
    var sort by mutableStateOf(LibrarySort.NEWEST_FIRST)
        private set
    var titleSearch by mutableStateOf<TextFieldState?>(null)
        private set
    val titleQuery by derivedStateOf(structuralEqualityPolicy()) { titleSearch?.text?.toString().orEmpty() }
    val hasSearchQuery: Boolean get() = titleQuery.isNotBlank()
    val groups by derivedStateOf { groupLibraryVideos(items.map(VideoListItem::video)) }
    private val orderedGroups by derivedStateOf { sortVideoGroups(groups, sort) }
    val visibleGroups by derivedStateOf { filterVideoGroups(orderedGroups, filter, titleQuery) }
    var expandedAids by mutableStateOf<Set<String>>(emptySet())
        private set
    var expandedSearchAids by mutableStateOf<Set<String>>(emptySet())
        private set
    var status by mutableStateOf(
        if (savedTreeUri() == null) LibraryStatus.NEEDS_DIRECTORY else LibraryStatus.LOADING_RESULTS,
    )
        private set
    var refreshCompletedNotice by mutableStateOf<RefreshCompletedNotice?>(null)
        private set

    private var directory: Uri? = null
    private var directoryJob: Job? = null
    private var nextRefreshNoticeId = 0
    private val resultLock = Mutex()

    fun toggleGroupExpanded(aid: String, isPartTitleMatch: Boolean) {
        val expanded = if (isPartTitleMatch) expandedSearchAids else expandedAids
        val next = if (aid in expanded) expanded - aid else expanded + aid
        if (isPartTitleMatch) {
            expandedSearchAids = next
        } else {
            expandedAids = next
        }
    }

    fun applyFilter(next: LibraryFilter) {
        if (filter == next) return
        filter = next
        scrollState.requestScrollToItem(0)
    }

    fun applySort(next: LibrarySort) {
        if (sort == next) return
        sort = next
        scrollState.requestScrollToItem(0)
    }

    fun openSearch() {
        if (titleSearch == null) titleSearch = TextFieldState()
    }

    fun onTitleQueryChanged() {
        expandedSearchAids = emptySet()
        scrollState.requestScrollToItem(0)
    }

    fun closeSearch() {
        val hadQuery = titleQuery.isNotEmpty()
        titleSearch = null
        expandedSearchAids = emptySet()
        if (hadQuery) scrollState.requestScrollToItem(0)
    }

    fun showSavedDirectory() {
        val savedDirectory = savedTreeUri()
        val directoryChanged = savedDirectory != directory
        val canCheckPermission = savedDirectory != null && status == LibraryStatus.NEEDS_DIRECTORY
        if (!directoryChanged && !canCheckPermission) return

        directoryJob?.cancel()
        if (directoryChanged) {
            directory = savedDirectory
            items = emptyList()
            expandedAids = emptySet()
            expandedSearchAids = emptySet()
            filter = LibraryFilter.ALL
            sort = LibrarySort.NEWEST_FIRST
            titleSearch = null
            refreshCompletedNotice = null
            scrollState.requestScrollToItem(0)
        }
        if (savedDirectory == null) {
            status = LibraryStatus.NEEDS_DIRECTORY
            return
        }

        status = LibraryStatus.LOADING_RESULTS
        directoryJob = scope.launch {
            resultLock.withLock {
                val hasAccess = withContext(Dispatchers.IO) { hasReadAccess(savedDirectory) }
                if (!hasAccess) {
                    status = LibraryStatus.NEEDS_DIRECTORY
                    return@withLock
                }

                val savedItems = withContext(Dispatchers.IO) { loadSavedVideos(savedDirectory)?.map(::VideoListItem) }
                items = savedItems.orEmpty()
                status = if (savedItems == null) LibraryStatus.NEEDS_SCAN else LibraryStatus.READY
            }
        }
    }

    fun refresh() {
        val savedDirectory = directory ?: return
        if (directoryJob?.isActive == true) return

        refreshCompletedNotice = null
        status = LibraryStatus.SCANNING
        directoryJob = scope.launch {
            resultLock.withLock {
                when (val result = scanDirectory(savedDirectory)) {
                    is ScanResult.Success -> {
                        val sorted = withContext(Dispatchers.Default) {
                            sortByNumber(result.videos, descending = true, VideoItem::timeCreateStamp)
                                .map(::VideoListItem)
                        }
                        items = sorted
                        withContext(Dispatchers.IO) {
                            try {
                                saveVideos(savedDirectory, sorted.map { it.video })
                            } catch (_: IOException) {
                                // 保存失败时，本次扫描结果仍可用于浏览和播放。
                            }
                        }
                        status = LibraryStatus.READY
                        refreshCompletedNotice = RefreshCompletedNotice(
                            id = ++nextRefreshNoticeId,
                            videoCount = groups.size,
                        )
                    }
                    ScanResult.NoPermission -> {
                        items = emptyList()
                        status = LibraryStatus.NEEDS_DIRECTORY
                    }
                    is ScanResult.Error -> status = LibraryStatus.SCAN_FAILED
                }
            }
        }
    }

    fun consumeRefreshCompletedNotice(id: Int) {
        if (refreshCompletedNotice?.id == id) {
            refreshCompletedNotice = null
        }
    }

    internal suspend fun awaitDirectoryJob() {
        directoryJob?.join()
    }

    fun partsFor(aid: String): List<VideoItem> =
        groups.firstOrNull { it.aid == aid }?.parts.orEmpty()

    fun buildPlaybackQueueSnapshot(): List<VideoItem> =
        flattenPlaybackQueue(visibleGroups, filter, titleQuery)

    fun removeVideo(video: VideoItem) {
        scope.launch { removeVideosNow(listOf(video)) }
    }

    suspend fun checkBeforeOpen(
        video: VideoItem,
        groupParts: List<VideoItem>,
        fromGroupRow: Boolean,
        missingVideoAction: MissingVideoAction,
    ): VideoOpenCheckResult = resolveVideoOpen(
        clickedVideo = video,
        groupParts = groupParts,
        fromGroupRow = fromGroupRow,
        missingVideoAction = missingVideoAction,
        checkPlayability = checkPlayability,
        onRemoveMissing = ::removeVideosNow,
    )

    private suspend fun removeVideosNow(videos: List<VideoItem>) {
        if (videos.isEmpty()) return
        val targets = videos.mapTo(HashSet()) { it.aid to it.cid }
        resultLock.withLock {
            val savedDirectory = directory ?: return@withLock
            val nextItems = removeMatchingVideos(
                items = items,
                aidOf = { it.video.aid },
                cidOf = { it.video.cid },
                targets = targets,
            )
            if (nextItems.size == items.size) return@withLock
            items = nextItems
            val partCountsByAid = nextItems.groupingBy { it.video.aid }.eachCount()
            val collapsedAids = videos
                .mapTo(HashSet(), VideoItem::aid)
                .filterTo(HashSet()) { (partCountsByAid[it] ?: 0) <= 1 }
            if (collapsedAids.isNotEmpty()) {
                expandedAids = expandedAids - collapsedAids
                expandedSearchAids = expandedSearchAids - collapsedAids
            }
            withContext(Dispatchers.IO) {
                try {
                    saveVideos(savedDirectory, nextItems.map(VideoListItem::video))
                } catch (_: IOException) {
                    // 保存失败时，内存中的列表仍保持已移除状态。
                }
            }
        }
    }
}

internal fun <T> removeMatchingVideos(
    items: List<T>,
    aidOf: (T) -> String,
    cidOf: (T) -> String,
    targets: Set<Pair<String, String>>,
): List<T> {
    if (targets.isEmpty()) return items
    return items.filterNot { (aidOf(it) to cidOf(it)) in targets }
}

internal suspend fun <T> resolveVideoOpen(
    clickedVideo: T,
    groupParts: List<T>,
    fromGroupRow: Boolean,
    missingVideoAction: MissingVideoAction,
    checkPlayability: suspend (T) -> CachePlayability,
    onRemoveMissing: suspend (List<T>) -> Unit,
): VideoOpenCheckResult {
    val isMissing = checkPlayability(clickedVideo) == CachePlayability.FileUnavailable
    if (!isMissing) return VideoOpenCheckResult.Open

    val isMultiPartGroupClick = fromGroupRow && groupParts.size > 1
    if (!missingVideoAction.shouldRemoveFromList) {
        return VideoOpenCheckResult.Missing(
            removedFromCache = false,
            removedCount = 0,
            groupStillHasParts = isMultiPartGroupClick,
        )
    }
    val missingParts = if (isMultiPartGroupClick) {
        coroutineScope {
            groupParts.map { part ->
                async {
                    val partMissing = part == clickedVideo ||
                        checkPlayability(part) == CachePlayability.FileUnavailable
                    if (partMissing) part else null
                }
            }.awaitAll().filterNotNull()
        }
    } else {
        listOf(clickedVideo)
    }
    onRemoveMissing(missingParts)
    return VideoOpenCheckResult.Missing(
        removedFromCache = true,
        removedCount = missingParts.size,
        groupStillHasParts = fromGroupRow && groupParts.size > missingParts.size,
    )
}

internal fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
