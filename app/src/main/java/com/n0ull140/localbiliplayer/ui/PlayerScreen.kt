package com.n0ull140.localbiliplayer.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.util.Pair
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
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
    val isLandscapeConfig = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val state = remember(video, settings) {
        PlayerState(
            initialOrientation = if (video.isPortrait) settings.portraitDefault else settings.landscapeDefault,
            initialResizeMode = settings.resizeMode,
            initialLandscape = isLandscapeConfig,
        )
    }

    LaunchedEffect(isLandscapeConfig) {
        state.onConfigurationChanged(isLandscapeConfig)
    }
    LaunchedEffect(controller) {
        val problem = withContext(Dispatchers.IO) { readPlaybackBlockReason(context, video) }
        state.onBlockReasonResolved(problem)
        if (problem == null) controller.play(video)
    }
    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    LaunchedEffect(player) {
        state.onPlayerReadyChanged(player != null)
    }
    LaunchedEffect(player, state.repeatOne) {
        player?.repeatMode = if (state.repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }
    LaunchedEffect(player, state.playbackSpeed) {
        val currentPlayer = player ?: return@LaunchedEffect
        if (currentPlayer.playbackParameters.speed != state.playbackSpeed) {
            currentPlayer.playbackParameters = currentPlayer.playbackParameters.withSpeed(state.playbackSpeed)
        }
    }
    DisposableEffect(player) {
        val currentPlayer = player
        val listener = object : Player.Listener {
            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                state.onPlaybackSpeedSynced(playbackParameters.speed)
            }
        }
        if (currentPlayer != null) {
            currentPlayer.addListener(listener)
        }
        onDispose { currentPlayer?.removeListener(listener) }
    }

    PlaybackWindow(state.orientation, state.showSystemBars)
    BackHandler {
        if (!state.handleBack()) onBack()
    }

    val controlsInsets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val lastRevealTick = remember { intArrayOf(-1) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                @SuppressLint("InflateParams") // 根视图的尺寸由 AndroidView 提供。
                val view = LayoutInflater.from(ctx).inflate(R.layout.player_view, null) as PlayerView
                view.apply {
                    requireViewById<Button>(R.id.player_speed).setOnClickListener {
                        state.openPanel(PlaybackPanel.Speed)
                    }
                    requireViewById<View>(R.id.player_media_settings).setOnClickListener {
                        state.openPanel(PlaybackPanel.Media)
                    }
                    setControllerShowTimeoutMs(CONTROLS_TIMEOUT_MS)
                    // 顶栏与 Media3 控制栏保持同步显隐。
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
                val speedText = formatSpeed(state.playbackSpeed)
                val speedDescription = view.resources.getString(R.string.player_speed, speedText)
                if (speedButton.text != speedText) speedButton.text = speedText
                if (speedButton.contentDescription != speedDescription) speedButton.contentDescription = speedDescription
            },
            onRelease = { view ->
                view.player = null
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (state.showLoading) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center).size(32.dp),
            )
        }

        if (state.showTopBar) {
            TopBar(
                title = video.title,
                insets = controlsInsets,
                isLandscape = state.isLandscape,
                onBack = onBack,
                onMenu = { state.openPanel(PlaybackPanel.More) },
                modifier = Modifier.align(Alignment.TopCenter),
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

        val activePanel = state.panel
        if (activePanel != null) {
            key(activePanel) {
                PlaybackPanelSheet(
                    title = activePanel.title,
                    isLandscape = state.isLandscape,
                    insets = controlsInsets,
                    onDismiss = state::dismissPanel,
                ) {
                    PlaybackPanelContent(
                        panel = activePanel,
                        state = state,
                        player = player,
                        context = context,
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
    player: Player?,
    context: Context,
) {
    when (panel) {
        PlaybackPanel.More -> {
            MenuRow("切换${state.nextOrientation.label}", onClick = state::toggleOrientation)
            MenuRow(
                text = "单集循环",
                trailing = if (state.repeatOne) "✓" else null,
                onClick = state::toggleRepeatOne,
            )
        }
        PlaybackPanel.Media -> {
            MenuRow("画面比例", trailing = state.resizeMode.shortLabel) {
                state.openPanel(PlaybackPanel.Resize)
            }
            val canSelectAudioTrack = player != null &&
                player.isCommandAvailable(Player.COMMAND_GET_TRACKS) &&
                player.isCommandAvailable(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)
            if (canSelectAudioTrack) {
                val audioTrackTitle = "音轨"
                MenuRow(audioTrackTitle) {
                    state.dismissPanel()
                    TrackSelectionDialogBuilder(context, audioTrackTitle, player, C.TRACK_TYPE_AUDIO)
                        .build()
                        .show()
                }
            }
        }
        PlaybackPanel.Resize -> ResizeMode.entries.forEach { mode ->
            MenuRadioRow(mode.label, selected = mode == state.resizeMode) {
                state.selectResizeMode(mode)
            }
        }
        PlaybackPanel.Speed -> PLAYBACK_SPEEDS.forEach { speed ->
            MenuRadioRow(formatSpeed(speed), selected = speed == state.playbackSpeed) {
                state.selectPlaybackSpeed(speed)
            }
        }
    }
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
    Box(
        modifier = modifier
            .windowInsetsPadding(insets.only(WindowInsetsSides.Horizontal))
            .padding(end = 16.dp)
            .size(48.dp)
            .clip(CircleShape)
            .background(Color(0x66000000))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Lock,
            contentDescription = if (locked) "解锁屏幕" else "锁定屏幕",
            tint = if (locked) PLAYER_ACCENT else Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun PlaybackPanelSheet(
    title: String,
    isLandscape: Boolean,
    insets: WindowInsets,
    onDismiss: () -> Unit,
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

    val containerModifier = if (isLandscape) {
        Modifier
            .windowInsetsPadding(insets)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .width(320.dp)
            .fillMaxHeight()
    } else {
        Modifier
            .windowInsetsPadding(insets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = isLandscape)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 6.dp),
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
            Text(trailing, color = PLAYER_ACCENT, style = MaterialTheme.typography.bodyMedium)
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
        Text(label, color = if (selected) PLAYER_ACCENT else Color.White)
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

private fun ResizeMode.toMedia3ResizeMode(): Int = when (this) {
    ResizeMode.Fit -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    ResizeMode.Fill -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    ResizeMode.Zoom -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
}

// TODO: 将 DRM/缓存可读性预检移出 ui 层，并与 PlayerController 的播放参数控制（倍速/循环/未用方法清理）一并跨模块收口。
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

private val PLAYER_ACCENT = Color(0xFFFB7299)
