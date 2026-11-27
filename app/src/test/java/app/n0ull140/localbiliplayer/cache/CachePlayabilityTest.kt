package app.n0ull140.localbiliplayer.cache

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class CachePlayabilityTest {

    @Test
    fun evaluatePlayabilityHandlesIoFailuresAndRealIndexDrmParsing() {
        assertEquals(
            CachePlayability.NoPermission,
            evaluatePlayability(readIndexText = { throw SecurityException("denied") }),
        )
        assertEquals(
            CachePlayability.FileUnavailable,
            evaluatePlayability(readIndexText = { throw IOException("missing") }),
        )
        assertEquals(
            CachePlayability.Unreadable,
            evaluatePlayability(readIndexText = { null }),
        )
        assertEquals(
            CachePlayability.DrmProtected,
            evaluatePlayability(readIndexText = { """{"video":[{"widevinePssh":"pssh-data"}]}""" }),
        )
        assertEquals(
            CachePlayability.DrmProtected,
            evaluatePlayability(readIndexText = { """{"video":[{"bilidrmUri":"bili://drm"}]}""" }),
        )
        assertEquals(
            CachePlayability.Playable,
            evaluatePlayability(readIndexText = { """{"video":[{"widevinePssh":null,"bilidrmUri":""}]}""" }),
        )
        assertEquals(
            CachePlayability.Playable,
            evaluatePlayability(readIndexText = { "{malformed" }),
        )
    }
}
