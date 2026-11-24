package com.n0ull140.localbiliplayer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.n0ull140.localbiliplayer.cache.CacheRepository
import com.n0ull140.localbiliplayer.cache.ScanResult
import com.n0ull140.localbiliplayer.cache.ScanResultStore
import com.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 切换页面时保留扫描结果和列表滚动位置。
 */
class ListState {
    val scrollState = LazyListState()
    var items by mutableStateOf<List<VideoItem>>(emptyList())
    var scanning by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var initialized = false
}

/**
 * 列表页：启动扫描 + 下拉刷新，按下载时间倒序展示。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(
    state: ListState,
    repository: CacheRepository,
    onOpenSettings: () -> Unit,
    onOpenVideo: (VideoItem) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val store = remember { ScanResultStore(context) }

    suspend fun refresh() {
        state.scanning = true
        state.message = null
        when (val result = repository.scan()) {
            is ScanResult.Success -> {
                val sorted = result.videos.sortedByDescending { it.timeCreateStamp }
                state.items = sorted
                repository.savedTreeUri()?.let { store.save(it, sorted) }
            }
            is ScanResult.NoPermission -> state.message = "未授权缓存目录，请在设置里授权"
            is ScanResult.Error -> state.message = result.message
        }
        state.scanning = false
    }

    LaunchedEffect(Unit) {
        if (state.initialized) return@LaunchedEffect
        state.initialized = true
        // 先展示上次缓存（IO 线程解析），再后台刷新
        repository.savedTreeUri()?.let { source ->
            state.items = withContext(Dispatchers.IO) { store.load(source) } ?: emptyList()
        }
        refresh()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("LocalBiliPlayer") },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "设置")
                    }
                },
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.scanning,
            onRefresh = { scope.launch { refresh() } },
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            if (state.items.isEmpty() && !state.scanning) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(state.message ?: "暂无缓存")
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize(), state = state.scrollState) {
                    items(state.items, key = { "${it.aid}_${it.cid}" }) { item ->
                        VideoRow(item, onClick = { onOpenVideo(item) })
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoRow(item: VideoItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = item.coverUri,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.width(160.dp).height(90.dp).clip(RoundedCornerShape(6.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.qualityLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
                Text(item.ownerName, style = MaterialTheme.typography.labelSmall)
            }
            Text(formatDuration(item.durationMs), style = MaterialTheme.typography.labelSmall)
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
