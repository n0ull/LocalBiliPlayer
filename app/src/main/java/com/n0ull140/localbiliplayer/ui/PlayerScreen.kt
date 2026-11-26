package com.n0ull140.localbiliplayer.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.util.Pair
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.media3.ui.TrackSelectionDialogBuilder
import com.n0ull140.localbiliplayer.R
import com.n0ull140.localbiliplayer.cache.EntryJsonParser
import com.n0ull140.localbiliplayer.model.VideoItem
import com.n0ull140.localbiliplayer.player.PlayerController
import com.n0ull140.localbiliplayer.player.PlayerSettings
import com.n0ull140.localbiliplayer.player.ResizeMode
import com.n0ull140.localbiliplayer.player.ScreenOrientation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import androidx.media3.ui.R as Media3UiR

@UnstableApi
@Composable
fun PlayerScreen(
    video: VideoItem,
    settings: PlayerSettings,
    onBack: () -> Unit,
) = key(video) {
    val context = LocalContext.current
    val controller = remember(context) { PlayerController(context) }
    val player by controller.player.collectAsState()

    var playerView by remember { mutableStateOf<PlayerView?>(null) }
    var controlsVisible by remember { mutableStateOf(false) }
    var orientation by remember {
        mutableStateOf(if (video.isPortrait) settings.portraitDefault else settings.landscapeDefault)
    }
    var resizeMode by remember { mutableStateOf(settings.resizeMode) }
    var playbackSpeed by remember { mutableFloatStateOf(1f) }
    var repeatOne by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<PlaybackPanel?>(null) }
    var locked by remember { mutableStateOf(false) }
    var blockReason by remember { mutableStateOf<String?>(null) }

    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val panelOpen = panel != null
    val landscapePanelOpen = isLandscape && panelOpen
    // 锁定后只留解锁按钮：顶栏、倍速、系统栏全部收起
    val chromeVisible = !locked && (player == null || controlsVisible || panelOpen)

    LaunchedEffect(controller) {
        val problem = withContext(Dispatchers.IO) { readPlaybackBlockReason(context, video) }
        blockReason = problem
        if (problem == null) controller.play(video)
    }

    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    DisposableEffect(player) {
        val currentPlayer = player
        val listener = object : Player.Listener {
            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                playbackSpeed = playbackParameters.speed
            }
        }
        if (currentPlayer != null) {
            playbackSpeed = currentPlayer.playbackParameters.speed
            currentPlayer.addListener(listener)
        }
        onDispose { currentPlayer?.removeListener(listener) }
    }

    PlaybackWindow(orientation, chromeVisible)
    BackHandler {
        if (landscapePanelOpen) panel = null else onBack()
    }

    val controlsInsets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    val nextOrientation = if (orientation == ScreenOrientation.Portrait) {
        ScreenOrientation.Landscape
    } else {
        ScreenOrientation.Portrait
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        key(isLandscape) {
            AndroidView(
                factory = { ctx ->
                    val view = if (isLandscape) {
                        @SuppressLint("InflateParams") // 根视图的尺寸由 AndroidView 提供。
                        val landscapeView =
                            LayoutInflater.from(ctx).inflate(R.layout.landscape_player_view, null) as PlayerView
                        landscapeView.requireViewById<Button>(R.id.player_speed).setOnClickListener {
                            panel = PlaybackPanel.Speed
                        }
                        landscapeView.requireViewById<View>(R.id.player_media_settings).setOnClickListener {
                            panel = PlaybackPanel.Media
                        }
                        landscapeView
                    } else {
                        PlayerView(ctx).apply {
                            findViewById<View>(Media3UiR.id.exo_controls_background)?.background = null
                            arrangePortraitControls()
                        }
                    }
                    view.apply {
                        setControllerShowTimeoutMs(CONTROLS_TIMEOUT_MS)
                        // 顶栏跟随 Media3 控件一起显隐。
                        setControllerAnimationEnabled(false)
                        setShowPreviousButton(false)
                        setShowNextButton(false)
                        setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                        setErrorMessageProvider { error ->
                            val message = when (error.errorCode) {
                                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "缓存文件已不可用，请返回列表刷新"
                                PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "无法读取缓存，请在设置中重新授权"
                                else -> "无法播放此缓存"
                            }
                            Pair(error.errorCode, message)
                        }
                        setControllerVisibilityListener(
                            PlayerView.ControllerVisibilityListener { visibility ->
                                if (playerView === view) controlsVisible = visibility == View.VISIBLE
                            },
                        )
                        playerView = view
                    }
                },
                update = { view ->
                    if (view.player !== player) {
                        view.player = player
                        if (player != null) view.showController()
                    }
                    view.resizeMode = resizeMode.toMedia3ResizeMode()
                    view.setCustomErrorMessage(blockReason)

                    val useController = !landscapePanelOpen
                    if (view.useController != useController) {
                        view.useController = useController
                        if (useController && player != null) view.showController()
                    }

                    val timeout = if (panelOpen && !isLandscape) 0 else CONTROLS_TIMEOUT_MS
                    if (view.controllerShowTimeoutMs != timeout) {
                        view.controllerShowTimeoutMs = timeout
                        if (panelOpen) view.showController()
                    }
                    if (locked) view.hideController()

                    // 让控件避让系统栏，同时让遮罩和画面延伸至屏幕边缘。
                    val controls = view.requireViewById<ViewGroup>(Media3UiR.id.exo_controller)
                    controls.clipToPadding = false
                    controls.setPadding(
                        controlsInsets.getLeft(density, layoutDirection),
                        controlsInsets.getTop(density),
                        controlsInsets.getRight(density, layoutDirection),
                        controlsInsets.getBottom(density),
                    )
                    if (isLandscape) {
                        val speedButton = view.requireViewById<Button>(R.id.player_speed)
                        val speedLabel = view.resources.getString(R.string.player_speed, formatSpeed(playbackSpeed))
                        if (speedButton.text != speedLabel) speedButton.text = speedLabel
                    }
                },
                onRelease = { view ->
                    if (playerView === view) {
                        playerView = null
                        controlsVisible = false
                    }
                    view.player = null
                },
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (player == null && blockReason == null) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center).size(32.dp),
            )
        }

        if (chromeVisible && !landscapePanelOpen) {
            TopBar(
                title = video.title,
                insets = controlsInsets,
                isLandscape = isLandscape,
                onBack = onBack,
                onMenu = { panel = PlaybackPanel.More },
                modifier = Modifier.align(Alignment.TopCenter),
            )
            if (!isLandscape) {
                PortraitSpeedButton(
                    speed = playbackSpeed,
                    insets = controlsInsets,
                    onClick = { panel = PlaybackPanel.Speed },
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
        }

        val activePanel = panel
        if (activePanel != null) {
            val onDismiss = { panel = null }
            val accent = if (isLandscape) LANDSCAPE_ACCENT else null
            val options: @Composable ColumnScope.() -> Unit = {
                when (activePanel) {
                    PlaybackPanel.More -> {
                        MenuRow("切换${nextOrientation.label}", accent = accent) {
                            orientation = nextOrientation
                            panel = null
                            playerView?.showController()
                        }
                        MenuRow("单集循环", trailing = if (repeatOne) "✓" else null, accent = accent) {
                            repeatOne = !repeatOne
                            player?.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                            panel = null
                        }
                        if (!isLandscape) {
                            MenuRow("画面比例", trailing = resizeMode.shortLabel) {
                                panel = PlaybackPanel.Resize
                            }
                            MenuRow("倍速", trailing = formatSpeed(playbackSpeed)) {
                                panel = PlaybackPanel.Speed
                            }
                        }
                    }
                    PlaybackPanel.Media -> {
                        MenuRow("画面比例", trailing = resizeMode.shortLabel, accent = accent) {
                            panel = PlaybackPanel.Resize
                        }
                        val currentPlayer = player
                        val canSelectAudioTrack = currentPlayer != null &&
                            currentPlayer.isCommandAvailable(Player.COMMAND_GET_TRACKS) &&
                            currentPlayer.isCommandAvailable(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)
                        if (canSelectAudioTrack) {
                            val audioTrackTitle = "音轨"
                            MenuRow(audioTrackTitle, accent = accent) {
                                TrackSelectionDialogBuilder(context, audioTrackTitle, currentPlayer, C.TRACK_TYPE_AUDIO)
                                    .build()
                                    .show()
                            }
                        }
                    }
                    PlaybackPanel.Resize -> ResizeMode.entries.forEach { mode ->
                        MenuRadioRow(mode.label, selected = mode == resizeMode, accent = accent) {
                            resizeMode = mode
                            panel = null
                            playerView?.showController()
                        }
                    }
                    PlaybackPanel.Speed -> {
                        val speeds = if (isLandscape) LANDSCAPE_SPEEDS else PORTRAIT_SPEEDS
                        speeds.forEach { speed ->
                            MenuRadioRow(formatSpeed(speed), selected = speed == playbackSpeed, accent = accent) {
                                val exo = player ?: return@MenuRadioRow
                                exo.playbackParameters = exo.playbackParameters.withSpeed(speed)
                                panel = null
                                playerView?.showController()
                            }
                        }
                    }
                }
            }
            if (isLandscape) {
                key(activePanel) {
                    LandscapePanel(
                        title = activePanel.title,
                        onDismiss = onDismiss,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .windowInsetsPadding(controlsInsets)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .width(320.dp)
                            .fillMaxHeight(),
                        content = options,
                    )
                }
            } else {
                val position = when (activePanel) {
                    PlaybackPanel.More, PlaybackPanel.Media, PlaybackPanel.Resize -> {
                        val topInsets = controlsInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        Modifier.windowInsetsPadding(topInsets).padding(top = 56.dp, end = 8.dp)
                    }
                    PlaybackPanel.Speed -> {
                        val bottomInsets = controlsInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                        Modifier
                            .align(Alignment.BottomEnd)
                            .windowInsetsPadding(bottomInsets)
                            .padding(end = 16.dp, bottom = 78.dp)
                            .width(168.dp)
                    }
                }
                MenuCard(onDismiss = onDismiss, modifier = position, content = options)
            }
        }

        if (locked) {
            LockOverlay(
                insets = controlsInsets,
                onUnlock = {
                    locked = false
                    playerView?.showController()
                },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

private enum class PlaybackPanel(val title: String) {
    More("播放设置"),
    Media("媒体设置"),
    Resize("画面比例"),
    Speed("倍速"),
}

@Composable
private fun TopBar(
    title: String,
    insets: WindowInsets,
    isLandscape: Boolean,
    onBack: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)))
            .windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = if (isLandscape) 12.dp else 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回列表", tint = Color.White)
        }
        Text(
            title,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onMenu) {
            Icon(Icons.Default.MoreVert, contentDescription = "更多选项", tint = Color.White)
        }
    }
}

