package app.n0ull140.localbiliplayer.player

import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.common.Format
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
        val controller = PlayerController(connectPlayer = { error("unexpected player creation") })

        assertNull(controller.player.value)
        assertNull(controller.currentVideo.value)
        assertTrue(controller.sessionQueue.value.isEmpty())
        assertFalse(controller.isPlaying.value)
        assertNull(controller.currentPosition())
        assertEquals(1f, controller.playbackSpeed.value, 0f)
        assertEquals(PlaybackMode.StopAfterCurrent, controller.playbackMode.value)

        controller.setPlaybackSpeed(0f)
        controller.setPlaybackSpeed(-1f)
        controller.setPlaybackSpeed(Float.NaN)
        controller.setPlaybackSpeed(Float.POSITIVE_INFINITY)
        assertEquals(1f, controller.playbackSpeed.value, 0f)
    }

    @Test
    fun parametersConfiguredBeforeAttachApplyToAttachedPlayer() {
        val controller = PlayerController(connectPlayer = { error("unused") })
        val fake = FakePlayer(playbackState = Player.STATE_READY, isPlaying = true, playWhenReady = true)

        controller.setPlaybackSpeed(1.5f)
        controller.setPlaybackMode(PlaybackMode.RepeatOne)
        controller.attachPlayer(fake.proxy)

        assertSame(fake.proxy, controller.player.value)
        assertTrue(controller.isPlaying.value)
        assertEquals(1.5f, fake.playbackParameters.speed, 0f)
        assertEquals(Player.REPEAT_MODE_ONE, fake.repeatMode)
    }

    @Test
    fun settersAndPlayerCallbacksStaySynchronizedInBothDirections() {
        val controller = PlayerController(connectPlayer = { error("unused") })
        val fake = FakePlayer()
        controller.attachPlayer(fake.proxy)

        controller.setPlaybackSpeed(0.25f)
        controller.setPlaybackMode(PlaybackMode.LoopList)
        assertEquals(0.25f, fake.playbackParameters.speed, 0f)
        assertEquals(Player.REPEAT_MODE_ALL, fake.repeatMode)
        assertEquals(PlaybackMode.LoopList, controller.playbackMode.value)

        controller.setPlaybackMode(PlaybackMode.StopAfterCurrent)
        assertEquals(Player.REPEAT_MODE_OFF, fake.repeatMode)

        fake.dispatchPlaybackParametersChanged(PlaybackParameters(2f))
        assertEquals(2f, controller.playbackSpeed.value, 0f)
    }

    @Test
    fun reattachingOrReleasingDetachesListenerAndReleasesPreviousPlayer() {
        val controller = PlayerController(connectPlayer = { error("unused") })
        val first = FakePlayer(playbackState = Player.STATE_READY, isPlaying = true, playWhenReady = true)
        val second = FakePlayer(playbackState = Player.STATE_BUFFERING, isPlaying = false, playWhenReady = true)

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
    fun currentPositionNormalizesUnsetDurationFiltersIdleAndError() {
        val controller = PlayerController(connectPlayer = { error("unused") })
        val buffering = FakePlayer(
            playbackState = Player.STATE_BUFFERING,
            currentPosition = 0L,
            duration = C.TIME_UNSET,
        )
        controller.attachPlayer(buffering.proxy)
        assertEquals(
            PlaybackPosition(positionMs = 0L, durationMs = 0L, ended = false),
            controller.currentPosition(),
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

        fake.currentPosition = 48_000L
        fake.dispatchIsPlayingChanged(false)
        assertFalse(controller.isPlaying.value)

        fake.currentPosition = 120_000L
        fake.dispatchPlaybackStateChanged(Player.STATE_ENDED)
        assertEquals(
            PlaybackPosition(positionMs = 120_000L, durationMs = 120_000L, ended = true),
            controller.currentPosition(),
        )

        val playingForError = FakePlayer(
            playbackState = Player.STATE_READY,
            currentPosition = 60_000L,
            duration = 120_000L,
            isPlaying = true,
            playWhenReady = true,
        )
        controller.attachPlayer(playingForError.proxy)
        val error = object : PlaybackException("failed", null, ERROR_CODE_IO_UNSPECIFIED, Bundle.EMPTY, 0L) {}
        playingForError.dispatchPlayerError(error)
        assertNull(controller.currentPosition())
        assertFalse(controller.isPlaying.value)
    }

    @Test
    fun restartSeeksToZeroAndStartsPlaybackFromPausedOrEnded() {
        val controller = PlayerController(connectPlayer = { error("unused") })
        val paused = FakePlayer(
            playbackState = Player.STATE_READY,
            currentPosition = 60_000L,
            duration = 120_000L,
            isPlaying = false,
            playWhenReady = false,
        )
        controller.attachPlayer(paused.proxy)
        controller.restart()

        assertEquals(0L, paused.currentPosition)
        assertTrue(paused.playWhenReady)
        assertTrue(controller.isPlaying.value)

        val ended = FakePlayer(
            playbackState = Player.STATE_ENDED,
            currentPosition = 120_000L,
            duration = 120_000L,
            isPlaying = false,
            playWhenReady = true,
        )
        controller.attachPlayer(ended.proxy)
        controller.restart()

        assertEquals(0L, ended.currentPosition)
        assertEquals(Player.STATE_READY, ended.playbackState)
        assertTrue(ended.playWhenReady)
        assertTrue(controller.isPlaying.value)
    }

    @Test
    fun positionDiscontinuityTickIncreasesMonotonicallyOnAttachCallbackSeekAndRestart() {
        val controller = PlayerController(connectPlayer = { error("unused") })
        val fake = FakePlayer(
            playbackState = Player.STATE_READY,
            currentPosition = 12_345L,
            duration = 120_000L,
        )
        assertEquals(0L, controller.currentPositionMs())
        val initialTick = controller.positionDiscontinuityTick.value

        controller.attachPlayer(fake.proxy)
        val afterAttachTick = controller.positionDiscontinuityTick.value
        assertEquals(12_345L, controller.currentPositionMs())
        assertTrue(afterAttachTick > initialTick)

        fake.dispatchPositionDiscontinuity(20_000L)
        val afterDiscontinuityTick = controller.positionDiscontinuityTick.value
        assertEquals(20_000L, controller.currentPositionMs())
        assertTrue(afterDiscontinuityTick > afterAttachTick)

        controller.seekTo(35_000L)
        val afterSeekTick = controller.positionDiscontinuityTick.value
        assertEquals(35_000L, controller.currentPositionMs())
        assertTrue(afterSeekTick > afterDiscontinuityTick)

        controller.restart()
        val afterRestartTick = controller.positionDiscontinuityTick.value
        assertEquals(0L, controller.currentPositionMs())
        assertTrue(afterRestartTick > afterSeekTick)
    }

    @Test
    fun hasPlayerErrorTracksListenerCallbacksPreexistingErrorAndRelease() {
        val controller = PlayerController(connectPlayer = { error("unused") })
        assertFalse(controller.hasPlayerError.value)

        val fake = FakePlayer(playbackState = Player.STATE_READY, isPlaying = true, playWhenReady = true)
        controller.attachPlayer(fake.proxy)
        assertFalse(controller.hasPlayerError.value)

        val error = object : PlaybackException("failed", null, ERROR_CODE_IO_UNSPECIFIED, Bundle.EMPTY, 0L) {}
        fake.dispatchPlayerError(error)
        assertTrue(controller.hasPlayerError.value)
        assertFalse(controller.isPlaying.value)

        fake.dispatchPlayerError(null)
        assertFalse(controller.hasPlayerError.value)

        val brokenPlayer = FakePlayer(playbackState = Player.STATE_IDLE, playerError = error)
        controller.attachPlayer(brokenPlayer.proxy)
        assertTrue(controller.hasPlayerError.value)

        controller.release()
        assertFalse(controller.hasPlayerError.value)
    }

    @Test
    fun durationMsPrefersValidPlayerDurationAndFallsBackOtherwise() {
        val controller = PlayerController(connectPlayer = { error("unused") })
        assertEquals(0L, controller.durationMs())
        assertEquals(90_000L, controller.durationMs(90_000L))

        val unsetDurationPlayer = FakePlayer()
        controller.attachPlayer(unsetDurationPlayer.proxy)
        assertEquals(90_000L, controller.durationMs(90_000L))

        val readyPlayer = FakePlayer(playbackState = Player.STATE_READY, duration = 240_000L)
        controller.attachPlayer(readyPlayer.proxy)
        assertEquals(240_000L, controller.durationMs(90_000L))
    }

    @Test
    fun hasNextItemRequiresSeekToNextCommandAndNextMediaItem() {
        val controller = PlayerController(connectPlayer = { error("unused") })
        val fake = FakePlayer()
        controller.attachPlayer(fake.proxy)
        assertFalse(controller.hasNextItem.value)

        fake.availableCommands = setOf(Player.COMMAND_SEEK_TO_NEXT)
        fake.hasNextMediaItem = true
        controller.attachPlayer(fake.proxy)
        assertTrue(controller.hasNextItem.value)
    }

    @Test
    fun bufferedPositionMsUsesPlayerBufferedPosition() {
        val controller = PlayerController(connectPlayer = { error("unused") })
        assertEquals(0L, controller.bufferedPositionMs())

        val fake = FakePlayer(currentPosition = 30_000L)
        fake.bufferedPosition = 60_000L
        controller.attachPlayer(fake.proxy)
        assertEquals(60_000L, controller.bufferedPositionMs())
    }

    @Test
    fun seekToPreservesPlayWhenReadyAndClampsBounds() {
        val controller = PlayerController(connectPlayer = { error("unused") })
        assertFalse(controller.seekTo(10_000L))

        val idlePlayer = FakePlayer(playbackState = Player.STATE_IDLE, currentPosition = 5_000L)
        controller.attachPlayer(idlePlayer.proxy)
        val idleTick = controller.positionDiscontinuityTick.value
        assertFalse(controller.seekTo(10_000L))
        assertEquals(5_000L, idlePlayer.currentPosition)
        assertEquals(idleTick, controller.positionDiscontinuityTick.value)

        val playingPlayer = FakePlayer(
            playbackState = Player.STATE_READY,
            currentPosition = 10_000L,
            duration = 120_000L,
            isPlaying = true,
            playWhenReady = true,
        )
        controller.attachPlayer(playingPlayer.proxy)
        val playingTick = controller.positionDiscontinuityTick.value
        assertTrue(controller.seekTo(42_500L))
        assertEquals(42_500L, playingPlayer.currentPosition)
        assertTrue(playingPlayer.playWhenReady)
        assertTrue(controller.positionDiscontinuityTick.value > playingTick)

        val pausedPlayer = FakePlayer(
            playbackState = Player.STATE_READY,
            currentPosition = 30_000L,
            duration = 120_000L,
            isPlaying = false,
            playWhenReady = false,
        )
        controller.attachPlayer(pausedPlayer.proxy)
        assertTrue(controller.seekTo(-500L))
        assertEquals(0L, pausedPlayer.currentPosition)
        assertFalse(pausedPlayer.playWhenReady)

        assertTrue(controller.seekTo(200_000L))
        assertEquals(120_000L, pausedPlayer.currentPosition)
        assertFalse(pausedPlayer.playWhenReady)

        val error = object : PlaybackException("failed", null, ERROR_CODE_IO_UNSPECIFIED, Bundle.EMPTY, 0L) {}
        pausedPlayer.dispatchPlayerError(error)
        assertFalse(controller.seekTo(15_000L))
        assertEquals(120_000L, pausedPlayer.currentPosition)
    }

    @Test
    fun seekToWithUnknownDurationAllowsPositiveTargetsWithoutMarkingEnded() {
        val controller = PlayerController(connectPlayer = { error("unused") })
        val player = FakePlayer(
            playbackState = Player.STATE_READY,
            duration = C.TIME_UNSET,
            playWhenReady = false,
        )
        controller.attachPlayer(player.proxy)

        assertTrue(controller.seekTo(95_000L))
        assertEquals(95_000L, player.currentPosition)
    }

    @Test
    fun backgroundLifecycleTracksAutoPauseRespectsExternalControlsAndResetsOnReattach() {
        val controller = PlayerController(connectPlayer = { error("unused") })
        controller.onEnterBackground(allowBackgroundPlayback = false)
        controller.onEnterForeground()

        val playing = FakePlayer(
            playbackState = Player.STATE_READY,
            isPlaying = true,
            playWhenReady = true,
        )
        controller.attachPlayer(playing.proxy)

        // 开启后台播放时切后台不暂停
        controller.onEnterBackground(allowBackgroundPlayback = true)
        assertTrue(playing.playWhenReady)
        assertTrue(controller.isPlaying.value)

        // 关闭后台播放时切后台自动暂停，切回前台恢复
        controller.onEnterBackground(allowBackgroundPlayback = false)
        assertFalse(playing.playWhenReady)
        assertFalse(controller.isPlaying.value)
        controller.onEnterForeground()
        assertTrue(playing.playWhenReady)
        assertTrue(controller.isPlaying.value)

        // 用户手动暂停后进后台，切回前台不应强制恢复
        playing.playWhenReady = false
        playing.dispatchIsPlayingChanged(false)
        controller.onEnterBackground(allowBackgroundPlayback = false)
        controller.onEnterForeground()
        assertFalse(playing.playWhenReady)

        // 自动暂停后若用户在外部（如通知栏）恢复再手动暂停，回前台应尊重外部暂停
        playing.playWhenReady = true
        playing.dispatchIsPlayingChanged(true)
        controller.onEnterBackground(allowBackgroundPlayback = false)
        assertFalse(playing.playWhenReady)
        playing.playWhenReady = true
        playing.dispatchIsPlayingChanged(true)
        playing.playWhenReady = false
        playing.dispatchIsPlayingChanged(false)
        controller.onEnterForeground()
        assertFalse(playing.playWhenReady)

        // 切视频重绑播放器时清除残留的后台自动暂停标记
        playing.playWhenReady = true
        playing.dispatchIsPlayingChanged(true)
        controller.onEnterBackground(allowBackgroundPlayback = false)
        val pausedNext = FakePlayer(
            playbackState = Player.STATE_READY,
            isPlaying = false,
            playWhenReady = false,
        )
        controller.attachPlayer(pausedNext.proxy)
        controller.onEnterForeground()
        assertFalse(pausedNext.playWhenReady)

        // 结束、空闲或报错状态下既不触发后台暂停也不触发恢复
        val ended = FakePlayer(
            playbackState = Player.STATE_ENDED,
            playWhenReady = true,
        )
        controller.attachPlayer(ended.proxy)
        controller.onEnterBackground(allowBackgroundPlayback = false)
        assertTrue(ended.playWhenReady)
        ended.playWhenReady = false
        controller.onEnterForeground()
        assertFalse(ended.playWhenReady)

        val idle = FakePlayer(
            playbackState = Player.STATE_IDLE,
            playWhenReady = true,
        )
        controller.attachPlayer(idle.proxy)
        controller.onEnterBackground(allowBackgroundPlayback = false)
        assertTrue(idle.playWhenReady)
        idle.playWhenReady = false
        controller.onEnterForeground()
        assertFalse(idle.playWhenReady)

        val error = object : PlaybackException("failed", null, ERROR_CODE_IO_UNSPECIFIED, Bundle.EMPTY, 0L) {}
        val errored = FakePlayer(
            playbackState = Player.STATE_READY,
            playWhenReady = true,
            playerError = error,
        )
        controller.attachPlayer(errored.proxy)
        controller.onEnterBackground(allowBackgroundPlayback = false)
        assertTrue(errored.playWhenReady)
        errored.playWhenReady = false
        controller.onEnterForeground()
        assertFalse(errored.playWhenReady)
    }

    @Test
    fun playbackModeMapsRepeatModeEffectiveSinglePartAndNextErrorSkipRespectsBoundsAndLoops() {
        assertEquals(Player.REPEAT_MODE_OFF, PlaybackMode.StopAfterCurrent.toMedia3RepeatMode())
        assertEquals(Player.REPEAT_MODE_ONE, PlaybackMode.RepeatOne.toMedia3RepeatMode())
        assertEquals(Player.REPEAT_MODE_OFF, PlaybackMode.SequentialParts.toMedia3RepeatMode())
        assertEquals(Player.REPEAT_MODE_ALL, PlaybackMode.LoopParts.toMedia3RepeatMode())
        assertEquals(Player.REPEAT_MODE_OFF, PlaybackMode.SequentialList.toMedia3RepeatMode())
        assertEquals(Player.REPEAT_MODE_ALL, PlaybackMode.LoopList.toMedia3RepeatMode())

        // 单 P 视频不套用分 P 语义
        assertEquals(PlaybackMode.StopAfterCurrent, PlaybackMode.SequentialParts.effectiveFor(hasMultipleParts = false))
        assertEquals(PlaybackMode.RepeatOne, PlaybackMode.LoopParts.effectiveFor(hasMultipleParts = false))
        assertEquals(PlaybackMode.SequentialParts, PlaybackMode.SequentialParts.effectiveFor(hasMultipleParts = true))
        assertEquals(PlaybackMode.LoopParts, PlaybackMode.LoopParts.effectiveFor(hasMultipleParts = true))
        assertEquals(PlaybackMode.LoopList, PlaybackMode.LoopList.effectiveFor(hasMultipleParts = false))

        // 非自动连播模式（播完暂停 / 单集循环）报错不自动跳集
        assertNull(resolveNextIndexAfterError(0, queueSize = 3, PlaybackMode.StopAfterCurrent, consecutiveSkips = 0))
        assertNull(resolveNextIndexAfterError(0, queueSize = 3, PlaybackMode.RepeatOne, consecutiveSkips = 0))
        // 单条队列不跳过
        assertNull(resolveNextIndexAfterError(0, queueSize = 1, PlaybackMode.LoopList, consecutiveSkips = 0))
        // 顺序模式到队尾停止
        assertEquals(2, resolveNextIndexAfterError(1, queueSize = 3, PlaybackMode.SequentialList, consecutiveSkips = 0))
        assertNull(resolveNextIndexAfterError(2, queueSize = 3, PlaybackMode.SequentialList, consecutiveSkips = 0))
        // 循环模式到队尾回绕到 0，但连续失败达上限时停止防死循环
        assertEquals(0, resolveNextIndexAfterError(2, queueSize = 3, PlaybackMode.LoopList, consecutiveSkips = 0))
        assertNull(resolveNextIndexAfterError(2, queueSize = 3, PlaybackMode.LoopList, consecutiveSkips = 2))
    }

    @Test
    fun formatAudioTrackLabelFormatsMetadataAndDisambiguatesDuplicatesAndSummary() {
        assertEquals(
            "默认音轨",
            formatAudioTrackLabel(label = null, language = "und", channelCount = Format.NO_VALUE, bitrate = Format.NO_VALUE),
        )
        assertEquals(
            "立体声 · 128 kbps",
            formatAudioTrackLabel(label = null, language = null, channelCount = 2, bitrate = 128_000),
        )
        assertEquals(
            "原声 · 中文 · 立体声 · 320 kbps",
            formatAudioTrackLabel(label = " 原声 ", language = "zh-CN", channelCount = 2, bitrate = 320_000),
        )
        assertEquals(
            "中文配音 · 5.1 声道",
            formatAudioTrackLabel(label = "中文配音", language = "zh", channelCount = 6, bitrate = Format.NO_VALUE),
        )
        assertEquals(
            "日语 · 单声道",
            formatAudioTrackLabel(label = null, language = "ja", channelCount = 1, bitrate = 0),
        )

        val disambiguated = disambiguateAudioTrackLabels(
            listOf(
                AudioTrackOption(groupIndex = 0, trackIndex = 0, label = "立体声 · 128 kbps", selected = true),
                AudioTrackOption(groupIndex = 0, trackIndex = 1, label = "立体声 · 128 kbps", selected = false),
                AudioTrackOption(groupIndex = 1, trackIndex = 0, label = "日语 · 立体声", selected = false),
            ),
        )
        assertEquals(
            listOf("立体声 · 128 kbps 1", "立体声 · 128 kbps 2", "日语 · 立体声"),
            disambiguated.map(AudioTrackOption::label),
        )

        assertFalse(AudioTracksState().showMenu)
        assertFalse(AudioTracksState(tracks = disambiguated, canSelect = false).showMenu)
        assertTrue(AudioTracksState(tracks = disambiguated, canSelect = true).showMenu)
        assertEquals("立体声 · 128 kbps 1", AudioTracksState(tracks = disambiguated, canSelect = true).summary)
        assertEquals("关闭", AudioTracksState(tracks = disambiguated, isDisabled = true, canSelect = true).summary)
        assertEquals("默认音轨", AudioTracksState(canSelect = true).summary)
    }

    @Test
    fun transportControlsTogglePlayPauseAndDelegateSeekActions() {
        val fake = FakePlayer(
            playbackState = Player.STATE_READY,
            currentPosition = 30_000L,
            duration = 120_000L,
            isPlaying = true,
            playWhenReady = true,
        )
        val controller = PlayerController(connectPlayer = { fake.proxy })
        controller.attachPlayer(fake.proxy)

        assertFalse(controller.shouldShowPlayButton.value)
        controller.togglePlayPause()
        assertFalse(fake.playWhenReady)
        assertTrue(controller.shouldShowPlayButton.value)

        controller.togglePlayPause()
        assertTrue(fake.playWhenReady)
        assertFalse(controller.shouldShowPlayButton.value)

        // 播放结束态点播放会回到片头并恢复播放
        fake.playbackState = Player.STATE_ENDED
        fake.dispatchPlaybackStateChanged(Player.STATE_ENDED)
        assertTrue(controller.shouldShowPlayButton.value)
        controller.togglePlayPause()
        assertEquals(0L, fake.currentPosition)
        assertTrue(fake.playWhenReady)

        controller.seekBack()
        assertEquals(1, fake.seekBackCalls)
        controller.seekForward()
        assertEquals(1, fake.seekForwardCalls)
        assertEquals(5_000L, controller.seekBackIncrementMs())
        assertEquals(15_000L, controller.seekForwardIncrementMs())
    }

    private class FakePlayer(
        var playbackParameters: PlaybackParameters = PlaybackParameters.DEFAULT,
        var repeatMode: Int = Player.REPEAT_MODE_OFF,
        var playbackState: Int = Player.STATE_BUFFERING,
        var currentPosition: Long = 0L,
        var duration: Long = C.TIME_UNSET,
        var isPlaying: Boolean = false,
        var playWhenReady: Boolean = false,
        var playerError: PlaybackException? = null,
    ) {
        var released: Boolean = false
        var seekBackCalls: Int = 0
        var seekForwardCalls: Int = 0
        val listeners = mutableListOf<Player.Listener>()
        var availableCommands: Set<Int> = emptySet()
        var bufferedPosition: Long? = null
        var hasNextMediaItem: Boolean = false

        private fun currentIsPlaying(): Boolean =
            playWhenReady && playbackState == Player.STATE_READY && playerError == null

        private fun updatePlayWhenReady(next: Boolean) {
            val wasReady = playWhenReady
            val wasPlaying = isPlaying
            playWhenReady = next
            val nowPlaying = currentIsPlaying()
            isPlaying = nowPlaying
            listeners.toList().forEach {
                if (wasReady != next) {
                    it.onPlayWhenReadyChanged(next, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                }
                if (wasPlaying != nowPlaying) {
                    it.onIsPlayingChanged(nowPlaying)
                }
            }
        }

        val proxy: Player = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { proxyInstance, method, args ->
            when (method.name) {
                "getPlaybackParameters" -> playbackParameters
                "setPlaybackParameters" -> {
                    val next = args[0] as PlaybackParameters
                    if (playbackParameters != next) {
                        playbackParameters = next
                        listeners.toList().forEach { it.onPlaybackParametersChanged(next) }
                    }
                    Unit
                }
                "getRepeatMode" -> repeatMode
                "setRepeatMode" -> {
                    val next = args[0] as Int
                    if (repeatMode != next) {
                        repeatMode = next
                        listeners.toList().forEach { it.onRepeatModeChanged(next) }
                    }
                    Unit
                }
                "getPlaybackState" -> playbackState
                "getCurrentPosition" -> currentPosition
                "getBufferedPosition" -> bufferedPosition ?: currentPosition
                "getSeekBackIncrement" -> 5_000L
                "getSeekForwardIncrement" -> 15_000L
                "getDuration" -> duration
                "isPlaying" -> isPlaying
                "getPlayWhenReady" -> playWhenReady
                "play" -> {
                    if (playbackState == Player.STATE_ENDED) {
                        playbackState = Player.STATE_READY
                        listeners.toList().forEach { it.onPlaybackStateChanged(Player.STATE_READY) }
                    }
                    updatePlayWhenReady(true)
                    Unit
                }
                "pause" -> {
                    updatePlayWhenReady(false)
                    Unit
                }
                "seekBack" -> {
                    seekBackCalls++
                    Unit
                }
                "seekForward" -> {
                    seekForwardCalls++
                    Unit
                }
                "seekToDefaultPosition" -> {
                    currentPosition = 0L
                    Unit
                }
                "hasNextMediaItem" -> hasNextMediaItem
                "seekToNext" -> Unit
                "setPlayWhenReady" -> {
                    updatePlayWhenReady(args[0] as Boolean)
                    Unit
                }
                "getPlayerError" -> playerError
                "getCurrentMediaItemIndex" -> 0
                "getMediaItemCount" -> 0
                "isCommandAvailable" -> (args[0] as Int) in availableCommands
                "seekTo" -> {
                    val oldPos = currentPosition
                    val newPos = (args[0] as Long).coerceAtLeast(0L)
                    currentPosition = newPos
                    val oldInfo = Player.PositionInfo(null, 0, null, null, 0, oldPos, oldPos, 0, 0)
                    val newInfo = Player.PositionInfo(null, 0, null, null, 0, newPos, newPos, 0, 0)
                    listeners.toList().forEach {
                        it.onPositionDiscontinuity(oldInfo, newInfo, Player.DISCONTINUITY_REASON_SEEK)
                    }
                    if (duration > 0L && newPos >= duration) {
                        if (isPlaying) {
                            isPlaying = false
                            listeners.toList().forEach { it.onIsPlayingChanged(false) }
                        }
                        if (playbackState != Player.STATE_ENDED) {
                            playbackState = Player.STATE_ENDED
                            listeners.toList().forEach { it.onPlaybackStateChanged(Player.STATE_ENDED) }
                        }
                    } else if (playbackState == Player.STATE_ENDED) {
                        playbackState = Player.STATE_READY
                        listeners.toList().forEach { it.onPlaybackStateChanged(Player.STATE_READY) }
                        val nextPlaying = playWhenReady && playerError == null
                        if (isPlaying != nextPlaying) {
                            isPlaying = nextPlaying
                            listeners.toList().forEach { it.onIsPlayingChanged(nextPlaying) }
                        }
                    }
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
                "equals" -> args?.getOrNull(0) === proxyInstance
                "hashCode" -> System.identityHashCode(this)
                "toString" -> "FakePlayer"
                else -> throw UnsupportedOperationException("Unexpected Player method: ${method.name}")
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
            val oldInfo = Player.PositionInfo(null, 0, null, null, 0, currentPosition, currentPosition, 0, 0)
            val newInfo = Player.PositionInfo(null, 0, null, null, 0, newPositionMs, newPositionMs, 0, 0)
            currentPosition = newPositionMs
            listeners.toList().forEach {
                it.onPositionDiscontinuity(oldInfo, newInfo, Player.DISCONTINUITY_REASON_SEEK)
            }
        }

        fun dispatchPlayerError(error: PlaybackException?) {
            playerError = error
            if (error != null) {
                if (isPlaying) {
                    isPlaying = false
                    listeners.toList().forEach { it.onIsPlayingChanged(false) }
                }
                if (playbackState != Player.STATE_IDLE) {
                    playbackState = Player.STATE_IDLE
                    listeners.toList().forEach { it.onPlaybackStateChanged(Player.STATE_IDLE) }
                }
                listeners.toList().forEach {
                    it.onPlayerError(error)
                    it.onPlayerErrorChanged(error)
                }
            } else {
                listeners.toList().forEach { it.onPlayerErrorChanged(null) }
            }
        }
    }
}
