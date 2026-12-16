package app.n0ull140.localbiliplayer.model

/** 单条视频时间线章节（来自 B 站 view_points）。 */
data class VideoChapter(
    val startMs: Long,
    val endMs: Long,
    val title: String,
)

/**
 * 返回指定播放位置所在的章节索引；无章节或当前位置早于首章起点时返回 -1。
 * 章节按 [VideoChapter.startMs] 升序排列。
 */
fun activeChapterIndexAt(chapters: List<VideoChapter>, positionMs: Long): Int {
    if (chapters.isEmpty() || positionMs < 0L) return -1
    var active = -1
    for (index in chapters.indices) {
        if (positionMs >= chapters[index].startMs) {
            active = index
        } else {
            break
        }
    }
    return active
}
