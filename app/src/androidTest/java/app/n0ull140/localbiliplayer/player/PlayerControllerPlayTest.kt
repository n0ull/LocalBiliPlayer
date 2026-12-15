package app.n0ull140.localbiliplayer.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy

@UnstableApi
@RunWith(AndroidJUnit4::class)
class PlayerControllerPlayTest {

    @Test
    fun playClampsNegativeStartReleasesPreviousBeforeCreatingAndAppliesParameters() = runBlocking {
        val events = mutableListOf<String>()
        val created = mutableListOf<StubPlayer>()
        val controller = PlayerController(
            createPlayer = { video, startPositionMs ->
                events += "create:${video.cid}:$startPositionMs"
                StubPlayer(video.cid, events).also { created += it }
                    .proxy
            },
        )
        controller.setPlaybackSpeed(1.5f)
        controller.setRepeatOne(true)

        val firstVideo = video("c_1")
        controller.play(firstVideo, startPositionMs = -500L)

        assertEquals(listOf("create:c_1:0"), events)
        assertEquals(1, created.size)
        val firstStub = created[0]
        assertSame(firstStub.proxy, controller.player.value)
        assertEquals(1.5f, firstStub.playbackParameters.speed, 0f)
        assertEquals(Player.REPEAT_MODE_ONE, firstStub.repeatMode)
        assertEquals(1, firstStub.listeners.size)

        val secondVideo = video("c_2")
        controller.play(secondVideo, startPositionMs = 42_000L)

        assertEquals(
            listOf("create:c_1:0", "release:c_1", "create:c_2:42000"),
            events,
        )
        assertTrue(firstStub.released)
        assertTrue(firstStub.listeners.isEmpty())
        val secondStub = created[1]
        assertSame(secondStub.proxy, controller.player.value)
        assertEquals(1.5f, secondStub.playbackParameters.speed, 0f)
        assertEquals(Player.REPEAT_MODE_ONE, secondStub.repeatMode)
        assertFalse(secondStub.released)

        controller.release()
        assertTrue(secondStub.released)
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
            createPlayer = { _, _ -> throw IllegalStateException("service failed") },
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
        val controller = PlayerController(createPlayer = { _, _ -> error("unused") })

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

    private fun video(cid: String) = VideoItem(
        aid = "a_1",
        cid = cid,
        title = "测试视频",
        ownerName = "作者",
        durationMs = 120_000L,
        qualityLabel = "1080P",
        width = 1920,
        height = 1080,
        pageIndex = 1,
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
        var released: Boolean = false
        val listeners = mutableListOf<Player.Listener>()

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
                "isPlaying" -> false
                "getPlayerError" -> null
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
                "getDuration" -> C.TIME_UNSET
                "getPlaybackState" -> Player.STATE_BUFFERING
                "getCurrentPosition" -> 0L
                "stop" -> {
                    events += "stop:$tag"
                    Unit
                }
                "clearMediaItems" -> {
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
    }
}
