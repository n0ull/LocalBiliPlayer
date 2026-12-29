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
import app.n0ull140.localbiliplayer.cache.CollectionSyncResult
import app.n0ull140.localbiliplayer.cache.ScanResult
import app.n0ull140.localbiliplayer.model.VideoCollection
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
import java.util.Locale

internal enum class LibraryStatus { NEEDS_DIRECTORY, LOADING_RESULTS, NEEDS_SCAN, SCANNING, READY, SCAN_FAILED }

/**
 * 启动旅程的终点：主内容已呈现、用户可操作。
 * 转圈态（LOADING_RESULTS、SCANNING）不算，否则 reportFullyDrawn 会把 TTFD 停在首帧。
 */
internal val LibraryStatus.isContentReady: Boolean
    get() = this == LibraryStatus.READY ||
        this == LibraryStatus.NEEDS_SCAN ||
        this == LibraryStatus.NEEDS_DIRECTORY ||
        this == LibraryStatus.SCAN_FAILED

/** 与 [isContentReady] 互补：首页还在转圈。 */
internal val LibraryStatus.isLoading: Boolean
    get() = !isContentReady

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

internal sealed interface CollectionIntegrationResult {
    data class Integrated(
        val collection: VideoCollection,
        val matchedCount: Int,
    ) : CollectionIntegrationResult

    data class RecordedPending(
        val collection: VideoCollection,
        val matchedCount: Int,
    ) : CollectionIntegrationResult

    data object NotInCollection : CollectionIntegrationResult

