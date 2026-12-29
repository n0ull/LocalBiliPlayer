package app.n0ull140.localbiliplayer.cache

import android.content.Context
import android.net.Uri
import app.n0ull140.localbiliplayer.model.VideoItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 保存手动扫描的结果，供首页打开时读取。
 * 来源目录（SAF tree uri）或快照格式版本变化时缓存自动失效。
 */
class ScanResultStore internal constructor(private val file: File) {

    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

    fun load(sourceUri: Uri): List<VideoItem>? {
        return try {
            if (!file.exists()) return null
            val root = JSONObject(file.readText())
            if (root.optInt(KEY_SCHEMA_VERSION, 1) != SCHEMA_VERSION) return null
            if (root.optString(KEY_SOURCE) != sourceUri.toString()) return null
            val arr = root.getJSONArray(KEY_VIDEOS)
            (0 until arr.length()).map { arr.getJSONObject(it).toVideoItem() }
        } catch (e: Exception) {
            null
        }
    }

    fun save(sourceUri: Uri, videos: List<VideoItem>) {
        val arr = JSONArray()
        videos.forEach { arr.put(it.toJson()) }
        val root = JSONObject()
            .put(KEY_SCHEMA_VERSION, SCHEMA_VERSION)
            .put(KEY_SOURCE, sourceUri.toString())
            .put(KEY_VIDEOS, arr)
        file.writeText(root.toString())
    }

    private fun VideoItem.toJson(): JSONObject = JSONObject()
        .put("aid", aid)
        .put("cid", cid)
        .put("title", title)
        .put("ownerName", ownerName)
        .put("durationMs", durationMs)
        .put("qualityLabel", qualityLabel)
        .put("width", width)
        .put("height", height)
        .put("pageIndex", pageIndex)
        .put("timeCreateStamp", timeCreateStamp)
        .put("playable", playable)
        .put("videoUri", videoUri.toString())
        .put("audioUri", audioUri.toString())
        .put(KEY_INDEX_URI, indexUri?.toString() ?: "")
        .put(KEY_COVER_URI, coverUri?.toString() ?: "")
        .put(KEY_SUBTITLES_DIR_URI, subtitlesDirUri?.toString() ?: "")
        .put(KEY_PART_TITLE, partTitle)
        .put(KEY_SIZE_BYTES, sizeBytes)

    private fun JSONObject.toVideoItem(): VideoItem = VideoItem(
        aid = optString("aid"),
        cid = optString("cid"),
        title = optString("title"),
        ownerName = optString("ownerName"),
        durationMs = optLong("durationMs"),
        qualityLabel = optString("qualityLabel"),
        width = optInt("width"),
        height = optInt("height"),
        pageIndex = optInt("pageIndex"),
        timeCreateStamp = optLong("timeCreateStamp"),
        playable = optBoolean("playable", true),
        videoUri = Uri.parse(optString("videoUri")),
        audioUri = Uri.parse(optString("audioUri")),
        indexUri = optString(KEY_INDEX_URI).ifEmpty { null }?.let(Uri::parse),
        coverUri = optString(KEY_COVER_URI).ifEmpty { null }?.let(Uri::parse),
        subtitlesDirUri = optString(KEY_SUBTITLES_DIR_URI).ifEmpty { null }?.let(Uri::parse),
        partTitle = optString(KEY_PART_TITLE, ""),
        sizeBytes = optLong(KEY_SIZE_BYTES, 0L),
    )

    private companion object {
        const val FILE_NAME = "scan_result.json"
        const val SCHEMA_VERSION = 4
        const val KEY_SCHEMA_VERSION = "schemaVersion"
        const val KEY_SOURCE = "sourceUri"
        const val KEY_VIDEOS = "videos"
        const val KEY_INDEX_URI = "indexUri"
        const val KEY_COVER_URI = "coverUri"
        const val KEY_SUBTITLES_DIR_URI = "subtitlesDirUri"
        const val KEY_PART_TITLE = "partTitle"
        const val KEY_SIZE_BYTES = "sizeBytes"
    }
}
