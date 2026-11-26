package com.n0ull140.localbiliplayer.player

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class PlayerControllerTest {

    @Test
    fun initialStateUsesDefaultsAndIgnoresInvalidSpeed() {
        val controller = PlayerController { error("unexpected player creation") }

        assertNull(controller.player.value)
        assertEquals(1f, controller.playbackSpeed.value, 0f)
        assertFalse(controller.repeatOne.value)

        controller.setPlaybackSpeed(0f)
        controller.setPlaybackSpeed(-1f)
        assertEquals(1f, controller.playbackSpeed.value, 0f)
    }

    @Test
    fun parametersConfiguredBeforeAttachApplyToAttachedPlayer() {
        val controller = PlayerController { error("unused") }
        val fake = FakePlayer()

        controller.setPlaybackSpeed(1.5f)
        controller.setRepeatOne(true)
        controller.attachPlayer(fake.proxy)

        assertSame(fake.proxy, controller.player.value)
        assertEquals(1.5f, fake.playbackParameters.speed, 0f)
        assertEquals(Player.REPEAT_MODE_ONE, fake.repeatMode)
    }

    @Test
    fun settersAndPlayerCallbacksStaySynchronizedInBothDirections() {
        val controller = PlayerController { error("unused") }
        val fake = FakePlayer()
        controller.attachPlayer(fake.proxy)

        controller.setPlaybackSpeed(0.25f)
        controller.setRepeatOne(true)
        assertEquals(0.25f, fake.playbackParameters.speed, 0f)
        assertEquals(Player.REPEAT_MODE_ONE, fake.repeatMode)

        fake.dispatchPlaybackParametersChanged(PlaybackParameters(2f))
        fake.dispatchRepeatModeChanged(Player.REPEAT_MODE_OFF)
        assertEquals(2f, controller.playbackSpeed.value, 0f)
        assertFalse(controller.repeatOne.value)
    }

    @Test
    fun reattachingOrReleasingDetachesListenerAndReleasesPreviousPlayer() {
        val controller = PlayerController { error("unused") }
        val first = FakePlayer()
        val second = FakePlayer()

        controller.attachPlayer(first.proxy)
        controller.attachPlayer(second.proxy)

        assertTrue(first.released)
        assertTrue(first.listeners.isEmpty())
        assertSame(second.proxy, controller.player.value)

        // 旧播放器的过期回调不得覆盖当前状态
        first.dispatchPlaybackParametersChanged(PlaybackParameters(0.5f))
        assertEquals(1f, controller.playbackSpeed.value, 0f)

        controller.release()
        assertNull(controller.player.value)
        assertTrue(second.released)
        assertTrue(second.listeners.isEmpty())
    }

    private class FakePlayer {
        var playbackParameters: PlaybackParameters = PlaybackParameters.DEFAULT
        var repeatMode: Int = Player.REPEAT_MODE_OFF
        var released: Boolean = false
        val listeners = mutableListOf<Player.Listener>()

        val proxy: Player = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getPlaybackParameters" -> playbackParameters
                "setPlaybackParameters" -> {
                    playbackParameters = args[0] as PlaybackParameters
                    Unit
                }
                "getRepeatMode" -> repeatMode
                "setRepeatMode" -> {
                    repeatMode = args[0] as Int
                    Unit
                }
                "addListener" -> {
                    listeners += args[0] as Player.Listener
                    Unit
                }
                "removeListener" -> {
                    listeners -= args[0] as Player.Listener
                    Unit
                }
                "release" -> {
                    released = true
                    Unit
                }
                "equals" -> false
                "hashCode" -> System.identityHashCode(this)
                "toString" -> "FakePlayer"
                else -> defaultValue(method.returnType)
            }
        } as Player

        fun dispatchPlaybackParametersChanged(params: PlaybackParameters) {
            playbackParameters = params
            listeners.toList().forEach { it.onPlaybackParametersChanged(params) }
        }

        fun dispatchRepeatModeChanged(mode: Int) {
            repeatMode = mode
            listeners.toList().forEach { it.onRepeatModeChanged(mode) }
        }

        private fun defaultValue(returnType: Class<*>): Any? = when (returnType) {
            java.lang.Boolean.TYPE -> false
            java.lang.Integer.TYPE -> 0
            java.lang.Long.TYPE -> 0L
            java.lang.Float.TYPE -> 0f
            java.lang.Double.TYPE -> 0.0
            else -> null
        }
    }
}
