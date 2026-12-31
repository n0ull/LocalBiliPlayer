package app.n0ull140.localbiliplayer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerDeviceControlsTest {

    @Test
    fun brightnessAnchorPrefersWindowOverride() {
        assertEquals(0.4f, resolveBrightnessAnchor(windowBrightness = 0.4f, manualBrightness255 = 200), 0.0001f)
        assertEquals(0f, resolveBrightnessAnchor(windowBrightness = 0f, manualBrightness255 = 200), 0.0001f)
        assertEquals(1f, resolveBrightnessAnchor(windowBrightness = 1.4f, manualBrightness255 = 200), 0.0001f)
    }

    @Test
    fun brightnessAnchorFallsBackToSystemManualValue() {
        assertEquals(1f, resolveBrightnessAnchor(windowBrightness = -1f, manualBrightness255 = 255), 0.0001f)
        assertEquals(
            1f / 255f,
            resolveBrightnessAnchor(windowBrightness = -1f, manualBrightness255 = 1),
            0.0001f,
        )
        assertEquals(
            200f / 255f,
            resolveBrightnessAnchor(windowBrightness = Float.NaN, manualBrightness255 = 200),
            0.0001f,
        )
    }

    @Test
    fun volumeFractionAndIndexConvertBothWays() {
        assertEquals(0.5f, requireNotNull(resolveVolumeFraction(index = 5, max = 10)), 0.0001f)
        assertEquals(0f, requireNotNull(resolveVolumeFraction(index = 0, max = 10)), 0.0001f)
        assertEquals(1f, requireNotNull(resolveVolumeFraction(index = 10, max = 10)), 0.0001f)
        assertEquals(1f, requireNotNull(resolveVolumeFraction(index = 11, max = 10)), 0.0001f)

        assertEquals(5, requireNotNull(resolveVolumeIndex(fraction = 0.5f, max = 10)))
        assertEquals(0, requireNotNull(resolveVolumeIndex(fraction = -0.2f, max = 10)))
        assertEquals(10, requireNotNull(resolveVolumeIndex(fraction = 1.2f, max = 10)))
        assertEquals(10, requireNotNull(resolveVolumeIndex(fraction = 1f, max = 10)))
    }

    @Test
    fun volumeHelpersRejectUnavailableDevices() {
        assertNull(resolveVolumeFraction(index = 5, max = 0))
        assertNull(resolveVolumeFraction(index = -1, max = 10))
        assertNull(resolveVolumeIndex(fraction = 0.5f, max = 0))
        assertNull(resolveVolumeIndex(fraction = Float.NaN, max = 10))
    }
}
