package app.n0ull140.localbiliplayer.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackProgressStoreTest {

    @Test
    fun resolveSavedPositionAppliesStartEndAndEndedThresholds() {
        assertNull(resolveSavedPositionMs(positionMs = 4_999L, durationMs = 60_000L, ended = false))
        assertEquals(5_000L, resolveSavedPositionMs(positionMs = 5_000L, durationMs = 60_000L, ended = false))
        assertEquals(55_000L, resolveSavedPositionMs(positionMs = 55_000L, durationMs = 60_000L, ended = false))
        assertNull(resolveSavedPositionMs(positionMs = 55_001L, durationMs = 60_000L, ended = false))
        assertNull(resolveSavedPositionMs(positionMs = 30_000L, durationMs = 60_000L, ended = true))

        // 短于 10 秒的视频无法同时满足两端阈值，不落盘续播
        assertNull(resolveSavedPositionMs(positionMs = 4_999L, durationMs = 8_000L, ended = false))
        assertNull(resolveSavedPositionMs(positionMs = 5_000L, durationMs = 8_000L, ended = false))

        // 未知总时长时仅校验开头阈值
        assertEquals(12_000L, resolveSavedPositionMs(positionMs = 12_000L, durationMs = 0L, ended = false))
        assertEquals(12_000L, resolveSavedPositionMs(positionMs = 12_000L, durationMs = -1L, ended = false))
    }

    @Test
    fun effectiveDurationFallsBackWhenPlayerDurationIsUnknown() {
        assertEquals(90_000L, effectiveDurationMs(playerDurationMs = 90_000L, fallbackDurationMs = 60_000L))
        assertEquals(60_000L, effectiveDurationMs(playerDurationMs = 0L, fallbackDurationMs = 60_000L))
        assertEquals(60_000L, effectiveDurationMs(playerDurationMs = -9_223_372_036_854_775_807L, fallbackDurationMs = 60_000L))
        assertEquals(0L, effectiveDurationMs(playerDurationMs = -1L, fallbackDurationMs = 0L))
    }

    @Test
    fun saveForPartSavesLoadsClearsAndCountsEntries() {
        val data = linkedMapOf<String, Long>()
        val lastCids = linkedMapOf<String, String>()
        val store = PlaybackProgressStore(
            readRaw = { key -> data[key] },
            writeRaw = { key, value ->
                if (value == null) data.remove(key) else data[key] = value
            },
            clearRaw = { data.clear() },
            countRaw = { data.size },
            readLastCid = { aid -> lastCids[aid] },
            writeLastCid = { aid, cid ->
                if (cid == null) lastCids.remove(aid) else lastCids[aid] = cid
            },
            clearLastCids = { lastCids.clear() },
        )

        store.saveForPart(aid = "1", cid = "c1", positionMs = 4_000L, durationMs = 120_000L)
        assertEquals(0, store.count())
        assertNull(store.loadByKey(progressKey("1", "c1"), durationMs = 120_000L))

        store.saveForPart(aid = "1", cid = "c1", positionMs = 45_000L, durationMs = 120_000L)
        assertEquals(1, store.count())
        assertEquals(45_000L, store.loadByKey(progressKey("1", "c1"), durationMs = 120_000L))
        assertEquals("c1", store.lastPlayedCid("1"))

        // 拖回开头或播完会删除既有记录
        store.saveForPart(aid = "1", cid = "c1", positionMs = 1_000L, durationMs = 120_000L)
        assertEquals(0, store.count())
        assertNull(store.loadByKey(progressKey("1", "c1"), durationMs = 120_000L))
        assertNull(store.lastPlayedCid("1"))

        store.saveForPart(aid = "1", cid = "c1", positionMs = 45_000L, durationMs = 120_000L)
        store.saveForPart(aid = "2", cid = "c2", positionMs = 25_000L, durationMs = 120_000L)
        assertEquals(2, store.count())

        store.saveForPart(aid = "1", cid = "c1", positionMs = 50_000L, durationMs = 120_000L, ended = true)
        assertEquals(1, store.count())
        assertNull(store.loadByKey(progressKey("1", "c1"), durationMs = 120_000L))
        assertNull(store.lastPlayedCid("1"))

        store.clearAll()
        assertEquals(0, store.count())
        assertNull(store.loadByKey(progressKey("2", "c2"), durationMs = 120_000L))
        assertNull(store.lastPlayedCid("2"))
    }

    @Test
    fun tracksLastPlayedCidPerAidWithoutPollutingProgressCount() {
        val progress = linkedMapOf<String, Long>()
        val lastCids = linkedMapOf<String, String>()
        val store = PlaybackProgressStore(
            readRaw = { key -> progress[key] },
            writeRaw = { key, value ->
                if (value == null) progress.remove(key) else progress[key] = value
            },
            clearRaw = { progress.clear() },
            countRaw = { progress.size },
            readLastCid = { aid -> lastCids[aid] },
            writeLastCid = { aid, cid ->
                if (cid == null) lastCids.remove(aid) else lastCids[aid] = cid
            },
            clearLastCids = { lastCids.clear() },
        )

        store.saveForPart(aid = "100", cid = "c_1", positionMs = 30_000L, durationMs = 120_000L)
        assertEquals("c_1", store.lastPlayedCid("100"))
        assertEquals(1, store.count())

        store.saveForPart(aid = "100", cid = "c_2", positionMs = 45_000L, durationMs = 120_000L)
        assertEquals("c_2", store.lastPlayedCid("100"))
        assertEquals(2, store.count())

        // 非最近播放 P 结束不会误清其他 P 记录下的 lastPlayedCid
        store.saveForPart(aid = "100", cid = "c_1", positionMs = 120_000L, durationMs = 120_000L, ended = true)
        assertEquals("c_2", store.lastPlayedCid("100"))

        // 最近播放 P 播完或拖回开头时清空 lastPlayedCid
        store.saveForPart(aid = "100", cid = "c_2", positionMs = 120_000L, durationMs = 120_000L, ended = true)
        assertNull(store.lastPlayedCid("100"))
        assertEquals(0, store.count())

        store.saveForPart(aid = "200", cid = "c_9", positionMs = 20_000L, durationMs = 120_000L)
        assertEquals("c_9", store.lastPlayedCid("200"))
        store.clearPart(aid = "200", cid = "c_9")
        assertNull(store.lastPlayedCid("200"))

        store.saveForPart(aid = "200", cid = "c_9", positionMs = 20_000L, durationMs = 120_000L)
        store.clearAll()
        assertNull(store.lastPlayedCid("200"))
    }

    @Test
    fun tracksLastPlayedVideoPerCollectionWithoutPollutingProgressCount() {
        val progress = linkedMapOf<String, Long>()
        val lastCids = linkedMapOf<String, String>()
        val store = PlaybackProgressStore(
            readRaw = { key -> progress[key] },
            writeRaw = { key, value ->
                if (value == null) progress.remove(key) else progress[key] = value
            },
            clearRaw = { progress.clear() },
            countRaw = { progress.size },
            readLastCid = { key -> lastCids[key] },
            writeLastCid = { key, value ->
                if (value == null) lastCids.remove(key) else lastCids[key] = value
            },
            clearLastCids = { lastCids.clear() },
        )

        store.saveForPart(aid = "a1", cid = "c1", positionMs = 30_000L, durationMs = 120_000L, collectionId = "col1")
        assertEquals("a1_c1", store.lastPlayedInCollection("col1"))
        assertEquals(1, store.count())

        store.saveForPart(aid = "a2", cid = "c2", positionMs = 45_000L, durationMs = 120_000L, collectionId = "col1")
        assertEquals("a2_c2", store.lastPlayedInCollection("col1"))
        assertEquals(2, store.count())

        // 清理非最近播放视频不应清除合集最近观看记录
        store.clearPart(aid = "a1", cid = "c1", collectionId = "col1")
        assertEquals("a2_c2", store.lastPlayedInCollection("col1"))

        // 最近播放视频播完时清空合集最近观看记录
        store.saveForPart(
            aid = "a2",
            cid = "c2",
            positionMs = 120_000L,
            durationMs = 120_000L,
            ended = true,
            collectionId = "col1",
        )
        assertNull(store.lastPlayedInCollection("col1"))
        assertEquals(0, store.count())
    }
}
