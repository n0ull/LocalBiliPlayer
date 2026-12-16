package app.n0ull140.localbiliplayer.ui

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.util.Pair
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.n0ull140.localbiliplayer.R
import app.n0ull140.localbiliplayer.cache.CachePlayability
import app.n0ull140.localbiliplayer.cache.CacheRepository
import app.n0ull140.localbiliplayer.cache.ChapterSyncResult
import app.n0ull140.localbiliplayer.model.VideoChapter
import app.n0ull140.localbiliplayer.model.VideoItem
import app.n0ull140.localbiliplayer.model.activeChapterIndexAt
import app.n0ull140.localbiliplayer.player.AudioTracksState
import app.n0ull140.localbiliplayer.player.LandscapeSide
import app.n0ull140.localbiliplayer.player.PlaybackMode
import app.n0ull140.localbiliplayer.player.PlaybackProgressStore
import app.n0ull140.localbiliplayer.player.PlaybackScope
import app.n0ull140.localbiliplayer.player.PlayerController
import app.n0ull140.localbiliplayer.player.PlayerSettings
import app.n0ull140.localbiliplayer.player.ResizeMode
import app.n0ull140.localbiliplayer.player.ScreenOrientation
import app.n0ull140.localbiliplayer.player.SubtitleStyleState
import app.n0ull140.localbiliplayer.player.SubtitleStyleStore
import app.n0ull140.localbiliplayer.player.effectiveFor
import app.n0ull140.localbiliplayer.player.isSameVideo
import app.n0ull140.localbiliplayer.player.videoMediaId
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import android.media.session.MediaController as PlatformMediaController
import androidx.media3.ui.R as Media3UiR

private data class PendingResumeHint(
    val mediaId: String,
    val positionMs: Long,
)

