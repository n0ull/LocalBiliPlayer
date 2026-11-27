package app.n0ull140.localbiliplayer.player

import android.content.Context
import app.n0ull140.localbiliplayer.model.SubtitleAppearance
import app.n0ull140.localbiliplayer.model.SubtitlePosition
import app.n0ull140.localbiliplayer.model.SubtitleStyleDefaults
import app.n0ull140.localbiliplayer.model.SubtitleStyleProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** 当前可用的全部字幕样式方案及激活项。 */
data class SubtitleStyleState(
    val profiles: List<SubtitleStyleProfile>,
    val activeProfileId: String,
) {
    val activeProfile: SubtitleStyleProfile
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: SubtitleStyleDefaults.Default
}

internal data class SubtitleStyleDiskData(
    val activeProfileId: String,
    val customProfiles: List<SubtitleStyleProfile>,
)

/**
 * 字幕样式配置存储：内置预设只读由代码提供，仅将激活方案 ID 与用户自定义方案
 * 原子写入 App 私有 `subtitle_styles.json`（文件读写均在独立后台单线程执行）。
 */
class SubtitleStyleStore internal constructor(
    private val readRaw: () -> String?,
    private val writeRaw: (String) -> Unit,
    private val idGenerator: () -> String = { "custom_${UUID.randomUUID()}" },
    asyncLoad: Boolean = false,
) {
    constructor(context: Context) : this(
        readRaw = {
            try {
                val file = File(context.filesDir, FILE_NAME)
                if (file.exists()) file.readText() else null
            } catch (_: IOException) {
                null
            }
        },
        writeRaw = { payload ->
            DISK_IO_EXECUTOR.execute {
                writeDiskPayload(context, payload)
            }
        },
        asyncLoad = true,
    )

    private val lock = Any()
    private var hasMutated = false
    private val _state = MutableStateFlow(
        if (asyncLoad) {
            SubtitleStyleState(
                profiles = SubtitleStyleDefaults.BuiltInProfiles,
                activeProfileId = SubtitleStyleDefaults.DEFAULT_ID,
            )
        } else {
            buildState(decodeSubtitleStyleData(readRaw()))
        },
    )
    val state: StateFlow<SubtitleStyleState> = _state.asStateFlow()

    init {
        if (asyncLoad) {
            DISK_IO_EXECUTOR.execute {
                applyLoadedData(decodeSubtitleStyleData(readRaw()))
            }
        }
    }

    internal fun applyLoadedData(data: SubtitleStyleDiskData) {
        synchronized(lock) {
            if (!hasMutated) {
                _state.value = buildState(data)
                return
            }
            val current = _state.value
            val existingIds = current.profiles.mapTo(hashSetOf()) { it.id }
            val existingNames = current.profiles.mapTo(hashSetOf()) {
                it.name.lowercase(Locale.ROOT)
            }
            val extraCustom = data.customProfiles.filter { loaded ->
                loaded.id !in existingIds &&
                    loaded.name.lowercase(Locale.ROOT) !in existingNames
            }
            if (extraCustom.isEmpty()) return
            val merged = SubtitleStyleState(
                profiles = SubtitleStyleDefaults.BuiltInProfiles +
                    current.profiles.filterNot { it.builtIn } +
                    extraCustom,
                activeProfileId = current.activeProfileId,
            )
            _state.value = merged
            persist(merged)
        }
    }

    fun isNameDuplicate(name: String, excludeProfileId: String? = null): Boolean {
        val cleanName = SubtitleStyleDefaults.sanitizeName(name)
        if (cleanName.isEmpty()) return false
        synchronized(lock) {
            return hasDuplicateNameLocked(_state.value.profiles, cleanName, excludeProfileId)
        }
    }

    fun suggestUniqueCopyName(baseName: String): String {
        synchronized(lock) {
            val profiles = _state.value.profiles
            val first = SubtitleStyleDefaults.formatCopyName(baseName, " 副本")
            if (!hasDuplicateNameLocked(profiles, first, excludeProfileId = null)) {
                return first
            }
            var index = 2
            while (true) {
                val candidate = SubtitleStyleDefaults.formatCopyName(baseName, " 副本 $index")
                if (!hasDuplicateNameLocked(profiles, candidate, excludeProfileId = null)) {
                    return candidate
                }
                index++
            }
        }
    }

    fun selectProfile(profileId: String) {
        synchronized(lock) {
            val current = _state.value
            if (current.profiles.none { it.id == profileId }) return
            if (current.activeProfileId == profileId) return
            hasMutated = true
            val next = current.copy(activeProfileId = profileId)
            _state.value = next
            persist(next)
        }
    }

    fun createProfile(
        name: String,
        base: SubtitleStyleProfile = _state.value.activeProfile,
    ): SubtitleStyleProfile? {
        val cleanName = SubtitleStyleDefaults.sanitizeName(name)
        if (cleanName.isEmpty()) return null
        synchronized(lock) {
            val current = _state.value
            if (hasDuplicateNameLocked(current.profiles, cleanName, excludeProfileId = null)) {
                return null
            }
            val id = idGenerator().trim()
            if (id.isEmpty() || current.profiles.any { it.id == id }) return null
            hasMutated = true
            val profile = SubtitleStyleProfile(
                id = id,
                name = cleanName,
                fontSizeSp = SubtitleStyleDefaults.sanitizeFontSize(base.fontSizeSp),
                appearance = base.appearance,
                position = base.position,
                builtIn = false,
            )
            val next = SubtitleStyleState(
                profiles = current.profiles + profile,
                activeProfileId = profile.id,
            )
            _state.value = next
            persist(next)
            return profile
        }
    }

    fun updateProfile(
        profileId: String,
        name: String? = null,
        fontSizeSp: Int? = null,
        appearance: SubtitleAppearance? = null,
        position: SubtitlePosition? = null,
    ): Boolean {
        val cleanName = name?.let(SubtitleStyleDefaults::sanitizeName)
        if (name != null && cleanName.isNullOrEmpty()) return false
        synchronized(lock) {
            val current = _state.value
            val index = current.profiles.indexOfFirst { it.id == profileId && !it.builtIn }
            if (index < 0) return false
            if (cleanName != null && hasDuplicateNameLocked(current.profiles, cleanName, excludeProfileId = profileId)) {
                return false
            }
            hasMutated = true
            val target = current.profiles[index]
            val updated = target.copy(
                name = cleanName ?: target.name,
                fontSizeSp = fontSizeSp?.let(SubtitleStyleDefaults::sanitizeFontSize) ?: target.fontSizeSp,
                appearance = appearance ?: target.appearance,
                position = position ?: target.position,
                builtIn = false,
            )
            val updatedProfiles = current.profiles.toMutableList().apply { set(index, updated) }
            val next = current.copy(profiles = updatedProfiles)
            _state.value = next
            persist(next)
            return true
        }
    }

    fun deleteProfile(profileId: String): Boolean {
        synchronized(lock) {
            val current = _state.value
            val target = current.profiles.firstOrNull { it.id == profileId && !it.builtIn } ?: return false
            hasMutated = true
            val remaining = current.profiles.filterNot { it.id == target.id }
            val nextActiveId = if (current.activeProfileId == target.id) {
                SubtitleStyleDefaults.DEFAULT_ID
            } else {
                current.activeProfileId
            }
            val next = SubtitleStyleState(profiles = remaining, activeProfileId = nextActiveId)
            _state.value = next
            persist(next)
            return true
        }
    }

    private fun hasDuplicateNameLocked(
        profiles: List<SubtitleStyleProfile>,
        cleanName: String,
        excludeProfileId: String?,
    ): Boolean = profiles.any { it.id != excludeProfileId && it.name.equals(cleanName, ignoreCase = true) }

    private fun buildState(data: SubtitleStyleDiskData): SubtitleStyleState {
        val allProfiles = SubtitleStyleDefaults.BuiltInProfiles + data.customProfiles
        val validActiveId = data.activeProfileId.takeIf { id -> allProfiles.any { it.id == id } }
            ?: SubtitleStyleDefaults.DEFAULT_ID
        return SubtitleStyleState(profiles = allProfiles, activeProfileId = validActiveId)
    }

    private fun persist(state: SubtitleStyleState) {
        val custom = state.profiles.filterNot { it.builtIn }
        writeRaw(encodeSubtitleStyleData(SubtitleStyleDiskData(state.activeProfileId, custom)))
    }

    private companion object {
        const val FILE_NAME = "subtitle_styles.json"
        val DISK_IO_EXECUTOR: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "subtitle-style-io").apply { isDaemon = true }
        }

        fun writeDiskPayload(context: Context, payload: String) {
            try {
                val target = File(context.filesDir, FILE_NAME)
                target.parentFile?.mkdirs()
                val temp = File(context.filesDir, "$FILE_NAME.tmp")
                temp.writeText(payload)
                if (!temp.renameTo(target)) {
                    target.writeText(payload)
                    temp.delete()
                }
            } catch (_: IOException) {
                // 存储失败不阻塞播放与 UI 状态更新
            }
        }
    }
}

