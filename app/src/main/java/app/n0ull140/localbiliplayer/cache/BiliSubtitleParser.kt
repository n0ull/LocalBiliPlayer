package app.n0ull140.localbiliplayer.cache

import app.n0ull140.localbiliplayer.model.SimpleJsonReader
import app.n0ull140.localbiliplayer.model.SubtitleCue
import app.n0ull140.localbiliplayer.model.SubtitleTrack
import java.util.Locale
import kotlin.math.roundToLong

// 解析 B 站离线缓存 subtitles/*.subtitle（BCC JSON 格式）。
// 纯 Kotlin 实现（不依赖 Android org.json），可直接用于 JVM 单元测试。
object BiliSubtitleParser {

    fun parse(id: String, jsonText: String): SubtitleTrack? {
        val root = try {
            SimpleJsonReader(jsonText).parseDocument() as? Map<*, *> ?: return null
        } catch (_: IllegalArgumentException) {
            return null
        }

        val lang = (root["lang"] as? String)?.trim()?.ifEmpty { null }
        val isAi = (root["type"] as? String).equals("AIsubtitle", ignoreCase = true)
        val rawBody = root["body"] as? List<*> ?: return null

        val cues = rawBody.mapNotNull(::parseCue)
            .sortedWith(compareBy<SubtitleCue> { it.startMs }.thenBy { it.endMs })
        if (cues.isEmpty()) return null

        return SubtitleTrack(
            id = id,
            languageCode = lang,
            isAi = isAi,
            label = formatLabel(lang, isAi),
            cues = cues,
        )
    }

    /** 按默认偏好（人工中文 → 其他人工 → 中文 AI → 英语 AI → 其他）排序，并区分重名轨道。 */
    fun sortAndLabelTracks(tracks: List<SubtitleTrack>): List<SubtitleTrack> {
        if (tracks.isEmpty()) return emptyList()
        val sorted = tracks.sortedWith(
            compareBy<SubtitleTrack> { trackPriority(it) }
                .thenBy { it.label }
                .thenBy { it.id },
        )
        val totalByLabel = sorted.groupingBy { it.label }.eachCount()
        val seenByLabel = mutableMapOf<String, Int>()
        return sorted.map { track ->
            val count = totalByLabel[track.label] ?: 1
            if (count <= 1) {
                track
            } else {
                val index = (seenByLabel[track.label] ?: 0) + 1
                seenByLabel[track.label] = index
                track.copy(label = "${track.label} $index")
            }
        }
    }

    private fun parseCue(raw: Any?): SubtitleCue? {
        val obj = raw as? Map<*, *> ?: return null
        val fromSec = (obj["from"] as? Number)?.toDouble() ?: return null
        val toSec = (obj["to"] as? Number)?.toDouble() ?: return null
        if (!fromSec.isFinite() || !toSec.isFinite()) return null
        val text = (obj["content"] as? String)?.trim().orEmpty()
        if (text.isEmpty()) return null

        val startMs = (fromSec * 1000.0).roundToLong().coerceAtLeast(0L)
        val endMs = (toSec * 1000.0).roundToLong()
        if (endMs <= startMs) return null

        return SubtitleCue(startMs = startMs, endMs = endMs, text = text)
    }

    private fun trackPriority(track: SubtitleTrack): Int {
        val code = track.languageCode?.let(::normalizeLanguageTag)
        val isChinese = isChineseTag(code)
        return when {
            !track.isAi && isChinese -> 0
            !track.isAi -> 1
            isChinese -> 2
            isEnglishTag(code) -> 3
            else -> 4
        }
    }

    private fun formatLabel(languageCode: String?, isAi: Boolean): String {
        val base = if (languageCode == null) {
            "字幕"
        } else {
            val normalized = normalizeLanguageTag(languageCode)
            when {
                normalized in TRADITIONAL_CHINESE_CODES || normalized.startsWith("zh-hant-") -> "繁体中文"
                normalized == "zh" || normalized.startsWith("zh-") -> "中文"
                normalized == "en" || normalized.startsWith("en-") -> "英语"
                else -> COMMON_LANGUAGE_LABELS[normalized] ?: resolveDisplayLanguage(languageCode)
            }
        }
        return if (isAi) "$base（AI）" else base
    }

    private fun resolveDisplayLanguage(languageCode: String): String {
        val tag = languageCode.replace('_', '-')
        val locale = Locale.forLanguageTag(tag)
        val primary = locale.language
        if (primary.isEmpty()) return languageCode
        val display = locale.getDisplayLanguage(Locale.SIMPLIFIED_CHINESE).trim()
        val sameAsCode = display.equals(primary, ignoreCase = true) || display.equals(tag, ignoreCase = true)
        return if (display.isEmpty() || sameAsCode) languageCode else display
    }

    private fun normalizeLanguageTag(languageCode: String): String =
        languageCode.lowercase(Locale.ROOT).replace('_', '-')

    private fun isChineseTag(normalizedCode: String?): Boolean =
        normalizedCode == "zh" || normalizedCode?.startsWith("zh-") == true

    private fun isEnglishTag(normalizedCode: String?): Boolean =
        normalizedCode == "en" || normalizedCode?.startsWith("en-") == true

    private val TRADITIONAL_CHINESE_CODES = setOf("zh-tw", "zh-hk", "zh-mo", "zh-hant")
    private val COMMON_LANGUAGE_LABELS = mapOf(
        "ja" to "日语",
        "ko" to "韩语",
        "es" to "西班牙语",
        "pt" to "葡萄牙语",
        "ar" to "阿拉伯语",
        "id" to "印尼语",
        "th" to "泰语",
        "fr" to "法语",
        "de" to "德语",
        "ru" to "俄语",
    )
}
