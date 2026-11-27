package com.n0ull140.localbiliplayer.model

/** 单条字幕条目，有效区间为 [startMs, endMs)。 */
data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

/** 解析后的本地字幕轨道。 */
data class SubtitleTrack(
    val id: String,
    val languageCode: String?,
    val isAi: Boolean,
    val label: String,
    val cues: List<SubtitleCue>,
)
