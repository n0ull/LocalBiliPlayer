package app.n0ull140.localbiliplayer.cache

import app.n0ull140.localbiliplayer.model.SimpleJsonReader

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
            val root = SimpleJsonReader(text).parseDocument() as? Map<*, *> ?: return null
            val page = root["page_data"] as? Map<*, *>
            EntryMeta(
                title = (root["title"] as? String).orEmpty(),
                ownerName = (root["owner_name"] as? String).orEmpty(),
                durationMs = root["total_time_milli"].asLong(0L),
                qualityLabel = (root["quality_pithy_description"] as? String).orEmpty(),
                width = page?.get("width").asInt(0),
                height = page?.get("height").asInt(0),
                pageIndex = page?.get("page").asInt(1),
                timeCreateStamp = root["time_create_stamp"].asLong(0L),
                partTitle = (page?.get("part") as? String)?.trim().orEmpty(),
            )
        } catch (_: Exception) {
            null
        }

    /**
     * 从 index.json 判断是否带 DRM（true = 不可播）。
     * 只有明确存在非空 DRM 字段才判定为不可播；JSON `null` 或解析失败按可播处理，交给播放阶段报错。
     */
    fun hasDrm(text: String): Boolean =
        try {
            val root = SimpleJsonReader(text).parseDocument() as? Map<*, *> ?: return false
            val video = (root["video"] as? List<*>)?.firstOrNull() as? Map<*, *> ?: return false
            val widevinePssh = (video["widevinePssh"] as? String).orEmpty()
            val bilidrmUri = (video["bilidrmUri"] as? String).orEmpty()
            widevinePssh.isNotEmpty() || bilidrmUri.isNotEmpty()
        } catch (_: Exception) {
            false
        }

    private fun Any?.asLong(default: Long): Long = when (this) {
        is Long -> this
        is Int -> toLong()
        is Double -> if (isFinite()) toLong() else default
        is Number -> toLong()
        is String -> trim().toLongOrNull() ?: trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.toLong() ?: default
        else -> default
    }

    private fun Any?.asInt(default: Int): Int = when (this) {
        is Long -> toInt()
        is Int -> this
        is Double -> if (isFinite()) toInt() else default
        is Number -> toInt()
        is String -> trim().toIntOrNull() ?: trim().toDoubleOrNull()?.takeIf { it.isFinite() }?.toInt() ?: default
        else -> default
    }
}
