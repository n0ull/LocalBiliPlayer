package com.n0ull140.localbiliplayer.ui

import android.content.Context
import android.content.pm.ActivityInfo
import android.util.Pair
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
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
    var resizeMenuOpen by remember { mutableStateOf(false) }
    var blockReason by remember { mutableStateOf<String?>(null) }
    val showHeader = player == null || controlsVisible || resizeMenuOpen

    LaunchedEffect(controller) {
        val problem = withContext(Dispatchers.IO) { readPlaybackBlockReason(context, video) }
        blockReason = problem
        if (problem == null) controller.play(video)
    }

    DisposableEffect(controller) {
        onDispose { controller.release() }
    }

    PlaybackWindow(orientation, showHeader)
    BackHandler(onBack = onBack)

    val controlsInsets = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    setControllerShowTimeoutMs(CONTROLS_TIMEOUT_MS)
                    // Media3 默认先收起按钮，再收起进度条。这里让顶部和播放控件一起显隐。
                    setControllerAnimationEnabled(false)
                    setShowPreviousButton(false)
                    setShowNextButton(false)
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    moveCenterControlsToBottomBar()
                    setErrorMessageProvider { error ->
                        val message = when (error.errorCode) {
                            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "缓存文件已不可用，请返回列表刷新"
                            PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "无法读取缓存，请在设置中重新授权"
                            else -> "无法播放此缓存"
                        }
                        Pair(error.errorCode, message)
                    }
                    setControllerVisibilityListener(
                        PlayerView.ControllerVisibilityListener { controlsVisible = it == View.VISIBLE },
                    )
                    playerView = this
                }
            },
            update = { view ->
                if (view.player !== player) {
                    view.player = player
                    if (player != null) view.showController()
                }
                view.resizeMode = resizeMode.toMedia3ResizeMode()
                view.setCustomErrorMessage(blockReason)

                val timeout = if (resizeMenuOpen) 0 else CONTROLS_TIMEOUT_MS
                if (view.controllerShowTimeoutMs != timeout) {
                    view.controllerShowTimeoutMs = timeout
                    if (resizeMenuOpen) view.showController()
                }

                // 让控件避让系统栏，同时让遮罩和画面延伸至屏幕边缘。
                val controls = view.findViewById<ViewGroup>(Media3UiR.id.exo_controller)
                controls.clipToPadding = false
                controls.setPadding(
                    controlsInsets.getLeft(density, layoutDirection),
                    controlsInsets.getTop(density),
                    controlsInsets.getRight(density, layoutDirection),
                    controlsInsets.getBottom(density),
                )
            },
            onRelease = { view ->
                view.player = null
                playerView = null
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (player == null && blockReason == null) {
            CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center).size(32.dp),
            )
        }

        if (showHeader) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)))
                    .windowInsetsPadding(controlsInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回列表", tint = Color.White)
                }
                Text(
                    video.title,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (player != null) {
                    val nextOrientation = if (orientation == ScreenOrientation.Portrait) {
                        ScreenOrientation.Landscape
                    } else {
                        ScreenOrientation.Portrait
                    }
                    TextButton(
                        onClick = {
                            playerView?.showController()
                            orientation = nextOrientation
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                    ) {
                        Text("切换${nextOrientation.label}")
                    }
                    ResizeModeMenu(
                        mode = resizeMode,
                        expanded = resizeMenuOpen,
                        onExpandedChange = { resizeMenuOpen = it },
                        onSelect = { resizeMode = it },
                    )
                }
            }
        }
    }
}

@Composable
private fun ResizeModeMenu(
    mode: ResizeMode,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelect: (ResizeMode) -> Unit,
) {
    Box {
        TextButton(
            onClick = { onExpandedChange(true) },
            colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
            modifier = Modifier.semantics { contentDescription = "画面比例，${mode.shortLabel}" },
        ) {
            Text(mode.shortLabel)
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
            ResizeMode.entries.forEach { option ->
                val isSelected = option == mode
                DropdownMenuItem(
                    text = { Text(option.label) },
                    leadingIcon = { RadioButton(selected = isSelected, onClick = null) },
                    modifier = Modifier.semantics { selected = isSelected },
                    onClick = {
                        onSelect(option)
                        onExpandedChange(false)
                    },
                )
            }
        }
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

/**
 * Media3 把播放/暂停/快进退放在画面正中，且没开放「自定义控制栏布局」的接口
 * （`PlayerControlView` 内部写死 `R.layout.exo_player_control_view`）。
 * 这里把居中按钮组重新挂到底部栏中央，落到时间轴附近。
 */
private fun PlayerView.moveCenterControlsToBottomBar() {
    val bottomBar = findViewById<ViewGroup>(Media3UiR.id.exo_bottom_bar) ?: return
    val centerControls = findViewById<ViewGroup>(Media3UiR.id.exo_center_controls) ?: return
    (centerControls.parent as? ViewGroup)?.removeView(centerControls)
    // 底栏高 60dp，去掉原本的 24dp 内边距，否则按钮组会被裁掉
    centerControls.setPadding(0, 0, 0, 0)
    bottomBar.addView(
        centerControls,
        FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER,
        ),
    )
}

private fun ResizeMode.toMedia3ResizeMode(): Int = when (this) {
    ResizeMode.Fit -> AspectRatioFrameLayout.RESIZE_MODE_FIT
    ResizeMode.Fill -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    ResizeMode.Zoom -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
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

private const val CONTROLS_TIMEOUT_MS = 3500