    data class Failed(val message: String) : CollectionIntegrationResult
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
    private val loadSavedCollections: () -> List<VideoCollection> = { emptyList() },
    private val integrateCollectionForAid: suspend (String) -> CollectionSyncResult = {
        CollectionSyncResult.NotInCollection
    },
    private val removeSavedCollection: (String) -> List<VideoCollection> = { emptyList() },
    private val clearSavedCollections: () -> List<VideoCollection> = { emptyList() },
    private val scope: CoroutineScope,
) {
    constructor(
        repository: CacheRepository,
        scope: CoroutineScope,
    ) : this(
        savedTreeUri = repository::savedTreeUri,
        hasReadAccess = repository::hasReadAccess,
        loadSavedVideos = repository::loadSavedVideos,
        saveVideos = repository::saveVideos,
        scanDirectory = repository::scan,
        checkPlayability = repository::checkPlayability,
        loadSavedCollections = repository::loadCollections,
        integrateCollectionForAid = repository::integrateCollectionFor,
        removeSavedCollection = repository::removeCollection,
        clearSavedCollections = repository::clearCollections,
        scope = scope,
    )

    val scrollState = LazyListState()
    var items by mutableStateOf<List<VideoListItem>>(emptyList())
        private set
    var collections by mutableStateOf<List<VideoCollection>>(emptyList())
        private set
    var integratingCollection by mutableStateOf(false)
        private set
    var filter by mutableStateOf(LibraryFilter.ALL)
        private set
    var sort by mutableStateOf(LibrarySort.NEWEST_FIRST)
        private set
    var titleSearch by mutableStateOf<TextFieldState?>(null)
        private set
    val titleQuery by derivedStateOf(structuralEqualityPolicy()) { titleSearch?.text?.toString().orEmpty() }
    val hasSearchQuery: Boolean get() = titleQuery.isNotBlank()
    val groups by derivedStateOf { groupLibraryVideos(items.map(VideoListItem::video), collections) }
    private val orderedGroups by derivedStateOf { sortVideoGroups(groups, sort) }
    val visibleGroups by derivedStateOf { filterVideoGroups(orderedGroups, filter, titleQuery) }
    val totalVideoCount by derivedStateOf { countDistinctVideoAids(items) { it.video.aid } }
    val visibleVideoCount by derivedStateOf {
        if (filter.isActive || hasSearchQuery) {
            countDistinctVideoAids(flattenPlaybackQueue(visibleGroups, filter, titleQuery), VideoItem::aid)
        } else {
            totalVideoCount
        }
    }
    var expandedKeys by mutableStateOf<Set<String>>(emptySet())
        private set
    var expandedSearchKeys by mutableStateOf<Set<String>>(emptySet())
        private set
    var status by mutableStateOf(
        if (savedTreeUri() == null) LibraryStatus.NEEDS_DIRECTORY else LibraryStatus.LOADING_RESULTS,
    )
        private set
    var refreshCompletedNotice by mutableStateOf<RefreshCompletedNotice?>(null)
        private set

    private var directory: Uri? = null
    private var directoryJob: Job? = null
    private var collectionJob: Job? = null
    private var nextRefreshNoticeId = 0
    private val resultLock = Mutex()

    fun toggleGroupExpanded(groupKey: String, isPartTitleMatch: Boolean) {
        val expanded = if (isPartTitleMatch) expandedSearchKeys else expandedKeys
        val next = if (groupKey in expanded) expanded - groupKey else expanded + groupKey
        if (isPartTitleMatch) {
            expandedSearchKeys = next
        } else {
            expandedKeys = next
        }
    }

    fun applyFilter(next: LibraryFilter) {
        if (filter == next) return
        filter = next
        scrollState.requestScrollToItem(0)
    }

    /**
     * 长按卡片快捷筛选：只保留该 UP 主的视频，清空画质、时长和横竖屏条件。
     * 之后仍可继续叠加其他筛选条件。
     */
    fun filterByOwner(ownerName: String) {
        if (ownerName.isBlank()) return
        applyFilter(LibraryFilter(ownerName = ownerName))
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
        expandedSearchKeys = emptySet()
        scrollState.requestScrollToItem(0)
    }

    fun closeSearch() {
        val hadQuery = titleQuery.isNotEmpty()
        titleSearch = null
        expandedSearchKeys = emptySet()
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
            expandedKeys = emptySet()
            expandedSearchKeys = emptySet()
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

                val savedCollections = withContext(Dispatchers.IO) { loadSavedCollections() }
                val savedItems = withContext(Dispatchers.IO) { loadSavedVideos(savedDirectory)?.map(::VideoListItem) }
                collections = savedCollections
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
                            saveVideos(savedDirectory, sorted.map { it.video })
                        }
                        status = LibraryStatus.READY
                        refreshCompletedNotice = RefreshCompletedNotice(
                            id = ++nextRefreshNoticeId,
                            videoCount = countDistinctVideoAids(sorted) { it.video.aid },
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

    suspend fun integrateCollection(aid: String): CollectionIntegrationResult {
        if (integratingCollection) {
            return CollectionIntegrationResult.Failed("正在查询合集，请稍候")
        }
        integratingCollection = true
        return try {
            when (val result = integrateCollectionForAid(aid)) {
                is CollectionSyncResult.Updated -> {
                    collections = result.collections
                    val localAids = items.mapTo(HashSet()) { it.video.aid }
                    val matchedCount = result.collection.orderedAids.count { it in localAids }
                    if (matchedCount >= MIN_COLLECTION_LOCAL_HITS) {
                        expandedKeys = expandedKeys + "col_${result.collection.id}"
                        CollectionIntegrationResult.Integrated(result.collection, matchedCount)
                    } else {
                        CollectionIntegrationResult.RecordedPending(result.collection, matchedCount)
                    }
                }
                CollectionSyncResult.NotInCollection -> CollectionIntegrationResult.NotInCollection
                is CollectionSyncResult.Failed -> CollectionIntegrationResult.Failed(result.message)
            }
        } finally {
            integratingCollection = false
        }
    }

    fun removeCollection(collectionId: String) {
        collectionJob = scope.launch {
            val updated = withContext(Dispatchers.IO) { removeSavedCollection(collectionId) }
            collections = updated
            val key = "col_$collectionId"
            expandedKeys = expandedKeys - key
            expandedSearchKeys = expandedSearchKeys - key
        }
    }

    fun clearCollections() {
        collectionJob = scope.launch {
            collections = withContext(Dispatchers.IO) { clearSavedCollections() }
            expandedKeys = expandedKeys.filterNotTo(HashSet()) { it.startsWith("col_") }
            expandedSearchKeys = expandedSearchKeys.filterNotTo(HashSet()) { it.startsWith("col_") }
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

    internal suspend fun awaitCollectionJob() {
        collectionJob?.join()
    }

    fun groupFor(video: VideoItem): VideoGroup? =
        groups.firstOrNull { group -> group.parts.any { it.aid == video.aid && it.cid == video.cid } }

    fun groupItemsFor(video: VideoItem): List<VideoItem> =
        groupFor(video)?.parts.orEmpty()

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
            val activeKeys = groups.filter(VideoGroup::isMultiPart).mapTo(HashSet(), VideoGroup::key)
            expandedKeys = expandedKeys.intersect(activeKeys)
            expandedSearchKeys = expandedSearchKeys.intersect(activeKeys)
            withContext(Dispatchers.IO) {
                saveVideos(savedDirectory, nextItems.map(VideoListItem::video))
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

/** 与系统设置一致使用十进制单位（1 KB = 1000 B），保留 1 位小数。 */
internal fun formatFileSize(bytes: Long): String =
    when {
        bytes < 1_000L -> "$bytes B"
        bytes < 1_000_000L -> String.format(Locale.US, "%.1f KB", bytes / 1_000.0)
        bytes < 1_000_000_000L -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
        else -> String.format(Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    }
