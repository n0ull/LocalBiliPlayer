package com.n0ull140.localbiliplayer.cache

import android.content.Context
import android.net.Uri
import com.n0ull140.localbiliplayer.model.VideoItem

/** 缓存扫描结果。 */
sealed interface ScanResult {
    data object NoPermission : ScanResult

    data class Success(
        val videos: List<VideoItem>,
        val elapsedMs: Long,
    ) : ScanResult

    data class Error(
        val message: String,
    ) : ScanResult
}

/**
 * 缓存仓库：管理 SAF 授权状态，并执行扫描。
 * 阶段 4 会在这里加入 Shizuku 源的选择。
 */
class CacheRepository(
    private val context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun savedTreeUri(): Uri? = prefs.getString(KEY_TREE_URI, null)?.let(Uri::parse)

    fun saveTreeUri(uri: Uri) {
        prefs.edit().putString(KEY_TREE_URI, uri.toString()).apply()
    }

    fun clearTreeUri() {
        prefs.edit().remove(KEY_TREE_URI).apply()
    }

    suspend fun scan(): ScanResult {
        val uri = savedTreeUri() ?: return ScanResult.NoPermission
        return try {
            val start = System.currentTimeMillis()
            val videos = SafCacheSource(context, uri).listVideos()
            ScanResult.Success(videos, System.currentTimeMillis() - start)
        } catch (e: Exception) {
            ScanResult.Error(e.message ?: "扫描失败")
        }
    }

    private companion object {
        const val PREFS_NAME = "cache"
        const val KEY_TREE_URI = "tree_uri"
    }
}
