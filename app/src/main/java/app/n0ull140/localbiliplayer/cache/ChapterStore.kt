package app.n0ull140.localbiliplayer.cache

import android.content.Context
import app.n0ull140.localbiliplayer.model.SimpleJsonReader
import app.n0ull140.localbiliplayer.model.VideoChapter
import java.io.File
import java.io.IOException

/**
 * 持久化视频官方章节到独立文件 chapters.json（按 `${aid}_${cid}` 索引），
 * 避免手动刷新缓存时被 scan_result.json 覆盖，之后可完全离线展示。
 */
internal class ChapterStore internal constructor(private val file: File) {

    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

    @Synchronized
    fun load(aid: String, cid: String): List<VideoChapter> =
        readAll()[chapterVideoKey(aid, cid)].orEmpty()

    @Synchronized
    fun save(aid: String, cid: String, chapters: List<VideoChapter>): List<VideoChapter> {
        val key = chapterVideoKey(aid, cid)
        val all = readAll().toMutableMap()
        if (chapters.isEmpty()) {
            all.remove(key)
        } else {
            all[key] = chapters
        }
        writeQuietly(all)
        return chapters
    }

    @Synchronized
    fun remove(aid: String, cid: String) {
        val key = chapterVideoKey(aid, cid)
        val all = readAll().toMutableMap()
        if (all.remove(key) != null) {
            writeQuietly(all)
        }
    }

    private fun readAll(): Map<String, List<VideoChapter>> = try {
        if (!file.exists()) emptyMap() else decodeChaptersJson(file.readText())
    } catch (_: IOException) {
        emptyMap()
    } catch (_: Exception) {
        emptyMap()
    }

    private fun writeQuietly(entries: Map<String, List<VideoChapter>>) {
        try {
            if (entries.isEmpty()) {
                if (file.exists()) file.delete()
                return
            }
            file.parentFile?.mkdirs()
            file.writeText(encodeChaptersJson(entries), Charsets.UTF_8)
        } catch (_: IOException) {
            // 写盘失败时本次播放会话仍可使用内存中的章节列表
        }
    }

    private companion object {
        const val FILE_NAME = "chapters.json"
    }
}

internal fun chapterVideoKey(aid: String, cid: String): String = "${aid}_$cid"

internal fun encodeChaptersJson(entries: Map<String, List<VideoChapter>>): String = buildString {
    append("{\"schemaVersion\":1,\"videos\":{")
    var firstVideo = true
    for ((videoKey, chapters) in entries) {
        if (chapters.isEmpty()) continue
        if (!firstVideo) append(',')
        firstVideo = false
        appendJsonString(videoKey)
        append(":[")
        chapters.forEachIndexed { index, chapter ->
            if (index > 0) append(',')
            append("{\"startMs\":")
            append(chapter.startMs)
            append(",\"endMs\":")
            append(chapter.endMs)
            append(",\"title\":")
            appendJsonString(chapter.title)
            append('}')
        }
        append(']')
    }
    append("}}")
}

internal fun decodeChaptersJson(text: String): Map<String, List<VideoChapter>> {
    val root = try {
        SimpleJsonReader(text).parseDocument() as? Map<*, *>
    } catch (_: Exception) {
        null
    } ?: return emptyMap()
    val videos = root["videos"] as? Map<*, *> ?: return emptyMap()
    val result = linkedMapOf<String, List<VideoChapter>>()
    for ((rawKey, rawChapters) in videos) {
        val videoKey = (rawKey as? String)?.trim().orEmpty()
        if (videoKey.isEmpty()) continue
        val list = rawChapters as? List<*> ?: continue
        val parsed = buildList {
            for (item in list) {
                val map = item as? Map<*, *> ?: continue
                val startMs = map["startMs"].asLongOrNull() ?: continue
                val endMs = map["endMs"].asLongOrNull() ?: startMs
                val title = (map["title"] as? String)?.trim().orEmpty()
                if (startMs < 0L || endMs < startMs || title.isEmpty()) continue
                add(VideoChapter(startMs = startMs, endMs = endMs, title = title))
            }
        }.sortedWith(compareBy(VideoChapter::startMs).thenBy(VideoChapter::endMs))
        if (parsed.isNotEmpty()) {
            result[videoKey] = parsed
        }
    }
    return result
}

private fun Any?.asLongOrNull(): Long? = when (this) {
    is Long -> this
    is Int -> toLong()
    is Number -> toLong()
    is String -> trim().toLongOrNull()
    else -> null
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
