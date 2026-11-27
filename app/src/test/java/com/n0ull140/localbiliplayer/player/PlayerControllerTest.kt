package com.n0ull140.localbiliplayer.player

import android.os.Bundle
import androidx.media3.common.PlaybackException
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
        val controller = PlayerController(createPlayer = { _, _ -> error("unexpected player creation") })

        assertNull(controller.player.value)
        assertFalse(controller.isPlaying.value)
        assertNull(controller.currentPosition())
        assertEquals(1f, controller.playbackSpeed.value, 0f)
        assertFalse(controller.repeatOne.value)

        controller.setPlaybackSpeed(0f)
        controller.setPlaybackSpeed(-1f)
        controller.setPlaybackSpeed(Float.NaN)
        controller.setPlaybackSpeed(Float.POSITIVE_INFINITY)
        assertEquals(1f, controller.playbackSpeed.value, 0f)
    }

    @Test
    fun parametersConfiguredBeforeAttachApplyToAttachedPlayer() {
        val controller = PlayerController(createPlayer = { _, _ -> error("unused") })
        val fake = FakePlayer(isPlaying = true)

        controller.setPlaybackSpeed(1.5f)
        controller.setRepeatOne(true)
        controller.attachPlayer(fake.proxy)

        assertSame(fake.proxy, controller.player.value)
        assertTrue(controller.isPlaying.value)
        assertEquals(1.5f, fake.playbackParameters.speed, 0f)
        assertEquals(Player.REPEAT_MODE_ONE, fake.repeatMode)
    }

    @Test
    fun settersAndPlayerCallbacksStaySynchronizedInBothDirections() {
        val controller = PlayerController(createPlayer = { _, _ -> error("unused") })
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
        val controller = PlayerController(createPlayer = { _, _ -> error("unused") })
        val first = FakePlayer(isPlaying = true)
        val second = FakePlayer(isPlaying = false)

        controller.attachPlayer(first.proxy)
        assertTrue(controller.isPlaying.value)

        controller.attachPlayer(second.proxy)
        assertTrue(first.released)
        assertTrue(first.listeners.isEmpty())
        assertSame(second.proxy, controller.player.value)
        assertFalse(controller.isPlaying.value)

        // 旧播放器的过期回调不得覆盖当前状态
        first.dispatchPlaybackParametersChanged(PlaybackParameters(0.5f))
        assertEquals(1f, controller.playbackSpeed.value, 0f)

        controller.release()
        assertNull(controller.player.value)
        assertFalse(controller.isPlaying.value)
        assertTrue(second.released)
        assertTrue(second.listeners.isEmpty())
    }

    @Test
    fun currentPositionFiltersIdleAndErrorAndEmitsCheckpointsOnPauseAndEnd() {
        val checkpoints = mutableListOf<PlaybackPosition>()
        val controller = PlayerController(
            createPlayer = { _, _ -> error("unused") },
            onProgressCheckpoint = { checkpoints += it },
        )
        val fake = FakePlayer(
            playbackState = Player.STATE_IDLE,
            currentPosition = 32_000L,
            duration = 120_000L,
        )
        controller.attachPlayer(fake.proxy)

        assertNull(controller.currentPosition())

        fake.playbackState = Player.STATE_READY
        assertEquals(
            PlaybackPosition(positionMs = 32_000L, durationMs = 120_000L, ended = false),
            controller.currentPosition(),
        )

        fake.dispatchIsPlayingChanged(true)
        assertTrue(controller.isPlaying.value)
        assertTrue(checkpoints.isEmpty())

        fake.currentPosition = 48_000L
        fake.dispatchIsPlayingChanged(false)
        assertFalse(controller.isPlaying.value)
        assertEquals(
            listOf(PlaybackPosition(positionMs = 48_000L, durationMs = 120_000L, ended = false)),
            checkpoints,
        )

        fake.currentPosition = 120_000L
        fake.dispatchPlaybackStateChanged(Player.STATE_ENDED)
        assertEquals(
            PlaybackPosition(positionMs = 120_000L, durationMs = 120_000L, ended = true),
            checkpoints.last(),
        )

        fake.playerError = object : PlaybackException("failed", null, ERROR_CODE_IO_UNSPECIFIED, Bundle.EMPTY, 0L) {}
        assertNull(controller.currentPosition())
    }

    @Test
    fun restartSeeksToZeroAndStartsPlayback() {
        val controller = PlayerController(createPlayer = { _, _ -> error("unused") })
        val fake = FakePlayer(
            playbackState = Player.STATE_READY,
            currentPosition = 60_000L,
            playWhenReady = false,
        )
        controller.attachPlayer(fake.proxy)

        controller.restart()

        assertEquals(0L, fake.currentPosition)
        assertTrue(fake.playWhenReady)
    }

    @Test
    fun positionDiscontinuityTickUpdatesOnAttachRestartAndSeekCallback() {
        val controller = PlayerController(createPlayer = { _, _ -> error("unused") })
        val fake = FakePlayer(currentPosition = 12_345L)
        assertEquals(0L, controller.currentPositionMs())
        val initialTick = controller.positionDiscontinuityTick.value

        controller.attachPlayer(fake.proxy)
        assertEquals(12_345L, controller.currentPositionMs())
        assertEquals(initialTick + 1, controller.positionDiscontinuityTick.value)

        fake.dispatchPositionDiscontinuity(20_000L)
        assertEquals(20_000L, controller.currentPositionMs())
        assertEquals(initialTick + 2, controller.positionDiscontinuityTick.value)

        controller.restart()
        assertEquals(0L, controller.currentPositionMs())
        assertEquals(initialTick + 3, controller.positionDiscontinuityTick.value)
    }

    @Test
    fun hasPlayerErrorTracksListenerCallbacksPreexistingErrorAndRelease() {
        val controller = PlayerController(createPlayer = { _, _ -> error("unused") })
        assertFalse(controller.hasPlayerError.value)

        val fake = FakePlayer()
        controller.attachPlayer(fake.proxy)
        assertFalse(controller.hasPlayerError.value)

        val error = object : PlaybackException("failed", null, ERROR_CODE_IO_UNSPECIFIED, Bundle.EMPTY, 0L) {}
        fake.dispatchPlayerError(error)
        assertTrue(controller.hasPlayerError.value)

        fake.dispatchPlayerError(null)
        assertFalse(controller.hasPlayerError.value)

        val brokenPlayer = FakePlayer(playerError = error)
        controller.attachPlayer(brokenPlayer.proxy)
        assertTrue(controller.hasPlayerError.value)

        controller.release()
        assertFalse(controller.hasPlayerError.value)
    }

    private class FakePlayer(
        var playbackParameters: PlaybackParameters = PlaybackParameters.DEFAULT,
        var repeatMode: Int = Player.REPEAT_MODE_OFF,
        var playbackState: Int = Player.STATE_READY,
        var currentPosition: Long = 0L,
        var duration: Long = 0L,
        var isPlaying: Boolean = false,
        var playWhenReady: Boolean = true,
        var playerError: PlaybackException? = null,
    ) {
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
                "getPlaybackState" -> playbackState
                "getCurrentPosition" -> currentPosition
                "getDuration" -> duration
                "isPlaying" -> isPlaying
                "getPlayWhenReady" -> playWhenReady
                "setPlayWhenReady" -> {
                    playWhenReady = args[0] as Boolean
                    Unit
                }
                "getPlayerError" -> playerError
                "seekTo" -> {
                    currentPosition = args[0] as Long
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

        fun dispatchIsPlayingChanged(playing: Boolean) {
            isPlaying = playing
            listeners.toList().forEach { it.onIsPlayingChanged(playing) }
        }

        fun dispatchPlaybackStateChanged(state: Int) {
            playbackState = state
            listeners.toList().forEach { it.onPlaybackStateChanged(state) }
        }

        fun dispatchPositionDiscontinuity(newPositionMs: Long) {
            val dummy = Player.PositionInfo(null, 0, null, null, 0, newPositionMs, newPositionMs, 0, 0)
            currentPosition = newPositionMs
            listeners.toList().forEach {
                it.onPositionDiscontinuity(dummy, dummy, Player.DISCONTINUITY_REASON_SEEK)
            }
        }

        fun dispatchPlayerError(error: PlaybackException?) {
            playerError = error
            listeners.toList().forEach {
                if (error != null) it.onPlayerError(error)
                it.onPlayerErrorChanged(error)
            }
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
