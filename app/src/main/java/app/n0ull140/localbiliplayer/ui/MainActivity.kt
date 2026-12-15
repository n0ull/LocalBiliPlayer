package app.n0ull140.localbiliplayer.ui

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
import androidx.compose.ui.platform.LocalContext
import app.n0ull140.localbiliplayer.cache.CacheRepository
import app.n0ull140.localbiliplayer.cache.ScanResultStore
import app.n0ull140.localbiliplayer.model.VideoItem
import app.n0ull140.localbiliplayer.player.PlaybackProgressStore
import app.n0ull140.localbiliplayer.player.PlayerSettings
import app.n0ull140.localbiliplayer.player.SubtitleStyleStore

private sealed interface Screen {
    data object List : Screen
    data object Settings : Screen
    data object SubtitleStyle : Screen
    data object Verify : Screen
    data class Player(
        val video: VideoItem,
        val parts: kotlin.collections.List<VideoItem> = listOf(video),
    ) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = CacheRepository(applicationContext)
        val playerSettings = PlayerSettings(applicationContext)
        val progressStore = PlaybackProgressStore(applicationContext)
        val subtitleStyleStore = SubtitleStyleStore(applicationContext)
        val themeStore = ThemeStore(applicationContext)
        val systemDarkAtStart =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        applySystemBars(resolveDarkTheme(themeStore.mode.value, systemDarkAtStart))
        // 主页固定竖屏；播放页自行控制方向，退出时恢复
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        setContent {
            val themeMode by themeStore.mode.collectAsState()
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
                        themeStore = themeStore,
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
    themeStore: ThemeStore,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val listState = remember(repository, context, scope) {
        ListState(repository, ScanResultStore(context), scope)
    }
    when (val current = screen) {
        Screen.List -> ListScreen(
            state = listState,
            progressStore = progressStore,
            autoResume = playerSettings.autoResume,
            missingVideoAction = playerSettings.missingVideoAction,
            onOpenSettings = { onScreenChange(Screen.Settings) },
            onOpenVideo = { video, parts -> onScreenChange(Screen.Player(video, parts)) },
        )
        Screen.Settings -> SettingsScreen(
            repository = repository,
            playerSettings = playerSettings,
            progressStore = progressStore,
            subtitleStyleStore = subtitleStyleStore,
            themeStore = themeStore,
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
            video = current.video,
            repository = repository,
            settings = playerSettings,
            progressStore = progressStore,
            subtitleStyleStore = subtitleStyleStore,
            parts = current.parts,
            onSelectPart = { target -> onScreenChange(Screen.Player(target, current.parts)) },
            onMissingVideoRemoved = { missing ->
                listState.removeVideo(missing)
                val remainingParts = removeMatchingVideos(
                    items = current.parts,
                    aidOf = VideoItem::aid,
                    cidOf = VideoItem::cid,
                    targets = setOf(missing.aid to missing.cid),
                )
                if (remainingParts != current.parts) {
                    onScreenChange(current.copy(parts = remainingParts))
                }
            },
            onBack = { onScreenChange(Screen.List) },
        )
    }
}
