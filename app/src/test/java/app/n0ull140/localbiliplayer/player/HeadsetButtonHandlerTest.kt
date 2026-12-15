package app.n0ull140.localbiliplayer.player

import android.view.KeyEvent
import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class HeadsetButtonHandlerTest {

    private class FakeScheduler {
        var pendingAction: (() -> Unit)? = null
        var lastDelayMs: Long = -1L
        var cancelCount: Int = 0

        fun schedule(delayMs: Long, action: () -> Unit): () -> Unit {
            lastDelayMs = delayMs
            pendingAction = action
            return {
                if (pendingAction === action) {
                    pendingAction = null
                    cancelCount++
                }
            }
        }

        fun firePending() {
            val action = pendingAction ?: return
            pendingAction = null
            action()
        }
    }

    @Test
    fun headsetHookResolvesSingleDoubleAndTripleTapsAndIgnoresUpAndLongPress() {
        val scheduler = FakeScheduler()
        val actions = mutableListOf<HeadsetAction>()
        val handler = HeadsetButtonHandler(
            multiTapTimeoutMs = 350L,
            scheduleTimeout = scheduler::schedule,
            onAction = actions::add,
        )

        // 单击：DOWN 计数，UP 与长按 repeat 不多计，超时触发 TogglePlayPause
        assertTrue(handler.onMediaKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, repeatCount = 0))
        assertTrue(handler.onMediaKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, repeatCount = 1))
        assertTrue(handler.onMediaKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_UP, repeatCount = 0))
        assertEquals(350L, scheduler.lastDelayMs)
        assertTrue(actions.isEmpty())
        scheduler.firePending()
        assertEquals(listOf(HeadsetAction.TogglePlayPause), actions)

        // 双击：取消第一次超时并在第二次超时后触发 Next
        assertTrue(handler.onMediaKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, repeatCount = 0))
        assertTrue(handler.onMediaKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_UP, repeatCount = 0))
        assertTrue(handler.onMediaKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, repeatCount = 0))
        assertTrue(handler.onMediaKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_UP, repeatCount = 0))
        assertEquals(1, scheduler.cancelCount)
        scheduler.firePending()
        assertEquals(listOf(HeadsetAction.TogglePlayPause, HeadsetAction.Next), actions)

        // 三击：第 3 次按下立即触发 Previous，不再挂起等待超时
        assertTrue(handler.onMediaKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, repeatCount = 0))
        assertTrue(handler.onMediaKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, repeatCount = 0))
        assertTrue(handler.onMediaKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, repeatCount = 0))
        assertEquals(null, scheduler.pendingAction)
        assertEquals(
            listOf(HeadsetAction.TogglePlayPause, HeadsetAction.Next, HeadsetAction.Previous),
            actions,
        )

        // cancel 取消尚未触发的挂起点击
        assertTrue(handler.onMediaKeyEvent(KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.ACTION_DOWN, repeatCount = 0))
        handler.cancel()
        assertEquals(null, scheduler.pendingAction)
        scheduler.firePending()
        assertEquals(3, actions.size)
    }

    @Test
    fun dedicatedBluetoothAndMediaKeysBypassMultiTapHandlerAndAreRecognizedAsHeadsetKeys() {
        val scheduler = FakeScheduler()
        val actions = mutableListOf<HeadsetAction>()
        val handler = HeadsetButtonHandler(
            scheduleTimeout = scheduler::schedule,
            onAction = actions::add,
        )

        val dedicatedKeys = listOf(
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_MEDIA_STOP,
        )
        dedicatedKeys.forEach { keyCode ->
            assertFalse(handler.onMediaKeyEvent(keyCode, KeyEvent.ACTION_DOWN, repeatCount = 0))
            assertTrue(isHeadsetMediaKey(keyCode))
        }
        assertTrue(isHeadsetMediaKey(KeyEvent.KEYCODE_HEADSETHOOK))
        assertFalse(isHeadsetMediaKey(KeyEvent.KEYCODE_VOLUME_UP))
        assertFalse(isHeadsetMediaKey(KeyEvent.KEYCODE_VOLUME_DOWN))
        assertFalse(isHeadsetMediaKey(KeyEvent.KEYCODE_BACK))
        assertTrue(actions.isEmpty())
    }

    @Test
    fun executeHeadsetActionRespectsPlayPauseEndedIdleAndSingleVideoOptions() {
        val events = mutableListOf<String>()
        var playbackState = Player.STATE_READY
        var playWhenReady = true
        var mediaItemCount = 3
        val availableCommands = mutableSetOf(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_PREPARE,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SEEK_BACK,
        )
        val player = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getPlaybackState" -> playbackState
                "getPlayWhenReady" -> playWhenReady
                "getMediaItemCount" -> mediaItemCount
                "isCommandAvailable" -> (args[0] as Int) in availableCommands
                "pause" -> {
                    playWhenReady = false
                    events += "pause"
                    Unit
                }
                "play" -> {
                    playWhenReady = true
                    events += "play"
                    Unit
                }
                "prepare" -> {
                    playbackState = Player.STATE_READY
                    events += "prepare"
                    Unit
                }
                "seekToDefaultPosition" -> {
                    playbackState = Player.STATE_READY
                    events += "seekToDefaultPosition"
                    Unit
                }
                "seekToNext" -> {
                    events += "seekToNext"
                    Unit
                }
                "seekToPrevious" -> {
                    events += "seekToPrevious"
                    Unit
                }
                "seekForward" -> {
                    events += "seekForward"
                    Unit
                }
                "seekBack" -> {
                    events += "seekBack"
                    Unit
                }
                else -> throw UnsupportedOperationException("Unexpected Player method: ${method.name}")
            }
        } as Player

        // 播放中单击 -> 暂停；暂停中单击 -> 播放
        executeHeadsetAction(player, HeadsetAction.TogglePlayPause)
        executeHeadsetAction(player, HeadsetAction.TogglePlayPause)
        // 空闲暂停态单击 -> prepare + play
        playbackState = Player.STATE_IDLE
        playWhenReady = false
        executeHeadsetAction(player, HeadsetAction.TogglePlayPause)
        // 已播完态单击 -> 从头重播
        playbackState = Player.STATE_ENDED
        playWhenReady = true
        executeHeadsetAction(player, HeadsetAction.TogglePlayPause)
        // 多集队列下无论单集配置如何，上下曲都走时间线切换
        executeHeadsetAction(player, HeadsetAction.Next, SingleVideoHeadsetAction.SeekIncrement)
        executeHeadsetAction(player, HeadsetAction.Previous, SingleVideoHeadsetAction.SwitchInList)

        // 单集队列下按 SingleVideoHeadsetAction 分发
        mediaItemCount = 1
        executeHeadsetAction(player, HeadsetAction.Next, SingleVideoHeadsetAction.QueueOnly)
        executeHeadsetAction(player, HeadsetAction.Previous, SingleVideoHeadsetAction.QueueOnly)
        executeHeadsetAction(player, HeadsetAction.Next, SingleVideoHeadsetAction.SeekIncrement)
        executeHeadsetAction(player, HeadsetAction.Previous, SingleVideoHeadsetAction.SeekIncrement)
        executeHeadsetAction(
            player = player,
            action = HeadsetAction.Next,
            singleVideoAction = SingleVideoHeadsetAction.SwitchInList,
            onStepInSessionQueue = { delta -> events += "step:$delta" },
        )
        executeHeadsetAction(
            player = player,
            action = HeadsetAction.Previous,
            singleVideoAction = SingleVideoHeadsetAction.SwitchInList,
            onStepInSessionQueue = { delta -> events += "step:$delta" },
        )

        // 命令不可用时不触发非法调用
        availableCommands.remove(Player.COMMAND_SEEK_TO_NEXT)
        executeHeadsetAction(player, HeadsetAction.Next, SingleVideoHeadsetAction.QueueOnly)

        assertEquals(
            listOf(
                "pause",
                "play",
                "prepare",
                "play",
                "seekToDefaultPosition",
                "play",
                "seekToNext",
                "seekToPrevious",
                "seekToNext",
                "seekToPrevious",
                "seekForward",
                "seekBack",
                "step:1",
                "step:-1",
            ),
            events,
        )
    }
}
