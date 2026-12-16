package app.n0ull140.localbiliplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n0ull140.localbiliplayer.R
import app.n0ull140.localbiliplayer.model.VideoChapter
import app.n0ull140.localbiliplayer.model.VideoItem
import app.n0ull140.localbiliplayer.player.PlaybackMode
import app.n0ull140.localbiliplayer.player.PlaybackScope
import app.n0ull140.localbiliplayer.player.ResizeMode
import app.n0ull140.localbiliplayer.player.SubtitleStyleStore
import app.n0ull140.localbiliplayer.player.effectiveFor
import app.n0ull140.localbiliplayer.player.isSameVideo
import app.n0ull140.localbiliplayer.player.videoMediaId
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@UnstableApi
@Composable
internal fun ColumnScope.PlaybackPanelContent(
    panel: PlaybackPanel,
    session: PlayerSession,
    subtitleStyleStore: SubtitleStyleStore,
) {
    val state = session.ui
    val controller = session.controller
    val video = session.activeVideo
    val playbackSpeed by controller.playbackSpeed.collectAsState()
    val playbackMode by controller.playbackMode.collectAsState()
    val audioTracksState by controller.audioTracks.collectAsState()
    val subtitleStyleState by subtitleStyleStore.state.collectAsState()
    val effectivePlaybackMode = playbackMode.effectiveFor(session.hasMultipleParts)

    when (panel) {
        PlaybackPanel.More -> {
            if (state.hasChapters) {
                MenuRow("章节", trailing = "${state.chapters.size} 章") {
                    session.openPanel(PlaybackPanel.Chapters)
                }
            }
            if (state.canSeek) {
                MenuRow("跳转时间") {
                    session.openPanel(PlaybackPanel.Seek)
                }
            }
            if (session.hasMultipleParts) {
                MenuRow("选集", trailing = session.activeEntry.badge) {
                    session.openPanel(PlaybackPanel.Parts)
                }
            }
            if (session.displayQueue.size > 1) {
                val countSummary = if (session.currentQueueIndex >= 0) {
                    "${session.currentQueueIndex + 1}/${session.displayQueue.size}"
                } else {
                    "${session.displayQueue.size}"
                }
                MenuRow("播放列表", trailing = countSummary) {
                    session.openPanel(PlaybackPanel.Playlist)
                }
            }
            MenuRow("切换${state.nextOrientation.label}", onClick = session::toggleOrientation)
            if (state.canFlipLandscapeSide) {
                MenuRow("横屏换边", trailing = state.landscapeSide.shortLabel, onClick = session::flipLandscapeSide)
            }
            MenuRow("播放模式", trailing = effectivePlaybackMode.displayLabel(session.isCollectionGroup)) {
                session.openPanel(PlaybackPanel.PlaybackMode)
            }
            MenuRow(
                text = "后台播放",
                trailing = if (session.backgroundPlayback) "✓" else null,
                onClick = session::toggleBackgroundPlayback,
            )
            MenuRow(
                text = if (session.hasManagedCollection) "重新拉取合集" else "整合所属合集",
                onClick = session::integrateCollection,
            )
            MenuRow(
                text = if (state.hasChapters) "重新拉取章节" else "拉取章节",
                onClick = session::fetchChapters,
            )
            if (state.hasChapters) {
                MenuRow(
                    text = "清除章节",
                    onClick = session::clearChapters,
                )
            }
        }
        PlaybackPanel.PlaybackMode -> {
            val availableModes = if (session.hasMultipleParts) {
                PlaybackMode.entries
            } else {
                PlaybackMode.entries.filter { it.scope != PlaybackScope.Parts }
            }
            availableModes.forEach { mode ->
                MenuRadioRow(mode.displayLabel(session.isCollectionGroup), selected = mode == effectivePlaybackMode) {
                    session.selectPlaybackMode(mode)
                }
            }
        }
        PlaybackPanel.Media -> {
            MenuRow("画面比例", trailing = state.resizeMode.shortLabel) {
                session.openPanel(PlaybackPanel.Resize)
            }
            if (state.hasSubtitles) {
                MenuRow("字幕", trailing = state.subtitleSummary) {
                    session.openPanel(PlaybackPanel.Subtitle)
                }
                MenuRow("字幕样式", trailing = subtitleStyleState.activeProfile.name) {
                    session.openPanel(PlaybackPanel.SubtitleStyle)
                }
            }
            if (audioTracksState.showMenu) {
                MenuRow("音轨", trailing = audioTracksState.summary) {
                    session.openPanel(PlaybackPanel.AudioTrack)
                }
            }
        }
        PlaybackPanel.Resize -> ResizeMode.entries.forEach { mode ->
            MenuRadioRow(mode.label, selected = mode == state.resizeMode) {
                session.selectResizeMode(mode)
            }
        }
        PlaybackPanel.Subtitle -> {
            MenuRadioRow("关闭", selected = state.selectedSubtitleId == null) {
                session.selectSubtitle(null)
            }
            state.subtitles.forEach { track ->
                MenuRadioRow(track.label, selected = track.id == state.selectedSubtitleId) {
                    session.selectSubtitle(track.id)
                }
            }
        }
        PlaybackPanel.SubtitleStyle -> subtitleStyleState.profiles.forEach { profile ->
            MenuRadioRow(
                label = profile.name,
                selected = profile.id == subtitleStyleState.activeProfile.id,
            ) {
                subtitleStyleStore.selectProfile(profile.id)
            }
        }
        PlaybackPanel.AudioTrack -> {
            MenuRadioRow("关闭", selected = audioTracksState.isDisabled) {
                controller.disableAudioTrack()
                session.dismissPanel()
            }
            audioTracksState.tracks.forEach { track ->
                MenuRadioRow(track.label, selected = track.selected) {
                    controller.selectAudioTrack(track)
                    session.dismissPanel()
                }
            }
        }
        PlaybackPanel.Parts -> session.orderedEntries.forEach { entry ->
            val selected = entry.video.isSameVideo(video)
            MenuPartRow(
                entry = entry,
                isCollection = session.isCollectionGroup,
                selected = selected,
            ) {
                session.dismissPanel()
                if (!selected) {
                    session.selectVideo(entry.video)
                }
            }
        }
        PlaybackPanel.Playlist -> {
            val displayQueue = session.displayQueue
            val multiPartAids = remember(displayQueue) {
                displayQueue.groupingBy(VideoItem::aid)
                    .eachCount()
                    .filterValues { it > 1 }
                    .keys
            }
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = session.currentQueueIndex.coerceAtLeast(0),
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(displayQueue, key = { videoMediaId(it) }) { item ->
                    val selected = item.isSameVideo(video)
                    val showPartLabel = item.aid in multiPartAids || item.pageIndex > 1
                    MenuQueueRow(
                        video = item,
                        showPartLabel = showPartLabel,
                        selected = selected,
                        onClick = {
                            session.dismissPanel()
                            if (!selected) {
                                session.selectVideo(item)
                            }
                        },
                    )
                }
            }
        }
        PlaybackPanel.Chapters -> {
            val chapters = state.chapters
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = session.activeChapterIndex.coerceAtLeast(0),
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(
                    count = chapters.size,
                    key = { index -> "${chapters[index].startMs}_$index" },
                ) { index ->
                    val chapter = chapters[index]
                    MenuChapterRow(
                        chapter = chapter,
                        selected = index == session.activeChapterIndex,
                        onClick = { session.selectChapter(index, chapter) },
                    )
                }
            }
        }
        PlaybackPanel.Speed -> PLAYBACK_SPEEDS.forEach { speed ->
            MenuRadioRow(formatSpeed(speed), selected = speed == playbackSpeed) {
                controller.setPlaybackSpeed(speed)
                session.dismissPanel()
            }
        }
        PlaybackPanel.Seek -> SeekTimePanelContent(session = session)
    }
}

