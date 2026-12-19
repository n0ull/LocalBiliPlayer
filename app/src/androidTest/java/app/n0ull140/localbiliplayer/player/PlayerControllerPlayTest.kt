package app.n0ull140.localbiliplayer.player

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import androidx.core.os.BundleCompat
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy
import android.media.session.MediaController as PlatformMediaController
import android.media.session.MediaSession as PlatformMediaSession

@UnstableApi
@RunWith(AndroidJUnit4::class)
class PlayerControllerPlayTest {

    @Test
    fun playReusesConnectionSelectsInPlaceSwitchesModeWithoutReloadAndHandlesTransitions() = runBlocking {
        val events = mutableListOf<String>()
        val checkpoints = mutableListOf<Pair<String, PlaybackPosition>>()
        val created = mutableListOf<StubPlayer>()
        val a1p1 = video(aid = "a_1", cid = "c_1", pageIndex = 1)
        val a1p2 = video(aid = "a_1", cid = "c_2", pageIndex = 2)
        val a2p1 = video(aid = "a_2", cid = "c_3", pageIndex = 1)
        val fullQueue = listOf(a1p1, a1p2, a2p1)
        val commands = Player.Commands.Builder()
            .add(Player.COMMAND_CHANGE_MEDIA_ITEMS)
            .build()
        val pauseAtEndHistory = mutableListOf<Boolean>()
        val controller = PlayerController(
            connectPlayer = {
                events += "connect"
                StubPlayer(tag = "session", events = events, availableCommands = commands)
                    .also { created += it }
                    .proxy
            },
            setPauseAtEnd = { _, enabled -> pauseAtEndHistory += enabled },
            groupItemsFor = { video -> fullQueue.filter { it.aid == video.aid } },
            onProgressCheckpoint = { item, pos -> checkpoints += videoMediaId(item) to pos },
        )
        controller.setPlaybackSpeed(1.5f)

        // 1. 首次播放（默认 StopAfterCurrent）：建立 1 次连接，保留完整列表并开启片尾暂停
        controller.play(a1p1, queue = fullQueue, startPositionMs = -500L)
        assertEquals(1, created.size)
        val stub = created.single()
        assertSame(stub.proxy, controller.player.value)
        assertEquals(a1p1, controller.currentVideo.value)
        assertEquals(fullQueue, controller.sessionQueue.value)
        assertEquals(listOf("a_1_c_1", "a_1_c_2", "a_2_c_3"), stub.mediaItems.map(MediaItem::mediaId))
        assertEquals(0, stub.currentMediaItemIndex)
        assertEquals(0L, stub.currentPosition)
        assertEquals(1.5f, stub.playbackParameters.speed, 0f)
        assertEquals(Player.REPEAT_MODE_OFF, stub.repeatMode)
        assertTrue(pauseAtEndHistory.last())

        // 2. 切到列表循环：完整列表已在时间线内，零重载零改动，关闭片尾暂停
        val setCountBeforeModeSwitch = stub.setMediaItemsCalls
        controller.setPlaybackMode(PlaybackMode.LoopList)
        assertEquals(setCountBeforeModeSwitch, stub.setMediaItemsCalls)
        assertEquals(Player.REPEAT_MODE_ALL, stub.repeatMode)
        assertFalse(pauseAtEndHistory.last())
        assertEquals(listOf("a_1_c_1", "a_1_c_2", "a_2_c_3"), stub.mediaItems.map(MediaItem::mediaId))
        assertEquals(0, stub.currentMediaItemIndex)

        // 3. 在队列内手动选集：复用同一连接与时间线，直接 seekTo(index, pos)，并先为上一集存进度
        stub.currentPosition = 35_000L
        controller.selectVideo(a2p1, startPositionMs = 42_000L)
        assertEquals(1, created.size)
        assertEquals(setCountBeforeModeSwitch, stub.setMediaItemsCalls)
        assertEquals(2, stub.currentMediaItemIndex)
        assertEquals(42_000L, stub.currentPosition)
        assertEquals(a2p1, controller.currentVideo.value)
        assertEquals("a_1_c_1" to PlaybackPosition(35_000L, 120_000L, ended = false), checkpoints.last())

        // 4. 在单 P 视频 a_2 上切到分 P 连播：按单集播完暂停生效，保留完整列表并开启片尾暂停
        controller.setPlaybackMode(PlaybackMode.SequentialParts)
        assertEquals(setCountBeforeModeSwitch, stub.setMediaItemsCalls)
        assertEquals(Player.REPEAT_MODE_OFF, stub.repeatMode)
        assertTrue(pauseAtEndHistory.last())
        assertEquals(listOf("a_1_c_1", "a_1_c_2", "a_2_c_3"), stub.mediaItems.map(MediaItem::mediaId))
        assertEquals(2, stub.currentMediaItemIndex)

        // 5. 切回多 P 视频 a_1（仍为分 P 连播）：时间线收拢为 a_1 的分 P 列表，关闭片尾暂停
        controller.selectVideo(a1p1, startPositionMs = 0L)
        assertFalse(pauseAtEndHistory.last())
        assertEquals(listOf("a_1_c_1", "a_1_c_2"), stub.mediaItems.map(MediaItem::mediaId))
        assertEquals(0, stub.currentMediaItemIndex)

        // 6. 切回列表连播并模拟后台自动连播切集：旧视频落盘 ended=true，currentVideo 跟随切到下一集
        controller.setPlaybackMode(PlaybackMode.SequentialList)
        assertEquals(listOf("a_1_c_1", "a_1_c_2", "a_2_c_3"), stub.mediaItems.map(MediaItem::mediaId))
        assertEquals(0, stub.currentMediaItemIndex)
        stub.dispatchAutoTransition(fromIndex = 1, toIndex = 2, oldPosMs = 119_500L)
        assertEquals("a_1_c_2" to PlaybackPosition(120_000L, 120_000L, ended = true), checkpoints.last())
        assertEquals(a2p1, controller.currentVideo.value)

        // 7. 移除非当前失效条目：同步更新 sessionQueue 与播放器时间线
        controller.removeFromQueue(a1p2)
        assertEquals(listOf(a1p1, a2p1), controller.sessionQueue.value)
        assertEquals(listOf("a_1_c_1", "a_2_c_3"), stub.mediaItems.map(MediaItem::mediaId))

        controller.release()
        assertTrue(stub.released)
    }

