package com.n0ull140.localbiliplayer.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.n0ull140.localbiliplayer.player.ResizeMode
import com.n0ull140.localbiliplayer.player.ScreenOrientation
import java.util.Locale

internal enum class PlaybackPanel(val title: String) {
    More("播放设置"),
    Media("媒体设置"),
    Resize("画面比例"),
    Speed("倍速"),
}

internal class PlayerState(
    initialOrientation: ScreenOrientation,
    initialResizeMode: ResizeMode,
    initialLandscape: Boolean = initialOrientation == ScreenOrientation.Landscape,
) {
    var orientation by mutableStateOf(initialOrientation)
        private set
    var resizeMode by mutableStateOf(initialResizeMode)
        private set
    var playbackSpeed by mutableFloatStateOf(1f)
        private set
    var repeatOne by mutableStateOf(false)
        private set
    var isLandscape by mutableStateOf(initialLandscape)
        private set
    var isPlayerReady by mutableStateOf(false)
        private set
    var controlsVisible by mutableStateOf(false)
        private set
    var panel by mutableStateOf<PlaybackPanel?>(null)
        private set
    var locked by mutableStateOf(false)
        private set
    var blockReason by mutableStateOf<String?>(null)
        private set
    var controllerRevealTick by mutableIntStateOf(0)
        private set

    val panelOpen: Boolean get() = panel != null
    val nextOrientation: ScreenOrientation
        get() = if (orientation == ScreenOrientation.Portrait) {
            ScreenOrientation.Landscape
        } else {
            ScreenOrientation.Portrait
        }
    val useController: Boolean get() = !locked && !panelOpen
    val showSystemBars: Boolean get() = !locked && (!isPlayerReady || blockReason != null || controlsVisible || panelOpen)
    val showTopBar: Boolean get() = !locked && !panelOpen && (!isPlayerReady || blockReason != null || controlsVisible)
    val showLockButton: Boolean
        get() = isLandscape && !locked && !panelOpen && controlsVisible && isPlayerReady && blockReason == null
    val showLoading: Boolean get() = !isPlayerReady && blockReason == null

    fun onConfigurationChanged(landscape: Boolean) {
        isLandscape = landscape
        if (!landscape && locked) {
            locked = false
        }
    }

    fun onBlockReasonResolved(reason: String?) {
        blockReason = reason
        if (reason != null) {
            locked = false
            panel = null
            controlsVisible = false
        }
    }

    fun onPlayerReadyChanged(ready: Boolean) {
        if (isPlayerReady == ready) return
        isPlayerReady = ready
        if (ready) {
            if (useController) revealControls()
        } else {
            controlsVisible = false
            locked = false
        }
    }

    fun onControlsVisibilityChanged(visible: Boolean) {
        controlsVisible = visible && useController
    }

    fun onPlaybackSpeedSynced(speed: Float) {
        playbackSpeed = speed
    }

    fun openPanel(target: PlaybackPanel) {
        if (locked) return
        panel = target
        controlsVisible = false
    }

    fun dismissPanel() {
        if (panel == null) return
        panel = null
        revealControls()
    }

    fun handleBack(): Boolean {
        if (panel == null) return false
        dismissPanel()
        return true
    }

    fun toggleOrientation() {
        orientation = nextOrientation
        panel = null
        revealControls()
    }

    fun toggleRepeatOne() {
        repeatOne = !repeatOne
        panel = null
        revealControls()
    }

    fun selectResizeMode(mode: ResizeMode) {
        resizeMode = mode
        panel = null
        revealControls()
    }

    fun selectPlaybackSpeed(speed: Float) {
        playbackSpeed = speed
        panel = null
        revealControls()
    }

    fun lock() {
        if (!isLandscape || !isPlayerReady || blockReason != null) return
        locked = true
        panel = null
        controlsVisible = false
    }

    fun unlock() {
        if (!locked) return
        locked = false
        revealControls()
    }

    private fun revealControls() {
        if (isPlayerReady) {
            controlsVisible = true
        }
        controllerRevealTick++
    }
}

internal fun formatSpeed(speed: Float): String {
    val value = if (speed == speed.toInt().toFloat()) {
        String.format(Locale.US, "%.1f", speed)
    } else {
        speed.toString()
    }
    return "${value}x"
}

internal val PLAYBACK_SPEEDS = listOf(2f, 1.5f, 1.25f, 1f, 0.75f, 0.5f, 0.25f)

internal const val CONTROLS_TIMEOUT_MS = 3500
