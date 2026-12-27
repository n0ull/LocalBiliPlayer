package app.n0ull140.localbiliplayer.model

import android.net.Uri

/**
 * 一个可播放的 B站缓存视频（一个 aid 下的一个 cid）。
 * 字段来自缓存目录的 entry.json、index.json 与 SAF 目录条目；
 * sizeBytes 是 video.m4s 与 audio.m4s 的字节数之和，0 表示未知。
 */
data class VideoItem(
    val aid: String,
    val cid: String,
    val title: String,
    val ownerName: String,
    val durationMs: Long,
    val qualityLabel: String,
    val width: Int,
    val height: Int,
    val pageIndex: Int,
    val timeCreateStamp: Long,
    val playable: Boolean,
    val videoUri: Uri,
    val audioUri: Uri,
    val indexUri: Uri?,
    val coverUri: Uri?,
    val subtitlesDirUri: Uri? = null,
    val partTitle: String = "",
    val sizeBytes: Long = 0L,
) {
    val isPortrait: Boolean get() = height > width
    val partDisplayLabel: String get() = formatPartDisplayLabel(pageIndex, title, partTitle)
}

fun formatPartDisplayLabel(pageIndex: Int, title: String, partTitle: String): String {
    val cleanPart = partTitle.trim()
    val cleanTitle = title.trim()
    return if (cleanPart.isNotEmpty() && cleanPart != cleanTitle) {
        "P$pageIndex · $cleanPart"
    } else {
        "P$pageIndex"
    }
}
