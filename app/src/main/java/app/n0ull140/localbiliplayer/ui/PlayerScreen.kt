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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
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
import app.n0ull140.localbiliplayer.cache.CacheRepository
import app.n0ull140.localbiliplayer.model.VideoChapter
import app.n0ull140.localbiliplayer.model.VideoItem
import app.n0ull140.localbiliplayer.player.LandscapeSide
import app.n0ull140.localbiliplayer.player.PlaybackProgressStore
import app.n0ull140.localbiliplayer.player.PlayerSettings
import app.n0ull140.localbiliplayer.player.ResizeMode
import app.n0ull140.localbiliplayer.player.ScreenOrientation
import app.n0ull140.localbiliplayer.player.SubtitleStyleStore
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import android.media.session.MediaController as PlatformMediaController
import androidx.media3.ui.R as Media3UiR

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
    val isLandscapeConfig = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val session = remember(context, initialVideo, initialQueue, repository, settings, progressStore) {
        PlayerSession(
            context = context,
            initialVideo = initialVideo,
            initialQueue = initialQueue,
            initialLandscape = isLandscapeConfig,
            repository = repository,
            settings = settings,
            progressStore = progressStore,
            groupForVideo = { video -> currentGroupForVideo(video) },
            onIntegrateCollection = { aid -> currentOnIntegrateCollection(aid) },
            onMissingVideoRemoved = { video -> currentOnMissingVideoRemoved(video) },
            scope = sessionScope,
        )
    }
    val state = session.ui
    val player by session.controller.player.collectAsState()
    val playbackSpeed by session.controller.playbackSpeed.collectAsState()
    val platformSessionToken by session.controller.platformSessionToken.collectAsState()
    val subtitleStyleState by subtitleStyleStore.state.collectAsState()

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

    LaunchedEffect(session) {
        session.start()
        session.messages.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    LaunchedEffect(isLandscapeConfig) {
        session.onConfigurationChanged(isLandscapeConfig)
    }
    DisposableEffect(session) {
        onDispose { session.close() }
    }
    DisposableEffect(lifecycleOwner, session) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> session.onStop()
                Lifecycle.Event.ON_START -> session.onStart()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val exitPlayer: () -> Unit = {
        session.checkpointBeforeExit()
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

        if (state.showSubtitles && session.activeSubtitleLines.isNotEmpty()) {
            val activeStyle = subtitleStyleState.activeProfile
            val bottomOffset = resolveSubtitleBottomPaddingDp(
                position = activeStyle.position,
                isLandscape = state.isLandscape,
                controlsVisible = state.controlsVisible,
                showResumeHint = state.showResumeHint,
            ).dp
            SubtitleOverlay(
                lines = session.activeSubtitleLines,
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
            val activeVideo = session.activeVideo
            val topBarPartLabel = when {
                session.isCollectionGroup -> "${session.activeEntry.badge} · ${session.activeGroup?.title.orEmpty()}"
                session.hasMultipleParts || activeVideo.pageIndex > 1 -> activeVideo.partDisplayLabel
                else -> null
            }
            val topBarActionLabel = when {
                session.hasMultipleParts -> "选集"
                session.hasPlaylist -> "列表"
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
                        val targetPanel = if (session.hasMultipleParts) PlaybackPanel.Parts else PlaybackPanel.Playlist
                        state.openPanel(targetPanel)
                    },
                    onBack = exitPlayer,
                    onMenu = { state.openPanel(PlaybackPanel.More) },
                )
                if (state.showChapterChip) {
                    CurrentChapterChip(
                        chapters = state.chapters,
                        activeIndex = session.activeChapterIndex,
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
                onRestart = session::restartFromBeginning,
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
                        session = session,
                        subtitleStyleStore = subtitleStyleStore,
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
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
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

internal val PLAYER_ACCENT = Color(0xFFFB7299)
internal val PLAYER_COLLECTION_ACCENT = Color(0xFF64B5F6)
internal val PLAYER_ERROR_COLOR = Color(0xFFFF8A80)
