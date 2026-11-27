package com.n0ull140.localbiliplayer.player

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
    fun storeSavesLoadsClearsAndCountsEntries() {
        val data = linkedMapOf<String, Long>()
        val store = PlaybackProgressStore(
            readRaw = { key -> data[key] },
            writeRaw = { key, value ->
                if (value == null) data.remove(key) else data[key] = value
            },
            clearRaw = { data.clear() },
            countRaw = { data.size },
        )

        store.saveByKey("1_c1", positionMs = 4_000L, durationMs = 120_000L)
        assertEquals(0, store.count())
        assertNull(store.loadByKey("1_c1", durationMs = 120_000L))

        store.saveByKey("1_c1", positionMs = 45_000L, durationMs = 120_000L)
        assertEquals(1, store.count())
        assertEquals(45_000L, store.loadByKey("1_c1", durationMs = 120_000L))

        // 拖回开头或播完会删除既有记录
        store.saveByKey("1_c1", positionMs = 1_000L, durationMs = 120_000L)
        assertEquals(0, store.count())
        assertNull(store.loadByKey("1_c1", durationMs = 120_000L))

        store.saveByKey("1_c1", positionMs = 45_000L, durationMs = 120_000L)
        store.saveByKey("2_c2", positionMs = 25_000L, durationMs = 120_000L)
        assertEquals(2, store.count())

        store.saveByKey("1_c1", positionMs = 50_000L, durationMs = 120_000L, ended = true)
        assertEquals(1, store.count())
        assertNull(store.loadByKey("1_c1", durationMs = 120_000L))

        store.clearAll()
        assertEquals(0, store.count())
        assertNull(store.loadByKey("2_c2", durationMs = 120_000L))
    }
}
