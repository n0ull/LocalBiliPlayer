package app.n0ull140.localbiliplayer.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.n0ull140.localbiliplayer.model.VideoItem
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * 托管 ExoPlayer 与 MediaSession 的前台媒体播放服务，
 * 使应用切到后台或熄屏播放时维持 mediaPlayback 前台优先级，避免被系统（如 MIUI）强杀。
 */
@UnstableApi
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(BiliMediaSourceFactory(this))
            .setAudioAttributes(audioAttributes, true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setHandleAudioBecomingNoisy(true)
            .build()

        val builder = MediaSession.Builder(this, player)
            .setCallback(sessionCallback)
        createSessionActivityPendingIntent()?.let(builder::setSessionActivity)
        mediaSession = builder.build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    private fun createSessionActivityPendingIntent(): PendingIntent? {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(resolvePlaybackMediaItems(mediaItems))
    }
}

/** 将携带分离音视频流信息的 MediaItem 合并为单条 MergingMediaSource。 */
@UnstableApi
internal class BiliMediaSourceFactory(
    context: Context,
) : MediaSource.Factory {
    private val progressiveFactory = ProgressiveMediaSource.Factory(DefaultDataSource.Factory(context))

    override fun setDrmSessionManagerProvider(
        drmSessionManagerProvider: DrmSessionManagerProvider,
    ): MediaSource.Factory {
        progressiveFactory.setDrmSessionManagerProvider(drmSessionManagerProvider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(
        loadErrorHandlingPolicy: LoadErrorHandlingPolicy,
    ): MediaSource.Factory {
        progressiveFactory.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        return this
    }

    override fun getSupportedTypes(): IntArray = progressiveFactory.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        if (mediaItem.localConfiguration?.uri == null) {
            throw IllegalArgumentException("MediaItem 缺少视频 URI")
        }
        val audioUri = mediaItem.extractAudioUri()
            ?: return progressiveFactory.createMediaSource(mediaItem)
        // 必须把原始 mediaItem 传给首个子源，MergingMediaSource 才会保留标题、UP 主和封面元数据。
        val videoSource = progressiveFactory.createMediaSource(mediaItem)
        val audioSource = progressiveFactory.createMediaSource(MediaItem.fromUri(audioUri))
        return MergingMediaSource(videoSource, audioSource)
    }
}

internal fun VideoItem.toPlaybackMediaItem(): MediaItem {
    val extras = Bundle().apply {
        putString(EXTRA_AUDIO_URI, audioUri.toString())
    }
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(ownerName.ifBlank { null })
        .setArtworkUri(coverUri)
        .setExtras(extras)
        .build()
    val requestMetadata = MediaItem.RequestMetadata.Builder()
        .setMediaUri(videoUri)
        .build()
    return MediaItem.Builder()
        .setMediaId("${aid}_$cid")
        .setUri(videoUri)
        .setMediaMetadata(metadata)
        .setRequestMetadata(requestMetadata)
        .build()
}

internal fun resolvePlaybackMediaItems(mediaItems: List<MediaItem>): List<MediaItem> =
    mediaItems.map { item ->
        if (item.localConfiguration != null) {
            item
        } else {
            val requestUri = item.requestMetadata.mediaUri
            if (requestUri != null) item.buildUpon().setUri(requestUri).build() else item
        }
    }

internal fun MediaItem.extractAudioUri(): Uri? =
    mediaMetadata.extras?.getString(EXTRA_AUDIO_URI)?.takeIf { it.isNotBlank() }?.toUri()

private const val EXTRA_AUDIO_URI = "app.n0ull140.localbiliplayer.extra.AUDIO_URI"
