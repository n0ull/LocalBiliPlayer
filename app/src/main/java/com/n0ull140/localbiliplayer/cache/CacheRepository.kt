package com.n0ull140.localbiliplayer.cache

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import com.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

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

/** 播放前对缓存条目 index.json 的可读性与 DRM 预检结果。 */
enum class CachePlayability {
    Playable,
    NoPermission,
    FileUnavailable,
    Unreadable,
    DrmProtected,
}

/**
 * 缓存仓库：管理 SAF 授权状态，并执行扫描与播放前可读性检查。
 * 阶段 4 会在这里加入 Shizuku 源的选择。
 */
class CacheRepository(
    private val context: Context,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun savedTreeUri(): Uri? = prefs.getString(KEY_TREE_URI, null)?.let(Uri::parse)

    fun saveTreeUri(uri: Uri) {
        prefs.edit { putString(KEY_TREE_URI, uri.toString()) }
    }

    fun clearTreeUri() {
        prefs.edit { remove(KEY_TREE_URI) }
    }

    internal fun hasReadAccess(uri: Uri): Boolean = try {
        context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
    } catch (_: SecurityException) {
        false
    }

    suspend fun scan(uri: Uri? = savedTreeUri()): ScanResult = withContext(Dispatchers.IO) {
        if (uri == null) return@withContext ScanResult.NoPermission
        try {
            if (!hasReadAccess(uri)) return@withContext ScanResult.NoPermission

            val start = System.currentTimeMillis()
            val videos = SafCacheSource(context, uri).listVideos()
            ScanResult.Success(videos, System.currentTimeMillis() - start)
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            ScanResult.NoPermission
        } catch (e: Exception) {
            ScanResult.Error(e.message ?: "扫描失败")
        }
    }

    suspend fun checkPlayability(video: VideoItem): CachePlayability = withContext(Dispatchers.IO) {
        val uri = video.indexUri ?: return@withContext CachePlayability.Playable
        evaluatePlayability(
            readIndexText = {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            },
        )
    }

    private companion object {
        const val PREFS_NAME = "cache"
        const val KEY_TREE_URI = "tree_uri"
    }
}

internal fun evaluatePlayability(
    readIndexText: () -> String?,
    hasDrm: (String) -> Boolean = EntryJsonParser::hasDrm,
): CachePlayability {
    val text = try {
        readIndexText()
    } catch (_: SecurityException) {
        return CachePlayability.NoPermission
    } catch (_: IOException) {
        return CachePlayability.FileUnavailable
    }
    if (text == null) return CachePlayability.Unreadable
    return if (hasDrm(text)) CachePlayability.DrmProtected else CachePlayability.Playable
}
