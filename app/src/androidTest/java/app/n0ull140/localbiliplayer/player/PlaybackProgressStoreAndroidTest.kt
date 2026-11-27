package app.n0ull140.localbiliplayer.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.n0ull140.localbiliplayer.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@UnstableApi
@RunWith(AndroidJUnit4::class)
class PlaybackProgressStoreAndroidTest {

    @Test
    fun publicApiPersistsLoadsClearsAndUsesVideoDurationFallbackWithSharedPreferences() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = PlaybackProgressStore(context)
        val part1 = video(aid = "100", cid = "c_1", durationMs = 120_000L)
        val part2 = video(aid = "100", cid = "c_2", durationMs = 120_000L)

        try {
            store.clearAll()
            assertEquals(0, store.count())

            // playerDurationMs = C.TIME_UNSET 时回退使用 video.durationMs 判断尾段阈值
            store.save(part1, positionMs = 117_000L, durationMs = C.TIME_UNSET)
            assertEquals(0, store.count())
            assertNull(store.load(part1))

            store.save(part1, positionMs = 30_000L, durationMs = C.TIME_UNSET)
            store.save(part2, positionMs = 45_000L, durationMs = 120_000L)
            assertEquals(30_000L, store.load(part1))
            assertEquals(45_000L, store.load(part2))
            assertEquals("c_2", store.lastPlayedCid("100"))
            assertEquals(2, store.count())

            // 重新构造 Store 实例验证 SharedPreferences 真实持久化
            val reloaded = PlaybackProgressStore(context)
            assertEquals(30_000L, reloaded.load(part1))
            assertEquals("c_2", reloaded.lastPlayedCid("100"))
            assertEquals(2, reloaded.count())

            reloaded.clear(part2)
            assertNull(reloaded.load(part2))
            assertNull(reloaded.lastPlayedCid("100"))
            assertEquals(1, reloaded.count())

            reloaded.clearAll()
            assertEquals(0, reloaded.count())
            assertNull(reloaded.load(part1))
        } finally {
            store.clearAll()
        }
    }

    private fun video(aid: String, cid: String, durationMs: Long) = VideoItem(
        aid = aid,
        cid = cid,
        title = "测试视频",
        ownerName = "作者",
        durationMs = durationMs,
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
}