@Composable
private fun PortraitSpeedButton(
    speed: Float,
    insets: WindowInsets,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
        modifier = modifier
            .windowInsetsPadding(insets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            // 52dp 是 Media3 设置齿轮的宽度，给它让位
            .padding(end = 56.dp, bottom = 10.dp)
            .semantics { contentDescription = "倍速" },
    ) {
        Text("倍速 ${formatSpeed(speed)}")
    }
}

/** 锁定态：画面点击全部吞掉，只剩右缘的解锁按钮。 */
@Composable
private fun LockOverlay(
    insets: WindowInsets,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = interactionSource, indication = null) {},
    )
    Box(
        modifier = modifier
            .size(44.dp)
            .background(Color(0x66000000), CircleShape)
            .clickable(onClick = onUnlock),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Default.Lock, contentDescription = "解锁", tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun MenuCard(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    )
    Column(
        modifier = modifier
            .background(Color(0xE6202020), RoundedCornerShape(12.dp))
            .padding(vertical = 6.dp),
        content = content,
    )
}

@Composable
private fun LandscapePanel(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val closeButtonFocus = remember { FocusRequester() }
    LaunchedEffect(closeButtonFocus) { closeButtonFocus.requestFocus() }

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
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xF2232329))
            .semantics { paneTitle = title }
            // 侧栏里的空白区域也要挡住遮罩的关闭手势。
            .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } },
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 6.dp),
            content = content,
        )
    }
}

