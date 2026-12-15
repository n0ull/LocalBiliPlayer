package app.n0ull140.localbiliplayer.cache

import android.content.Context
import app.n0ull140.localbiliplayer.model.SimpleJsonReader
import app.n0ull140.localbiliplayer.model.VideoCollection
import java.io.File
import java.io.IOException

/**
 * 持久化合集有序清单到独立文件 collections.json，避免手动刷新缓存时被 scan_result.json 覆盖。
 * 不变量：同一个 aid 最多归属一个合集，后整合的合集覆盖旧归属。
 */
internal class CollectionStore internal constructor(private val file: File) {

    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

    @Synchronized
    fun load(): List<VideoCollection> = try {
        if (!file.exists()) emptyList() else decodeCollectionsJson(file.readText())
    } catch (_: IOException) {
        emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    @Synchronized
    fun upsert(collection: VideoCollection): List<VideoCollection> {
        val next = upsertVideoCollection(load(), collection)
        writeQuietly(next)
        return next
    }

    @Synchronized
    fun remove(collectionId: String): List<VideoCollection> {
        val next = load().filterNot { it.id == collectionId }
        writeQuietly(next)
        return next
    }

    @Synchronized
    fun clearAll(): List<VideoCollection> {
        try {
            if (file.exists()) file.delete()
        } catch (_: IOException) {
            // 删除失败时保留返回空列表
        }
        return emptyList()
    }

    private fun writeQuietly(collections: List<VideoCollection>) {
        try {
            file.parentFile?.mkdirs()
            file.writeText(encodeCollectionsJson(collections), Charsets.UTF_8)
        } catch (_: IOException) {
            // 写盘失败时本次会话仍可使用内存中的归组结果
        }
    }

    private companion object {
        const val FILE_NAME = "collections.json"
    }
}

/** 将新合集写入列表，保持同 aid 唯一归属（重新整合覆盖旧归属并移除被掏空的旧合集）。 */
internal fun upsertVideoCollection(
    existing: List<VideoCollection>,
    incoming: VideoCollection,
): List<VideoCollection> {
    val claimedAids = incoming.orderedAids.toHashSet()
    val result = mutableListOf<VideoCollection>()
    var replaced = false
    for (current in existing) {
        if (current.id == incoming.id) {
            if (!replaced) {
                result += incoming
                replaced = true
            }
            continue
        }
        val remainingAids = current.orderedAids.filterNot { it in claimedAids }
        if (remainingAids.isNotEmpty()) {
            result += current.copy(orderedAids = remainingAids)
        }
    }
    if (!replaced) {
        result += incoming
    }
    return result
}

internal fun encodeCollectionsJson(collections: List<VideoCollection>): String = buildString {
    append("{\"schemaVersion\":1,\"collections\":[")
    collections.forEachIndexed { index, col ->
        if (index > 0) append(',')
        append("{\"id\":")
        appendJsonString(col.id)
        append(",\"title\":")
        appendJsonString(col.title)
        append(",\"ownerName\":")
        appendJsonString(col.ownerName)
        append(",\"orderedAids\":[")
        col.orderedAids.forEachIndexed { aidIndex, aid ->
            if (aidIndex > 0) append(',')
            appendJsonString(aid)
        }
        append("]}")
    }
    append("]}")
}

internal fun decodeCollectionsJson(text: String): List<VideoCollection> {
    val root = try {
        SimpleJsonReader(text).parseDocument() as? Map<*, *>
    } catch (_: Exception) {
        null
    } ?: return emptyList()
    val items = root["collections"] as? List<*> ?: return emptyList()
    val result = mutableListOf<VideoCollection>()
    for (raw in items) {
        val map = raw as? Map<*, *> ?: continue
        val id = (map["id"] as? String)?.trim().orEmpty()
        if (id.isEmpty()) continue
        val title = (map["title"] as? String)?.trim().orEmpty().ifEmpty { "未命名合集" }
        val ownerName = (map["ownerName"] as? String)?.trim().orEmpty()
        val aids = (map["orderedAids"] as? List<*>)
            ?.mapNotNull { (it as? String)?.trim()?.takeIf(String::isNotEmpty) }
            ?.distinct()
            .orEmpty()
        if (aids.isEmpty()) continue
        result += VideoCollection(
            id = id,
            title = title,
            ownerName = ownerName,
            orderedAids = aids,
        )
    }
    return result
}

private fun StringBuilder.appendJsonString(value: String) {
    append('"')
    for (ch in value) {
        when (ch) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch.code < 0x20) {
                append("\\u%04x".format(ch.code))
            } else {
                append(ch)
            }
        }
    }
    append('"')
}
