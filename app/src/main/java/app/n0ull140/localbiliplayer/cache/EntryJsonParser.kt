package app.n0ull140.localbiliplayer.cache

import org.json.JSONObject

/** 解析 B站缓存目录里的 entry.json 与 index.json。 */
object EntryJsonParser {
    data class EntryMeta(
        val title: String,
        val ownerName: String,
        val durationMs: Long,
        val qualityLabel: String,
        val width: Int,
        val height: Int,
        val pageIndex: Int,
        val timeCreateStamp: Long,
        val partTitle: String = "",
    )

    /** 解析 entry.json；失败返回 null（该条目跳过）。 */
    fun parseEntry(text: String): EntryMeta? =
        try {
            val root = JSONObject(text)
            val page = root.optJSONObject("page_data")
            EntryMeta(
                title = root.optString("title", ""),
                ownerName = root.optString("owner_name", ""),
                durationMs = root.optLong("total_time_milli", 0L),
                qualityLabel = root.optString("quality_pithy_description", ""),
                width = page?.optInt("width", 0) ?: 0,
                height = page?.optInt("height", 0) ?: 0,
                pageIndex = page?.optInt("page", 1) ?: 1,
                timeCreateStamp = root.optLong("time_create_stamp", 0L),
                partTitle = page?.optNonNullString("part")?.trim().orEmpty(),
            )
        } catch (e: Exception) {
            null
        }

    private fun JSONObject.optNonNullString(name: String): String =
        if (isNull(name)) "" else optString(name, "")

    /**
     * 从 index.json 判断是否带 DRM（true = 不可播）。
     * 只有明确存在 DRM 字段才判定为不可播；解析失败按可播处理，交给播放阶段报错。
     */
    fun hasDrm(text: String): Boolean =
        try {
            val root = JSONObject(text)
            val video = root.optJSONArray("video")?.optJSONObject(0) ?: return false
            video.optString("widevinePssh").isNotEmpty() || video.optString("bilidrmUri").isNotEmpty()
        } catch (e: Exception) {
            false
        }
}
