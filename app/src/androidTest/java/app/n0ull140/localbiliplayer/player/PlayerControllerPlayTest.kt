package app.n0ull140.localbiliplayer.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.n0ull140.localbiliplayer.model.VideoItem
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
    fun playClampsNegativeStartReleasesPreviousBeforeCreatingAndAppliesParameters() {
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
                "getDuration" -> C.TIME_UNSET
                "getPlaybackState" -> Player.STATE_BUFFERING
                "getCurrentPosition" -> 0L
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
    }
}
