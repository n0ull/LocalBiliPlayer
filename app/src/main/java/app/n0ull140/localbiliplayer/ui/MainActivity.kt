package app.n0ull140.localbiliplayer.ui

import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.media.AudioManager
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.n0ull140.localbiliplayer.cache.CacheRepository
import app.n0ull140.localbiliplayer.model.VideoItem
import app.n0ull140.localbiliplayer.player.PlaybackProgressStore
import app.n0ull140.localbiliplayer.player.PlayerSettings
import app.n0ull140.localbiliplayer.player.SubtitleStyleStore
import app.n0ull140.localbiliplayer.player.isHeadsetMediaKey

private sealed interface Screen {
    data object List : Screen
    data object Settings : Screen
    data object SubtitleStyle : Screen
    data object Verify : Screen
    data class Player(
        val video: VideoItem,
        val queue: kotlin.collections.List<VideoItem>,
    ) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = CacheRepository(applicationContext)
        val playerSettings = PlayerSettings(applicationContext)
        val progressStore = PlaybackProgressStore(applicationContext)
        val subtitleStyleStore = SubtitleStyleStore(applicationContext)
        val appearanceSettings = AppearanceSettings(applicationContext)
        val systemDarkAtStart =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        applySystemBars(resolveDarkTheme(appearanceSettings.themeMode.value, systemDarkAtStart))
        // 主页固定竖屏；播放页自行控制方向，退出时恢复
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        volumeControlStream = AudioManager.STREAM_MUSIC
        setContent {
            val themeMode by appearanceSettings.themeMode.collectAsState()
            val darkTheme = resolveDarkTheme(themeMode, isSystemInDarkTheme())
            var screen by remember { mutableStateOf<Screen>(Screen.List) }
            val useDarkSystemBars = shouldUseDarkSystemBars(darkTheme, isPlayer = screen is Screen.Player)
            DisposableEffect(useDarkSystemBars) {
                applySystemBars(useDarkSystemBars)
                onDispose {}
            }
            LocalBiliPlayerTheme(darkTheme = darkTheme) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNav(
                        screen = screen,
                        onScreenChange = { screen = it },
                        repository = repository,
                        playerSettings = playerSettings,
                        progressStore = progressStore,
                        subtitleStyleStore = subtitleStyleStore,
                        appearanceSettings = appearanceSettings,
                    )
                }
            }
        }
    }

    private fun applySystemBars(useDarkBars: Boolean) {
        val style = if (useDarkBars) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        window.isNavigationBarContrastEnforced = true
    }

    // android.app.Activity.dispatchKeyEvent 为公开 API，因父类 androidx.core.app.ComponentActivity 带类级 @RestrictTo 触发误报。
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val activeController = mediaController
        if (activeController != null && isHeadsetMediaKey(event.keyCode)) {
            activeController.dispatchMediaButtonEvent(event)
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

/** 极简导航：只有五个页面，不引入 Navigation 组件。 */
@Composable
private fun AppNav(
    screen: Screen,
    onScreenChange: (Screen) -> Unit,
    repository: CacheRepository,
    playerSettings: PlayerSettings,
    progressStore: PlaybackProgressStore,
    subtitleStyleStore: SubtitleStyleStore,
    appearanceSettings: AppearanceSettings,
) {
    val scope = rememberCoroutineScope()
    val listState = remember(repository, scope) {
        ListState(repository, scope)
    }
    // 放在 AppNav 而非 ListScreen：切页不会 dispose 掉 reporter，启动上报不会丢。
    ReportDrawnWhen { listState.status.isContentReady }
    when (val current = screen) {
        Screen.List -> ListScreen(
            state = listState,
            configuredLabelMode = appearanceSettings.libraryLabelMode.collectAsState().value,
            progressStore = progressStore,
            autoResume = playerSettings.autoResume,
            missingVideoAction = playerSettings.missingVideoAction,
            onOpenSettings = { onScreenChange(Screen.Settings) },
            onOpenVideo = { video ->
                onScreenChange(
                    Screen.Player(
                        video = video,
                        queue = listState.buildPlaybackQueueSnapshot(),
                    ),
                )
            },
        )
        Screen.Settings -> SettingsScreen(
            playerSettings = playerSettings,
            progressStore = progressStore,
            subtitleStyleStore = subtitleStyleStore,
            appearanceSettings = appearanceSettings,
            collections = listState.collections,
            onRemoveCollection = listState::removeCollection,
            onClearCollections = listState::clearCollections,
            onOpenSubtitleStyle = { onScreenChange(Screen.SubtitleStyle) },
            onOpenVerify = { onScreenChange(Screen.Verify) },
            onBack = { onScreenChange(Screen.List) },
        )
        Screen.SubtitleStyle -> SubtitleStyleScreen(
            subtitleStyleStore = subtitleStyleStore,
            onBack = { onScreenChange(Screen.Settings) },
        )
        Screen.Verify -> VerifyScreen(repository, onBack = { onScreenChange(Screen.Settings) })
        is Screen.Player -> PlayerScreen(
            initialVideo = current.video,
            initialQueue = current.queue,
            repository = repository,
            settings = playerSettings,
            progressStore = progressStore,
            subtitleStyleStore = subtitleStyleStore,
            groupForVideo = listState::groupFor,
            onIntegrateCollection = listState::integrateCollection,
            onMissingVideoRemoved = listState::removeVideo,
            onBack = { onScreenChange(Screen.List) },
        )
    }
}