@UnstableApi
@Composable
private fun SeekTimePanelContent(session: PlayerSession) {
    val controller = session.controller
    val isPlaying by controller.isPlaying.collectAsState()
    val positionDiscontinuityTick by controller.positionDiscontinuityTick.collectAsState()
    var currentPosMs by remember(controller) { mutableLongStateOf(controller.currentPositionMs()) }
    LaunchedEffect(controller, isPlaying, positionDiscontinuityTick) {
        currentPosMs = controller.currentPositionMs()
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            delay(1_000L.milliseconds)
            currentPosMs = controller.currentPositionMs()
        }
    }

    val totalDurationMs = controller.durationMs(session.activeVideo.durationMs)
    val showHours = shouldShowHourField(totalDurationMs)
    var hoursText by remember { mutableStateOf("") }
    var minutesText by remember { mutableStateOf("") }
    var secondsText by remember { mutableStateOf("") }

    val hoursFocus = remember { FocusRequester() }
    val minutesFocus = remember { FocusRequester() }
    val secondsFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val dismissKeyboard = {
        focusManager.clearFocus()
        keyboard?.hide()
    }

    DisposableEffect(Unit) {
        onDispose { dismissKeyboard() }
    }

    LaunchedEffect(showHours) {
        withFrameNanos { }
        val firstField = if (showHours) hoursFocus else minutesFocus
        firstField.requestFocus()
    }

    val result = resolveSeekTarget(hoursText, minutesText, secondsText, showHours, totalDurationMs)
    val isInvalid = result is SeekTimeResult.Invalid
    val submitSeek = {
        if (result is SeekTimeResult.Valid) {
            dismissKeyboard()
            session.seekTo(result.positionMs)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val timeInfo = if (totalDurationMs > 0L) {
            "当前 ${formatTimestamp(currentPosMs)} / 总时长 ${formatTimestamp(totalDurationMs)}"
        } else {
            "当前 ${formatTimestamp(currentPosMs)}"
        }
        Text(
            text = timeInfo,
            color = Color.White.copy(alpha = 0.72f),
            style = MaterialTheme.typography.bodySmall,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showHours) {
                TimeSegmentField(
                    value = hoursText,
                    label = "时",
                    maxDigits = 3,
                    imeAction = ImeAction.Next,
                    focusRequester = hoursFocus,
                    isError = isInvalid,
                    onValueChange = { hoursText = it },
                    onImeAction = { minutesFocus.requestFocus() },
                    modifier = Modifier.weight(1f),
                )
                TimeColonSeparator()
            }
            TimeSegmentField(
                value = minutesText,
                label = "分",
                maxDigits = 2,
                imeAction = ImeAction.Next,
                focusRequester = minutesFocus,
                isError = isInvalid,
                onValueChange = { minutesText = it },
                onImeAction = { secondsFocus.requestFocus() },
                modifier = Modifier.weight(1f),
            )
            TimeColonSeparator()
            TimeSegmentField(
                value = secondsText,
                label = "秒",
                maxDigits = 2,
                imeAction = ImeAction.Done,
                focusRequester = secondsFocus,
                isError = isInvalid,
                onValueChange = { secondsText = it },
                onImeAction = submitSeek,
                modifier = Modifier.weight(1f),
            )
        }

        val (statusText, statusColor) = when (result) {
            is SeekTimeResult.Invalid -> result.message to PLAYER_ERROR_COLOR
            is SeekTimeResult.Valid -> "将跳转到 ${formatTimestamp(result.positionMs)}" to PLAYER_ACCENT
            SeekTimeResult.Empty -> "留空的栏位按 0 计算" to Color.White.copy(alpha = 0.6f)
        }
        Text(
            text = statusText,
            color = statusColor,
            style = MaterialTheme.typography.bodySmall,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = {
                    dismissKeyboard()
                    session.ui.dismissPanel()
                },
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White.copy(alpha = 0.85f)),
            ) {
                Text("取消")
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = submitSeek,
                enabled = result is SeekTimeResult.Valid,
                colors = ButtonDefaults.buttonColors(
                    containerColor = PLAYER_ACCENT,
                    contentColor = Color.White,
                    disabledContainerColor = Color.White.copy(alpha = 0.16f),
                    disabledContentColor = Color.White.copy(alpha = 0.45f),
                ),
            ) {
                Text("跳转")
            }
        }
    }
}