    @Test
    fun refreshGroupQueueExpandsToCollectionWithoutReloadWhenIntegratedMidPlayback() = runBlocking {
        val a1 = video(aid = "a_1", cid = "c_1", pageIndex = 1)
        val a2 = video(aid = "a_2", cid = "c_2", pageIndex = 1)
        val a3 = video(aid = "a_3", cid = "c_3", pageIndex = 1)
        val fullQueue = listOf(a1, a2, a3)
        var integrated = false
        val pauseAtEndHistory = mutableListOf<Boolean>()
        val commands = Player.Commands.Builder()
            .add(Player.COMMAND_CHANGE_MEDIA_ITEMS)
            .build()
        val stub = StubPlayer(tag = "col", events = mutableListOf(), availableCommands = commands)
        val controller = PlayerController(
            connectPlayer = { stub.proxy },
            setPauseAtEnd = { _, enabled -> pauseAtEndHistory += enabled },
            initialPlaybackMode = PlaybackMode.SequentialParts,
            groupItemsFor = { current ->
                if (integrated && (current.aid == "a_1" || current.aid == "a_2")) {
                    listOf(a1, a2)
                } else {
                    listOf(current)
                }
            },
        )

        // 整合前 a_1 属于单集：保留完整列表并开启片尾暂停
        controller.play(a1, queue = fullQueue)
        assertEquals(listOf("a_1_c_1", "a_2_c_2", "a_3_c_3"), stub.mediaItems.map(MediaItem::mediaId))
        assertTrue(pauseAtEndHistory.last())
        val setCallsBefore = stub.setMediaItemsCalls

        // 播放页内整合合集后刷新队列：无缝收拢为合集队列 [a_1, a_2] 并关闭片尾暂停，不触发重载
        integrated = true
        controller.refreshGroupQueue()
        assertEquals(setCallsBefore, stub.setMediaItemsCalls)
        assertEquals(listOf("a_1_c_1", "a_2_c_2"), stub.mediaItems.map(MediaItem::mediaId))
        assertEquals(0, stub.currentMediaItemIndex)
        assertFalse(pauseAtEndHistory.last())

        controller.release()
    }

