package app.n0ull140.localbiliplayer.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class LibraryLabelMode(val label: String) {
    Quality("画质"),
    FileSize("文件大小"),
    ;

    // 只在比较占用空间时临时显示大小，退出大小排序后继续使用原偏好。
    internal fun forSort(sort: LibrarySort): LibraryLabelMode = when (sort) {
        LibrarySort.SMALLEST_FIRST, LibrarySort.LARGEST_FIRST -> FileSize
        else -> this
    }

    internal fun groupLabel(group: VideoGroup): String? = when (this) {
        Quality -> group.qualityLabel.ifBlank { null }
        FileSize -> group.sizeText
    }

    internal fun partLabel(part: VideoItem): String? = when (this) {
        Quality -> null
        FileSize -> part.sizeBytes.takeIf { it > 0L }?.let(::formatFileSize)
    }
}

class AppearanceSettings internal constructor(
    readRaw: (key: String) -> String?,
    private val writeRaw: (key: String, value: String) -> Unit,
    private val migrateLegacyTheme: () -> String? = { null },
) {
    private constructor(
        prefs: SharedPreferences,
        legacyPrefs: SharedPreferences,
    ) : this(
        readRaw = { key -> prefs.getString(key, null) },
        writeRaw = { key, value -> prefs.edit { putString(key, value) } },
        migrateLegacyTheme = {
            // COMPAT(迁移完成后删除): 已发布版本的 theme/themeMode 深色模式偏好。
            val oldMode = legacyPrefs.getString(KEY_THEME_MODE, null)
            if (oldMode != null) {
                if (!prefs.contains(KEY_THEME_MODE)) {
                    prefs.edit { putString(KEY_THEME_MODE, oldMode) }
                }
                legacyPrefs.edit { remove(KEY_THEME_MODE) }
            }
            oldMode
        },
    )

    constructor(context: Context) : this(
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        legacyPrefs = context.getSharedPreferences(LEGACY_PREFS_NAME, Context.MODE_PRIVATE),
    )

    private val legacyThemeMode = migrateLegacyTheme()
    private val _themeMode = MutableStateFlow(parseThemeMode(readRaw(KEY_THEME_MODE) ?: legacyThemeMode))
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _libraryLabelMode = MutableStateFlow(parseLibraryLabelMode(readRaw(KEY_LIBRARY_LABEL_MODE)))
    val libraryLabelMode: StateFlow<LibraryLabelMode> = _libraryLabelMode.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        if (_themeMode.value == mode) return
        _themeMode.value = mode
        writeRaw(KEY_THEME_MODE, mode.name)
    }

    fun setLibraryLabelMode(mode: LibraryLabelMode) {
        if (_libraryLabelMode.value == mode) return
        _libraryLabelMode.value = mode
        writeRaw(KEY_LIBRARY_LABEL_MODE, mode.name)
    }

    private companion object {
        const val PREFS_NAME = "appearance"

        // COMPAT(迁移完成后删除): 已发布版本的私有偏好文件名。
        const val LEGACY_PREFS_NAME = "theme"
        const val KEY_THEME_MODE = "themeMode"
        const val KEY_LIBRARY_LABEL_MODE = "libraryLabelMode"

        fun parseLibraryLabelMode(raw: String?): LibraryLabelMode =
            LibraryLabelMode.entries.firstOrNull { it.name == raw } ?: LibraryLabelMode.Quality
    }
}
