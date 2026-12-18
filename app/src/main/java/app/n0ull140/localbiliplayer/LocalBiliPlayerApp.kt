package app.n0ull140.localbiliplayer

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache

class LocalBiliPlayerApp : Application(), ImageLoaderFactory {

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    // 缓存视频较多时（数百条），把封面强引用缓存封顶在 16 MiB，避免按默认 20% 堆上限常驻几十 MB。
                    .maxSizeBytes(COVER_MEMORY_CACHE_MAX_BYTES)
                    .build()
            }
            .build()

    internal companion object {
        const val COVER_MEMORY_CACHE_MAX_BYTES = 16 * 1024 * 1024
    }
}
