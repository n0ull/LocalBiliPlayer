package app.n0ull140.localbiliplayer.player

import android.content.Context
import app.n0ull140.localbiliplayer.model.SimpleJsonReader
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
import java.util.concurrent.Executor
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
    ioExecutor: Executor = DISK_IO_EXECUTOR,
) {
    internal constructor(
        storageFile: File,
        idGenerator: () -> String = { "custom_${UUID.randomUUID()}" },
        ioExecutor: Executor = DISK_IO_EXECUTOR,
    ) : this(
        readRaw = { readSubtitleStyleFile(storageFile) },
        writeRaw = { payload ->
            ioExecutor.execute {
                writeSubtitleStyleFile(storageFile, payload)
            }
        },
        idGenerator = idGenerator,
        asyncLoad = true,
        ioExecutor = ioExecutor,
    )

    constructor(context: Context) : this(File(context.filesDir, FILE_NAME))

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
            ioExecutor.execute {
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

        fun readSubtitleStyleFile(target: File): String? = try {
            if (target.exists()) target.readText() else null
        } catch (_: IOException) {
            null
        }

        fun writeSubtitleStyleFile(target: File, payload: String) {
            try {
                target.parentFile?.mkdirs()
                val temp = File("${target.path}.tmp")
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
        SimpleJsonReader(rawJson, maxNestingDepth = 16).parseDocument() as? Map<*, *> ?: return fallback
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
