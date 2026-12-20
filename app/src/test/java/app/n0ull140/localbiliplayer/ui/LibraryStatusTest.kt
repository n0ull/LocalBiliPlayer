package app.n0ull140.localbiliplayer.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryStatusTest {

    @Test
    fun contentReadyExcludesLoadingStates() {
        assertTrue(LibraryStatus.READY.isContentReady)
        assertTrue(LibraryStatus.NEEDS_SCAN.isContentReady)
        assertTrue(LibraryStatus.NEEDS_DIRECTORY.isContentReady)
        assertTrue(LibraryStatus.SCAN_FAILED.isContentReady)
        assertFalse(LibraryStatus.LOADING_RESULTS.isContentReady)
        assertFalse(LibraryStatus.SCANNING.isContentReady)
    }

    @Test
    fun loadingIsTheComplementOfContentReady() {
        LibraryStatus.entries.forEach { status ->
            assertTrue("$status", status.isLoading != status.isContentReady)
        }
    }
}