    @Test
    fun playerErrorAutoSkipsBrokenItemInQueueAndStopsWhenAllItemsFail() = runBlocking {
        val events = mutableListOf<String>()
        val failedIds = mutableListOf<String>()
        val v1 = video(aid = "a_1", cid = "c_1", pageIndex = 1)
        val v2 = video(aid = "a_2", cid = "c_2", pageIndex = 1)
        val commands = Player.Commands.Builder()
            .add(Player.COMMAND_CHANGE_MEDIA_ITEMS)
            .build()
        val stub = StubPlayer(tag = "skip", events = events, availableCommands = commands)
        val controller = PlayerController(
            connectPlayer = { stub.proxy },
            initialPlaybackMode = PlaybackMode.LoopList,
            onItemPlaybackError = { item, _ -> failedIds += videoMediaId(item) },
        )

        controller.play(v1, queue = listOf(v1, v2))
        assertEquals(v1, controller.currentVideo.value)

        // v1 报错时自动跳到 v2，不置 hasPlayerError
        val ioError = object : PlaybackException("missing", null, ERROR_CODE_IO_FILE_NOT_FOUND, Bundle.EMPTY, 0L) {}
        stub.dispatchPlayerError(ioError)
        assertEquals(v2, controller.currentVideo.value)
        assertEquals(1, stub.currentMediaItemIndex)
        assertFalse(controller.hasPlayerError.value)
        assertEquals(listOf("a_1_c_1"), failedIds)

        // v2 也报错时连续跳过达到队列上限，停止跳过并置 hasPlayerError=true
        stub.dispatchPlayerError(ioError)
        assertTrue(controller.hasPlayerError.value)
        assertEquals(listOf("a_1_c_1", "a_2_c_2"), failedIds)
    }

