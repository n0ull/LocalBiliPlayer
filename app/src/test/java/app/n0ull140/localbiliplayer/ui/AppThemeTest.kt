package app.n0ull140.localbiliplayer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemeTest {

    @Test
    fun parseThemeModeAcceptsValidNamesAndFallsBackToSystem() {
        assertEquals(ThemeMode.System, parseThemeMode("System"))
        assertEquals(ThemeMode.Light, parseThemeMode("Light"))
        assertEquals(ThemeMode.Dark, parseThemeMode("Dark"))

        assertEquals(ThemeMode.System, parseThemeMode(null))
        assertEquals(ThemeMode.System, parseThemeMode(""))
        assertEquals(ThemeMode.System, parseThemeMode("   "))
        assertEquals(ThemeMode.System, parseThemeMode("Sepia"))
        assertEquals(ThemeMode.System, parseThemeMode("dark"))
    }

    @Test
    fun resolveDarkThemeHandlesAllModeAndSystemCombinations() {
        assertFalse(resolveDarkTheme(ThemeMode.System, systemDark = false))
        assertTrue(resolveDarkTheme(ThemeMode.System, systemDark = true))

        assertFalse(resolveDarkTheme(ThemeMode.Light, systemDark = false))
        assertFalse(resolveDarkTheme(ThemeMode.Light, systemDark = true))

        assertTrue(resolveDarkTheme(ThemeMode.Dark, systemDark = false))
        assertTrue(resolveDarkTheme(ThemeMode.Dark, systemDark = true))
    }

    @Test
    fun shouldUseDarkSystemBarsAlwaysUsesDarkBarsOnPlayerAndMatchesThemeElsewhere() {
        assertFalse(shouldUseDarkSystemBars(darkTheme = false, isPlayer = false))
        assertTrue(shouldUseDarkSystemBars(darkTheme = true, isPlayer = false))
        assertTrue(shouldUseDarkSystemBars(darkTheme = false, isPlayer = true))
        assertTrue(shouldUseDarkSystemBars(darkTheme = true, isPlayer = true))
    }
}
