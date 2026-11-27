package app.n0ull140.localbiliplayer.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import app.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 播放进度快照（用于续播落盘）。 */
data class PlaybackPosition(
    val positionMs: Long,
    val durationMs: Long,
    val ended: Boolean,
)

/**
 * 封装 Media3：把分离的 video.m4s + audio.m4s 合并为一个时间线播放，
 * 并统一维护播放器实例与倍速、单集循环、续播起播及进度快照读取。
 */
@UnstableApi
class PlayerController internal constructor(
    private val createPlayer: (VideoItem, Long) -> Player,
    private val onProgressCheckpoint: (PlaybackPosition) -> Unit = {},
) {
    constructor(
        context: Context,
        onProgressCheckpoint: (PlaybackPosition) -> Unit = {},
    ) : this(
        createPlayer = { video, startPositionMs -> createExoPlayer(context, video, startPositionMs) },
        onProgressCheckpoint = onProgressCheckpoint,
    )

    private val _player = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _repeatOne = MutableStateFlow(false)
    val repeatOne: StateFlow<Boolean> = _repeatOne.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _hasPlayerError = MutableStateFlow(false)
    val hasPlayerError: StateFlow<Boolean> = _hasPlayerError.asStateFlow()

    private val _positionDiscontinuityTick = MutableStateFlow(0)
    val positionDiscontinuityTick: StateFlow<Int> = _positionDiscontinuityTick.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _playbackSpeed.value = playbackParameters.speed
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _repeatOne.value = repeatMode == Player.REPEAT_MODE_ONE
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            if (!isPlaying) {
                currentPosition()?.let(onProgressCheckpoint)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                currentPosition()?.let(onProgressCheckpoint)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _hasPlayerError.value = true
        }

        override fun onPlayerErrorChanged(error: PlaybackException?) {
            _hasPlayerError.value = error != null
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            _positionDiscontinuityTick.value++
        }
    }

    fun play(video: VideoItem, startPositionMs: Long = 0L) {
        release()
        attachPlayer(createPlayer(video, startPositionMs.coerceAtLeast(0L)))
    }

    internal fun attachPlayer(nextPlayer: Player) {
        release()
        applyParameters(nextPlayer)
        nextPlayer.addListener(playerListener)
        _isPlaying.value = nextPlayer.isPlaying
        _hasPlayerError.value = nextPlayer.playerError != null
        _player.value = nextPlayer
        _positionDiscontinuityTick.value++
    }

    fun restart() {
        val current = _player.value ?: return
        current.seekTo(0L)
        current.playWhenReady = true
        _positionDiscontinuityTick.value++
    }

    fun currentPositionMs(): Long = _player.value?.currentPosition?.coerceAtLeast(0L) ?: 0L

    fun durationMs(fallbackDurationMs: Long = 0L): Long =
        effectiveDurationMs(_player.value?.duration ?: 0L, fallbackDurationMs)

    fun currentPosition(): PlaybackPosition? {
        val current = _player.value ?: return null
        if (current.playbackState == Player.STATE_IDLE || current.playerError != null) {
            return null
        }
        return PlaybackPosition(
            positionMs = current.currentPosition.coerceAtLeast(0L),
            durationMs = effectiveDurationMs(current.duration, 0L),
            ended = current.playbackState == Player.STATE_ENDED,
        )
    }

    fun seekTo(positionMs: Long): Boolean {
        val current = _player.value ?: return false
        if (current.playbackState == Player.STATE_IDLE || current.playerError != null) {
            return false
        }
        val rawDuration = effectiveDurationMs(current.duration, 0L)
        val clamped = if (rawDuration > 0L) positionMs.coerceIn(0L, rawDuration) else positionMs.coerceAtLeast(0L)
        current.seekTo(clamped)
        _positionDiscontinuityTick.value++
        onProgressCheckpoint(
            PlaybackPosition(
                positionMs = clamped,
                durationMs = rawDuration,
                ended = rawDuration > 0L && clamped >= rawDuration,
            ),
        )
        return true
    }

    fun setPlaybackSpeed(speed: Float) {
        if (!speed.isFinite() || speed <= 0f) return
        _playbackSpeed.value = speed
        val current = _player.value ?: return
        if (current.playbackParameters.speed != speed) {
            current.playbackParameters = current.playbackParameters.withSpeed(speed)
        }
    }

    fun setRepeatOne(enabled: Boolean) {
        _repeatOne.value = enabled
        val current = _player.value ?: return
        val targetMode = targetRepeatMode(enabled)
        if (current.repeatMode != targetMode) {
            current.repeatMode = targetMode
        }
    }

    fun release() {
        val current = _player.value ?: return
        _player.value = null
        _isPlaying.value = false
        _hasPlayerError.value = false
        current.removeListener(playerListener)
        current.release()
    }

    private fun applyParameters(target: Player) {
        val speed = _playbackSpeed.value
        if (target.playbackParameters.speed != speed) {
            target.playbackParameters = target.playbackParameters.withSpeed(speed)
        }
        val targetMode = targetRepeatMode(_repeatOne.value)
        if (target.repeatMode != targetMode) {
            target.repeatMode = targetMode
        }
    }

    private fun targetRepeatMode(repeatOne: Boolean): Int =
        if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
}

@UnstableApi
private fun createExoPlayer(context: Context, video: VideoItem, startPositionMs: Long): ExoPlayer {
    val dataSourceFactory = DefaultDataSource.Factory(context)
    val videoSource = ProgressiveMediaSource.Factory(dataSourceFactory)
        .createMediaSource(MediaItem.fromUri(video.videoUri))
    val audioSource = ProgressiveMediaSource.Factory(dataSourceFactory)
        .createMediaSource(MediaItem.fromUri(video.audioUri))
    val merged = MergingMediaSource(videoSource, audioSource)

    return ExoPlayer.Builder(context).build().apply {
        if (startPositionMs > 0L) {
            setMediaSource(merged, startPositionMs)
        } else {
            setMediaSource(merged)
        }
        prepare()
        playWhenReady = true
    }
}
