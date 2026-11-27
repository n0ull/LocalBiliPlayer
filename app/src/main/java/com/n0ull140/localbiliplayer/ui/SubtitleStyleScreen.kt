package com.n0ull140.localbiliplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.n0ull140.localbiliplayer.model.SubtitleAppearance
import com.n0ull140.localbiliplayer.model.SubtitlePosition
import com.n0ull140.localbiliplayer.model.SubtitleStyleDefaults
import com.n0ull140.localbiliplayer.model.SubtitleStyleProfile
import com.n0ull140.localbiliplayer.player.SubtitleStyleStore
import kotlin.math.roundToInt

/** 设置页二级页：管理字幕样式方案并实时预览调节结果。 */
@Composable
fun SubtitleStyleScreen(
    subtitleStyleStore: SubtitleStyleStore,
    onBack: () -> Unit,
) {
    val styleState by subtitleStyleStore.state.collectAsState()
    val activeProfile = styleState.activeProfile
    var draggingFontSize by remember(activeProfile.id) { mutableStateOf<Int?>(null) }
    val previewProfile = if (!activeProfile.builtIn && draggingFontSize != null) {
        activeProfile.copy(fontSizeSp = draggingFontSize!!)
    } else {
        activeProfile
    }

    var createBaseProfile by remember { mutableStateOf<SubtitleStyleProfile?>(null) }
    var renamingProfile by remember { mutableStateOf<SubtitleStyleProfile?>(null) }
    var deletingProfile by remember { mutableStateOf<SubtitleStyleProfile?>(null) }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("字幕样式") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { createBaseProfile = activeProfile }) {
                        Icon(Icons.Default.Add, contentDescription = "新建方案")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            SubtitleStylePreviewCard(previewProfile)

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                SectionHeader("样式方案")
                styleState.profiles.forEach { profile ->
                    ProfileListRow(
                        profile = profile,
                        selected = profile.id == activeProfile.id,
                        onSelect = { subtitleStyleStore.selectProfile(profile.id) },
                        onDuplicate = { createBaseProfile = profile },
                        onRename = { renamingProfile = profile },
                        onDelete = { deletingProfile = profile },
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(top = 8.dp))

                SectionHeader("当前方案设置")
                if (activeProfile.builtIn) {
                    BuiltInNoticeSection(
                        profile = activeProfile,
                        onCreateFromProfile = { createBaseProfile = activeProfile },
                    )
                } else {
                    CustomProfileEditor(
                        profile = previewProfile,
                        onFontSizePreview = { size -> draggingFontSize = size },
                        onFontSizeCommit = {
                            val committed = draggingFontSize
                            draggingFontSize = null
                            if (committed != null && committed != activeProfile.fontSizeSp) {
                                subtitleStyleStore.updateProfile(activeProfile.id, fontSizeSp = committed)
                            }
                        },
                        onAppearanceChange = { appearance ->
                            subtitleStyleStore.updateProfile(activeProfile.id, appearance = appearance)
                        },
                        onPositionChange = { position ->
                            subtitleStyleStore.updateProfile(activeProfile.id, position = position)
                        },
                    )
                }
            }
        }
    }

    createBaseProfile?.let { base ->
        val defaultName = subtitleStyleStore.suggestUniqueCopyName(base.name)
        ProfileNameDialog(
            title = "新建字幕方案",
            initialName = defaultName,
            confirmLabel = "创建",
            isDuplicate = { subtitleStyleStore.isNameDuplicate(it) },
            onConfirm = { name ->
                subtitleStyleStore.createProfile(name, base)
                createBaseProfile = null
            },
            onDismiss = { createBaseProfile = null },
        )
    }

    renamingProfile?.let { target ->
        ProfileNameDialog(
            title = "重命名方案",
            initialName = target.name,
            confirmLabel = "保存",
            isDuplicate = { subtitleStyleStore.isNameDuplicate(it, excludeProfileId = target.id) },
            onConfirm = { name ->
                subtitleStyleStore.updateProfile(target.id, name = name)
                renamingProfile = null
            },
            onDismiss = { renamingProfile = null },
        )
    }

    deletingProfile?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingProfile = null },
            title = { Text("删除方案") },
            text = { Text("确定删除「${target.name}」吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        subtitleStyleStore.deleteProfile(target.id)
                        deletingProfile = null
                    },
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingProfile = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun SubtitleStylePreviewCard(profile: SubtitleStyleProfile) {
    val previewBrush = remember {
        Brush.verticalGradient(
            listOf(
                Color(0xFF1E222A),
                Color(0xFF4A5568),
                Color(0xFFCBD5E1),
            ),
        )
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .aspectRatio(16f / 9f)
            .heightIn(max = 200.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(previewBrush),
    ) {
        Text(
            text = "${profile.name} · 字号 ${profile.fontSizeSp}",
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
                .background(Color(0x88000000), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        SubtitleOverlay(
            lines = PREVIEW_SUBTITLE_LINES,
            style = profile,
            insets = WindowInsets(0, 0, 0, 0),
            bottomPadding = previewSubtitleBottomPaddingDp(profile.position).dp,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun ProfileListRow(
    profile: SubtitleStyleProfile,
    selected: Boolean,
    onSelect: () -> Unit,
    onDuplicate: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 56.dp)
            .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (profile.builtIn) {
                    Text(
                        text = "内置",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = "字号 ${profile.fontSizeSp} · ${profile.appearance.label} · ${profile.position.label}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (profile.builtIn) {
            TextButton(onClick = onDuplicate) {
                Text("复制")
            }
        } else {
            IconButton(onClick = onRename) {
                Icon(Icons.Default.Edit, contentDescription = "重命名 ${profile.name}")
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, contentDescription = "删除 ${profile.name}")
            }
        }
    }
}

@Composable
private fun BuiltInNoticeSection(
    profile: SubtitleStyleProfile,
    onCreateFromProfile: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "内置方案不可直接修改，可基于当前参数新建自定义方案。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onCreateFromProfile) {
            Text("基于「${profile.name}」新建自定义")
        }
    }
}

@Composable
private fun CustomProfileEditor(
    profile: SubtitleStyleProfile,
    onFontSizePreview: (Int) -> Unit,
    onFontSizeCommit: () -> Unit,
    onAppearanceChange: (SubtitleAppearance) -> Unit,
    onPositionChange: (SubtitlePosition) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("字号", style = MaterialTheme.typography.bodyMedium)
                Text("${profile.fontSizeSp}", style = MaterialTheme.typography.labelLarge)
            }
            val minFontSize = SubtitleStyleDefaults.MIN_FONT_SIZE.toFloat()
            val maxFontSize = SubtitleStyleDefaults.MAX_FONT_SIZE.toFloat()
            Slider(
                value = profile.fontSizeSp.toFloat(),
                onValueChange = { raw ->
                    val snapped = SubtitleStyleDefaults.sanitizeFontSize(raw.roundToInt())
                    if (snapped != profile.fontSizeSp) {
                        onFontSizePreview(snapped)
                    }
                },
                onValueChangeFinished = onFontSizeCommit,
                valueRange = minFontSize..maxFontSize,
                steps = FONT_SIZE_SLIDER_STEPS,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("外观", style = MaterialTheme.typography.bodyMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SubtitleAppearance.entries.forEach { appearance ->
                    FilterChip(
                        selected = appearance == profile.appearance,
                        onClick = { onAppearanceChange(appearance) },
                        label = { Text(appearance.label) },
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("位置", style = MaterialTheme.typography.bodyMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SubtitlePosition.entries.forEach { position ->
                    FilterChip(
                        selected = position == profile.position,
                        onClick = { onPositionChange(position) },
                        label = { Text(position.label) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    isDuplicate: (String) -> Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember(initialName) { mutableStateOf(initialName) }
    val sanitized = SubtitleStyleDefaults.sanitizeName(input)
    val duplicate = sanitized.isNotEmpty() && isDuplicate(sanitized)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                singleLine = true,
                isError = duplicate,
                label = { Text("方案名称") },
                supportingText = {
                    if (duplicate) {
                        Text("已存在同名方案，请更换名称")
                    } else {
                        val length = SubtitleStyleDefaults.nameLength(sanitized)
                        Text("$length/${SubtitleStyleDefaults.MAX_PROFILE_NAME_LENGTH}")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(input) },
                enabled = sanitized.isNotEmpty() && !duplicate,
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

private const val FONT_SIZE_SLIDER_STEPS =
    (SubtitleStyleDefaults.MAX_FONT_SIZE - SubtitleStyleDefaults.MIN_FONT_SIZE) /
        SubtitleStyleDefaults.FONT_SIZE_STEP - 1

private val PREVIEW_SUBTITLE_LINES = listOf(
    "这是字幕样式实时预览效果",
    "Subtitle Style Live Preview",
)