@Composable
private fun TimeColonSeparator() {
    Text(
        text = ":",
        color = Color.White.copy(alpha = 0.75f),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
    )
}

@Composable
private fun TimeSegmentField(
    value: String,
    label: String,
    maxDigits: Int,
    imeAction: ImeAction,
    focusRequester: FocusRequester,
    isError: Boolean,
    onValueChange: (String) -> Unit,
    onImeAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedBorderColor = PLAYER_ACCENT,
        unfocusedBorderColor = Color.White.copy(alpha = 0.45f),
        errorBorderColor = PLAYER_ERROR_COLOR,
        errorTextColor = Color.White,
        errorLabelColor = PLAYER_ERROR_COLOR,
        focusedLabelColor = PLAYER_ACCENT,
        unfocusedLabelColor = Color.White.copy(alpha = 0.7f),
        cursorColor = PLAYER_ACCENT,
        errorCursorColor = PLAYER_ERROR_COLOR,
    )
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onValueChange(sanitizeTimeDigits(raw, maxDigits)) },
        label = { Text(label, maxLines = 1) },
        placeholder = { Text("00", color = Color.White.copy(alpha = 0.35f)) },
        singleLine = true,
        isError = isError,
        colors = colors,
        textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
        keyboardActions = KeyboardActions(
            onNext = { onImeAction() },
            onDone = { onImeAction() },
        ),
        modifier = modifier.focusRequester(focusRequester),
    )
}

