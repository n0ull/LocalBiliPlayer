package app.n0ull140.localbiliplayer

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil.imageLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalBiliPlayerAppTest {

    @Test
    fun singletonImageLoaderUsesCappedCoverMemoryCache() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(context.applicationContext is LocalBiliPlayerApp)
        assertEquals(
            LocalBiliPlayerApp.COVER_MEMORY_CACHE_MAX_BYTES,
            context.imageLoader.memoryCache?.maxSize,
        )
    }
}