@Composable
private fun MenuRow(text: String, trailing: String? = null, accent: Color? = null, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = if (accent == null) 0.dp else 48.dp)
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
            Text(trailing, color = accent ?: BILI_PINK, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun MenuRadioRow(label: String, selected: Boolean, accent: Color?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = if (accent == null) 0.dp else 48.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val colors = if (accent == null) {
            RadioButtonDefaults.colors()
        } else {
            RadioButtonDefaults.colors(selectedColor = accent, unselectedColor = Color.White.copy(alpha = 0.65f))
        }
        RadioButton(selected = selected, onClick = null, colors = colors)
        val labelColor = if (selected) accent ?: BILI_PINK else Color.White
        Text(label, color = labelColor)
    }
}

@Composable
private fun PlaybackWindow(orientation: ScreenOrientation, showBars: Boolean) {
    val activity = LocalActivity.current ?: return
    val view = LocalView.current
    val insets = remember(activity, view) { WindowCompat.getInsetsController(activity.window, view) }
    val bars = WindowInsetsCompat.Type.systemBars()

    DisposableEffect(activity, insets) {
        val previousOrientation = activity.requestedOrientation
        val previousBehavior = insets.systemBarsBehavior
        val lightStatusBar = insets.isAppearanceLightStatusBars
        val lightNavigationBar = insets.isAppearanceLightNavigationBars
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets.isAppearanceLightStatusBars = false
        insets.isAppearanceLightNavigationBars = false
        onDispose {
            activity.requestedOrientation = previousOrientation
            insets.systemBarsBehavior = previousBehavior
            insets.isAppearanceLightStatusBars = lightStatusBar
            insets.isAppearanceLightNavigationBars = lightNavigationBar
            insets.show(bars)
        }
    }

    LaunchedEffect(activity, orientation) {
        activity.requestedOrientation = when (orientation) {
            ScreenOrientation.Portrait -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            ScreenOrientation.Landscape -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
    }
    LaunchedEffect(insets, showBars) {
        if (showBars) insets.show(bars) else insets.hide(bars)
    }
}

private fun PlayerView.arrangePortraitControls() {
    val bottomBar = findViewById<ViewGroup>(Media3UiR.id.exo_bottom_bar) ?: return
    val centerControls = findViewById<ViewGroup>(Media3UiR.id.exo_center_controls) ?: return
    moveCenterControlsToBottomBarStart(bottomBar, centerControls)
    moveTimeAboveProgressBar(findViewById(Media3UiR.id.exo_time))
}

private fun PlayerView.moveCenterControlsToBottomBarStart(bottomBar: ViewGroup, centerControls: ViewGroup) {
    (centerControls.parent as? ViewGroup)?.removeView(centerControls)
    // 底栏高 60dp，去掉原本的 24dp 内边距，否则按钮组会被裁掉
    centerControls.setPadding(0, 0, 0, 0)
    val children = (0 until centerControls.childCount).map { centerControls.getChildAt(it) }
    centerControls.removeAllViews()
    // 播放键在最前，其后是快退/快进（B站把播放键放在最左）
    CENTER_CONTROL_ORDER.mapNotNull { id -> children.find { it.id == id } }.forEach(centerControls::addView)
    bottomBar.addView(
        centerControls,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER_VERTICAL or Gravity.START,
        ),
    )
}

