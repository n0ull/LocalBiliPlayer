package com.n0ull140.localbiliplayer.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 封装 Media3：把分离的 video.m4s + audio.m4s 合并为一个时间线播放，
 * 并统一维护播放器实例与倍速、单集循环等播放参数。
 */
@UnstableApi
class PlayerController internal constructor(
    private val createPlayer: (VideoItem) -> Player,
) {
    constructor(context: Context) : this({ video -> createExoPlayer(context, video) })

    private val _player = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _repeatOne = MutableStateFlow(false)
    val repeatOne: StateFlow<Boolean> = _repeatOne.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _playbackSpeed.value = playbackParameters.speed
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _repeatOne.value = repeatMode == Player.REPEAT_MODE_ONE
        }
    }

    fun play(video: VideoItem) {
        attachPlayer(createPlayer(video))
    }

    internal fun attachPlayer(nextPlayer: Player) {
        release()
        applyParameters(nextPlayer)
        nextPlayer.addListener(playerListener)
        _player.value = nextPlayer
    }

    fun setPlaybackSpeed(speed: Float) {
        if (speed <= 0f) return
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
private fun createExoPlayer(context: Context, video: VideoItem): ExoPlayer {
    val dataSourceFactory = DefaultDataSource.Factory(context)
    val videoSource = ProgressiveMediaSource.Factory(dataSourceFactory)
        .createMediaSource(MediaItem.fromUri(video.videoUri))
    val audioSource = ProgressiveMediaSource.Factory(dataSourceFactory)
        .createMediaSource(MediaItem.fromUri(video.audioUri))
    val merged = MergingMediaSource(videoSource, audioSource)

    return ExoPlayer.Builder(context).build().apply {
        setMediaSource(merged)
        prepare()
        playWhenReady = true
    }
}
