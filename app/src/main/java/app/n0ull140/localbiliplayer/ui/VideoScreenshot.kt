package app.n0ull140.localbiliplayer.ui

import android.content.ContentResolver
import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceView
import androidx.core.graphics.createBitmap
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "VideoScreenshot"

@UnstableApi
internal suspend fun PlayerView.saveVideoScreenshot(): Boolean {
    val surface = (videoSurfaceView as? SurfaceView)?.holder?.surface ?: return false
    val videoSize = player?.videoSize ?: return false
    val hasVideoSize = videoSize.width > 0 && videoSize.height > 0
    if (!surface.isValid || !hasVideoSize) return false

    try {
        val frame = surface.copyVideoFrame(videoSize.width, videoSize.height) ?: return false
        try {
            val resolver = context.contentResolver
            // 视频帧已经独立于播放页，离开页面时仍应完成这次保存。
            return withContext(Dispatchers.IO + NonCancellable) { frame.publishScreenshot(resolver) }
        } finally {
            frame.recycle()
        }
    } catch (error: CancellationException) {
        throw error
    } catch (error: OutOfMemoryError) {
        Log.w(TAG, "Not enough memory for a video screenshot", error)
        return false
    } catch (error: Exception) {
        Log.w(TAG, "Unable to capture or save a video screenshot", error)
        return false
    }
}

private suspend fun Surface.copyVideoFrame(width: Int, height: Int): Bitmap? {
    val frame = createBitmap(width, height)
    return suspendCancellableCoroutine { continuation ->
        if (!continuation.isActive) {
            frame.recycle()
            return@suspendCancellableCoroutine
        }

        // 取消等待不会停止 PixelCopy 写入位图，回调之后才能回收。
        try {
            PixelCopy.request(
                this,
                frame,
                { result ->
                    if (result == PixelCopy.SUCCESS) {
                        continuation.resume(frame) { _, undeliveredFrame, _ -> undeliveredFrame.recycle() }
                    } else {
                        frame.recycle()
                        continuation.resume(null)
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        } catch (error: Throwable) {
            frame.recycle()
            continuation.resumeWithException(error)
        }
    }
}

private fun Bitmap.publishScreenshot(resolver: ContentResolver): Boolean {
    val image = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "LocalBiliPlayer_${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LocalBiliPlayer")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), image)
        ?: return false

    var published = false
    try {
        val written = resolver.openOutputStream(uri)?.use { compress(Bitmap.CompressFormat.PNG, 100, it) } ?: false
        if (!written) return false

        val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
        published = resolver.update(uri, ready, null, null) == 1
        return published
    } finally {
        if (!published) resolver.delete(uri, null, null)
    }
}
