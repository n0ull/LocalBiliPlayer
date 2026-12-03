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

    @Test
    fun themeStoreLoadsDefaultsAndValidValuesWithoutThrowing() {
        assertEquals(
            ThemeMode.System,
            ThemeStore(readRaw = { null }, writeRaw = {}).mode.value,
        )
        assertEquals(
            ThemeMode.System,
            ThemeStore(readRaw = { "corrupted_value" }, writeRaw = {}).mode.value,
        )
        assertEquals(
            ThemeMode.Light,
            ThemeStore(readRaw = { ThemeMode.Light.name }, writeRaw = {}).mode.value,
        )
        assertEquals(
            ThemeMode.Dark,
            ThemeStore(readRaw = { ThemeMode.Dark.name }, writeRaw = {}).mode.value,
        )
        assertEquals(
            ThemeMode.System,
            ThemeStore(readRaw = { ThemeMode.System.name }, writeRaw = {}).mode.value,
        )
    }

    @Test
    fun themeStoreSetModeUpdatesStateAndAvoidsRedundantWrites() {
        var persisted: String? = null
        val writes = mutableListOf<String>()
        val store = ThemeStore(
            readRaw = { persisted },
            writeRaw = { value ->
                persisted = value
                writes += value
            },
        )

        assertEquals(ThemeMode.System, store.mode.value)
        store.setMode(ThemeMode.System)
        assertTrue(writes.isEmpty())

        store.setMode(ThemeMode.Dark)
        assertEquals(ThemeMode.Dark, store.mode.value)
        assertEquals(listOf("Dark"), writes)

        store.setMode(ThemeMode.Dark)
        assertEquals(listOf("Dark"), writes)

        store.setMode(ThemeMode.Light)
        assertEquals(ThemeMode.Light, store.mode.value)
        assertEquals(listOf("Dark", "Light"), writes)

        val reloaded = ThemeStore(readRaw = { persisted }, writeRaw = {})
        assertEquals(ThemeMode.Light, reloaded.mode.value)
    }
}
