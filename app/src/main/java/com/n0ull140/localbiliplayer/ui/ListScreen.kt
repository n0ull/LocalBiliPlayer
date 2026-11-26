package com.n0ull140.localbiliplayer.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.n0ull140.localbiliplayer.R
import com.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.flow.drop

@Composable
internal fun ListScreen(
    state: ListState,
    onOpenSettings: () -> Unit,
    onOpenVideo: (VideoItem) -> Unit,
) {
    LaunchedEffect(state) { state.showSavedDirectory() }

    val hasFilter = state.filter.isActive
    val canShowLibrary = state.status != LibraryStatus.NEEDS_DIRECTORY
    val titleSearch = state.titleSearch
    val searchIsOpen = titleSearch != null
    val hasItemsOrCriteria = state.items.isNotEmpty() || hasFilter || searchIsOpen
    val showVideoList = canShowLibrary && hasItemsOrCriteria
    var showFilters by remember(showVideoList) { mutableStateOf(false) }
    var showSort by remember(showVideoList) { mutableStateOf(false) }
    var focusSearchOnOpen by remember(showVideoList) { mutableStateOf(false) }
    var titleInputHasFocus by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }
    val dismissSearchKeyboard = rememberDismissSearchKeyboard()
    val isScanning = state.status == LibraryStatus.SCANNING

    fun finishTitleInput() {
        focusSearchOnOpen = false
        if (titleInputHasFocus) dismissSearchKeyboard()
    }

    fun closeSearch() {
        finishTitleInput()
        state.closeSearch()
    }

    val canCloseSearch = showVideoList && searchIsOpen && !showFilters && !showSort
    BackHandler(enabled = canCloseSearch, onBack = ::closeSearch)
    LaunchedEffect(titleSearch) {
        if (titleSearch == null) return@LaunchedEffect
        snapshotFlow { titleSearch.text.toString() }.drop(1).collect {
            state.scrollState.requestScrollToItem(0)
        }
    }
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            stringResource(R.string.library_title),
                            modifier = Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    actions = {
                        if (showVideoList) {
                            IconButton(onClick = {
                                if (searchIsOpen) {
                                    closeSearch()
                                } else {
                                    focusSearchOnOpen = true
                                    state.openSearch()
                                }
                            }) {
                                val icon = if (searchIsOpen) Icons.Default.Close else Icons.Default.Search
                                val label = if (searchIsOpen) R.string.library_search_close else R.string.library_search_hint
                                Icon(icon, contentDescription = stringResource(label))
                            }
                            TextButton(onClick = {
                                finishTitleInput()
                                showFilters = true
                            }) {
                                val label = if (hasFilter) R.string.library_filter_active else R.string.library_filter
                                Text(stringResource(label), maxLines = 1)
                            }
                            IconButton(onClick = state::refresh, enabled = !isScanning) {
                                Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.library_refresh))
                            }
                        }
                        IconButton(onClick = {
                            finishTitleInput()
                            onOpenSettings()
                        }) {
                            Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.library_settings))
                        }
                    },
                )
                if (showVideoList && titleSearch != null) {
                    val horizontalInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                    LibrarySearchField(
                        titleSearch,
                        label = R.string.library_search_hint,
                        modifier = Modifier
                            .windowInsetsPadding(horizontalInsets)
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .focusRequester(searchFocusRequester)
                            .onFocusChanged { titleInputHasFocus = it.hasFocus },
                    )
                    LaunchedEffect(titleSearch) {
                        if (!focusSearchOnOpen) return@LaunchedEffect
                        // 让输入框先参与布局，再启动输入法。
                        withFrameNanos { }
                        if (!focusSearchOnOpen) return@LaunchedEffect
                        focusSearchOnOpen = false
                        searchFocusRequester.requestFocus()
                    }
                }
            }
        },
    ) { padding ->
        if (showVideoList) {
            val layoutDirection = LocalLayoutDirection.current
            LibraryVideos(
                state,
                onOpenSort = {
                    finishTitleInput()
                    showSort = true
                },
                onOpenVideo = {
                    finishTitleInput()
                    onOpenVideo(it)
                },
                modifier = Modifier.padding(
                    start = padding.calculateStartPadding(layoutDirection),
                    top = padding.calculateTopPadding(),
                    end = padding.calculateEndPadding(layoutDirection),
                ),
            )
        } else {
            LibraryEmptyState(state.status, onRefresh = state::refresh, modifier = Modifier.padding(padding))
        }
    }
    if (showFilters && showVideoList) {
        LibraryFilterDialog(state.filter, state.items, onChange = state::applyFilter, onDismiss = { showFilters = false })
    }
    if (showSort && showVideoList) {
        LibrarySortDialog(state.sort, onSelect = state::applySort, onDismiss = { showSort = false })
    }
}

