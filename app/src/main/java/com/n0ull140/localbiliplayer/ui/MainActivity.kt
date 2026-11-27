package com.n0ull140.localbiliplayer.ui

import android.content.pm.ActivityInfo
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.n0ull140.localbiliplayer.cache.CacheRepository
import com.n0ull140.localbiliplayer.cache.ScanResultStore
import com.n0ull140.localbiliplayer.model.VideoItem
import com.n0ull140.localbiliplayer.player.PlaybackProgressStore
import com.n0ull140.localbiliplayer.player.PlayerSettings

private sealed interface Screen {
    data object List : Screen
    data object Settings : Screen
    data object Verify : Screen
    data class Player(val video: VideoItem) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val lightBars = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = lightBars, navigationBarStyle = lightBars)
        window.isNavigationBarContrastEnforced = true
        // 主页固定竖屏；播放页自行控制方向，退出时恢复
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val repository = CacheRepository(applicationContext)
        val playerSettings = PlayerSettings(applicationContext)
        val progressStore = PlaybackProgressStore(applicationContext)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNav(repository, playerSettings, progressStore)
                }
            }
        }
    }
}

/** 极简导航：只有四个页面，不引入 Navigation 组件。 */
@Composable
private fun AppNav(
    repository: CacheRepository,
    playerSettings: PlayerSettings,
    progressStore: PlaybackProgressStore,
) {
    var screen by remember { mutableStateOf<Screen>(Screen.List) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val listState = remember(repository, context, scope) {
        ListState(repository, ScanResultStore(context), scope)
    }
    when (val current = screen) {
        Screen.List -> ListScreen(
            state = listState,
            onOpenSettings = { screen = Screen.Settings },
            onOpenVideo = { screen = Screen.Player(it) },
        )
        Screen.Settings -> SettingsScreen(
            repository = repository,
            playerSettings = playerSettings,
            progressStore = progressStore,
            onOpenVerify = { screen = Screen.Verify },
            onBack = { screen = Screen.List },
        )
        Screen.Verify -> VerifyScreen(repository, onBack = { screen = Screen.Settings })
        is Screen.Player -> PlayerScreen(
            video = current.video,
            repository = repository,
            settings = playerSettings,
            progressStore = progressStore,
            onBack = { screen = Screen.List },
        )
    }
}