    @Test
    fun playbackServiceAcceptsLargeQueueOverMediaControllerIpcWithoutTransactionOverflow() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val longBaseUri = "content://com.android.externalstorage.documents/tree/" +
            "primary%3AAndroid%2Fdata%2Ftv.danmaku.bili%2Fdownload/document/" +
            "primary%3AAndroid%2Fdata%2Ftv.danmaku.bili%2Fdownload"
        val largeQueue = (1..600).map { index ->
            video(aid = "100000$index", cid = "200000$index", pageIndex = 1).copy(
                title = "【测试大队列】第 $index 个本地缓存视频标题用于验证 MediaSession Binder 分片传输",
                ownerName = "测试UP主_$index",
                videoUri = Uri.parse("$longBaseUri%2F100000$index%2Fc_200000$index%2F80%2Fvideo.m4s"),
                audioUri = Uri.parse("$longBaseUri%2F100000$index%2Fc_200000$index%2F80%2Faudio.m4s"),
                coverUri = Uri.parse("$longBaseUri%2F100000$index%2Fc_200000$index%2Fcover.jpg"),
            )
        }
        val mediaItems = largeQueue.map(VideoItem::toPlaybackMediaItem)
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        val controller = future.get()
        try {
            withContext(Dispatchers.Main) {
                controller.setMediaItems(mediaItems, 300, 0L)
                assertEquals(600, controller.mediaItemCount)
                assertEquals("100000301_200000301", controller.currentMediaItem?.mediaId)

                // 模拟切回单集再切回大列表（removeMediaItems + addMediaItems 分片 IPC）
                controller.removeMediaItems(301, 600)
                controller.removeMediaItems(0, 300)
                assertEquals(1, controller.mediaItemCount)
                controller.addMediaItems(0, mediaItems.subList(0, 300))
                controller.addMediaItems(mediaItems.subList(301, 600))
                assertEquals(600, controller.mediaItemCount)
                assertEquals(300, controller.currentMediaItemIndex)
            }
        } finally {
            withContext(Dispatchers.Main) {
                stopAndReleasePlayer(controller)
            }
        }
    }

    @Test
    fun playbackServiceExposesPlatformTokenAndRoutesHeadsetMultiTapAndDedicatedMediaKeys() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val queue = listOf(
            video(aid = "a_1", cid = "c_1", pageIndex = 1),
            video(aid = "a_1", cid = "c_2", pageIndex = 2),
            video(aid = "a_1", cid = "c_3", pageIndex = 3),
        ).map(VideoItem::toPlaybackMediaItem)
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val controller = MediaController.Builder(context, token).buildAsync().get()
        try {
            val platformToken = withContext(Dispatchers.Main) {
                controller.setMediaItems(queue, 0, 0L)
                controller.playWhenReady = false
                BundleCompat.getParcelable(
                    controller.sessionExtras,
                    EXTRA_PLATFORM_SESSION_TOKEN,
                    PlatformMediaSession.Token::class.java,
                )
            }
            assertNotNull(platformToken)
            val platformController = PlatformMediaController(context, requireNotNull(platformToken))

            fun sendMediaKey(keyCode: Int) {
                platformController.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                platformController.dispatchMediaButtonEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            }

            // 蓝牙专用 NEXT 键零延迟直达下一集（0 -> 1）
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            awaitCondition { withContext(Dispatchers.Main) { controller.currentMediaItemIndex == 1 } }

            // 有线单键双击 KEYCODE_HEADSETHOOK 切到下一集（1 -> 2）
            sendMediaKey(KeyEvent.KEYCODE_HEADSETHOOK)
            sendMediaKey(KeyEvent.KEYCODE_HEADSETHOOK)
            awaitCondition { withContext(Dispatchers.Main) { controller.currentMediaItemIndex == 2 } }

            // 有线单键三击 KEYCODE_HEADSETHOOK 立即切回上一集（2 -> 1）
            sendMediaKey(KeyEvent.KEYCODE_HEADSETHOOK)
            sendMediaKey(KeyEvent.KEYCODE_HEADSETHOOK)
            sendMediaKey(KeyEvent.KEYCODE_HEADSETHOOK)
            awaitCondition { withContext(Dispatchers.Main) { controller.currentMediaItemIndex == 1 } }

            // 有线单键单击 KEYCODE_HEADSETHOOK 切换播放状态
            val beforeToggle = withContext(Dispatchers.Main) { controller.playWhenReady }
            sendMediaKey(KeyEvent.KEYCODE_HEADSETHOOK)
            awaitCondition { withContext(Dispatchers.Main) { controller.playWhenReady != beforeToggle } }
        } finally {
            withContext(Dispatchers.Main) {
                stopAndReleasePlayer(controller)
            }
        }
    }

    @Test
    fun stopAtEndAwarePlayerReplaysCurrentOnPlayAndStartsNextOnSeekToNext() {
        val events = mutableListOf<String>()
        val listeners = mutableListOf<Player.Listener>()
        var pauseAtEnd = false
        val fakeExoPlayer = Proxy.newProxyInstance(
            ExoPlayer::class.java.classLoader,
            arrayOf(ExoPlayer::class.java),
        ) { _, method, args ->
            when (method.name) {
                "addListener" -> {
                    listeners += args[0] as Player.Listener
                    Unit
                }
                "removeListener" -> {
                    listeners -= args[0] as Player.Listener
                    Unit
                }
                "setPauseAtEndOfMediaItems" -> {
                    pauseAtEnd = args[0] as Boolean
                    Unit
                }
                "seekToDefaultPosition" -> {
                    events += "seekToDefaultPosition"
                    Unit
                }
                "play" -> {
                    events += "play"
                    Unit
                }
                "setPlayWhenReady" -> {
                    events += "setPlayWhenReady:${args[0]}"
                    Unit
                }
                "seekForward" -> {
                    events += "seekForward"
                    Unit
                }
                "seekToNext" -> {
                    events += "seekToNext"
                    Unit
                }
                "release" -> {
                    events += "release"
                    Unit
                }
                else -> throw UnsupportedOperationException("Unexpected ExoPlayer method: ${method.name}")
            }
        } as ExoPlayer

        val wrapped = StopAtEndAwarePlayer(fakeExoPlayer)
        wrapped.setPauseAtEndEnabled(true)
        assertTrue(pauseAtEnd)

        // 1. 播完自动停在片尾后按 play() -> 先回到本集开头再播
        listeners.toList().forEach {
            it.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
        }
        wrapped.play()
        assertEquals(listOf("seekToDefaultPosition", "play"), events)

        // 2. 再次停在片尾后按 setPlayWhenReady(true) -> 同样先回开头再播
        events.clear()
        listeners.toList().forEach {
            it.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
        }
        wrapped.playWhenReady = true
        assertEquals(listOf("seekToDefaultPosition", "setPlayWhenReady:true"), events)

        // 3. 停在片尾后按 seekForward() -> 忽略，不越界切集；再按 seekToNext() -> 直接切到下一集并起播
        events.clear()
        listeners.toList().forEach {
            it.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
        }
        wrapped.seekForward()
        assertTrue(events.isEmpty())
        wrapped.seekToNext()
        assertEquals(listOf("seekToNext", "play"), events)

        // 4. 非片尾暂停态下 seekForward() 正常透传
        events.clear()
        wrapped.seekForward()
        assertEquals(listOf("seekForward"), events)

        // 4. 停在片尾后手动拖动进度条再按 play() -> 不回开头，直接继续播
        events.clear()
        listeners.toList().forEach {
            it.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM)
        }
        val pos = Player.PositionInfo(null, 0, null, null, 0, 30_000L, 30_000L, 0, 0)
        listeners.toList().forEach {
            it.onPositionDiscontinuity(pos, pos, Player.DISCONTINUITY_REASON_SEEK)
        }
        wrapped.play()
        assertEquals(listOf("play"), events)

        wrapped.release()
        assertTrue(listeners.isEmpty())
    }

    private suspend fun awaitCondition(timeoutMs: Long = 2_000L, predicate: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (predicate()) return
            delay(50L)
        }
        assertTrue("Condition was not met within ${timeoutMs}ms", predicate())
    }

    @Test
    fun playbackMediaItemPreservesAudioUriAndRestoresVideoUriAfterBundling() {
        val sample = video("c_42").copy(
            videoUri = Uri.parse("content://bili/video.m4s"),
            audioUri = Uri.parse("content://bili/audio.m4s"),
            coverUri = Uri.parse("content://bili/cover.jpg"),
        )
        val item = sample.toPlaybackMediaItem()

        assertEquals("a_1_c_42", item.mediaId)
        assertEquals(sample.title, item.mediaMetadata.title?.toString())
        assertEquals(sample.ownerName, item.mediaMetadata.artist?.toString())
        assertEquals(sample.coverUri, item.mediaMetadata.artworkUri)
        assertEquals(sample.videoUri, item.localConfiguration?.uri)
        assertEquals(sample.audioUri, item.extractAudioUri())

        // 模拟 MediaController -> MediaSession 跨 IPC 序列化剥离 localConfiguration 后的还原
        val withoutLocalConfig = MediaItem.Builder()
            .setMediaId(item.mediaId)
            .setMediaMetadata(item.mediaMetadata)
            .setRequestMetadata(item.requestMetadata)
            .build()
        assertEquals(null, withoutLocalConfig.localConfiguration)
        val resolved = resolvePlaybackMediaItems(listOf(withoutLocalConfig)).single()
        assertEquals(sample.videoUri, resolved.localConfiguration?.uri)
        assertEquals(sample.audioUri, resolved.extractAudioUri())

        // MergingMediaSource 应保留原始 MediaItem 的标题、UP 主与封面供媒体通知栏展示
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val mergedSource = BiliMediaSourceFactory(context).createMediaSource(resolved)
        assertEquals(sample.title, mergedSource.mediaItem.mediaMetadata.title?.toString())
        assertEquals(sample.ownerName, mergedSource.mediaItem.mediaMetadata.artist?.toString())
        assertEquals(sample.coverUri, mergedSource.mediaItem.mediaMetadata.artworkUri)
    }

    @Test
    fun stopAndReleasePlayerStopsClearsMediaItemsAndReleasesWhenSupported() {
        val events = mutableListOf<String>()
        val commands = Player.Commands.Builder()
            .add(Player.COMMAND_STOP)
            .add(Player.COMMAND_CHANGE_MEDIA_ITEMS)
            .build()
        val stub = StubPlayer(tag = "bg", events = events, availableCommands = commands)

        stopAndReleasePlayer(stub.proxy)

        assertEquals(listOf("stop:bg", "clearMediaItems:bg", "release:bg"), events)
        assertTrue(stub.released)
    }

    @Test
    fun playFailureSetsErrorWithoutCrashing() = runBlocking {
        val controller = PlayerController(
            connectPlayer = { throw IllegalStateException("service failed") },
        )

        controller.play(video("c_err"))

        assertTrue(controller.hasPlayerError.value)
        assertEquals(null, controller.player.value)
    }

    @Test
    fun audioTracksExposeSupportedTracksSupportSelectDisableAndResetOnRelease() {
        val videoGroup = TrackGroup(
            "video",
            Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).build(),
        )
        val audioGroupA = TrackGroup(
            "audio_a",
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_AAC)
                .setChannelCount(2)
                .setAverageBitrate(128_000)
                .build(),
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_AAC)
                .setChannelCount(2)
                .setAverageBitrate(128_000)
                .build(),
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_AAC)
                .setLabel("不支持音轨")
                .build(),
        )
        val audioGroupB = TrackGroup(
            "audio_b",
            Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_AAC)
                .setLanguage("ja")
                .setChannelCount(2)
                .build(),
        )
        val tracks = Tracks(
            listOf(
                Tracks.Group(videoGroup, false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(true)),
                Tracks.Group(
                    audioGroupA,
                    false,
                    intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED, C.FORMAT_UNSUPPORTED_SUBTYPE),
                    booleanArrayOf(true, false, false),
                ),
                Tracks.Group(audioGroupB, false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(false)),
            ),
        )
        val commands = Player.Commands.Builder()
            .add(Player.COMMAND_GET_TRACKS)
            .add(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)
            .build()
        val stub = StubPlayer(
            tag = "audio",
            events = mutableListOf(),
            availableCommands = commands,
            currentTracks = tracks,
        )
        val controller = PlayerController(connectPlayer = { error("unused") })

        controller.attachPlayer(stub.proxy)
        val initial = controller.audioTracks.value
        assertTrue(initial.showMenu)
        assertFalse(initial.isDisabled)
        assertEquals(3, initial.tracks.size)
        assertEquals(
            listOf("立体声 · 128 kbps 1", "立体声 · 128 kbps 2", "日语 · 立体声"),
            initial.tracks.map(AudioTrackOption::label),
        )
        assertEquals(listOf(true, false, false), initial.tracks.map(AudioTrackOption::selected))
        assertEquals("立体声 · 128 kbps 1", initial.summary)

        controller.selectAudioTrack(initial.tracks[2])
        val afterSelect = controller.audioTracks.value
        assertFalse(afterSelect.isDisabled)
        assertEquals(listOf(false, false, true), afterSelect.tracks.map(AudioTrackOption::selected))
        assertEquals("日语 · 立体声", afterSelect.summary)
        assertEquals(listOf(0), stub.trackSelectionParameters.overrides[audioGroupB]?.trackIndices)

        controller.disableAudioTrack()
        val afterDisable = controller.audioTracks.value
        assertTrue(afterDisable.isDisabled)
        assertEquals(listOf(false, false, false), afterDisable.tracks.map(AudioTrackOption::selected))
        assertEquals("关闭", afterDisable.summary)
        assertTrue(C.TRACK_TYPE_AUDIO in stub.trackSelectionParameters.disabledTrackTypes)
        assertTrue(stub.trackSelectionParameters.overrides.isEmpty())

        controller.selectAudioTrack(initial.tracks[1])
        val afterReenable = controller.audioTracks.value
        assertFalse(afterReenable.isDisabled)
        assertEquals(listOf(false, true, false), afterReenable.tracks.map(AudioTrackOption::selected))
        assertEquals("立体声 · 128 kbps 2", afterReenable.summary)

        controller.selectAudioTrack(AudioTrackOption(groupIndex = 0, trackIndex = 0, label = "video", selected = false))
        controller.selectAudioTrack(AudioTrackOption(groupIndex = 1, trackIndex = 2, label = "unsupported", selected = false))
        assertEquals("立体声 · 128 kbps 2", controller.audioTracks.value.summary)

        stub.dispatchAvailableCommandsChanged(Player.Commands.Builder().add(Player.COMMAND_GET_TRACKS).build())
        assertFalse(controller.audioTracks.value.showMenu)

        controller.release()
        assertEquals(AudioTracksState(), controller.audioTracks.value)
    }

    private fun video(cid: String, aid: String = "a_1", pageIndex: Int = 1) = VideoItem(
        aid = aid,
        cid = cid,
        title = "测试视频",
        ownerName = "作者",
        durationMs = 120_000L,
        qualityLabel = "1080P",
        width = 1920,
        height = 1080,
        pageIndex = pageIndex,
        timeCreateStamp = 1_000L,
        playable = true,
        videoUri = Uri.EMPTY,
        audioUri = Uri.EMPTY,
        indexUri = null,
        coverUri = null,
    )

    private class StubPlayer(
        private val tag: String,
        private val events: MutableList<String>,
        var availableCommands: Player.Commands = Player.Commands.EMPTY,
        var currentTracks: Tracks = Tracks.EMPTY,
        var trackSelectionParameters: TrackSelectionParameters = TrackSelectionParameters.DEFAULT,
    ) {
        var playbackParameters: PlaybackParameters = PlaybackParameters.DEFAULT
        var repeatMode: Int = Player.REPEAT_MODE_OFF
        var playbackState: Int = Player.STATE_READY
        var currentPosition: Long = 0L
        var duration: Long = 120_000L
        var playWhenReady: Boolean = false
        var playerError: PlaybackException? = null
        var currentMediaItemIndex: Int = 0
        val mediaItems = mutableListOf<MediaItem>()
        var setMediaItemsCalls: Int = 0
        var released: Boolean = false
        val listeners = mutableListOf<Player.Listener>()

        private fun currentIsPlaying(): Boolean =
            playWhenReady && playbackState == Player.STATE_READY && playerError == null

        private fun updatePlayWhenReady(next: Boolean) {
            val wasReady = playWhenReady
            val wasPlaying = currentIsPlaying()
            playWhenReady = next
            val nowPlaying = currentIsPlaying()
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
                "isPlaying" -> currentIsPlaying()
                "getPlayWhenReady" -> playWhenReady
                "setPlayWhenReady" -> {
                    updatePlayWhenReady(args[0] as Boolean)
                    Unit
                }
                "getPlayerError" -> playerError
                "isCommandAvailable" -> availableCommands.contains(args[0] as Int)
                "getCurrentTracks" -> currentTracks
                "getTrackSelectionParameters" -> trackSelectionParameters
                "setTrackSelectionParameters" -> {
                    val next = args[0] as TrackSelectionParameters
                    if (trackSelectionParameters != next) {
                        trackSelectionParameters = next
                        listeners.toList().forEach { it.onTrackSelectionParametersChanged(next) }
                    }
                    Unit
                }
                "getDuration" -> duration
                "getPlaybackState" -> playbackState
                "getCurrentPosition" -> currentPosition
                "getBufferedPosition" -> currentPosition
                "getSeekBackIncrement" -> 5_000L
                "getSeekForwardIncrement" -> 15_000L
                "hasNextMediaItem" -> when {
                    mediaItems.isEmpty() -> false
                    repeatMode == Player.REPEAT_MODE_ALL -> true
                    else -> currentMediaItemIndex + 1 < mediaItems.size
                }
                "play" -> {
                    updatePlayWhenReady(true)
                    Unit
                }
                "pause" -> {
                    updatePlayWhenReady(false)
                    Unit
                }
                "seekToNext", "seekBack", "seekForward", "seekToDefaultPosition" -> Unit
                "getMaxSeekToPreviousPosition" -> 3_000L
                "getMediaItemCount" -> mediaItems.size
                "getCurrentMediaItemIndex" -> currentMediaItemIndex
                "setMediaItems" -> {
                    setMediaItemsCalls++
                    mediaItems.clear()
                    mediaItems.addAll(asMediaItems(args[0]))
                    currentMediaItemIndex = (args.getOrNull(1) as? Int) ?: 0
                    currentPosition = (args.getOrNull(2) as? Long) ?: 0L
                    Unit
                }
                "addMediaItems" -> {
                    if (args.size == 2) {
                        val index = args[0] as Int
                        val items = asMediaItems(args[1])
                        mediaItems.addAll(index, items)
                        if (index <= currentMediaItemIndex) {
                            currentMediaItemIndex += items.size
                        }
                    } else {
                        mediaItems.addAll(asMediaItems(args[0]))
                    }
                    Unit
                }
                "removeMediaItems" -> {
                    val from = args[0] as Int
                    val to = args[1] as Int
                    val removedCount = to - from
                    mediaItems.subList(from, to).clear()
                    if (to <= currentMediaItemIndex) {
                        currentMediaItemIndex -= removedCount
                    }
                    Unit
                }
                "removeMediaItem" -> {
                    val index = args[0] as Int
                    mediaItems.removeAt(index)
                    if (index < currentMediaItemIndex) {
                        currentMediaItemIndex--
                    }
                    Unit
                }
                "seekTo" -> {
                    val oldIndex = currentMediaItemIndex
                    val oldPosition = currentPosition
                    val newIndex: Int
                    val newPosition: Long
                    if (args.size == 2) {
                        newIndex = args[0] as Int
                        newPosition = args[1] as Long
                    } else {
                        newIndex = oldIndex
                        newPosition = args[0] as Long
                    }
                    currentMediaItemIndex = newIndex
                    currentPosition = newPosition
                    val oldInfo = Player.PositionInfo(null, oldIndex, null, null, oldIndex, oldPosition, oldPosition, 0, 0)
                    val newInfo = Player.PositionInfo(null, newIndex, null, null, newIndex, newPosition, newPosition, 0, 0)
                    listeners.toList().forEach {
                        it.onPositionDiscontinuity(oldInfo, newInfo, Player.DISCONTINUITY_REASON_SEEK)
                    }
                    Unit
                }
                "prepare" -> {
                    playerError = null
                    playbackState = Player.STATE_READY
                    Unit
                }
                "stop" -> {
                    events += "stop:$tag"
                    Unit
                }
                "clearMediaItems" -> {
                    mediaItems.clear()
                    events += "clearMediaItems:$tag"
                    Unit
                }
                "release" -> {
                    released = true
                    events += "release:$tag"
                    Unit
                }
                "equals" -> args?.getOrNull(0) === proxyInstance
                "hashCode" -> System.identityHashCode(this)
                "toString" -> "StubPlayer($tag)"
                else -> throw UnsupportedOperationException("Unexpected Player method: ${method.name}")
            }
        } as Player

        fun dispatchAvailableCommandsChanged(commands: Player.Commands) {
            availableCommands = commands
            listeners.toList().forEach { it.onAvailableCommandsChanged(commands) }
        }

        fun dispatchAutoTransition(fromIndex: Int, toIndex: Int, oldPosMs: Long) {
            currentMediaItemIndex = toIndex
            currentPosition = 0L
            val oldInfo = Player.PositionInfo(null, fromIndex, null, null, fromIndex, oldPosMs, oldPosMs, 0, 0)
            val newInfo = Player.PositionInfo(null, toIndex, null, null, toIndex, 0L, 0L, 0, 0)
            listeners.toList().forEach {
                it.onPositionDiscontinuity(oldInfo, newInfo, Player.DISCONTINUITY_REASON_AUTO_TRANSITION)
                it.onMediaItemTransition(mediaItems.getOrNull(toIndex), Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
            }
        }

        fun dispatchPlayerError(error: PlaybackException) {
            playerError = error
            listeners.toList().forEach {
                it.onPlayerErrorChanged(error)
                it.onPlayerError(error)
            }
        }

        @Suppress("UNCHECKED_CAST")
        private fun asMediaItems(raw: Any?): List<MediaItem> = raw as List<MediaItem>
    }
}
