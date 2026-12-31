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
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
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
import androidx.media3.session.SessionResult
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
    private var stopAtEndPlayer: StopAtEndAwarePlayer? = null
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
                        buttonAction = settings.headsetButtonAction,
                    )
                }
            },
        )
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val exoPlayer = ExoPlayer.Builder(this)
            .setMediaSourceFactory(BiliMediaSourceFactory(this))
            .setAudioAttributes(audioAttributes, true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setHandleAudioBecomingNoisy(true)
            .build()
        val sessionPlayer = StopAtEndAwarePlayer(exoPlayer)
        stopAtEndPlayer = sessionPlayer

        val builder = MediaSession.Builder(this, sessionPlayer)
            .setCallback(sessionCallback)
            .setBitmapLoader(DataSourceBitmapLoader(this, ARTWORK_MAX_DIMENSION_PX))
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
        stopAtEndPlayer = null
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
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                .buildUpon()
                .add(SessionCommand(ACTION_SET_PAUSE_AT_END, Bundle.EMPTY))
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailableSessionCommands(sessionCommands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == ACTION_SET_PAUSE_AT_END) {
                val enabled = args.getBoolean(EXTRA_PAUSE_AT_END, false)
                stopAtEndPlayer?.setPauseAtEndEnabled(enabled)
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }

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
                val buttonAction = playerSettings?.headsetButtonAction ?: HeadsetButtonAction.SwitchTrack
                if (buttonAction != HeadsetButtonAction.SwitchTrack) {
                    if (keyEvent.action == KeyEvent.ACTION_DOWN && keyEvent.repeatCount == 0) {
                        executeHeadsetAction(
                            player = mediaSession.player,
                            action = dedicatedStepAction,
                            buttonAction = buttonAction,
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
}

/**
 * 包装 [ExoPlayer] 以支持「播完暂停」模式下的完整队列体验：
 * 播完单集自动停在片尾（不自动跳下一集），此时按播放键重播本集，按上下曲则直接切集并开始播放。
 */
@UnstableApi
internal class StopAtEndAwarePlayer(
    private val exoPlayer: ExoPlayer,
) : ForwardingPlayer(exoPlayer) {

    @Volatile
    private var pausedAtItemEnd = false

    private val internalListener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                pausedAtItemEnd = true
            } else if (playWhenReady) {
                pausedAtItemEnd = false
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            pausedAtItemEnd = false
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            pausedAtItemEnd = false
        }
    }

    init {
        exoPlayer.addListener(internalListener)
    }

    fun setPauseAtEndEnabled(enabled: Boolean) {
        exoPlayer.pauseAtEndOfMediaItems = enabled
        if (!enabled) {
            pausedAtItemEnd = false
        }
    }

    override fun play() {
        if (pausedAtItemEnd) {
            pausedAtItemEnd = false
            super.seekToDefaultPosition()
        }
        super.play()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady && pausedAtItemEnd) {
            pausedAtItemEnd = false
            super.seekToDefaultPosition()
        }
        super.setPlayWhenReady(playWhenReady)
    }

    override fun seekForward() {
        if (pausedAtItemEnd) return
        super.seekForward()
    }

    override fun seekToNext() {
        val shouldStart = pausedAtItemEnd
        pausedAtItemEnd = false
        super.seekToNext()
        if (shouldStart) super.play()
    }

    override fun seekToNextMediaItem() {
        val shouldStart = pausedAtItemEnd
        pausedAtItemEnd = false
        super.seekToNextMediaItem()
        if (shouldStart) super.play()
    }

    override fun seekToPrevious() {
        val shouldStart = pausedAtItemEnd
        pausedAtItemEnd = false
        super.seekToPrevious()
        if (shouldStart) super.play()
    }

    override fun seekToPreviousMediaItem() {
        val shouldStart = pausedAtItemEnd
        pausedAtItemEnd = false
        super.seekToPreviousMediaItem()
        if (shouldStart) super.play()
    }

    override fun release() {
        exoPlayer.removeListener(internalListener)
        super.release()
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

// 通知大图标约 64dp，512px 已覆盖高密度锁屏；按此上限解码正方形封面约 1 MiB，避免按原图解码。
// 列表封面仍由 Coil 的内存缓存负责。
private const val ARTWORK_MAX_DIMENSION_PX = 512
private const val EXTRA_AUDIO_URI = "app.n0ull140.localbiliplayer.extra.AUDIO_URI"
internal const val EXTRA_PLATFORM_SESSION_TOKEN = "app.n0ull140.localbiliplayer.extra.PLATFORM_SESSION_TOKEN"
internal const val ACTION_SET_PAUSE_AT_END = "app.n0ull140.localbiliplayer.action.SET_PAUSE_AT_END"
internal const val EXTRA_PAUSE_AT_END = "pauseAtEnd"
