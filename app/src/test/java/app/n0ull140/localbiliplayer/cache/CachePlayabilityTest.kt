package app.n0ull140.localbiliplayer.cache

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

class CachePlayabilityTest {

    @Test
    fun evaluatePlayabilityHandlesAllReadAndDrmBranches() {
        assertEquals(
            CachePlayability.NoPermission,
            evaluatePlayability(readIndexText = { throw SecurityException("denied") }, hasDrm = { false }),
        )
        assertEquals(
            CachePlayability.FileUnavailable,
            evaluatePlayability(readIndexText = { throw IOException("missing") }, hasDrm = { false }),
        )
        assertEquals(
            CachePlayability.Unreadable,
            evaluatePlayability(readIndexText = { null }, hasDrm = { false }),
        )
        assertEquals(
            CachePlayability.DrmProtected,
            evaluatePlayability(readIndexText = { "{}" }, hasDrm = { true }),
        )
        assertEquals(
            CachePlayability.Playable,
            evaluatePlayability(readIndexText = { "{}" }, hasDrm = { false }),
        )
    }
}
