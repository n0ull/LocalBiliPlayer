package app.n0ull140.localbiliplayer

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil.imageLoader
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalBiliPlayerAppTest {

    @Test
    fun singletonImageLoaderUsesCappedCoverMemoryCache() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals(
            16 * 1024 * 1024,
            context.imageLoader.memoryCache?.maxSize,
        )
    }
}
