package app.n0ull140.localbiliplayer.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 应用外观模式。 */
enum class ThemeMode(val label: String) {
    System("跟随系统"),
    Light("浅色"),
    Dark("深色"),
}

internal fun parseThemeMode(raw: String?): ThemeMode =
    ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.System

internal fun resolveDarkTheme(mode: ThemeMode, systemDark: Boolean): Boolean = when (mode) {
    ThemeMode.System -> systemDark
    ThemeMode.Light -> false
    ThemeMode.Dark -> true
}

internal fun shouldUseDarkSystemBars(darkTheme: Boolean, isPlayer: Boolean): Boolean =
    darkTheme || isPlayer

/** 应用外观模式持久化与响应式状态源。 */
class ThemeStore internal constructor(
    readRaw: () -> String?,
    private val writeRaw: (String) -> Unit,
) {
    private constructor(prefs: SharedPreferences) : this(
        readRaw = { prefs.getString(KEY_THEME_MODE, null) },
        writeRaw = { value -> prefs.edit { putString(KEY_THEME_MODE, value) } },
    )

    constructor(context: Context) : this(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
    )

    private val _mode = MutableStateFlow(parseThemeMode(readRaw()))
    val mode: StateFlow<ThemeMode> = _mode.asStateFlow()

    fun setMode(mode: ThemeMode) {
        if (_mode.value == mode) return
        _mode.value = mode
        writeRaw(mode.name)
    }

    private companion object {
        const val PREFS_NAME = "theme"
        const val KEY_THEME_MODE = "themeMode"
    }
}

/** 应用 Material 3 深浅色主题封装。 */
@Composable
fun LocalBiliPlayerTheme(
    darkTheme: Boolean,
    content: @Composable () -> Unit,
) {
    val colorScheme = remember(darkTheme) {
        if (darkTheme) darkColorScheme() else lightColorScheme()
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
