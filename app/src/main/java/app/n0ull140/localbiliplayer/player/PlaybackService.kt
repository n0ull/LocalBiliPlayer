package app.n0ull140.localbiliplayer.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.core.content.IntentCompat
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
import androidx.media3.session.SessionCommand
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
    private var headsetButtonHandler: HeadsetButtonHandler? = null
    private var playerSettings: PlayerSettings? = null

    override fun onCreate() {
        super.onCreate()
        val settings = PlayerSettings(applicationContext)
        playerSettings = settings
        val mainHandler = Handler(Looper.getMainLooper())
        headsetButtonHandler = HeadsetButtonHandler(
            scheduleTimeout = { delayMs, action ->
                val runnable = Runnable(action)
                mainHandler.postDelayed(runnable, delayMs)
                val cancel = { mainHandler.removeCallbacks(runnable) }
                cancel
            },
            onAction = { action ->
                mediaSession?.player?.let { player ->
                    executeHeadsetAction(
                        player = player,
                        action = action,
                        singleVideoAction = settings.singleVideoHeadsetAction,
                        onStepInSessionQueue = ::broadcastHeadsetStep,
                    )
                }
            },
        )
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
        val session = builder.build()
        session.setSessionExtras(
            Bundle().apply {
                putParcelable(EXTRA_PLATFORM_SESSION_TOKEN, session.platformToken)
            },
        )
        mediaSession = session
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        headsetButtonHandler?.cancel()
        headsetButtonHandler = null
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

        override fun onMediaButtonEvent(
            mediaSession: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent,
        ): Boolean {
            if (intent.action != Intent.ACTION_MEDIA_BUTTON) return false
            val keyEvent = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                ?: return false
            val dedicatedStepAction = when (keyEvent.keyCode) {
                KeyEvent.KEYCODE_MEDIA_NEXT -> HeadsetAction.Next
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> HeadsetAction.Previous
                else -> null
            }
            if (dedicatedStepAction != null) {
                val player = mediaSession.player
                val singleAction = playerSettings?.singleVideoHeadsetAction ?: SingleVideoHeadsetAction.QueueOnly
                if (player.mediaItemCount <= 1 && singleAction != SingleVideoHeadsetAction.QueueOnly) {
                    if (keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                        executeHeadsetAction(
                            player = player,
                            action = dedicatedStepAction,
                            singleVideoAction = singleAction,
                            onStepInSessionQueue = ::broadcastHeadsetStep,
                        )
                    }
                    return true
                }
                return false
            }
            return headsetButtonHandler?.onMediaKeyEvent(
                keyCode = keyEvent.keyCode,
                action = keyEvent.action,
                repeatCount = keyEvent.repeatCount,
            ) == true
        }
    }

    private fun broadcastHeadsetStep(delta: Int) {
        val session = mediaSession ?: return
        val command = SessionCommand(ACTION_HEADSET_STEP_QUEUE, Bundle.EMPTY)
        val args = Bundle().apply { putInt(EXTRA_HEADSET_STEP_DELTA, delta) }
        session.broadcastCustomCommand(command, args)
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
internal const val EXTRA_PLATFORM_SESSION_TOKEN = "app.n0ull140.localbiliplayer.extra.PLATFORM_SESSION_TOKEN"
internal const val ACTION_HEADSET_STEP_QUEUE = "app.n0ull140.localbiliplayer.action.HEADSET_STEP_QUEUE"
internal const val EXTRA_HEADSET_STEP_DELTA = "delta"