@Composable
internal fun PlaybackPanelSheet(
    title: String,
    isLandscape: Boolean,
    insets: WindowInsets,
    autoFocusClose: Boolean = true,
    avoidIme: Boolean = false,
    scrollable: Boolean = true,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val closeButtonFocus = remember { FocusRequester() }
    LaunchedEffect(closeButtonFocus, autoFocusClose) {
        if (autoFocusClose) closeButtonFocus.requestFocus()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClickLabel = "关闭面板",
                onClick = onDismiss,
            ),
    )

    val panelInsets = if (avoidIme) insets.union(WindowInsets.ime) else insets
    val containerModifier = if (isLandscape) {
        Modifier
            .windowInsetsPadding(panelInsets)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .width(320.dp)
            .fillMaxHeight()
    } else {
        Modifier
            .windowInsetsPadding(panelInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth()
            .heightIn(max = 360.dp)
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = containerModifier
                .align(if (isLandscape) Alignment.CenterEnd else Alignment.BottomCenter)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xF2232329))
                .semantics { paneTitle = title }
                // 面板内的空白区域也要挡住遮罩的关闭手势。
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false).consume()
                    }
                },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss, modifier = Modifier.focusRequester(closeButtonFocus)) {
                    Icon(Icons.Default.Close, contentDescription = "关闭面板", tint = Color.White)
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
            val contentModifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = isLandscape)
                .let { if (scrollable) it.verticalScroll(rememberScrollState()) else it }
                .padding(horizontal = 4.dp, vertical = 6.dp)
            Column(
                modifier = contentModifier,
                content = content,
            )
        }
    }
}

@Composable
private fun MenuRow(text: String, trailing: String? = null, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                trailing,
                color = PLAYER_ACCENT,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp).widthIn(max = 180.dp),
            )
        }
    }
}

@Composable
private fun MenuRadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = PLAYER_ACCENT,
                unselectedColor = Color.White.copy(alpha = 0.65f),
            ),
        )
        Text(
            label,
            color = if (selected) PLAYER_ACCENT else Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MenuPartRow(
    entry: GroupVideoEntry,
    isCollection: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val part = entry.video
    val cleanTitle = entry.displayTitle.trim()
    val label = if (cleanTitle.isNotEmpty()) "${entry.badge} · $cleanTitle" else entry.badge
    val accent = if (isCollection) PLAYER_COLLECTION_ACCENT else PLAYER_ACCENT
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = accent,
                unselectedColor = Color.White.copy(alpha = 0.65f),
            ),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = if (selected) accent else Color.White,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (part.durationMs > 0L) {
                Text(
                    text = formatDuration(part.durationMs),
                    color = Color.White.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}

@Composable
private fun MenuChapterRow(
    chapter: VideoChapter,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val timeRange = if (chapter.endMs > chapter.startMs) {
        "${formatTimestamp(chapter.startMs)} – ${formatTimestamp(chapter.endMs)}"
    } else {
        formatTimestamp(chapter.startMs)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = PLAYER_ACCENT,
                unselectedColor = Color.White.copy(alpha = 0.65f),
            ),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = chapter.title,
                color = if (selected) PLAYER_ACCENT else Color.White,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = timeRange,
                color = Color.White.copy(alpha = 0.6f),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MenuQueueRow(
    video: VideoItem,
    showPartLabel: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val title = video.title.ifBlank { stringResource(R.string.library_untitled_video) }
    val subtitle = buildList {
        if (showPartLabel) add(video.partDisplayLabel)
        video.ownerName.trim().takeIf { it.isNotEmpty() }?.let(::add)
        video.durationMs.takeIf { it > 0L }?.let { add(formatDuration(it)) }
    }.joinToString(" · ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = PLAYER_ACCENT,
                unselectedColor = Color.White.copy(alpha = 0.65f),
            ),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (selected) PLAYER_ACCENT else Color.White,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
