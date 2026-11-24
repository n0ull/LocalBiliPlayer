package com.n0ull140.localbiliplayer.cache

import android.content.Context
import android.net.Uri
import com.n0ull140.localbiliplayer.model.VideoItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 扫描结果的本地缓存：启动先展示上次结果，后台静默刷新。
 * 来源目录（SAF tree uri）变化时缓存自动失效。
 */
class ScanResultStore(private val context: Context) {

    private val file: File
        get() = File(context.filesDir, FILE_NAME)

    fun load(sourceUri: Uri): List<VideoItem>? {
        return try {
            if (!file.exists()) return null
            val root = JSONObject(file.readText())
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
    )

    private companion object {
        const val FILE_NAME = "scan_result.json"
        const val KEY_SOURCE = "sourceUri"
        const val KEY_VIDEOS = "videos"
        const val KEY_INDEX_URI = "indexUri"
        const val KEY_COVER_URI = "coverUri"
    }
}
