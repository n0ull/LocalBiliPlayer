package app.n0ull140.localbiliplayer.cache

import app.n0ull140.localbiliplayer.model.SimpleJsonReader
import app.n0ull140.localbiliplayer.model.VideoCollection
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** 查询 B 站视频所属合集的结果。 */
internal sealed interface CollectionFetchResult {
    data class Found(val collection: VideoCollection) : CollectionFetchResult

    data object NotInCollection : CollectionFetchResult

    data class Failed(val message: String) : CollectionFetchResult
}

/**
 * 调用 B 站公开视频详情接口 `/x/web-interface/view?aid=<aid>` 拉取 `ugc_season` 有序合集清单。
 * 仅在用户手动触发整合/更新合集时单次调用，不自动批量扫描。
 */
internal object BiliCollectionClient {
    private const val VIEW_API_BASE = "https://api.bilibili.com/x/web-interface/view?aid="
    private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Mobile Safari/537.36"
    private const val REFERER = "https://www.bilibili.com/"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000

    fun fetchCollectionByAid(aid: String): CollectionFetchResult {
        val cleanAid = aid.trim()
        if (cleanAid.isEmpty() || !cleanAid.all(Char::isDigit)) {
            return CollectionFetchResult.Failed("无效的视频编号：$aid")
        }
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL("$VIEW_API_BASE$cleanAid").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Referer", REFERER)
                setRequestProperty("Accept", "application/json")
            }
            val statusCode = connection.responseCode
            if (statusCode == 412) {
                return CollectionFetchResult.Failed("B 站接口限流（412），请关闭代理或稍后重试")
            }
            if (statusCode != HttpURLConnection.HTTP_OK) {
                return CollectionFetchResult.Failed("请求失败（HTTP $statusCode）")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseBiliCollectionResponse(body)
        } catch (_: IOException) {
            CollectionFetchResult.Failed("网络连接失败，请检查网络后重试")
        } catch (_: SecurityException) {
            CollectionFetchResult.Failed("缺少网络访问权限")
        } finally {
            connection?.disconnect()
        }
    }
}

/** 解析 `/x/web-interface/view` 响应 JSON 中的 `data.ugc_season` 合集结构。 */
internal fun parseBiliCollectionResponse(jsonText: String): CollectionFetchResult {
    val root = try {
        SimpleJsonReader(jsonText).parseDocument() as? Map<*, *>
    } catch (_: Exception) {
        null
    } ?: return CollectionFetchResult.Failed("合集响应格式异常")

    val code = root["code"].asLongOrNull() ?: return CollectionFetchResult.Failed("合集响应缺少状态码")
    if (code != 0L) {
        val message = when (code) {
            -404L, 62002L -> "视频已失效或不可访问"
            -412L -> "B 站接口限流（412），请关闭代理或稍后重试"
            else -> {
                val rawMessage = (root["message"] as? String)?.trim().orEmpty()
                if (rawMessage.isNotEmpty()) "获取失败：$rawMessage" else "获取失败（code=$code）"
            }
        }
        return CollectionFetchResult.Failed(message)
    }

    val data = root["data"] as? Map<*, *> ?: return CollectionFetchResult.NotInCollection
    val season = data["ugc_season"] as? Map<*, *> ?: return CollectionFetchResult.NotInCollection
    val seasonId = season["id"].asIdString() ?: return CollectionFetchResult.Failed("合集缺少有效 ID")
    val seasonTitle = (season["title"] as? String)?.trim().orEmpty().ifEmpty { "未命名合集" }
    val ownerName = ((data["owner"] as? Map<*, *>)?.get("name") as? String)?.trim().orEmpty()

    val sections = season["sections"] as? List<*> ?: return CollectionFetchResult.NotInCollection
    val orderedAids = linkedSetOf<String>()
    for (section in sections) {
        val episodes = (section as? Map<*, *>)?.get("episodes") as? List<*> ?: continue
        for (episode in episodes) {
            val epMap = episode as? Map<*, *> ?: continue
            val epAid = epMap["aid"].asIdString() ?: continue
            orderedAids += epAid
        }
    }
    if (orderedAids.isEmpty()) return CollectionFetchResult.NotInCollection

    return CollectionFetchResult.Found(
        VideoCollection(
            id = seasonId,
            title = seasonTitle,
            ownerName = ownerName,
            orderedAids = orderedAids.toList(),
        ),
    )
}

private fun Any?.asLongOrNull(): Long? = when (this) {
    is Long -> this
    is Int -> toLong()
    is Number -> toLong()
    is String -> trim().toLongOrNull()
    else -> null
}

private fun Any?.asIdString(): String? = when (this) {
    is Long -> takeIf { it > 0L }?.toString()
    is Int -> takeIf { it > 0 }?.toString()
    is Number -> toLong().takeIf { it > 0L }?.toString()
    is String -> trim().takeIf { it.isNotEmpty() && it != "0" }
    else -> null
}
