package com.n0ull140.localbiliplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.n0ull140.localbiliplayer.cache.CacheRepository
import com.n0ull140.localbiliplayer.player.PlayerSettings
import com.n0ull140.localbiliplayer.player.ResizeMode
import com.n0ull140.localbiliplayer.player.ScreenOrientation

private data class Choice(val label: String, val value: String)

private data class SettingItem(
    val title: String,
    val options: List<Choice>,
    val selectedValue: String,
    val onSelect: (String) -> Unit,
)

/** 设置页：入口 + 数据驱动的选项列表（新增设置只需加一条 item）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    repository: CacheRepository,
    playerSettings: PlayerSettings,
    onOpenVerify: () -> Unit,
    onBack: () -> Unit,
) {
    var dialogItem by remember { mutableStateOf<SettingItem?>(null) }

    val items = listOf(
        SettingItem(
            title = "默认适应模式",
            options = ResizeMode.entries.map { Choice(it.label, it.name) },
            selectedValue = playerSettings.resizeMode.name,
            onSelect = { playerSettings.resizeMode = ResizeMode.valueOf(it) },
        ),
        SettingItem(
            title = "竖屏视频默认方向",
            options = ScreenOrientation.entries.map { Choice(it.label, it.name) },
            selectedValue = playerSettings.portraitDefault.name,
            onSelect = { playerSettings.portraitDefault = ScreenOrientation.valueOf(it) },
        ),
        SettingItem(
            title = "横屏视频默认方向",
            options = ScreenOrientation.entries.map { Choice(it.label, it.name) },
            selectedValue = playerSettings.landscapeDefault.name,
            onSelect = { playerSettings.landscapeDefault = ScreenOrientation.valueOf(it) },
        ),
    )

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            ListItem(
                headlineContent = { Text("验证 / 缓存扫描") },
                supportingContent = { Text("授权与扫描诊断") },
                modifier = Modifier.clickable { onOpenVerify() },
            )
            HorizontalDivider()
            items.forEach { item ->
                ListItem(
                    headlineContent = { Text(item.title) },
                    supportingContent = { Text(item.options.firstOrNull { it.value == item.selectedValue }?.label ?: "") },
                    modifier = Modifier.clickable { dialogItem = item },
                )
            }
        }
    }

    dialogItem?.let { item ->
        AlertDialog(
            onDismissRequest = { dialogItem = null },
            title = { Text(item.title) },
            text = {
                Column {
                    item.options.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    item.onSelect(option.value)
                                    dialogItem = null
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = option.value == item.selectedValue,
                                onClick = null,
                            )
                            Text(option.label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { dialogItem = null }) { Text("取消") }
            },
        )
    }
}
