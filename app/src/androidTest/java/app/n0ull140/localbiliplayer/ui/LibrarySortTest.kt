package app.n0ull140.localbiliplayer.ui

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.n0ull140.localbiliplayer.model.VideoItem
import app.n0ull140.localbiliplayer.player.PlaybackProgressStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibrarySortTest {
    private val baseVideo = VideoItem(
        aid = "1",
        cid = "c_1",
        title = "",
        ownerName = "",
        durationMs = 0,
        qualityLabel = "",
        width = 0,
        height = 0,
        pageIndex = 1,
        timeCreateStamp = 0,
        playable = true,
        videoUri = Uri.EMPTY,
        audioUri = Uri.EMPTY,
        indexUri = null,
        coverUri = null,
    )

    @Test
    fun sortVideoGroupsNumericOrdersUseGroupAggregatesKeepTiesAndPlaceMissingLast() {
        val gMissing = VideoGroup(
            aid = "a_missing",
            parts = listOf(baseVideo.copy(aid = "a_missing", cid = "c_m", durationMs = 0L, timeCreateStamp = 0L)),
        )
        // 多 P 合集：总时长 300_000 (50_000 + 250_000)，最早有效时间戳 150，最新 400
        val gMulti = VideoGroup(
            aid = "a_multi",
            parts = listOf(
                baseVideo.copy(aid = "a_multi", cid = "c_1", pageIndex = 1, durationMs = 50_000L, timeCreateStamp = 0L),
                baseVideo.copy(aid = "a_multi", cid = "c_2", pageIndex = 2, durationMs = 150_000L, timeCreateStamp = 150L),
                baseVideo.copy(aid = "a_multi", cid = "c_3", pageIndex = 3, durationMs = 100_000L, timeCreateStamp = 400L),
            ),
        )
        val gShort = VideoGroup(
            aid = "a_short",
            parts = listOf(baseVideo.copy(aid = "a_short", cid = "c_s", durationMs = 30_000L, timeCreateStamp = 200L)),
        )
        val gLongTie = VideoGroup(
            aid = "a_long_tie",
            parts = listOf(baseVideo.copy(aid = "a_long_tie", cid = "c_lt", durationMs = 600_000L, timeCreateStamp = 100L)),
        )
        val gLong = VideoGroup(
            aid = "a_long",
            parts = listOf(baseVideo.copy(aid = "a_long", cid = "c_l", durationMs = 600_000L, timeCreateStamp = 100L)),
        )
        val input = listOf(gLongTie, gMissing, gMulti, gShort, gLong)

        assertEquals(
            listOf("a_multi", "a_short", "a_long_tie", "a_long", "a_missing"),
            sortVideoGroups(input, LibrarySort.NEWEST_FIRST).map { it.aid },
        )
        assertEquals(
            listOf("a_long_tie", "a_long", "a_multi", "a_short", "a_missing"),
            sortVideoGroups(input, LibrarySort.OLDEST_FIRST).map { it.aid },
        )
        assertEquals(
            listOf("a_short", "a_multi", "a_long_tie", "a_long", "a_missing"),
            sortVideoGroups(input, LibrarySort.SHORTEST_FIRST).map { it.aid },
        )
        assertEquals(
            listOf("a_long_tie", "a_long", "a_multi", "a_short", "a_missing"),
            sortVideoGroups(input, LibrarySort.LONGEST_FIRST).map { it.aid },
        )
    }

    @Test
    fun sortVideoGroupsTitleAndOwnerUsePinyinInBothDirections() {
        val beijing = VideoGroup("a_bj", listOf(baseVideo.copy(aid = "a_bj", title = "北京", ownerName = "上海")))
        val guangzhou = VideoGroup("a_gz", listOf(baseVideo.copy(aid = "a_gz", title = "广州", ownerName = "北京")))
        val shanghai = VideoGroup("a_sh", listOf(baseVideo.copy(aid = "a_sh", title = "上海", ownerName = "广州")))
        val blank = VideoGroup("a_blank", listOf(baseVideo.copy(aid = "a_blank", title = "  ", ownerName = "  ")))
        val input = listOf(shanghai, blank, beijing, guangzhou)

        assertEquals(listOf(beijing, guangzhou, shanghai, blank), sortVideoGroups(input, LibrarySort.TITLE_ASCENDING))
        assertEquals(listOf(shanghai, guangzhou, beijing, blank), sortVideoGroups(input, LibrarySort.TITLE_DESCENDING))
        assertEquals(listOf(guangzhou, shanghai, beijing, blank), sortVideoGroups(input, LibrarySort.OWNER_ASCENDING))
        assertEquals(listOf(beijing, shanghai, guangzhou, blank), sortVideoGroups(input, LibrarySort.OWNER_DESCENDING))
    }

    @Test
    fun sortVideoGroupsEnglishCaseDifferencesKeepTieOrder() {
        val blank = VideoGroup("a_blank", listOf(baseVideo.copy(aid = "a_blank")))
        val lowercase = VideoGroup("a_lower", listOf(baseVideo.copy(aid = "a_lower", title = "alpha", ownerName = "beta")))
        val uppercase = VideoGroup("a_upper", listOf(baseVideo.copy(aid = "a_upper", title = "ALPHA", ownerName = "BETA")))
        val input = listOf(blank, lowercase, uppercase)
        val expected = listOf(lowercase, uppercase, blank)

        assertEquals(expected, sortVideoGroups(input, LibrarySort.TITLE_ASCENDING))
        assertEquals(expected, sortVideoGroups(input, LibrarySort.TITLE_DESCENDING))
        assertEquals(expected, sortVideoGroups(input, LibrarySort.OWNER_ASCENDING))
        assertEquals(expected, sortVideoGroups(input, LibrarySort.OWNER_DESCENDING))
    }

    @Test
    fun groupLibraryVideosAggregatesGroupPropertiesAndPickDefaultPartRespectsAutoResume() {
        val coverUri = Uri.parse("content://cover/p2")
        val rawVideos = listOf(
            baseVideo.copy(
                aid = "a_multi",
                cid = "c_2",
                title = "多P教程",
                ownerName = "UP",
                qualityLabel = "1080P",
                coverUri = coverUri,
                pageIndex = 2,
                partTitle = "第二节",
                durationMs = 120_000L,
            ),
            baseVideo.copy(
                aid = "a_multi",
                cid = "c_1",
                title = "多P教程",
                ownerName = "UP",
                qualityLabel = "",
                coverUri = null,
                pageIndex = 1,
                partTitle = "第一节",
                durationMs = 120_000L,
            ),
            baseVideo.copy(
                aid = "a_single_p3",
                cid = "c_9",
                title = "合集单P",
                pageIndex = 3,
                partTitle = "第三节",
                durationMs = 120_000L,
            ),
        )

        val groups = groupLibraryVideos(rawVideos)
        assertEquals(listOf("a_multi", "a_single_p3"), groups.map { it.aid })

        val multi = groups[0]
        assertEquals(listOf("c_1", "c_2"), multi.parts.map { it.cid })
        assertEquals(coverUri, multi.coverUri)
        assertEquals("1080P", multi.qualityLabel)
        assertNull(multi.singlePartBadge)

        val singleP3 = groups[1]
        assertEquals("P3 · 第三节", singleP3.singlePartBadge)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val progressStore = PlaybackProgressStore(context)
        try {
            progressStore.clearAll()
            progressStore.save(multi.parts[0], positionMs = 30_000L, durationMs = 120_000L)
            progressStore.save(multi.parts[1], positionMs = 45_000L, durationMs = 120_000L)

            assertEquals("c_1", pickDefaultPart(multi, progressStore, autoResume = false).cid)
            assertEquals("c_2", pickDefaultPart(multi, progressStore, autoResume = true).cid)
            assertEquals("c_9", pickDefaultPart(singleP3, progressStore, autoResume = true).cid)
        } finally {
            progressStore.clearAll()
        }
    }
}