@UnstableApi
@Composable
internal fun PlayerScreen(
    initialVideo: VideoItem,
    initialQueue: List<VideoItem>,
    repository: CacheRepository,
    settings: PlayerSettings,
    progressStore: PlaybackProgressStore,
    subtitleStyleStore: SubtitleStyleStore,
    groupForVideo: (VideoItem) -> VideoGroup?,
    onIntegrateCollection: suspend (String) -> CollectionIntegrationResult,
    onMissingVideoRemoved: (VideoItem) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sessionScope = rememberCoroutineScope()
    val currentGroupForVideo by rememberUpdatedState(groupForVideo)
    val currentOnIntegrateCollection by rememberUpdatedState(onIntegrateCollection)
    val currentOnMissingVideoRemoved by rememberUpdatedState(onMissingVideoRemoved)

    val controller = remember(context, settings, progressStore) {
        var created: PlayerController? = null
        PlayerController(
            context = context,
            groupItemsFor = { video -> currentGroupForVideo(video)?.parts.orEmpty() },
            initialPlaybackMode = settings.playbackMode,
            onProgressCheckpoint = { target, position ->
                if (settings.autoResume) {
                    val collectionId = currentGroupForVideo(target)?.collection?.id
                    progressStore.save(
                        video = target,
                        positionMs = position.positionMs,
                        durationMs = position.durationMs,
                        ended = position.ended,
                        collectionId = collectionId,
                    )
                }
            },
            onItemPlaybackError = { failedVideo, error ->
                if (error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND &&
                    settings.missingVideoAction.shouldRemoveFromList
                ) {
                    currentOnMissingVideoRemoved(failedVideo)
                    created?.removeFromQueue(failedVideo)
                }
                val active = created?.currentVideo?.value
                if (active != null && !active.isSameVideo(failedVideo)) {
                    val skippedTitle = failedVideo.title.ifBlank { "未命名视频" }
                    Toast.makeText(context, "已跳过无法播放的视频：$skippedTitle", Toast.LENGTH_SHORT).show()
                }
            },
        ).also { created = it }
    }
    val player by controller.player.collectAsState()
    val currentVideo by controller.currentVideo.collectAsState()
    val sessionQueue by controller.sessionQueue.collectAsState()
    val playbackSpeed by controller.playbackSpeed.collectAsState()
    val playbackMode by controller.playbackMode.collectAsState()
    val isPlaying by controller.isPlaying.collectAsState()
    val hasPlayerError by controller.hasPlayerError.collectAsState()
    val positionDiscontinuityTick by controller.positionDiscontinuityTick.collectAsState()
    val audioTracksState by controller.audioTracks.collectAsState()
    val platformSessionToken by controller.platformSessionToken.collectAsState()
    val subtitleStyleState by subtitleStyleStore.state.collectAsState()
    val isLandscapeConfig = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val activeVideo = currentVideo ?: initialVideo
    val displayQueue = remember(sessionQueue, initialQueue, activeVideo) {
        sessionQueue.ifEmpty { initialQueue.ifEmpty { listOf(activeVideo) } }
    }
    val activeGroup = currentGroupForVideo(activeVideo)
    val isCollectionGroup = activeGroup?.isCollection == true
    val orderedEntries = activeGroup?.entries?.takeIf { it.isNotEmpty() } ?: listOf(
        GroupVideoEntry(
            video = activeVideo,
            badge = "P${activeVideo.pageIndex}",
            displayTitle = activeVideo.partTitle.trim(),
        ),
    )
    val activeEntry = orderedEntries.firstOrNull { it.video.isSameVideo(activeVideo) } ?: orderedEntries.first()
    val hasMultipleParts = orderedEntries.size > 1 || orderedEntries.any { !it.video.isSameVideo(activeVideo) }
    val hasPlaylist = displayQueue.size > 1
    val currentQueueIndex = displayQueue.indexOfFirst { it.isSameVideo(activeVideo) }

    val state = remember(initialVideo, settings) {
        PlayerState(
            initialOrientation = if (initialVideo.isPortrait) settings.portraitDefault else settings.landscapeDefault,
            initialResizeMode = settings.resizeMode,
            initialLandscape = isLandscapeConfig,
            initialSubtitlesEnabled = settings.subtitlesEnabled,
            initialLandscapeSide = settings.landscapeSide,
        )
    }
    PlaybackWindow(state.orientation, state.landscapeSide, state.showSystemBars)

    val activity = LocalActivity.current
    DisposableEffect(activity, platformSessionToken) {
        val token = platformSessionToken
        if (activity != null && token != null) {
            activity.mediaController = PlatformMediaController(activity, token)
        }
        onDispose {
            if (activity != null) {
                activity.mediaController = null
            }
        }
    }

    var activeSubtitleLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var activeChapterIndex by remember { mutableIntStateOf(-1) }
    var fetchingChapters by remember { mutableStateOf(false) }
    var backgroundPlayback by remember(settings) { mutableStateOf(settings.backgroundPlayback) }
    var pendingResumeHint by remember { mutableStateOf<PendingResumeHint?>(null) }
    var previousVideoKey by remember { mutableStateOf(videoMediaId(initialVideo)) }
    var previousAid by remember { mutableStateOf(initialVideo.aid) }
    val currentBackgroundPlayback by rememberUpdatedState(backgroundPlayback)
    val currentActiveVideo by rememberUpdatedState(activeVideo)

    val selectQueueVideo: (VideoItem) -> Unit = { target ->
        if (!target.isSameVideo(activeVideo)) {
            sessionScope.launch {
                val playability = repository.checkPlayability(target)
                val removedFromCache = playability == CachePlayability.FileUnavailable &&
                    settings.missingVideoAction.shouldRemoveFromList
                if (removedFromCache) {
                    currentOnMissingVideoRemoved(target)
                    controller.removeFromQueue(target)
                }
                val problem = playability.toBlockReason(removedFromCache = removedFromCache)
                if (problem != null) {
                    Toast.makeText(context, problem, Toast.LENGTH_SHORT).show()
                    return@launch
                }
                val resumePositionMs = if (settings.autoResume) progressStore.load(target) else null
                pendingResumeHint = resumePositionMs?.let { PendingResumeHint(videoMediaId(target), it) }
                controller.selectVideo(target, startPositionMs = resumePositionMs ?: 0L)
            }
        }
    }

    LaunchedEffect(isLandscapeConfig) {
        state.onConfigurationChanged(isLandscapeConfig)
    }
    LaunchedEffect(repository, activeVideo) {
        val currentKey = videoMediaId(activeVideo)
        if (currentKey != previousVideoKey) {
            val nextOrientation = if (activeVideo.aid != previousAid) {
                if (activeVideo.isPortrait) settings.portraitDefault else settings.landscapeDefault
            } else {
                null
            }
            previousVideoKey = currentKey
            previousAid = activeVideo.aid
            state.onVideoChanged(nextOrientation)
            activeSubtitleLines = emptyList()
            activeChapterIndex = -1
            val pending = pendingResumeHint
            if (pending != null && pending.mediaId == currentKey) {
                state.showResumeHint(pending.positionMs)
                pendingResumeHint = null
            }
        }
        state.onChaptersLoaded(repository.loadChapters(activeVideo))
        if (activeVideo.subtitlesDirUri != null) {
            state.onSubtitlesLoaded(repository.loadSubtitles(activeVideo))
        }
    }
    LaunchedEffect(controller, repository, initialVideo, initialQueue) {
        val playability = repository.checkPlayability(initialVideo)
        val removedFromCache = playability == CachePlayability.FileUnavailable &&
            settings.missingVideoAction.shouldRemoveFromList
        if (removedFromCache) {
            currentOnMissingVideoRemoved(initialVideo)
        }
        val problem = playability.toBlockReason(removedFromCache = removedFromCache)
        state.onBlockReasonResolved(problem)
        if (problem == null) {
            val resumePositionMs = if (settings.autoResume) progressStore.load(initialVideo) else null
            if (resumePositionMs != null) {
                state.showResumeHint(resumePositionMs)
            }
            controller.play(
                video = initialVideo,
                queue = initialQueue,
                startPositionMs = resumePositionMs ?: 0L,
            )
        }
    }
    DisposableEffect(controller) {
        onDispose {
            controller.checkpointProgress()
            controller.release()
        }
    }
    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    controller.checkpointProgress()
                    controller.onEnterBackground(allowBackgroundPlayback = currentBackgroundPlayback)
                }
                Lifecycle.Event.ON_START -> controller.onEnterForeground()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(controller, isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            delay(PROGRESS_SAVE_INTERVAL_MS.milliseconds)
            controller.checkpointProgress()
        }
    }
    LaunchedEffect(controller, state.activeSubtitleTrack, isPlaying, positionDiscontinuityTick) {
        val track = state.activeSubtitleTrack
        if (track == null) {
            activeSubtitleLines = emptyList()
            return@LaunchedEffect
        }
        activeSubtitleLines = activeSubtitleCuesAt(track.cues, controller.currentPositionMs())
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            delay(SUBTITLE_POLL_INTERVAL_MS.milliseconds)
            val nextLines = activeSubtitleCuesAt(track.cues, controller.currentPositionMs())
            if (nextLines != activeSubtitleLines) {
                activeSubtitleLines = nextLines
            }
        }
    }
    LaunchedEffect(controller, state.chapters, isPlaying, positionDiscontinuityTick) {
        val chapters = state.chapters
        if (chapters.isEmpty()) {
            activeChapterIndex = -1
            return@LaunchedEffect
        }
        activeChapterIndex = activeChapterIndexAt(chapters, controller.currentPositionMs())
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            delay(CHAPTER_POLL_INTERVAL_MS.milliseconds)
            val nextIndex = activeChapterIndexAt(chapters, controller.currentPositionMs())
            if (nextIndex != activeChapterIndex) {
                activeChapterIndex = nextIndex
            }
        }
    }
    LaunchedEffect(state.resumeHintPositionMs) {
        if (state.resumeHintPositionMs == null) return@LaunchedEffect
        delay(RESUME_HINT_DURATION_MS.milliseconds)
        state.dismissResumeHint()
    }
    LaunchedEffect(player) {
        state.onPlayerReadyChanged(player != null)
    }
    LaunchedEffect(hasPlayerError) {
        state.onPlayerErrorChanged(hasPlayerError)
    }

    val exitPlayer: () -> Unit = {
        controller.checkpointProgress()
        onBack()
    }

    BackHandler {
        if (!state.handleBack()) exitPlayer()
    }

    val controlsInsets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val lastRevealTick = remember { intArrayOf(-1) }
    val screenshotScope = rememberCoroutineScope()
    var playerView by remember { mutableStateOf<PlayerView?>(null) }
    var savingScreenshot by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                @SuppressLint("InflateParams") // 根视图的尺寸由 AndroidView 提供。
                val view = LayoutInflater.from(ctx).inflate(R.layout.player_view, null) as PlayerView
                playerView = view
                view.apply {
                    requireViewById<Button>(R.id.player_speed).setOnClickListener {
                        state.openPanel(PlaybackPanel.Speed)
                    }
                    requireViewById<View>(R.id.player_media_settings).setOnClickListener {
                        state.openPanel(PlaybackPanel.Media)
                    }
                    val positionView = requireViewById<View>(Media3UiR.id.exo_position)
                    positionView.setOnClickListener {
                        state.openPanel(PlaybackPanel.Seek)
                    }
                    ViewCompat.replaceAccessibilityAction(
                        positionView,
                        AccessibilityActionCompat.ACTION_CLICK,
                        ctx.getString(R.string.player_seek_time),
                        null,
                    )
                    setControllerShowTimeoutMs(CONTROLS_TIMEOUT_MS)
                    // 顶栏与 Media3 控制栏保持同步显隐。
                    setControllerAnimationEnabled(false)
                    setShowPreviousButton(false)
                    setShowNextButton(true)
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    setErrorMessageProvider { error ->
                        val message = when (error.errorCode) {
                            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "视频已删除或缓存不可用，请返回列表刷新"
                            PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "无法读取缓存，请在设置中重新授权"
                            else -> "无法播放此缓存"
                        }
                        Pair(error.errorCode, message)
                    }
                    setControllerVisibilityListener(
                        PlayerView.ControllerVisibilityListener { visibility ->
                            state.onControlsVisibilityChanged(visibility == View.VISIBLE)
                        },
                    )
                }
            },
            update = { view ->
                if (view.player !== player) {
                    view.player = player
                    if (player != null && state.useController) view.showController()
                }
                view.resizeMode = state.resizeMode.toMedia3ResizeMode()
                view.setCustomErrorMessage(state.blockReason)

                if (view.useController != state.useController) {
                    view.useController = state.useController
                }
                if (!state.useController) {
                    view.hideController()
                }
                if (lastRevealTick[0] != state.controllerRevealTick) {
                    lastRevealTick[0] = state.controllerRevealTick
                    if (state.useController && player != null) {
                        view.showController()
                    }
                }

                // 让控件避让系统栏和刘海，同时保持遮罩和画面铺满屏幕。
                val controls = view.requireViewById<ViewGroup>(Media3UiR.id.exo_controller)
                controls.clipToPadding = false
                controls.setPadding(
                    controlsInsets.getLeft(density, layoutDirection),
                    controlsInsets.getTop(density),
                    controlsInsets.getRight(density, layoutDirection),
                    controlsInsets.getBottom(density),
                )

                val speedButton = view.requireViewById<Button>(R.id.player_speed)
                val speedText = formatSpeed(playbackSpeed)
                val speedDescription = view.resources.getString(R.string.player_speed, speedText)
                if (speedButton.text != speedText) speedButton.text = speedText
                if (speedButton.contentDescription != speedDescription) speedButton.contentDescription = speedDescription
            },
            onRelease = { view ->
                view.player = null
                if (playerView === view) playerView = null
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (state.showSubtitles && activeSubtitleLines.isNotEmpty()) {
            val activeStyle = subtitleStyleState.activeProfile
            val bottomOffset = resolveSubtitleBottomPaddingDp(
                position = activeStyle.position,
                isLandscape = state.isLandscape,
                controlsVisible = state.controlsVisible,
                showResumeHint = state.showResumeHint,
            ).dp
            SubtitleOverlay(
                lines = activeSubtitleLines,
                style = activeStyle,
                insets = controlsInsets,
                bottomPadding = bottomOffset,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        if (state.showLoading) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center).size(32.dp),
            )
        }

        if (state.showTopBar) {
            val topBarPartLabel = when {
                isCollectionGroup -> "${activeEntry.badge} · ${activeGroup?.title.orEmpty()}"
                hasMultipleParts || activeVideo.pageIndex > 1 -> activeVideo.partDisplayLabel
                else -> null
            }
            val topBarActionLabel = when {
                hasMultipleParts -> "选集"
                hasPlaylist -> "列表"
                else -> null
            }
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth(),
            ) {
                TopBar(
                    title = activeVideo.title,
                    partLabel = topBarPartLabel,
                    actionLabel = topBarActionLabel,
                    insets = controlsInsets,
                    isLandscape = state.isLandscape,
                    compactBottom = state.showChapterChip,
                    onAction = {
                        val targetPanel = if (hasMultipleParts) PlaybackPanel.Parts else PlaybackPanel.Playlist
                        state.openPanel(targetPanel)
                    },
                    onBack = exitPlayer,
                    onMenu = { state.openPanel(PlaybackPanel.More) },
                )
                if (state.showChapterChip) {
                    CurrentChapterChip(
                        chapters = state.chapters,
                        activeIndex = activeChapterIndex,
                        onClick = { state.openPanel(PlaybackPanel.Chapters) },
                        modifier = Modifier
                            .windowInsetsPadding(controlsInsets.only(WindowInsetsSides.Horizontal))
                            .padding(start = if (state.isLandscape) 20.dp else 16.dp, end = 16.dp),
                    )
                }
            }
        }

        if (state.showSideControls) {
            val screenshotOffset = if (state.isLandscape) -(SIDE_BUTTON_SIZE + 8.dp) else 0.dp
            PlaybackSideButton(
                icon = ImageVector.vectorResource(R.drawable.ic_player_screenshot),
                description = stringResource(R.string.player_screenshot),
                insets = controlsInsets,
                modifier = Modifier.align(Alignment.CenterEnd).offset(y = screenshotOffset),
                enabled = !savingScreenshot,
                onClick = screenshot@{
                    if (savingScreenshot || !state.showSideControls) return@screenshot
                    val view = playerView ?: return@screenshot
                    savingScreenshot = true
                    // 先提交取帧请求，避免晚到的请求读到下一帧或拖动后的画面。
                    screenshotScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            val message = if (view.saveVideoScreenshot()) {
                                R.string.player_screenshot_saved
                            } else {
                                R.string.player_screenshot_failed
                            }
                            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                        } finally {
                            savingScreenshot = false
                        }
                    }
                },
            )
        }

        if (state.showLockButton) {
            ScreenLockButton(
                locked = false,
                insets = controlsInsets,
                onClick = state::lock,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        val visibleResumePositionMs = state.resumeHintPositionMs.takeIf { state.showResumeHint }
        if (visibleResumePositionMs != null) {
            ResumeHintBar(
                positionMs = visibleResumePositionMs,
                insets = controlsInsets,
                onRestart = {
                    controller.restart()
                    progressStore.clear(activeVideo, collectionId = activeGroup?.collection?.id)
                    state.dismissResumeHint()
                },
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }

        val activePanel = state.panel
        if (activePanel != null) {
            key(activePanel) {
                val isSeekPanel = activePanel == PlaybackPanel.Seek
                val isLazyListPanel = activePanel == PlaybackPanel.Playlist || activePanel == PlaybackPanel.Chapters
                PlaybackPanelSheet(
                    title = activePanel.title,
                    isLandscape = state.isLandscape,
                    insets = controlsInsets,
                    autoFocusClose = !isSeekPanel,
                    avoidIme = isSeekPanel,
                    scrollable = !isLazyListPanel,
                    onDismiss = state::dismissPanel,
                ) {
                    PlaybackPanelContent(
                        panel = activePanel,
                        state = state,
                        video = activeVideo,
                        activeEntry = activeEntry,
                        orderedEntries = orderedEntries,
                        hasMultipleParts = hasMultipleParts,
                        isCollectionGroup = isCollectionGroup,
                        hasManagedCollection = activeGroup?.managedCollectionId != null,
                        displayQueue = displayQueue,
                        currentQueueIndex = currentQueueIndex,
                        activeChapterIndex = activeChapterIndex,
                        controller = controller,
                        settings = settings,
                        subtitleStyleState = subtitleStyleState,
                        subtitleStyleStore = subtitleStyleStore,
                        audioTracksState = audioTracksState,
                        playbackSpeed = playbackSpeed,
                        playbackMode = playbackMode,
                        backgroundPlayback = backgroundPlayback,
                        onToggleBackgroundPlayback = {
                            val next = !backgroundPlayback
                            backgroundPlayback = next
                            settings.backgroundPlayback = next
                            state.dismissPanel()
                        },
                        onIntegrateCollectionClick = {
                            state.dismissPanel()
                            val targetAid = activeVideo.aid
                            Toast.makeText(context, "正在查询所属合集…", Toast.LENGTH_SHORT).show()
                            sessionScope.launch {
                                val result = currentOnIntegrateCollection(targetAid)
                                val message = when (result) {
                                    is CollectionIntegrationResult.Integrated -> {
                                        controller.refreshGroupQueue()
                                        "已整合合集「${result.collection.title}」，本地命中 ${result.matchedCount} 集"
                                    }
                                    is CollectionIntegrationResult.RecordedPending ->
                                        "已记录合集「${result.collection.title}」（本地仅命中 ${result.matchedCount} 集）"
                                    CollectionIntegrationResult.NotInCollection -> "该视频不属于任何合集"
                                    is CollectionIntegrationResult.Failed -> result.message
                                }
                                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onFetchChaptersClick = {
                            if (fetchingChapters) {
                                Toast.makeText(context, "正在查询章节，请稍候", Toast.LENGTH_SHORT).show()
                                return@PlaybackPanelContent
                            }
                            state.dismissPanel()
                            fetchingChapters = true
                            val targetVideo = activeVideo
                            Toast.makeText(context, "正在查询视频章节…", Toast.LENGTH_SHORT).show()
                            sessionScope.launch {
                                try {
                                    val result = repository.syncChaptersFor(targetVideo)
                                    val message = when (result) {
                                        is ChapterSyncResult.Updated -> {
                                            if (currentActiveVideo.isSameVideo(targetVideo)) {
                                                state.onChaptersLoaded(result.chapters)
                                            }
                                            "已拉取 ${result.chapters.size} 个章节"
                                        }
                                        ChapterSyncResult.NoChapters -> {
                                            if (currentActiveVideo.isSameVideo(targetVideo)) {
                                                state.onChaptersLoaded(emptyList())
                                            }
                                            "该视频没有官方章节"
                                        }
                                        is ChapterSyncResult.Failed -> result.message
                                    }
                                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                                } finally {
                                    fetchingChapters = false
                                }
                            }
                        },
                        onClearChaptersClick = {
                            state.dismissPanel()
                            val targetVideo = activeVideo
                            sessionScope.launch {
                                repository.clearChaptersFor(targetVideo)
                                if (currentActiveVideo.isSameVideo(targetVideo)) {
                                    state.onChaptersLoaded(emptyList())
                                }
                                Toast.makeText(context, "已清除本视频章节", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onSelectChapter = { index, chapter ->
                            if (controller.seekTo(chapter.startMs)) {
                                activeChapterIndex = index
                                state.dismissResumeHint()
                                state.dismissPanel()
                            }
                        },
                        isPlaying = isPlaying,
                        positionDiscontinuityTick = positionDiscontinuityTick,
                        onSelectVideo = selectQueueVideo,
                    )
                }
            }
        }

        if (state.locked) {
            LockOverlay(
                insets = controlsInsets,
                onUnlock = state::unlock,
            )
        }
    }
}

@Composable
private fun ColumnScope.PlaybackPanelContent(
    panel: PlaybackPanel,
    state: PlayerState,
    video: VideoItem,
    activeEntry: GroupVideoEntry,
    orderedEntries: List<GroupVideoEntry>,
    hasMultipleParts: Boolean,
    isCollectionGroup: Boolean,
    hasManagedCollection: Boolean,
    displayQueue: List<VideoItem>,
    currentQueueIndex: Int,
    activeChapterIndex: Int,
    controller: PlayerController,
    settings: PlayerSettings,
    subtitleStyleState: SubtitleStyleState,
    subtitleStyleStore: SubtitleStyleStore,
    audioTracksState: AudioTracksState,
    playbackSpeed: Float,
    playbackMode: PlaybackMode,
    backgroundPlayback: Boolean,
    onToggleBackgroundPlayback: () -> Unit,
    onIntegrateCollectionClick: () -> Unit,
    onFetchChaptersClick: () -> Unit,
    onClearChaptersClick: () -> Unit,
    onSelectChapter: (Int, VideoChapter) -> Unit,
    isPlaying: Boolean,
    positionDiscontinuityTick: Int,
    onSelectVideo: (VideoItem) -> Unit,
) {
    val effectivePlaybackMode = playbackMode.effectiveFor(hasMultipleParts)
    when (panel) {
        PlaybackPanel.More -> {
            if (state.hasChapters) {
                MenuRow("章节", trailing = "${state.chapters.size} 章") {
                    state.openPanel(PlaybackPanel.Chapters)
                }
            }
            if (state.canSeek) {
                MenuRow("跳转时间") {
                    state.openPanel(PlaybackPanel.Seek)
                }
            }
            if (hasMultipleParts) {
                MenuRow("选集", trailing = activeEntry.badge) {
                    state.openPanel(PlaybackPanel.Parts)
                }
            }
            if (displayQueue.size > 1) {
                val countSummary = if (currentQueueIndex >= 0) {
                    "${currentQueueIndex + 1}/${displayQueue.size}"
                } else {
                    "${displayQueue.size}"
                }
                MenuRow("播放列表", trailing = countSummary) {
                    state.openPanel(PlaybackPanel.Playlist)
                }
            }
            MenuRow("切换${state.nextOrientation.label}", onClick = state::toggleOrientation)
            if (state.canFlipLandscapeSide) {
                MenuRow("横屏换边", trailing = state.landscapeSide.shortLabel) {
                    settings.landscapeSide = state.flipLandscapeSide()
                }
            }
            MenuRow("播放模式", trailing = effectivePlaybackMode.displayLabel(isCollectionGroup)) {
                state.openPanel(PlaybackPanel.PlaybackMode)
            }
            MenuRow(
                text = "后台播放",
                trailing = if (backgroundPlayback) "✓" else null,
                onClick = onToggleBackgroundPlayback,
            )
            MenuRow(
                text = if (hasManagedCollection) "重新拉取合集" else "整合所属合集",
                onClick = onIntegrateCollectionClick,
            )
            MenuRow(
                text = if (state.hasChapters) "重新拉取章节" else "拉取章节",
                onClick = onFetchChaptersClick,
            )
            if (state.hasChapters) {
                MenuRow(
                    text = "清除章节",
                    onClick = onClearChaptersClick,
                )
            }
        }
        PlaybackPanel.PlaybackMode -> {
            val availableModes = if (hasMultipleParts) {
                PlaybackMode.entries
            } else {
                PlaybackMode.entries.filter { it.scope != PlaybackScope.Parts }
            }
            availableModes.forEach { mode ->
                MenuRadioRow(mode.displayLabel(isCollectionGroup), selected = mode == effectivePlaybackMode) {
                    controller.setPlaybackMode(mode)
                    settings.playbackMode = mode
                    state.dismissPanel()
                }
            }
        }
        PlaybackPanel.Media -> {
            MenuRow("画面比例", trailing = state.resizeMode.shortLabel) {
                state.openPanel(PlaybackPanel.Resize)
            }
            if (state.hasSubtitles) {
                MenuRow("字幕", trailing = state.subtitleSummary) {
                    state.openPanel(PlaybackPanel.Subtitle)
                }
                MenuRow("字幕样式", trailing = subtitleStyleState.activeProfile.name) {
                    state.openPanel(PlaybackPanel.SubtitleStyle)
                }
            }
            if (audioTracksState.showMenu) {
                MenuRow("音轨", trailing = audioTracksState.summary) {
                    state.openPanel(PlaybackPanel.AudioTrack)
                }
            }
        }
        PlaybackPanel.Resize -> ResizeMode.entries.forEach { mode ->
            MenuRadioRow(mode.label, selected = mode == state.resizeMode) {
                state.selectResizeMode(mode)
            }
        }
        PlaybackPanel.Subtitle -> {
            MenuRadioRow("关闭", selected = state.selectedSubtitleId == null) {
                settings.subtitlesEnabled = false
                state.selectSubtitle(null)
            }
            state.subtitles.forEach { track ->
                MenuRadioRow(track.label, selected = track.id == state.selectedSubtitleId) {
                    settings.subtitlesEnabled = true
                    state.selectSubtitle(track.id)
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
                state.dismissPanel()
            }
            audioTracksState.tracks.forEach { track ->
                MenuRadioRow(track.label, selected = track.selected) {
                    controller.selectAudioTrack(track)
                    state.dismissPanel()
                }
            }
        }
        PlaybackPanel.Parts -> orderedEntries.forEach { entry ->
            val selected = entry.video.isSameVideo(video)
            MenuPartRow(
                entry = entry,
                isCollection = isCollectionGroup,
                selected = selected,
            ) {
                state.dismissPanel()
                if (!selected) {
                    onSelectVideo(entry.video)
                }
            }
        }
        PlaybackPanel.Playlist -> {
            val multiPartAids = remember(displayQueue) {
                displayQueue.groupingBy(VideoItem::aid)
                    .eachCount()
                    .filterValues { it > 1 }
                    .keys
            }
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = currentQueueIndex.coerceAtLeast(0),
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
                            state.dismissPanel()
                            if (!selected) {
                                onSelectVideo(item)
                            }
                        },
                    )
                }
            }
        }
        PlaybackPanel.Chapters -> {
            val chapters = state.chapters
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = activeChapterIndex.coerceAtLeast(0),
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
                        selected = index == activeChapterIndex,
                        onClick = { onSelectChapter(index, chapter) },
                    )
                }
            }
        }
        PlaybackPanel.Speed -> PLAYBACK_SPEEDS.forEach { speed ->
            MenuRadioRow(formatSpeed(speed), selected = speed == playbackSpeed) {
                controller.setPlaybackSpeed(speed)
                state.dismissPanel()
            }
        }
        PlaybackPanel.Seek -> SeekTimePanelContent(
            state = state,
            video = video,
            controller = controller,
            isPlaying = isPlaying,
            positionDiscontinuityTick = positionDiscontinuityTick,
        )
    }
}

