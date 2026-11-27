package com.n0ull140.localbiliplayer.model

import android.net.Uri

/**
 * 一个可播放的 B站缓存视频（一个 aid 下的一个 cid）。
 * 字段来自缓存目录的 entry.json 与 index.json。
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
) {
    val isPortrait: Boolean get() = height > width
}
