package app.n0ull140.localbiliplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.n0ull140.localbiliplayer.model.SubtitleStyleDefaults
import app.n0ull140.localbiliplayer.model.VideoCollection
import app.n0ull140.localbiliplayer.player.HeadsetButtonAction
import app.n0ull140.localbiliplayer.player.LandscapeSide
import app.n0ull140.localbiliplayer.player.MissingVideoAction
import app.n0ull140.localbiliplayer.player.PlaybackMode
import app.n0ull140.localbiliplayer.player.PlaybackProgressStore
import app.n0ull140.localbiliplayer.player.PlayerSettings
import app.n0ull140.localbiliplayer.player.ResizeMode
import app.n0ull140.localbiliplayer.player.ScreenOrientation
import app.n0ull140.localbiliplayer.player.SubtitleStyleStore

private data class Choice(
    val label: String,
    val selected: Boolean,
    val onSelect: () -> Unit,
)

private data class SettingItem(
    val title: String,
    val options: List<Choice>,
    val hint: String? = null,
) {
    val selectedLabel: String get() = options.firstOrNull(Choice::selected)?.label.orEmpty()
    val supportingText: String get() = if (hint != null) "$selectedLabel（$hint）" else selectedLabel
}

/** 设置页：入口 + 数据驱动的选项列表（新增设置只需加一条 item）。 */
@Composable
fun SettingsScreen(
    playerSettings: PlayerSettings,
    progressStore: PlaybackProgressStore,
    subtitleStyleStore: SubtitleStyleStore,
    appearanceSettings: AppearanceSettings,
    collections: List<VideoCollection>,
    onRemoveCollection: (String) -> Unit,
    onClearCollections: () -> Unit,
    onOpenSubtitleStyle: () -> Unit,
    onOpenVerify: () -> Unit,
    onBack: () -> Unit,
) {
    var dialogItem by remember { mutableStateOf<SettingItem?>(null) }
    var autoResume by remember { mutableStateOf(playerSettings.autoResume) }
    var subtitlesEnabled by remember { mutableStateOf(playerSettings.subtitlesEnabled) }
    var backgroundPlayback by remember { mutableStateOf(playerSettings.backgroundPlayback) }
    val subtitleStyleState by subtitleStyleStore.state.collectAsState()
    val themeMode by appearanceSettings.themeMode.collectAsState()
    val libraryLabelMode by appearanceSettings.libraryLabelMode.collectAsState()
    var progressCount by remember { mutableIntStateOf(progressStore.count()) }
    var showClearProgressDialog by remember { mutableStateOf(false) }
    var showCollectionsDialog by remember { mutableStateOf(false) }

    val items = listOf(
        SettingItem(
            title = "深色模式",
            options = ThemeMode.entries.map { mode ->
                Choice(mode.label, selected = mode == themeMode) { appearanceSettings.setThemeMode(mode) }
            },
        ),
        SettingItem(
            title = "列表信息展示",
            options = LibraryLabelMode.entries.map { mode ->
                Choice(mode.label, selected = mode == libraryLabelMode) {
                    appearanceSettings.setLibraryLabelMode(mode)
                }
            },
        ),
        SettingItem(
            title = "默认适应模式",
            options = ResizeMode.entries.map { mode ->
                Choice(mode.label, selected = mode == playerSettings.resizeMode) {
                    playerSettings.resizeMode = mode
                }
            },
        ),
        SettingItem(
            title = "竖屏视频默认方向",
            options = ScreenOrientation.entries.map { orientation ->
                Choice(orientation.label, selected = orientation == playerSettings.portraitDefault) {
                    playerSettings.portraitDefault = orientation
                }
            },
        ),
        SettingItem(
            title = "横屏视频默认方向",
            options = ScreenOrientation.entries.map { orientation ->
                Choice(orientation.label, selected = orientation == playerSettings.landscapeDefault) {
                    playerSettings.landscapeDefault = orientation
                }
            },
        ),
        SettingItem(
            title = "横屏朝向",
            options = LandscapeSide.entries.map { side ->
                Choice(side.label, selected = side == playerSettings.landscapeSide) {
                    playerSettings.landscapeSide = side
                }
            },
            hint = "播放页换边会同步记住",
        ),
        SettingItem(
            title = "默认播放模式",
            options = PlaybackMode.entries.map { mode ->
                Choice(mode.label, selected = mode == playerSettings.playbackMode) {
                    playerSettings.playbackMode = mode
                }
            },
            hint = "播放页切换会同步记住",
        ),
        SettingItem(
            title = "耳机线控设置",
            options = HeadsetButtonAction.entries.map { action ->
                Choice(action.label, selected = action == playerSettings.headsetButtonAction) {
                    playerSettings.headsetButtonAction = action
                }
            },
        ),
        SettingItem(
            title = "点击已删除视频时",
            options = MissingVideoAction.entries.map { action ->
                Choice(action.label, selected = action == playerSettings.missingVideoAction) {
                    playerSettings.missingVideoAction = action
                }
            },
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
        Column(
            modifier = Modifier
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            ListItem(
                supportingContent = { Text("授权与扫描诊断") },
                modifier = Modifier.clickable { onOpenVerify() },
            ) {
                Text("验证 / 缓存扫描")
            }
            HorizontalDivider()
            items.forEach { item ->
                ListItem(
                    supportingContent = { Text(item.supportingText) },
                    modifier = Modifier.clickable { dialogItem = item },
                ) {
                    Text(item.title)
                }
            }
            HorizontalDivider()
            ListItem(
                supportingContent = { Text("有本地字幕时自动开启（播放页切换会同步记住）") },
                trailingContent = { Switch(checked = subtitlesEnabled, onCheckedChange = null) },
                modifier = Modifier.toggleable(
                    value = subtitlesEnabled,
                    role = Role.Switch,
                    onValueChange = { enabled ->
                        subtitlesEnabled = enabled
                        playerSettings.subtitlesEnabled = enabled
                    },
                ),
            ) {
                Text("默认开启字幕")
            }
            ListItem(
                supportingContent = { Text(SubtitleStyleDefaults.summary(subtitleStyleState.activeProfile)) },
                modifier = Modifier.clickable { onOpenSubtitleStyle() },
            ) {
                Text("字幕样式")
            }
            ListItem(
                supportingContent = { Text("切到后台或锁屏时继续播放音频并显示媒体通知（播放页切换会同步记住）") },
                trailingContent = { Switch(checked = backgroundPlayback, onCheckedChange = null) },
                modifier = Modifier.toggleable(
                    value = backgroundPlayback,
                    role = Role.Switch,
                    onValueChange = { enabled ->
                        backgroundPlayback = enabled
                        playerSettings.backgroundPlayback = enabled
                    },
                ),
            ) {
                Text("后台播放")
            }
            ListItem(
                supportingContent = { Text("打开视频时从上次播放位置继续") },
                trailingContent = { Switch(checked = autoResume, onCheckedChange = null) },
                modifier = Modifier.toggleable(
                    value = autoResume,
                    role = Role.Switch,
                    onValueChange = { enabled ->
                        autoResume = enabled
                        playerSettings.autoResume = enabled
                    },
                ),
            ) {
                Text("自动续播")
            }
            ListItem(
                supportingContent = {
                    Text(if (progressCount > 0) "已记录 $progressCount 个视频的播放进度" else "暂无续播记录")
                },
                modifier = Modifier.clickable(enabled = progressCount > 0) {
                    showClearProgressDialog = true
                },
            ) {
                Text("清除续播记录")
            }
            ListItem(
                supportingContent = {
                    Text(
                        if (collections.isNotEmpty()) {
                            "已记录 ${collections.size} 个合集"
                        } else {
                            "暂无合集（长按首页视频或在播放页更多菜单可整合）"
                        },
                    )
                },
                modifier = Modifier.clickable(enabled = collections.isNotEmpty()) {
                    showCollectionsDialog = true
                },
            ) {
                Text("合集记录")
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
                                    option.onSelect()
                                    dialogItem = null
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = option.selected,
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

    if (showClearProgressDialog) {
        AlertDialog(
            onDismissRequest = { showClearProgressDialog = false },
            title = { Text("清除续播记录") },
            text = { Text("确定清除全部 $progressCount 个视频的播放进度吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        progressStore.clearAll()
                        progressCount = 0
                        showClearProgressDialog = false
                    },
                ) {
                    Text("清除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearProgressDialog = false }) { Text("取消") }
            },
        )
    }

    if (showCollectionsDialog) {
        AlertDialog(
            onDismissRequest = { showCollectionsDialog = false },
            title = { Text("合集记录") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    if (collections.isEmpty()) {
                        Text("暂无已记录合集")
                    } else {
                        collections.forEach { collection ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        collection.title,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "${collection.orderedAids.size} 集",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                TextButton(onClick = { onRemoveCollection(collection.id) }) {
                                    Text("解散")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCollectionsDialog = false }) { Text("关闭") }
            },
            dismissButton = if (collections.isNotEmpty()) {
                {
                    TextButton(
                        onClick = {
                            onClearCollections()
                            showCollectionsDialog = false
                        },
                    ) {
                        Text("全部清除")
                    }
                }
            } else {
                null
            },
        )
    }
}
