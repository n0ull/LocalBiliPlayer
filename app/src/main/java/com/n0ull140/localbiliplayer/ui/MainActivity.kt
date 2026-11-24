package com.n0ull140.localbiliplayer.ui

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import com.n0ull140.localbiliplayer.cache.CacheRepository
import com.n0ull140.localbiliplayer.model.VideoItem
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
        // edge-to-edge：内容始终铺满，系统栏只覆盖在上层，避免显隐时画面尺寸跳变
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // 系统栏透明，视频延伸到状态栏后面（避免黑边）
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        // 主页固定竖屏；播放页自行控制方向，退出时恢复
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val repository = CacheRepository(applicationContext)
        val playerSettings = PlayerSettings(applicationContext)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNav(repository, playerSettings)
                }
            }
        }
    }
}

/** 极简导航：只有四个页面，不引入 Navigation 组件。 */
@Composable
private fun AppNav(repository: CacheRepository, playerSettings: PlayerSettings) {
    var screen by remember { mutableStateOf<Screen>(Screen.List) }
    val listState = remember { ListState() }
    when (val current = screen) {
        Screen.List -> ListScreen(
            state = listState,
            repository = repository,
            onOpenSettings = { screen = Screen.Settings },
            onOpenVideo = { screen = Screen.Player(it) },
        )
        Screen.Settings -> SettingsScreen(
            repository = repository,
            playerSettings = playerSettings,
            onOpenVerify = { screen = Screen.Verify },
            onBack = { screen = Screen.List },
        )
        Screen.Verify -> VerifyScreen(repository, onBack = { screen = Screen.Settings })
        is Screen.Player -> PlayerScreen(
            video = current.video,
            settings = playerSettings,
            onBack = { screen = Screen.List },
        )
    }
}
