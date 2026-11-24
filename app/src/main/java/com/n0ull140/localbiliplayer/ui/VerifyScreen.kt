package com.n0ull140.localbiliplayer.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.n0ull140.localbiliplayer.cache.CacheRepository
import com.n0ull140.localbiliplayer.cache.ScanResult
import kotlinx.coroutines.launch

/**
 * 验证页：授权 SAF 目录并扫描，显示耗时、条目数与样例。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VerifyScreen(
    repository: CacheRepository,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var treeUri by remember { mutableStateOf(repository.savedTreeUri()) }
    var scanning by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ScanResult?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            repository.saveTreeUri(uri)
            treeUri = uri
            result = null
        }
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("验证 / 缓存扫描") },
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
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = treeUri?.let { "已授权：$it" } ?: "未授权：请授权 B站缓存目录",
                style = MaterialTheme.typography.bodySmall,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { launcher.launch(downloadDirUri()) }) {
                    Text("授权目录")
                }
                Button(
                    onClick = {
                        scope.launch {
                            scanning = true
                            result = repository.scan()
                            scanning = false
                        }
                    },
                    enabled = treeUri != null && !scanning,
                ) {
                    Text(if (scanning) "扫描中…" else "扫描")
                }
            }

            when (val r = result) {
                is ScanResult.NoPermission -> Text("无授权")
                is ScanResult.Error -> Text("错误：${r.message}", color = MaterialTheme.colorScheme.error)
                is ScanResult.Success -> SuccessResult(r)
                null -> Unit
            }
        }
    }
}

@Composable
private fun SuccessResult(r: ScanResult.Success) {
    val unplayable = r.videos.count { !it.playable }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("耗时 ${r.elapsedMs} ms，共 ${r.videos.size} 条（不可播 $unplayable）")
        r.videos.take(5).forEach {
            Text(
                "· ${it.title}｜${it.qualityLabel}｜${it.width}x${it.height}｜${it.ownerName}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** 让系统文件选择器直接定位到 B站缓存目录（Android 11/12 的子目录授权漏洞）。 */
private fun downloadDirUri(): Uri = Uri.parse(
    "content://com.android.externalstorage.documents/document/" +
        "primary%3AAndroid%2Fdata%2Ftv.danmaku.bili%2Fdownload",
)
