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

    @Test
    fun evaluatePlayabilityHandlesDeletedSafExceptionsAndMediaStreamChecks() {
        assertEquals(
            CachePlayability.FileUnavailable,
            evaluatePlayability(readIndexText = { throw IllegalArgumentException("Missing file for docId") }),
        )
        assertEquals(
            CachePlayability.FileUnavailable,
            evaluatePlayability(readIndexText = { throw IllegalStateException("Stale document") }),
        )
        assertEquals(
            CachePlayability.FileUnavailable,
            evaluatePlayability(
                readIndexText = { throw SecurityException("not a descendant") },
                hasTreeAccess = { true },
            ),
        )
        assertEquals(
            CachePlayability.NoPermission,
            evaluatePlayability(
                readIndexText = { throw SecurityException("permission revoked") },
                hasTreeAccess = { false },
            ),
        )
        assertEquals(
            CachePlayability.FileUnavailable,
            evaluatePlayability(
                readIndexText = null,
                checkVideoReadable = { throw IllegalArgumentException("video deleted") },
            ),
        )
        assertEquals(
            CachePlayability.FileUnavailable,
            evaluatePlayability(
                readIndexText = null,
                checkVideoReadable = { true },
                checkAudioReadable = { throw IOException("audio deleted") },
            ),
        )
        assertEquals(
            CachePlayability.Unreadable,
            evaluatePlayability(
                readIndexText = null,
                checkVideoReadable = { false },
            ),
        )
        assertEquals(
            CachePlayability.Unreadable,
            evaluatePlayability(
                readIndexText = null,
                checkVideoReadable = { true },
                checkAudioReadable = { false },
            ),
        )
        assertEquals(
            CachePlayability.Playable,
            evaluatePlayability(
                readIndexText = null,
                checkVideoReadable = { true },
                checkAudioReadable = { true },
            ),
        )
    }
}