internal fun encodeSubtitleStyleData(data: SubtitleStyleDiskData): String = buildString {
    append("{\"schemaVersion\":1,")
    append("\"activeProfileId\":")
    appendJsonString(data.activeProfileId)
    append(",\"customProfiles\":[")
    data.customProfiles.forEachIndexed { index, profile ->
        if (index > 0) append(',')
        append("{\"id\":")
        appendJsonString(profile.id)
        append(",\"name\":")
        appendJsonString(profile.name)
        append(",\"fontSizeSp\":")
        append(SubtitleStyleDefaults.sanitizeFontSize(profile.fontSizeSp))
        append(",\"appearance\":")
        appendJsonString(profile.appearance.name)
        append(",\"position\":")
        appendJsonString(profile.position.name)
        append('}')
    }
    append("]}")
}

internal fun decodeSubtitleStyleData(rawJson: String?): SubtitleStyleDiskData {
    val fallback = SubtitleStyleDiskData(
        activeProfileId = SubtitleStyleDefaults.DEFAULT_ID,
        customProfiles = emptyList(),
    )
    if (rawJson.isNullOrBlank()) return fallback
    val root = try {
        StyleJsonReader(rawJson).parseDocument() as? Map<*, *> ?: return fallback
    } catch (_: IllegalArgumentException) {
        return fallback
    }

    val builtInIds = SubtitleStyleDefaults.BuiltInProfiles.mapTo(hashSetOf()) { it.id }
    val seenCustomIds = hashSetOf<String>()
    val customProfiles = (root["customProfiles"] as? List<*>).orEmpty().mapNotNull { item ->
        val obj = item as? Map<*, *> ?: return@mapNotNull null
        val id = (obj["id"] as? String)?.trim()?.ifEmpty { null } ?: return@mapNotNull null
        if (id in builtInIds || !seenCustomIds.add(id)) return@mapNotNull null
        val name = SubtitleStyleDefaults.sanitizeName(obj["name"] as? String ?: "")
        if (name.isEmpty()) return@mapNotNull null

        val rawSize = (obj["fontSizeSp"] as? Number)?.toDouble()
        val fontSizeSp = if (rawSize != null && rawSize.isFinite()) {
            SubtitleStyleDefaults.sanitizeFontSize(rawSize.roundToInt())
        } else {
            SubtitleStyleDefaults.Default.fontSizeSp
        }
        val appearanceName = obj["appearance"] as? String
        val appearance = SubtitleAppearance.entries.firstOrNull { it.name == appearanceName }
            ?: SubtitleAppearance.TranslucentBlack
        val positionName = obj["position"] as? String
        val position = SubtitlePosition.entries.firstOrNull { it.name == positionName }
            ?: SubtitlePosition.Standard

        SubtitleStyleProfile(
            id = id,
            name = name,
            fontSizeSp = fontSizeSp,
            appearance = appearance,
            position = position,
            builtIn = false,
        )
    }

    val rawActiveId = (root["activeProfileId"] as? String)?.trim()?.ifEmpty { null }
    val validIds = builtInIds + seenCustomIds
    val activeProfileId = rawActiveId?.takeIf { it in validIds } ?: SubtitleStyleDefaults.DEFAULT_ID
    return SubtitleStyleDiskData(activeProfileId = activeProfileId, customProfiles = customProfiles)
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
                append("\\u")
                append(ch.code.toString(16).padStart(4, '0'))
            } else {
                append(ch)
            }
        }
    }
    append('"')
}

// 轻量 RFC-8259 JSON 读取器，供纯 JVM 单元测试与字幕样式本地配置使用。
private class StyleJsonReader(private val input: String) {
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
        if (depth >= MAX_NESTING_DEPTH) {
            throw IllegalArgumentException("JSON nesting depth exceeds $MAX_NESTING_DEPTH")
        }
        depth++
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
        if (depth >= MAX_NESTING_DEPTH) {
            throw IllegalArgumentException("JSON nesting depth exceeds $MAX_NESTING_DEPTH")
        }
        depth++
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

    private fun readString(): String {
        pos++
        val sb = StringBuilder()
        while (pos < input.length) {
            when (val ch = input[pos++]) {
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
        const val MAX_NESTING_DEPTH = 16
        val WHITESPACE = charArrayOf(' ', '\t', '\r', '\n')
    }
}