private fun PlayerView.moveTimeAboveProgressBar(timeGroup: ViewGroup?) {
    if (timeGroup == null) return
    val position = findViewById<TextView>(Media3UiR.id.exo_position) ?: return
    val duration = findViewById<TextView>(Media3UiR.id.exo_duration) ?: return
    val progressBar = findViewById<View>(Media3UiR.id.exo_progress) ?: return
    val progressParams = progressBar.layoutParams as? ViewGroup.MarginLayoutParams ?: return

    val gap = resources.getDimensionPixelSize(Media3UiR.dimen.exo_styled_bottom_bar_margin_top)
    val bottomMargin = progressParams.bottomMargin + progressParams.height + gap

    timeGroup.removeView(position)
    timeGroup.removeView(duration)
    timeGroup.visibility = View.GONE

    addView(position, timeLayoutParams(Gravity.BOTTOM or Gravity.START, bottomMargin))
    addView(duration, timeLayoutParams(Gravity.BOTTOM or Gravity.END, bottomMargin))
}

private fun timeLayoutParams(gravity: Int, bottomMargin: Int) = FrameLayout.LayoutParams(
    ViewGroup.LayoutParams.WRAP_CONTENT,
    ViewGroup.LayoutParams.WRAP_CONTENT,
    gravity,
).apply { this.bottomMargin = bottomMargin }

private fun ResizeMode.toMedia3ResizeMode(): Int = when (this) {
    ResizeMode.Fit -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    ResizeMode.Fill -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    ResizeMode.Zoom -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
}

private fun formatSpeed(speed: Float): String {
    val value = if (speed == speed.toInt().toFloat()) "%.1f".format(speed) else speed.toString()
    return "${value}x"
}

private fun readPlaybackBlockReason(context: Context, video: VideoItem): String? {
    val uri = video.indexUri ?: return null
    val text = try {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
    } catch (_: SecurityException) {
        return "无法读取缓存，请在设置中重新授权"
    } catch (_: IOException) {
        return "缓存文件已不可用，请返回列表刷新"
    }
    if (text == null) return "无法读取缓存，请返回列表刷新后重试"
    return if (EntryJsonParser.hasDrm(text)) "此缓存受 DRM 保护，无法播放" else null
}

private val CENTER_CONTROL_ORDER = listOf(
    Media3UiR.id.exo_play_pause,
    Media3UiR.id.exo_rew_with_amount,
    Media3UiR.id.exo_ffwd_with_amount,
    Media3UiR.id.exo_prev,
    Media3UiR.id.exo_next,
)

private val PORTRAIT_SPEEDS = listOf(2f, 1.5f, 1.25f, 1f, 0.75f, 0.5f)
private val LANDSCAPE_SPEEDS = PORTRAIT_SPEEDS + 0.25f

private val BILI_PINK = Color(0xFFFB7299)
private val LANDSCAPE_ACCENT = Color(0xFFE0D3FF)

private const val CONTROLS_TIMEOUT_MS = 3500
