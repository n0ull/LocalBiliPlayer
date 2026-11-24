package com.n0ull140.localbiliplayer.player

import android.content.Context
import androidx.media3.common.MediaItem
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
 * 封装 Media3：把分离的 video.m4s + audio.m4s 合并为一个时间线播放。
 * 通过 [player] StateFlow 暴露当前播放器，供 Compose 观察绑定。
 */
@UnstableApi
class PlayerController(private val context: Context) {

    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()

    fun play(video: VideoItem) {
        release()
        val dataSourceFactory = DefaultDataSource.Factory(context)
        val videoSource = ProgressiveMediaSource.Factory(dataSourceFactory)
            .createMediaSource(MediaItem.fromUri(video.videoUri))
        val audioSource = ProgressiveMediaSource.Factory(dataSourceFactory)
            .createMediaSource(MediaItem.fromUri(video.audioUri))
        val merged = MergingMediaSource(videoSource, audioSource)

        val exoPlayer = ExoPlayer.Builder(context).build().apply {
            setMediaSource(merged)
            prepare()
            playWhenReady = true
        }
        _player.value = exoPlayer
    }

    fun seekTo(positionMs: Long) {
        _player.value?.seekTo(positionMs)
    }

    fun pause() {
        _player.value?.pause()
    }

    fun resume() {
        _player.value?.play()
    }

    fun release() {
        _player.value?.release()
        _player.value = null
    }
}
