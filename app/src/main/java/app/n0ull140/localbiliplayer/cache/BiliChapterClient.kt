package app.n0ull140.localbiliplayer.cache

import app.n0ull140.localbiliplayer.model.SimpleJsonReader
import app.n0ull140.localbiliplayer.model.VideoChapter
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** 查询 B 站视频官方章节（view_points）的结果。 */
internal sealed interface ChapterFetchResult {
    data class Found(val chapters: List<VideoChapter>) : ChapterFetchResult

    data object NoChapters : ChapterFetchResult

    data class Failed(val message: String) : ChapterFetchResult
}

/**
 * 调用 B 站公开播放器接口 `/x/player/v2?aid=<aid>&cid=<cid>` 拉取 `view_points` 官方章节。
 * 仅在用户于播放页手动触发拉取/更新章节时单次调用，不自动联网，也不保存任何隐私字段。
 */
internal object BiliChapterClient {
    private const val PLAYER_API_BASE = "https://api.bilibili.com/x/player/v2"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Mobile Safari/537.36"
    private const val REFERER = "https://www.bilibili.com/"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000

    fun fetchChapters(aid: String, cid: String): ChapterFetchResult {
        val cleanAid = aid.trim()
        if (cleanAid.isEmpty() || !cleanAid.all(Char::isDigit)) {
            return ChapterFetchResult.Failed("无效的视频编号：$aid")
        }
        val cleanCid = normalizeNumericCid(cid)
            ?: return ChapterFetchResult.Failed("无效的分 P 编号：$cid")
        var connection: HttpURLConnection? = null
        return try {
            val endpoint = "$PLAYER_API_BASE?aid=$cleanAid&cid=$cleanCid"
            connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Referer", REFERER)
                setRequestProperty("Accept", "application/json")
            }
            val statusCode = connection.responseCode
            if (statusCode == 412) {
                return ChapterFetchResult.Failed("B 站接口限流（412），请关闭代理或稍后重试")
            }
            if (statusCode != HttpURLConnection.HTTP_OK) {
                return ChapterFetchResult.Failed("请求失败（HTTP $statusCode）")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseBiliChapterResponse(body)
        } catch (_: IOException) {
            ChapterFetchResult.Failed("网络连接失败，请检查网络后重试")
        } catch (_: SecurityException) {
            ChapterFetchResult.Failed("缺少网络访问权限")
        } finally {
            connection?.disconnect()
        }
    }
}

/** 将本地缓存目录名 `c_<cid>` 或纯数字字符串规范化为接口所需的纯数字 `cid`。 */
internal fun normalizeNumericCid(rawCid: String): String? {
    val trimmed = rawCid.trim()
    val numeric = if (trimmed.startsWith("c_", ignoreCase = true)) trimmed.drop(2) else trimmed
    return numeric.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
}

/** 解析 `/x/player/v2`（或 `/x/player/wbi/v2`）响应中的官方时间线章节（`type == 2`）。 */
internal fun parseBiliChapterResponse(jsonText: String): ChapterFetchResult {
    val root = try {
        SimpleJsonReader(jsonText).parseDocument() as? Map<*, *>
    } catch (_: Exception) {
        null
    } ?: return ChapterFetchResult.Failed("章节响应格式异常")

    val code = root["code"].asLongOrNull() ?: return ChapterFetchResult.Failed("章节响应缺少状态码")
    if (code != 0L) {
        val message = when (code) {
            -404L, 62002L -> "视频已失效或不可访问"
            -412L -> "B 站接口限流（412），请关闭代理或稍后重试"
            else -> {
                val rawMessage = (root["message"] as? String)?.trim().orEmpty()
                if (rawMessage.isNotEmpty()) "获取失败：$rawMessage" else "获取失败（code=$code）"
            }
        }
        return ChapterFetchResult.Failed(message)
    }

    val data = root["data"] as? Map<*, *> ?: return ChapterFetchResult.NoChapters
    val viewPoints = data["view_points"] as? List<*> ?: return ChapterFetchResult.NoChapters
    val chapters = buildList {
        for (raw in viewPoints) {
            val point = raw as? Map<*, *> ?: continue
            if (point["type"].asLongOrNull() != OFFICIAL_CHAPTER_TYPE) continue
            val fromSec = point["from"].asLongOrNull() ?: continue
            val toSec = point["to"].asLongOrNull() ?: fromSec
            val title = (point["content"] as? String)?.trim().orEmpty()
            if (fromSec < 0L || toSec < fromSec || title.isEmpty()) continue
            add(
                VideoChapter(
                    startMs = fromSec * 1_000L,
                    endMs = toSec * 1_000L,
                    title = title,
                ),
            )
        }
    }
        .sortedWith(compareBy(VideoChapter::startMs).thenBy(VideoChapter::endMs))
        .distinctBy { it.startMs to it.title }

    return if (chapters.isEmpty()) {
        ChapterFetchResult.NoChapters
    } else {
        ChapterFetchResult.Found(chapters)
    }
}

private const val OFFICIAL_CHAPTER_TYPE = 2L

private fun Any?.asLongOrNull(): Long? = when (this) {
    is Long -> this
    is Int -> toLong()
    is Number -> toLong()
    is String -> trim().toLongOrNull()
    else -> null
}
