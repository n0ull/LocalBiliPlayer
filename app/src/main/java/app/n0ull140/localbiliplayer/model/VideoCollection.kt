package app.n0ull140.localbiliplayer.model

/**
 * B 站 UGC 合集的有序清单（持久化在独立的 collections.json，不随缓存重扫丢失）。
 * [orderedAids] 按合集官方顺序排列（跨 section 展平并去重，1-based 集号即 index + 1）。
 */
data class VideoCollection(
    val id: String,
    val title: String,
    val ownerName: String,
    val orderedAids: List<String>,
) {
    /** 返回 [aid] 在原合集中的 1-based 集号；不在合集中时返回 null。 */
    fun episodeNumberOf(aid: String): Int? =
        orderedAids.indexOf(aid).takeIf { it >= 0 }?.plus(1)
}
