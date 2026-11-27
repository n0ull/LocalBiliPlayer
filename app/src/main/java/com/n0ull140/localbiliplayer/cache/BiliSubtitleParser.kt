package com.n0ull140.localbiliplayer.cache

import com.n0ull140.localbiliplayer.model.SubtitleCue
import com.n0ull140.localbiliplayer.model.SubtitleTrack
import java.util.Locale
import kotlin.math.roundToLong

// 解析 B 站离线缓存 subtitles/*.subtitle（BCC JSON 格式）。
// 纯 Kotlin 实现（不依赖 Android org.json），可直接用于 JVM 单元测试。
object BiliSubtitleParser {

    fun parse(id: String, jsonText: String): SubtitleTrack? {
        val root = try {
            JsonReader(jsonText).parseDocument() as? Map<*, *> ?: return null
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

// 轻量 RFC-8259 JSON 读取器，仅用于本地只读解析 B 站 BCC 字幕文件。
private class JsonReader(private val input: String) {
    private var pos = 0
    private var depth = 0

    fun parseDocument(): Any? {
        skipWhitespace()
        val value = readValue()
        skipWhitespace()
        if (pos != input.length) {
            throw IllegalArgumentException("Unexpected trailing content at index $pos")
        }
        return value
    }

    private fun readValue(): Any? {
        skipWhitespace()
        if (pos >= input.length) throw IllegalArgumentException("Unexpected end of JSON")
        return when (val ch = input[pos]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> readString()
            't', 'f' -> readBoolean()
            'n' -> readNull()
            '-', in '0'..'9' -> readNumber()
            else -> throw IllegalArgumentException("Unexpected character '$ch' at index $pos")
        }
    }

    private fun readObject(): Map<String, Any?> {
        enterContainer()
        return try {
            readObjectBody()
        } finally {
            depth--
        }
    }

    private fun readObjectBody(): Map<String, Any?> {
        pos++
        skipWhitespace()
        val map = linkedMapOf<String, Any?>()
        if (pos < input.length && input[pos] == '}') {
            pos++
            return map
        }
        while (true) {
            skipWhitespace()
            if (pos >= input.length || input[pos] != '"') {
                throw IllegalArgumentException("Expected string key at index $pos")
            }
            val key = readString()
            skipWhitespace()
            if (pos >= input.length || input[pos] != ':') {
                throw IllegalArgumentException("Expected ':' at index $pos")
            }
            pos++
            map[key] = readValue()
            skipWhitespace()
            if (pos >= input.length) throw IllegalArgumentException("Unterminated object")
            when (input[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return map
                }
                else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos")
            }
        }
    }

    private fun readArray(): List<Any?> {
        enterContainer()
        return try {
            readArrayBody()
        } finally {
            depth--
        }
    }

    private fun readArrayBody(): List<Any?> {
        pos++
        skipWhitespace()
        val list = mutableListOf<Any?>()
        if (pos < input.length && input[pos] == ']') {
            pos++
            return list
        }
        while (true) {
            list += readValue()
            skipWhitespace()
            if (pos >= input.length) throw IllegalArgumentException("Unterminated array")
            when (input[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return list
                }
                else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos")
            }
        }
    }

    private fun enterContainer() {
        if (++depth > MAX_NESTING_DEPTH) {
            throw IllegalArgumentException("JSON nesting depth exceeds $MAX_NESTING_DEPTH")
        }
    }

    private fun readString(): String {
        pos++
        val sb = StringBuilder()
        while (pos < input.length) {
            val ch = input[pos++]
            when (ch) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= input.length) throw IllegalArgumentException("Unterminated escape")
                    when (val esc = input[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append(0x08.toChar())
                        'f' -> sb.append(0x0C.toChar())
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > input.length) {
                                throw IllegalArgumentException("Incomplete unicode escape at $pos")
                            }
                            val hex = input.substring(pos, pos + 4)
                            if (!hex.all(::isHexDigit)) {
                                throw IllegalArgumentException("Invalid unicode escape: $hex")
                            }
                            sb.append(hex.toInt(16).toChar())
                            pos += 4
                        }
                        else -> throw IllegalArgumentException("Invalid escape at index $pos")
                    }
                }
                else -> {
                    if (ch.code < 0x20) {
                        throw IllegalArgumentException("Unescaped control character at index $pos")
                    }
                    sb.append(ch)
                }
            }
        }
        throw IllegalArgumentException("Unterminated string")
    }

    private fun readNumber(): Number {
        val start = pos
        if (input[pos] == '-') pos++
        if (pos >= input.length) throw IllegalArgumentException("Invalid number at $start")
        if (input[pos] == '0') {
            pos++
        } else if (input[pos] in '1'..'9') {
            while (pos < input.length && input[pos] in '0'..'9') pos++
        } else {
            throw IllegalArgumentException("Invalid number at $start")
        }

        if (pos < input.length && input[pos] == '.') {
            pos++
            if (pos >= input.length || input[pos] !in '0'..'9') {
                throw IllegalArgumentException("Invalid fraction at $pos")
            }
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }

        if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
            pos++
            if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos++
            if (pos >= input.length || input[pos] !in '0'..'9') {
                throw IllegalArgumentException("Invalid exponent at $pos")
            }
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }

        val raw = input.substring(start, pos)
        return raw.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid number: $raw")
    }

    private fun readBoolean(): Boolean = when {
        input.startsWith("true", pos) -> {
            pos += 4
            true
        }
        input.startsWith("false", pos) -> {
            pos += 5
            false
        }
        else -> throw IllegalArgumentException("Invalid boolean at index $pos")
    }

    private fun readNull(): Any? {
        if (input.startsWith("null", pos)) {
            pos += 4
            return null
        }
        throw IllegalArgumentException("Invalid null at index $pos")
    }

    private fun isHexDigit(ch: Char): Boolean =
        ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'

    private fun skipWhitespace() {
        while (pos < input.length && input[pos] in WHITESPACE) pos++
    }

    private companion object {
        const val MAX_NESTING_DEPTH = 32
        val WHITESPACE = charArrayOf(' ', '\t', '\r', '\n')
    }
}
