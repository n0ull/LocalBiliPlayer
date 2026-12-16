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
        assertEquals(LandscapeSide.Reverse, parseSettingEnum("Reverse", LandscapeSide.Standard))
        assertEquals(LandscapeSide.Standard, parseSettingEnum("invalid", LandscapeSide.Standard))
        assertEquals(LandscapeSide.Reverse, LandscapeSide.Standard.opposite)
        assertEquals(LandscapeSide.Standard, LandscapeSide.Reverse.opposite)
    }

    @Test
    fun missingVideoActionShouldRemoveFromListReflectsPolicy() {
        assertTrue(MissingVideoAction.RemoveFromList.shouldRemoveFromList)
        assertFalse(MissingVideoAction.KeepInList.shouldRemoveFromList)
    }

    @Test
    fun playbackModeParsesAllValidValuesAndMapsScopeAndLoopSemantics() {
        PlaybackMode.entries.forEach { mode ->
            assertEquals(mode, parseSettingEnum(mode.name, PlaybackMode.StopAfterCurrent))
        }
        assertEquals(
            PlaybackMode.StopAfterCurrent,
            parseSettingEnum("invalid", PlaybackMode.StopAfterCurrent),
        )
        assertEquals(PlaybackScope.Single, PlaybackMode.StopAfterCurrent.scope)
        assertFalse(PlaybackMode.StopAfterCurrent.loops)
        assertEquals(PlaybackScope.Single, PlaybackMode.RepeatOne.scope)
        assertTrue(PlaybackMode.RepeatOne.loops)
        assertEquals(PlaybackScope.Parts, PlaybackMode.SequentialParts.scope)
        assertFalse(PlaybackMode.SequentialParts.loops)
        assertEquals(PlaybackScope.Parts, PlaybackMode.LoopParts.scope)
        assertTrue(PlaybackMode.LoopParts.loops)
        assertEquals(PlaybackScope.List, PlaybackMode.SequentialList.scope)
        assertFalse(PlaybackMode.SequentialList.loops)
        assertEquals(PlaybackScope.List, PlaybackMode.LoopList.scope)
        assertTrue(PlaybackMode.LoopList.loops)

        assertEquals("分 P 连播", PlaybackMode.SequentialParts.displayLabel(isCollection = false))
        assertEquals("合集连播", PlaybackMode.SequentialParts.displayLabel(isCollection = true))
        assertEquals("分 P 循环", PlaybackMode.LoopParts.displayLabel(isCollection = false))
        assertEquals("合集循环", PlaybackMode.LoopParts.displayLabel(isCollection = true))
        assertEquals("列表连播", PlaybackMode.SequentialList.displayLabel(isCollection = true))

        HeadsetButtonAction.entries.forEach { action ->
            assertEquals(action, parseSettingEnum(action.name, HeadsetButtonAction.SwitchTrack))
        }
        assertEquals(
            HeadsetButtonAction.SwitchTrack,
            parseSettingEnum("invalid", HeadsetButtonAction.SwitchTrack),
        )
    }
}