@Composable
private fun SeekTimePanelContent(
    state: PlayerState,
    video: VideoItem,
    controller: PlayerController,
    isPlaying: Boolean,
    positionDiscontinuityTick: Int,
) {
    var currentPosMs by remember(controller) { mutableLongStateOf(controller.currentPositionMs()) }
    LaunchedEffect(controller, isPlaying, positionDiscontinuityTick) {
        currentPosMs = controller.currentPositionMs()
        if (!isPlaying) return@LaunchedEffect
        while (true) {
            delay(1_000L.milliseconds)
            currentPosMs = controller.currentPositionMs()
        }
    }

    val totalDurationMs = controller.durationMs(video.durationMs)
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
            if (controller.seekTo(result.positionMs)) {
                state.dismissResumeHint()
                state.dismissPanel()
            }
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
                    state.dismissPanel()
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
private fun TopBar(
    title: String,
    partLabel: String?,
    actionLabel: String?,
    insets: WindowInsets,
    isLandscape: Boolean,
    compactBottom: Boolean,
    onAction: () -> Unit,
    onBack: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color(0xCC000000),
                    0.7f to Color(0xB3000000),
                    1f to Color.Transparent,
                ),
            )
            .windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = if (isLandscape) 12.dp else 4.dp)
            .padding(top = 4.dp, bottom = if (compactBottom) 8.dp else 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回列表", tint = Color.White)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
            )
            if (partLabel != null) {
                Text(
                    partLabel,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (actionLabel != null) {
            TextButton(
                onClick = onAction,
                colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
        IconButton(onClick = onMenu) {
            Icon(Icons.Default.MoreVert, contentDescription = "更多选项", tint = Color.White)
        }
    }
}

@Composable
private fun ResumeHintBar(
    positionMs: Long,
    insets: WindowInsets,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .windowInsetsPadding(insets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            .padding(start = 16.dp, bottom = 112.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xCC202020))
            .heightIn(min = 44.dp)
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "已续播至 ${formatTimestamp(positionMs)}",
            color = Color.White,
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            text = "·",
            color = Color.White.copy(alpha = 0.5f),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        TextButton(
            onClick = onRestart,
            colors = ButtonDefaults.textButtonColors(contentColor = PLAYER_ACCENT),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text("从头播放", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun CurrentChapterChip(
    chapters: List<VideoChapter>,
    activeIndex: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeChapter = chapters.getOrNull(activeIndex)
    val indexText = if (activeChapter != null) {
        "${activeIndex + 1}/${chapters.size}"
    } else {
        "共 ${chapters.size} 章"
    }
    val titleText = activeChapter?.title ?: "查看章节"
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xCC202020))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 38.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(PLAYER_ACCENT),
        )
        Text(
            text = indexText,
            color = Color.White.copy(alpha = 0.72f),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
        Text(
            text = titleText,
            color = Color.White,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 260.dp),
        )
        Text(
            text = "▸",
            color = Color.White.copy(alpha = 0.72f),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
    }
}

/** 锁定态：画面点击全部吞掉（保留系统全面屏边缘手势与通知栏下拉），只剩右缘的解锁按钮。 */
@Composable
private fun LockOverlay(
    insets: WindowInsets,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false).consume()
                    }
                },
        )
        ScreenLockButton(
            locked = true,
            insets = insets,
            onClick = onUnlock,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

@Composable
private fun ScreenLockButton(
    locked: Boolean,
    insets: WindowInsets,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PlaybackSideButton(
        icon = Icons.Default.Lock,
        description = if (locked) "解锁屏幕" else "锁定屏幕",
        insets = insets,
        onClick = onClick,
        modifier = modifier,
        tint = if (locked) PLAYER_ACCENT else Color.White,
    )
}

private val SIDE_BUTTON_SIZE = 48.dp

@Composable
private fun PlaybackSideButton(
    icon: ImageVector,
    description: String,
    insets: WindowInsets,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal))
            .padding(end = 16.dp)
            .size(SIDE_BUTTON_SIZE)
            .clip(CircleShape)
            .background(Color(0xB3000000))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (enabled) tint else tint.copy(alpha = 0.5f),
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun PlaybackPanelSheet(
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

@Composable
private fun PlaybackWindow(
    orientation: ScreenOrientation,
    landscapeSide: LandscapeSide,
    showBars: Boolean,
) {
    val activity = LocalActivity.current ?: return
    val view = LocalView.current
    val insets = remember(activity, view) { WindowCompat.getInsetsController(activity.window, view) }
    val bars = WindowInsetsCompat.Type.systemBars()

    DisposableEffect(activity, insets) {
        val previousOrientation = activity.requestedOrientation
        val previousBehavior = insets.systemBarsBehavior
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose {
            activity.requestedOrientation = previousOrientation
            insets.systemBarsBehavior = previousBehavior
            insets.show(bars)
        }
    }

    LaunchedEffect(activity, orientation, landscapeSide) {
        activity.requestedOrientation = resolveRequestedOrientation(orientation, landscapeSide)
    }
    LaunchedEffect(insets, showBars) {
        if (showBars) insets.show(bars) else insets.hide(bars)
    }
}

internal fun resolveRequestedOrientation(
    orientation: ScreenOrientation,
    landscapeSide: LandscapeSide,
): Int = when (orientation) {
    ScreenOrientation.Portrait -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
    ScreenOrientation.Landscape -> when (landscapeSide) {
        LandscapeSide.Standard -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        LandscapeSide.Reverse -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
    }
}

private fun ResizeMode.toMedia3ResizeMode(): Int = when (this) {
    ResizeMode.Fit -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    ResizeMode.Fill -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    ResizeMode.Zoom -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
}

internal fun CachePlayability.toBlockReason(removedFromCache: Boolean): String? = when (this) {
    CachePlayability.Playable -> null
    CachePlayability.NoPermission -> "无法读取缓存，请在设置中重新授权"
    CachePlayability.FileUnavailable -> if (removedFromCache) {
        "视频已删除，已从缓存列表中移除"
    } else {
        "视频已删除，请返回列表刷新"
    }
    CachePlayability.Unreadable -> "无法读取缓存，请返回列表刷新后重试"
    CachePlayability.DrmProtected -> "此缓存受 DRM 保护，无法播放"
}

private val PLAYER_ACCENT = Color(0xFFFB7299)
private val PLAYER_COLLECTION_ACCENT = Color(0xFF64B5F6)
private val PLAYER_ERROR_COLOR = Color(0xFFFF8A80)
