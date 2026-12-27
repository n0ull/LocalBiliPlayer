package app.n0ull140.localbiliplayer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceSettingsTest {
    private val saved = mutableMapOf<String, String>()
    private val writes = mutableListOf<String>()

    private fun loadSettings() = AppearanceSettings(
        readRaw = saved::get,
        writeRaw = { key, value ->
            saved[key] = value
            writes += key
        },
    )

    @Test
    fun defaultsFollowSystemAndShowQualityWithoutWriting() {
        val settings = loadSettings()
        assertEquals(ThemeMode.System, settings.themeMode.value)
        assertEquals(LibraryLabelMode.Quality, settings.libraryLabelMode.value)

        settings.setThemeMode(ThemeMode.System)
        settings.setLibraryLabelMode(LibraryLabelMode.Quality)
        assertTrue(writes.isEmpty())
    }

    @Test
    fun existingThemeSurvivesUpgradeAndChangingLibraryLabel() {
        saved["themeMode"] = "Dark"
        val settings = loadSettings()
        assertEquals(ThemeMode.Dark, settings.themeMode.value)
        assertEquals(LibraryLabelMode.Quality, settings.libraryLabelMode.value)

        settings.setLibraryLabelMode(LibraryLabelMode.FileSize)
        settings.setLibraryLabelMode(LibraryLabelMode.FileSize)
        assertEquals(LibraryLabelMode.FileSize, settings.libraryLabelMode.value)
        assertEquals(ThemeMode.Dark, settings.themeMode.value)
        assertEquals(listOf("libraryLabelMode"), writes)

        val reloaded = loadSettings()
        assertEquals(ThemeMode.Dark, reloaded.themeMode.value)
        assertEquals(LibraryLabelMode.FileSize, reloaded.libraryLabelMode.value)
    }

    @Test
    fun changingThemePreservesFileSizeAndAllowsReturningToQuality() {
        saved["libraryLabelMode"] = "FileSize"
        val settings = loadSettings()
        settings.setThemeMode(ThemeMode.Light)
        settings.setThemeMode(ThemeMode.Light)
        assertEquals(listOf("themeMode"), writes)
        assertEquals(ThemeMode.Light, settings.themeMode.value)
        assertEquals(LibraryLabelMode.FileSize, settings.libraryLabelMode.value)
        assertEquals(LibraryLabelMode.FileSize, loadSettings().libraryLabelMode.value)

        settings.setLibraryLabelMode(LibraryLabelMode.Quality)
        val reloaded = loadSettings()
        assertEquals(ThemeMode.Light, reloaded.themeMode.value)
        assertEquals(LibraryLabelMode.Quality, reloaded.libraryLabelMode.value)
    }

    @Test
    fun sizeSortTemporarilyOverridesQualityWithoutWritingSettings() {
        val settings = loadSettings()
        val configured = settings.libraryLabelMode.value
        assertEquals(LibraryLabelMode.FileSize, configured.forSort(LibrarySort.LARGEST_FIRST))
        assertEquals(LibraryLabelMode.FileSize, configured.forSort(LibrarySort.SMALLEST_FIRST))

        val sizeSorts = setOf(LibrarySort.LARGEST_FIRST, LibrarySort.SMALLEST_FIRST)
        for (sort in LibrarySort.entries - sizeSorts) {
            assertEquals(sort.name, LibraryLabelMode.Quality, configured.forSort(sort))
        }
        assertEquals(LibraryLabelMode.Quality, settings.libraryLabelMode.value)
        assertTrue(writes.isEmpty())
    }

    @Test
    fun fileSizePreferenceAppliesToEverySort() {
        for (sort in LibrarySort.entries) {
            assertEquals(sort.name, LibraryLabelMode.FileSize, LibraryLabelMode.FileSize.forSort(sort))
        }
    }

    @Test
    fun legacyThemePreferenceMigratesWhenNewStoreIsEmpty() {
        var legacyTheme: String? = "Dark"
        val migrated = mutableListOf<String>()
        val settings = AppearanceSettings(
            readRaw = saved::get,
            writeRaw = { key, value -> saved[key] = value },
            migrateLegacyTheme = {
                legacyTheme?.also {
                    saved["themeMode"] = it
                    migrated += "themeMode"
                    legacyTheme = null
                }
            },
        )

        assertEquals(ThemeMode.Dark, settings.themeMode.value)
        assertEquals(listOf("themeMode"), migrated)
        assertEquals("Dark", saved["themeMode"])
    }

    @Test
    fun existingThemeWinsOverLegacyPreference() {
        saved["themeMode"] = "Light"
        var legacyTheme: String? = "Dark"
        val settings = AppearanceSettings(
            readRaw = saved::get,
            writeRaw = { _, _ -> },
            migrateLegacyTheme = { legacyTheme.also { legacyTheme = null } },
        )

        assertEquals(ThemeMode.Light, settings.themeMode.value)
    }

    @Test
    fun invalidPreferencesFallBackIndependently() {
        saved["themeMode"] = "Sepia"
        saved["libraryLabelMode"] = "FileSize"
        val invalidTheme = loadSettings()
        assertEquals(ThemeMode.System, invalidTheme.themeMode.value)
        assertEquals(LibraryLabelMode.FileSize, invalidTheme.libraryLabelMode.value)

        saved["themeMode"] = "Light"
        saved["libraryLabelMode"] = "Unknown"
        val invalidDisplay = loadSettings()
        assertEquals(ThemeMode.Light, invalidDisplay.themeMode.value)
        assertEquals(LibraryLabelMode.Quality, invalidDisplay.libraryLabelMode.value)
    }
}