@Composable
private fun LibraryVideos(
    state: ListState,
    onOpenSort: () -> Unit,
    onOpenVideo: (VideoItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visibleItems = state.visibleItems
    Column(modifier.fillMaxSize().imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val count = if (state.filter.isActive || state.hasSearchQuery) {
                stringResource(R.string.library_filter_count, visibleItems.size, state.items.size)
            } else {
                stringResource(R.string.library_video_count, visibleItems.size)
            }
            Text(
                count,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
            )
            TextButton(onClick = onOpenSort) {
                Text(
                    stringResource(state.sort.label),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
        if (state.status == LibraryStatus.SCAN_FAILED) {
            Text(
                stringResource(R.string.library_cached_results),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
        }
        HorizontalDivider()
        PullToRefreshBox(
            isRefreshing = state.status == LibraryStatus.SCANNING,
            onRefresh = state::refresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = state.scrollState,
            ) {
                if (visibleItems.isEmpty()) {
                    item(key = "no_matches") {
                        Column(
                            modifier = Modifier.fillParentMaxSize().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                stringResource(R.string.library_filter_no_matches),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center,
                            )
                            if (state.filter.isActive) {
                                TextButton(onClick = { state.applyFilter(LibraryFilter.ALL) }) {
                                    Text(stringResource(R.string.library_filter_clear))
                                }
                            }
                        }
                    }
                }
                itemsIndexed(
                    items = visibleItems,
                    key = { _, item -> item.key },
                    contentType = { _, _ -> "video" },
                ) { index, item ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                        )
                    }
                    VideoRow(item, onClick = { onOpenVideo(item.video) })
                }
                item {
                    val bottomInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
                    Spacer(Modifier.windowInsetsBottomHeight(bottomInsets))
                }
            }
        }
    }
}

@Composable
private fun LibraryEmptyState(status: LibraryStatus, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    val (title, hint) = when (status) {
        LibraryStatus.NEEDS_DIRECTORY -> R.string.library_directory_needed to R.string.library_directory_hint
        LibraryStatus.LOADING_RESULTS -> R.string.library_loading_results to null
        LibraryStatus.NEEDS_SCAN -> R.string.library_scan_needed to R.string.library_first_scan_hint
        LibraryStatus.SCANNING -> R.string.library_scanning to null
        LibraryStatus.READY -> R.string.library_empty to R.string.library_empty_hint
        LibraryStatus.SCAN_FAILED -> R.string.library_scan_failed to R.string.library_scan_failed_hint
    }
    val scanAction = when (status) {
        LibraryStatus.NEEDS_SCAN -> R.string.library_scan_now
        LibraryStatus.READY -> R.string.library_rescan
        LibraryStatus.SCAN_FAILED -> R.string.library_retry
        else -> null
    }
    val isLoading = status == LibraryStatus.LOADING_RESULTS || status == LibraryStatus.SCANNING
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier.size(64.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                    } else {
                        val icon = if (status == LibraryStatus.READY) Icons.Default.PlayArrow else Icons.Default.Info
                        Icon(icon, contentDescription = null, modifier = Modifier.size(30.dp))
                    }
                }
            }
            Text(
                stringResource(title),
                modifier = Modifier.semantics {
                    heading()
                    liveRegion = LiveRegionMode.Polite
                },
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            if (hint != null) {
                Text(
                    stringResource(hint),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (scanAction != null) {
                Button(onClick = onRefresh) {
                    Text(stringResource(scanAction))
                }
            }
        }
    }
}

@Composable
private fun VideoRow(item: VideoListItem, onClick: () -> Unit) {
    val video = item.video
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                onClickLabel = stringResource(R.string.library_play_video),
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VideoCover(video.coverUri, item.durationText)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                video.title.ifBlank { stringResource(R.string.library_untitled_video) },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (video.qualityLabel.isNotBlank()) {
                    Text(
                        video.qualityLabel,
                        modifier = Modifier
                            .widthIn(max = 68.dp)
                            .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(5.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (video.ownerName.isNotBlank()) {
                    Text(
                        video.ownerName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoCover(coverUri: Uri?, durationText: String?) {
    Box(
        modifier = Modifier
            .width(136.dp)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        AsyncImage(
            model = coverUri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
        )
        if (durationText != null) {
            Text(
                durationText,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .background(Color(0xD9000000), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }
}
