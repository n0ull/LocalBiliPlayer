package app.n0ull140.localbiliplayer.ui

import android.net.Uri
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.structuralEqualityPolicy
import app.n0ull140.localbiliplayer.cache.CacheRepository
import app.n0ull140.localbiliplayer.cache.ScanResult
import app.n0ull140.localbiliplayer.cache.ScanResultStore
import app.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

internal enum class LibraryStatus { NEEDS_DIRECTORY, LOADING_RESULTS, NEEDS_SCAN, SCANNING, READY, SCAN_FAILED }

internal data class VideoListItem(val video: VideoItem) {
    val key = "${video.aid}_${video.cid}"
    val durationText = if (video.durationMs > 0) formatDuration(video.durationMs) else null
}

internal class ListState(
    private val repository: CacheRepository,
    private val store: ScanResultStore,
    private val scope: CoroutineScope,
) {
    val scrollState = LazyListState()
    var items by mutableStateOf<List<VideoListItem>>(emptyList())
        private set
    var filter by mutableStateOf(LibraryFilter.ALL)
        private set
    var sort by mutableStateOf(LibrarySort.NEWEST_FIRST)
        private set
    var titleSearch by mutableStateOf<TextFieldState?>(null)
        private set
    private val titleQuery by derivedStateOf(structuralEqualityPolicy()) { titleSearch?.text?.toString().orEmpty() }
    private val orderedItems by derivedStateOf {
        // 同值条目沿用扫描快照中的顺序。
        if (sort == LibrarySort.NEWEST_FIRST) {
            items
        } else {
            items.sortedWith(compareBy(sort.comparator(), VideoListItem::video))
        }
    }
    val hasSearchQuery: Boolean get() = titleQuery.isNotBlank()
    val visibleItems by derivedStateOf { filterLibraryItems(orderedItems, filter, titleQuery) }
    val groups by derivedStateOf { groupLibraryVideos(items.map(VideoListItem::video)) }
    private val orderedGroups by derivedStateOf { sortVideoGroups(groups, sort) }
    val visibleGroups by derivedStateOf { filterVideoGroups(orderedGroups, filter, titleQuery) }
    var expandedAids by mutableStateOf<Set<String>>(emptySet())
        private set
    var status by mutableStateOf(
        if (repository.savedTreeUri() == null) LibraryStatus.NEEDS_DIRECTORY else LibraryStatus.LOADING_RESULTS,
    )
        private set

    private var directory: Uri? = null
    private var directoryJob: Job? = null
    private val resultLock = Mutex()

    fun toggleGroupExpanded(aid: String) {
        expandedAids = if (aid in expandedAids) expandedAids - aid else expandedAids + aid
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

    fun closeSearch() {
        val hadQuery = titleQuery.isNotEmpty()
        titleSearch = null
        if (hadQuery) scrollState.requestScrollToItem(0)
    }

    fun showSavedDirectory() {
        val savedDirectory = repository.savedTreeUri()
        val directoryChanged = savedDirectory != directory
        val canCheckPermission = savedDirectory != null && status == LibraryStatus.NEEDS_DIRECTORY
        if (!directoryChanged && !canCheckPermission) return

        directoryJob?.cancel()
        if (directoryChanged) {
            directory = savedDirectory
            items = emptyList()
            expandedAids = emptySet()
            filter = LibraryFilter.ALL
            sort = LibrarySort.NEWEST_FIRST
            titleSearch = null
            scrollState.requestScrollToItem(0)
        }
        if (savedDirectory == null) {
            status = LibraryStatus.NEEDS_DIRECTORY
            return
        }

        status = LibraryStatus.LOADING_RESULTS
        directoryJob = scope.launch {
            resultLock.withLock {
                val hasAccess = withContext(Dispatchers.IO) { repository.hasReadAccess(savedDirectory) }
                if (!hasAccess) {
                    status = LibraryStatus.NEEDS_DIRECTORY
                    return@withLock
                }

                val savedItems = withContext(Dispatchers.IO) { store.load(savedDirectory)?.map(::VideoListItem) }
                items = savedItems.orEmpty()
                status = if (savedItems == null) LibraryStatus.NEEDS_SCAN else LibraryStatus.READY
            }
        }
    }

    fun refresh() {
        val savedDirectory = directory ?: return
        if (directoryJob?.isActive == true) return

        status = LibraryStatus.SCANNING
        directoryJob = scope.launch {
            resultLock.withLock {
                when (val result = repository.scan(savedDirectory)) {
                    is ScanResult.Success -> {
                        val sorted = withContext(Dispatchers.Default) {
                            result.videos.sortedWith(LibrarySort.NEWEST_FIRST.comparator()).map(::VideoListItem)
                        }
                        items = sorted
                        withContext(Dispatchers.IO) {
                            try {
                                store.save(savedDirectory, sorted.map { it.video })
                            } catch (_: IOException) {
                                // 保存失败时，本次扫描结果仍可用于浏览和播放。
                            }
                        }
                        status = LibraryStatus.READY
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
}

internal fun filterLibraryItems(
    items: List<VideoListItem>,
    filter: LibraryFilter,
    query: String,
): List<VideoListItem> {
    val keyword = query.trim()
    if (keyword.isEmpty() && !filter.isActive) return items

    return items.filter { item ->
        val video = item.video
        val matchesTitle = video.title.contains(keyword, ignoreCase = true)
        matchesTitle && filter.matches(video)
    }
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
