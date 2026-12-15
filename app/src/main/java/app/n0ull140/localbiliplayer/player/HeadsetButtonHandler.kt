package app.n0ull140.localbiliplayer.player

import android.view.KeyEvent
import androidx.media3.common.Player

internal const val DEFAULT_HEADSET_MULTI_TAP_TIMEOUT_MS = 350L

/** 有线单键耳机（KEYCODE_HEADSETHOOK）连击解析后的播放动作。 */
internal enum class HeadsetAction {
    TogglePlayPause,
    Next,
    Previous,
}

/**
 * 解析有线单键耳机（KEYCODE_HEADSETHOOK）的 1/2/3 击手势：
 * - 单击：播放 / 暂停（播完态从头播放）
 * - 双击：下一集
 * - 三击：上一集（达上限后立即触发，不再等待超时）
 *
 * 其余专用媒体键（如蓝牙耳机发出的 NEXT / PREVIOUS / PLAY / PAUSE / PLAY_PAUSE / FAST_FORWARD / REWIND）
 * 返回 false，交由 Media3 默认分发以保持零延迟。
 */
internal class HeadsetButtonHandler(
    private val multiTapTimeoutMs: Long = DEFAULT_HEADSET_MULTI_TAP_TIMEOUT_MS,
    private val scheduleTimeout: (delayMs: Long, action: () -> Unit) -> () -> Unit,
    private val onAction: (HeadsetAction) -> Unit,
) {
    private var tapCount = 0
    private var cancelPending: (() -> Unit)? = null

    fun onMediaKeyEvent(keyCode: Int, action: Int, repeatCount: Int): Boolean {
        if (keyCode != KeyEvent.KEYCODE_HEADSETHOOK) return false
        if (action != KeyEvent.ACTION_DOWN || repeatCount > 0) return true

        cancelPending?.invoke()
        cancelPending = null
        tapCount++
        if (tapCount >= 3) {
            tapCount = 0
            onAction(HeadsetAction.Previous)
            return true
        }
        cancelPending = scheduleTimeout(multiTapTimeoutMs) {
            val resolved = when (tapCount) {
                1 -> HeadsetAction.TogglePlayPause
                2 -> HeadsetAction.Next
                else -> HeadsetAction.Previous
            }
            tapCount = 0
            cancelPending = null
            onAction(resolved)
        }
        return true
    }

    fun cancel() {
        cancelPending?.invoke()
        cancelPending = null
        tapCount = 0
    }
}

/** 判断硬件按键是否属于耳机线控媒体键。 */
internal fun isHeadsetMediaKey(keyCode: Int): Boolean = when (keyCode) {
    KeyEvent.KEYCODE_HEADSETHOOK,
    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
    KeyEvent.KEYCODE_MEDIA_PLAY,
    KeyEvent.KEYCODE_MEDIA_PAUSE,
    KeyEvent.KEYCODE_MEDIA_NEXT,
    KeyEvent.KEYCODE_MEDIA_PREVIOUS,
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
    KeyEvent.KEYCODE_MEDIA_REWIND,
    KeyEvent.KEYCODE_MEDIA_STOP,
    -> true
    else -> false
}

/** 将耳机线控动作映射到 Media3 Player 命令，单集队列时按设置项决定上下曲行为。 */
internal fun executeHeadsetAction(
    player: Player,
    action: HeadsetAction,
    singleVideoAction: SingleVideoHeadsetAction = SingleVideoHeadsetAction.QueueOnly,
    onStepInSessionQueue: (delta: Int) -> Unit = {},
) {
    when (action) {
        HeadsetAction.TogglePlayPause -> {
            when {
                player.playbackState == Player.STATE_ENDED -> {
                    if (player.isCommandAvailable(Player.COMMAND_SEEK_TO_DEFAULT_POSITION)) {
                        player.seekToDefaultPosition()
                    } else if (player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) {
                        player.seekTo(0L)
                    }
                    if (player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)) {
                        player.play()
                    }
                }
                player.playWhenReady -> {
                    if (player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)) {
                        player.pause()
                    }
                }
                else -> {
                    if (player.playbackState == Player.STATE_IDLE &&
                        player.isCommandAvailable(Player.COMMAND_PREPARE)
                    ) {
                        player.prepare()
                    }
                    if (player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)) {
                        player.play()
                    }
                }
            }
        }
        HeadsetAction.Next -> {
            if (player.mediaItemCount <= 1) {
                when (singleVideoAction) {
                    SingleVideoHeadsetAction.QueueOnly -> {
                        if (player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT)) {
                            player.seekToNext()
                        }
                    }
                    SingleVideoHeadsetAction.SeekIncrement -> {
                        if (player.isCommandAvailable(Player.COMMAND_SEEK_FORWARD)) {
                            player.seekForward()
                        }
                    }
                    SingleVideoHeadsetAction.SwitchInList -> onStepInSessionQueue(1)
                }
            } else if (player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT)) {
                player.seekToNext()
            }
        }
        HeadsetAction.Previous -> {
            if (player.mediaItemCount <= 1) {
                when (singleVideoAction) {
                    SingleVideoHeadsetAction.QueueOnly -> {
                        if (player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS)) {
                            player.seekToPrevious()
                        }
                    }
                    SingleVideoHeadsetAction.SeekIncrement -> {
                        if (player.isCommandAvailable(Player.COMMAND_SEEK_BACK)) {
                            player.seekBack()
                        }
                    }
                    SingleVideoHeadsetAction.SwitchInList -> onStepInSessionQueue(-1)
                }
            } else if (player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS)) {
                player.seekToPrevious()
            }
        }
    }
}
