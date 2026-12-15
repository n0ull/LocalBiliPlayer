package app.n0ull140.localbiliplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSettingsTest {

    @Test
    fun parseSettingEnumAcceptsValidNamesAndFallsBackToDefault() {
        assertEquals(
            MissingVideoAction.RemoveFromList,
            parseSettingEnum("RemoveFromList", MissingVideoAction.RemoveFromList),
        )
        assertEquals(
            MissingVideoAction.KeepInList,
            parseSettingEnum("KeepInList", MissingVideoAction.RemoveFromList),
        )
        assertEquals(
            MissingVideoAction.RemoveFromList,
            parseSettingEnum(null, MissingVideoAction.RemoveFromList),
        )
        assertEquals(
            MissingVideoAction.RemoveFromList,
            parseSettingEnum("", MissingVideoAction.RemoveFromList),
        )
        assertEquals(
            MissingVideoAction.RemoveFromList,
            parseSettingEnum("Unknown", MissingVideoAction.RemoveFromList),
        )
        assertEquals(
            MissingVideoAction.RemoveFromList,
            parseSettingEnum("keepinlist", MissingVideoAction.RemoveFromList),
        )

        assertEquals(ResizeMode.Zoom, parseSettingEnum("Zoom", ResizeMode.Fit))
        assertEquals(ResizeMode.Fit, parseSettingEnum("invalid", ResizeMode.Fit))
        assertEquals(ScreenOrientation.Landscape, parseSettingEnum("Landscape", ScreenOrientation.Portrait))
        assertEquals(ScreenOrientation.Portrait, parseSettingEnum("invalid", ScreenOrientation.Portrait))
    }

    @Test
    fun missingVideoActionShouldRemoveFromListReflectsPolicy() {
        assertTrue(MissingVideoAction.RemoveFromList.shouldRemoveFromList)
        assertFalse(MissingVideoAction.KeepInList.shouldRemoveFromList)
    }
}
