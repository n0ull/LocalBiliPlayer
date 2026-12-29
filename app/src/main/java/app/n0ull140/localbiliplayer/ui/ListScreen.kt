package app.n0ull140.localbiliplayer.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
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
import app.n0ull140.localbiliplayer.R
import app.n0ull140.localbiliplayer.model.VideoItem
import app.n0ull140.localbiliplayer.player.MissingVideoAction
import app.n0ull140.localbiliplayer.player.PlaybackProgressStore
import coil.compose.AsyncImage
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

@Composable
internal fun ListScreen(
    state: ListState,
    configuredLabelMode: LibraryLabelMode,
    progressStore: PlaybackProgressStore,
    autoResume: Boolean,
    missingVideoAction: MissingVideoAction,
    onOpenSettings: () -> Unit,
    onOpenVideo: (VideoItem) -> Unit,
) {
    LaunchedEffect(state) { state.showSavedDirectory() }

    val resources = LocalResources.current
    val uiScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val hasFilter = state.filter.isActive
    val canShowLibrary = state.status != LibraryStatus.NEEDS_DIRECTORY
    val titleSearch = state.titleSearch
    val searchIsOpen = titleSearch != null
    val hasItemsOrCriteria = state.items.isNotEmpty() || hasFilter || searchIsOpen
    val showVideoList = canShowLibrary && hasItemsOrCriteria
    var showFilters by remember(showVideoList) { mutableStateOf(false) }
    var showSort by remember(showVideoList) { mutableStateOf(false) }
    var videoMenuGroup by remember { mutableStateOf<VideoGroup?>(null) }
    var focusSearchOnOpen by remember(showVideoList) { mutableStateOf(false) }
    var titleInputHasFocus by remember { mutableStateOf(false) }
    var checkingVideo by remember { mutableStateOf(false) }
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

    fun showSnackbarMessage(message: String) {
        uiScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    fun triggerCollectionIntegration(aid: String) {
        showSnackbarMessage(resources.getString(R.string.library_collection_fetching))
        uiScope.launch {
            val result = state.integrateCollection(aid)
            val message = when (result) {
                is CollectionIntegrationResult.Integrated -> resources.getString(
                    R.string.library_collection_integrated,
                    result.collection.title,
                    result.matchedCount,
                )
                is CollectionIntegrationResult.RecordedPending -> resources.getString(
                    R.string.library_collection_recorded_pending,
                    result.collection.title,
                    result.matchedCount,
                )
                CollectionIntegrationResult.NotInCollection -> resources.getString(R.string.library_collection_not_found)
                is CollectionIntegrationResult.Failed -> result.message
            }
            showSnackbarMessage(message)
        }
    }

    fun openVideo(video: VideoItem, parts: List<VideoItem>, fromGroupRow: Boolean) {
        finishTitleInput()
        if (checkingVideo) return
        checkingVideo = true
        uiScope.launch {
            val result = try {
                state.checkBeforeOpen(video, parts, fromGroupRow, missingVideoAction)
            } finally {
                checkingVideo = false
            }
            when (result) {
                VideoOpenCheckResult.Open -> onOpenVideo(video)
                is VideoOpenCheckResult.Missing -> {
                    val message = when {
                        !result.removedFromCache -> resources.getString(R.string.library_video_deleted_kept)
                        result.groupStillHasParts -> resources.getString(
                            R.string.library_video_deleted_parts_removed,
                            result.removedCount,
                        )
                        else -> resources.getString(R.string.library_video_deleted_removed)
                    }
                    showSnackbarMessage(message)
                }
            }
        }
    }

    val refreshCompletedNotice = state.refreshCompletedNotice
    LaunchedEffect(refreshCompletedNotice) {
        if (refreshCompletedNotice == null) return@LaunchedEffect
        state.consumeRefreshCompletedNotice(refreshCompletedNotice.id)
        val message = if (refreshCompletedNotice.videoCount > 0) {
            resources.getString(R.string.library_refresh_completed_count, refreshCompletedNotice.videoCount)
        } else {
            resources.getString(R.string.library_refresh_completed)
        }
        // 在独立协程展示 Snackbar，避免消费 notice 触发重组后取消当前 LaunchedEffect。
        showSnackbarMessage(message)
    }

    val canCloseSearch = showVideoList && searchIsOpen && !showFilters && !showSort
    BackHandler(enabled = canCloseSearch, onBack = ::closeSearch)
    LaunchedEffect(titleSearch) {
        if (titleSearch == null) return@LaunchedEffect
        snapshotFlow { titleSearch.text.toString() }.drop(1).collect {
            state.onTitleQueryChanged()
        }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
                state = state,
                labelMode = configuredLabelMode.forSort(state.sort),
                progressStore = progressStore,
                autoResume = autoResume,
                onOpenSort = {
                    finishTitleInput()
                    showSort = true
                },
                onOpenVideo = ::openVideo,
                onOpenVideoMenu = { group ->
                    finishTitleInput()
                    videoMenuGroup = group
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
    videoMenuGroup?.let { targetGroup ->
        val managedCollectionId = targetGroup.managedCollectionId
        val ownerName = targetGroup.ownerName
        AlertDialog(
            onDismissRequest = { videoMenuGroup = null },
            title = {
                Text(
                    targetGroup.title.ifBlank { stringResource(R.string.library_untitled_video) },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (ownerName.isNotBlank()) {
                        VideoMenuAction(
                            label = stringResource(R.string.library_filter_by_owner, ownerName),
                            onClick = {
                                videoMenuGroup = null
                                state.filterByOwner(ownerName)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    }
                    val fetchLabel = if (managedCollectionId != null) {
                        stringResource(R.string.library_collection_menu_refresh)
                    } else {
                        stringResource(R.string.library_collection_menu_integrate)
                    }
                    VideoMenuAction(
                        label = fetchLabel,
                        enabled = !state.integratingCollection,
                        onClick = {
                            videoMenuGroup = null
                            triggerCollectionIntegration(targetGroup.aid)
                        },
                    )
                    if (managedCollectionId != null) {
                        VideoMenuAction(
                            label = stringResource(R.string.library_collection_menu_dissolve),
                            color = MaterialTheme.colorScheme.error,
                            onClick = {
                                val title = targetGroup.collection?.title
                                    ?: state.collections.firstOrNull { it.id == managedCollectionId }?.title
                                    ?: targetGroup.title
                                videoMenuGroup = null
                                state.removeCollection(managedCollectionId)
                                showSnackbarMessage(
                                    resources.getString(R.string.library_collection_dissolved, title),
                                )
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { videoMenuGroup = null }) {
                    Text(stringResource(R.string.library_sort_cancel))
                }
            },
        )
    }
}

@Composable
private fun VideoMenuAction(
    label: String,
    color: Color = Color.Unspecified,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}

@Composable
private fun LibraryVideos(
    state: ListState,
    labelMode: LibraryLabelMode,
    progressStore: PlaybackProgressStore,
    autoResume: Boolean,
    onOpenSort: () -> Unit,
    onOpenVideo: (VideoItem, List<VideoItem>, Boolean) -> Unit,
    onOpenVideoMenu: (VideoGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visibleGroups = state.visibleGroups
    val titleQuery = state.titleQuery
    Column(modifier.fillMaxSize().imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val count = if (state.filter.isActive || state.hasSearchQuery) {
                stringResource(R.string.library_filter_count, state.visibleVideoCount, state.totalVideoCount)
            } else {
                stringResource(R.string.library_video_count, state.totalVideoCount)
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
                if (visibleGroups.isEmpty()) {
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
                visibleGroups.forEachIndexed { index, group ->
                    val matchedParts = group.partsMatchingTitle(titleQuery)
                    val matchedKeys = matchedParts.mapTo(HashSet()) { "${it.aid}_${it.cid}" }
                    val isPartTitleMatch = matchedParts.isNotEmpty()
                    val expandedKeys = if (isPartTitleMatch) state.expandedSearchKeys else state.expandedKeys
                    val allPartsExpanded = group.isMultiPart && group.key in expandedKeys
                    val shownEntries = if (allPartsExpanded) {
                        group.entries
                    } else {
                        group.entries.filter { "${it.video.aid}_${it.video.cid}" in matchedKeys }
                    }
                    val canToggleParts = group.isMultiPart && matchedParts.size < group.partCount
                    if (index > 0) {
                        item(key = "divider_${group.key}", contentType = "divider") {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                            )
                        }
                    }
                    item(key = group.key, contentType = "video_group") {
                        VideoGroupRow(
                            group = group,
                            labelMode = labelMode,
                            allPartsExpanded = allPartsExpanded,
                            isPartTitleMatch = isPartTitleMatch,
                            onPlay = {
                                onOpenVideo(pickDefaultPart(group, progressStore, autoResume), group.parts, true)
                            },
                            onLongClick = { onOpenVideoMenu(group) },
                            onToggleExpand = if (canToggleParts) {
                                { state.toggleGroupExpanded(group.key, isPartTitleMatch) }
                            } else {
                                null
                            },
                        )
                    }
                    items(
                        items = shownEntries,
                        key = { entry -> "part_${group.key}_${entry.video.aid}_${entry.video.cid}" },
                        contentType = { "video_part" },
                    ) { entry ->
                        val resumeMs = if (autoResume) progressStore.load(entry.video) else null
                        VideoPartRow(
                            entry = entry,
                            partLabel = labelMode.partLabel(entry.video),
                            isCollection = group.isCollection,
                            resumePositionMs = resumeMs,
                            matchesSearch = "${entry.video.aid}_${entry.video.cid}" in matchedKeys,
                            onClick = { onOpenVideo(entry.video, group.parts, false) },
                        )
                    }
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
    val isLoading = status.isLoading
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
private fun VideoGroupRow(
    group: VideoGroup,
    labelMode: LibraryLabelMode,
    allPartsExpanded: Boolean,
    isPartTitleMatch: Boolean,
    onPlay: () -> Unit,
    onLongClick: () -> Unit,
    onToggleExpand: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClickLabel = stringResource(R.string.library_play_video),
                role = Role.Button,
                onClick = onPlay,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VideoCover(
            coverUri = group.coverUri,
            durationText = group.durationText,
            isCollection = group.isCollection,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                group.title.ifBlank { stringResource(R.string.library_untitled_video) },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val singlePartBadge = group.singlePartBadge
            if (singlePartBadge != null && !isPartTitleMatch) {
                Text(
                    singlePartBadge,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val groupLabel = labelMode.groupLabel(group)
                    if (groupLabel != null) {
                        val colors = MaterialTheme.colorScheme
                        val isSize = labelMode == LibraryLabelMode.FileSize
                        val background = if (isSize) colors.primaryContainer else colors.secondaryContainer
                        Text(
                            groupLabel,
                            modifier = Modifier
                                .widthIn(max = 96.dp)
                                .background(background, RoundedCornerShape(5.dp))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSize) colors.onPrimaryContainer else colors.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (group.ownerName.isNotBlank()) {
                        Text(
                            group.ownerName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (onToggleExpand != null) {
                    val toggleLabel = when {
                        !allPartsExpanded && group.isCollection ->
                            stringResource(R.string.library_expand_collection, group.partCount)
                        !allPartsExpanded -> stringResource(R.string.library_expand_parts, group.partCount)
                        isPartTitleMatch -> stringResource(R.string.library_show_matching_parts)
                        group.isCollection -> stringResource(R.string.library_collapse_collection)
                        else -> stringResource(R.string.library_collapse_parts)
                    }
                    val toggleColor = if (group.isCollection) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                    val countText = if (group.isCollection) {
                        stringResource(R.string.library_collection_count, group.partCount)
                    } else {
                        stringResource(R.string.library_part_count, group.partCount)
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(
                                onClickLabel = toggleLabel,
                                role = Role.Button,
                                onClick = onToggleExpand,
                            )
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            countText,
                            style = MaterialTheme.typography.labelMedium,
                            color = toggleColor,
                        )
                        Icon(
                            Icons.Default.ArrowDropDown,
                            contentDescription = null,
                            tint = toggleColor,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer { rotationZ = if (allPartsExpanded) 180f else 0f },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoPartRow(
    entry: GroupVideoEntry,
    partLabel: String?,
    isCollection: Boolean,
    resumePositionMs: Long?,
    matchesSearch: Boolean,
    onClick: () -> Unit,
) {
    val part = entry.video
    val badgeBg = if (isCollection) {
        MaterialTheme.colorScheme.tertiaryContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val badgeFg = if (isCollection) {
        MaterialTheme.colorScheme.onTertiaryContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f)),
    ) {
        HorizontalDivider(
            modifier = Modifier.padding(start = 28.dp, end = 16.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    onClickLabel = stringResource(R.string.library_play_video),
                    role = Role.Button,
                    onClick = onClick,
                )
                .heightIn(min = 52.dp)
                .padding(start = 28.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                entry.badge,
                modifier = Modifier
                    .background(badgeBg, RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = badgeFg,
                maxLines = 1,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    entry.displayTitle.ifEmpty {
                        stringResource(R.string.library_part_fallback_title, part.pageIndex)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (matchesSearch) FontWeight.SemiBold else null,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (resumePositionMs != null) {
                    Text(
                        stringResource(R.string.library_part_resume, formatTimestamp(resumePositionMs)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
            }
            val metaText =
                listOfNotNull(
                    part.durationMs.takeIf { it > 0L }?.let(::formatDuration),
                    partLabel,
                ).joinToString("\n")
            if (metaText.isNotEmpty()) {
                Text(
                    metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    softWrap = false,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun VideoCover(coverUri: Uri?, durationText: String?, isCollection: Boolean) {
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
        if (isCollection) {
            Text(
                stringResource(R.string.library_collection_badge),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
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
