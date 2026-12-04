package app.n0ull140.localbiliplayer.ui

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.n0ull140.localbiliplayer.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryFilterTest {
    private val video = VideoItem(
        aid = "1",
        cid = "c_1",
        title = "海边散步",
        ownerName = "甲频道",
        durationMs = 1_200_000,
        qualityLabel = "1080P",
        width = 1920,
        height = 1080,
        pageIndex = 1,
        timeCreateStamp = 0,
        playable = true,
        videoUri = Uri.EMPTY,
        audioUri = Uri.EMPTY,
        indexUri = null,
        coverUri = null,
    )

    @Test
    fun matchesOnlyWhenAllSelectedConditionsMatch() {
        val filter = LibraryFilter(
            orientation = LibraryOrientation.LANDSCAPE,
            quality = "1080P",
            duration = LibraryDuration.TWENTY_OR_MORE,
            ownerName = "甲频道",
        )
        assertTrue(filter.matches(video))
        assertFalse(filter.matches(video.copy(width = 1080, height = 1920)))
        assertFalse(filter.matches(video.copy(qualityLabel = "720P")))
        assertFalse(filter.matches(video.copy(durationMs = 1_199_999)))
        assertFalse(filter.matches(video.copy(ownerName = "乙频道")))
    }

    @Test
    fun durationRangesIncludeFiveAndTwentyMinutesInTheirUpperBands() {
        val durations = listOf(0L, 299_999L, 300_000L, 1_199_999L, 1_200_000L)
        val matchedBands = durations.map { durationMs ->
            LibraryDuration.entries.filter { LibraryFilter(duration = it).matches(video.copy(durationMs = durationMs)) }
        }
        assertEquals(
            listOf(
                emptyList(),
                listOf(LibraryDuration.UNDER_FIVE),
                listOf(LibraryDuration.FIVE_TO_TWENTY),
                listOf(LibraryDuration.FIVE_TO_TWENTY),
                listOf(LibraryDuration.TWENTY_OR_MORE),
            ),
            matchedBands,
        )
    }

    @Test
    fun missingMetadataIsVisibleInTheUnfilteredList() {
        val unknown = video.copy(ownerName = "", qualityLabel = "", durationMs = 0, width = 0, height = 0)
        assertTrue(LibraryFilter.ALL.matches(unknown))
        assertFalse(LibraryFilter(orientation = LibraryOrientation.LANDSCAPE).matches(unknown))
        assertFalse(LibraryFilter(orientation = LibraryOrientation.PORTRAIT).matches(unknown))
        assertFalse(LibraryFilter(quality = "1080P").matches(unknown))
        assertFalse(LibraryFilter(ownerName = "甲频道").matches(unknown))
    }

    @Test
    fun filterVideoGroupsSearchesMainAndPartTitlesWithinActivePartFilter() {
        val titleMatchGroup = VideoGroup(
            aid = "a_title",
            parts = listOf(
                video.copy(aid = "a_title", cid = "c_1", title = "用 Kotlin 写代码", qualityLabel = "720P"),
                video.copy(aid = "a_title", cid = "c_2", pageIndex = 2, title = "用 Kotlin 写代码", qualityLabel = "1080P"),
            ),
        )
        val partMatchGroup = VideoGroup(
            aid = "a_part",
            parts = listOf(
                video.copy(aid = "a_part", cid = "c_1", title = "全流程攻略", partTitle = "kotlin 彩蛋", qualityLabel = "1080P"),
            ),
        )
        val excludedByQuality = VideoGroup(
            aid = "a_low",
            parts = listOf(
                video.copy(aid = "a_low", cid = "c_1", title = "从 Kotlin 入门", qualityLabel = "720P"),
            ),
        )
        val ownerOnly = VideoGroup(
            aid = "a_owner",
            parts = listOf(
                video.copy(aid = "a_owner", cid = "c_1", title = "闲聊", ownerName = "Kotlin 频道", qualityLabel = "1080P"),
            ),
        )
        val groups = listOf(titleMatchGroup, partMatchGroup, excludedByQuality, ownerOnly)

        val results = filterVideoGroups(groups, LibraryFilter(quality = "1080P"), "  KOTLIN  ")

        assertEquals(listOf("a_title", "a_part"), results.map { it.aid })
    }

    @Test
    fun blankSearchKeepsCurrentGroupFilter() {
        val g1080 = VideoGroup(aid = "a_1", parts = listOf(video.copy(aid = "a_1", qualityLabel = "1080P")))
        val g720 = VideoGroup(aid = "a_2", parts = listOf(video.copy(aid = "a_2", cid = "c_2", qualityLabel = "720P")))
        val groups = listOf(g1080, g720)
        val filter = LibraryFilter(quality = "720P")

        assertEquals(groups, filterVideoGroups(groups, LibraryFilter.ALL, "  "))
        assertEquals(listOf(g720), filterVideoGroups(groups, filter, "  "))
    }

    @Test
    fun partTitleSearchReturnsTheMatchingPartsInOrder() {
        val opening = video.copy(partTitle = "开场")
        val setup = video.copy(cid = "c_2", pageIndex = 2, partTitle = "Kotlin 配置")
        val extras = video.copy(cid = "c_3", pageIndex = 3, partTitle = "kotlin 附录")
        val group = VideoGroup(aid = video.aid, parts = listOf(opening, setup, extras))

        assertEquals(listOf(setup, extras), group.partsMatchingTitle("  KOTLIN  "))
        assertEquals(emptyList<VideoItem>(), group.partsMatchingTitle("不存在"))
    }

    @Test
    fun aGroupTitleHitDoesNotSelectSpecificParts() {
        val part = video.copy(partTitle = "海边路线")
        val group = VideoGroup(aid = video.aid, parts = listOf(part))

        assertEquals(emptyList<VideoItem>(), group.partsMatchingTitle("海边"))
        assertEquals(emptyList<VideoItem>(), group.partsMatchingTitle("  "))
        assertEquals(listOf(part), group.partsMatchingTitle("路线"))
    }
}
