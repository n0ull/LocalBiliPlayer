package app.n0ull140.localbiliplayer.ui

import app.n0ull140.localbiliplayer.model.formatPartDisplayLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryGroupTest {

    private data class FakePart(
        val aid: String,
        val cid: String,
        val pageIndex: Int,
        val partTitle: String = "",
        val matchesFilter: Boolean = true,
    )

    @Test
    fun formatPartDisplayLabelAvoidsDuplicateMainTitle() {
        assertEquals("P1", formatPartDisplayLabel(1, "同一个标题", ""))
        assertEquals("P1", formatPartDisplayLabel(1, "同一个标题", "  同一个标题  "))
        assertEquals("P2 · 彩蛋", formatPartDisplayLabel(2, "主标题", "  彩蛋 "))
        assertEquals("P16 · 【附录】影院", formatPartDisplayLabel(16, "全流程攻略", "【附录】影院"))
    }

    @Test
    fun formatCollectionBadgeAndEntryTitleHandleSingleNestedAndHighPageParts() {
        assertEquals("E1", formatCollectionBadge(episodeNumber = 1, pageIndex = 1, isNestedMultiPart = false))
        assertEquals("E2·P1", formatCollectionBadge(episodeNumber = 2, pageIndex = 1, isNestedMultiPart = true))
        assertEquals("E2·P2", formatCollectionBadge(episodeNumber = 2, pageIndex = 2, isNestedMultiPart = true))
        assertEquals("E3·P16", formatCollectionBadge(episodeNumber = 3, pageIndex = 16, isNestedMultiPart = false))

        assertEquals(
            "第一话",
            formatCollectionEntryTitle("第一话", "第一话", episodeNumber = 1, pageIndex = 1, isNestedMultiPart = false),
        )
        assertEquals(
            "第二话 · 下篇",
            formatCollectionEntryTitle("第二话", "下篇", episodeNumber = 2, pageIndex = 2, isNestedMultiPart = true),
        )
        assertEquals(
            "第二话",
            formatCollectionEntryTitle("第二话", "  第二话 ", episodeNumber = 2, pageIndex = 1, isNestedMultiPart = true),
        )
        assertEquals(
            "第 4 集",
            formatCollectionEntryTitle("  ", "", episodeNumber = 4, pageIndex = 1, isNestedMultiPart = false),
        )
    }

    @Test
    fun groupPartsByAidPreservesFirstGroupOrderAndSortsPartsByPageIndexThenCid() {
        val input = listOf(
            FakePart(aid = "a1", cid = "c_19", pageIndex = 19, partTitle = "录音"),
            FakePart(aid = "a2", cid = "c_1", pageIndex = 1, partTitle = "单P"),
            FakePart(aid = "a1", cid = "c_16", pageIndex = 16, partTitle = "影院"),
            FakePart(aid = "a3", cid = "c_b", pageIndex = 2),
            FakePart(aid = "a3", cid = "c_a", pageIndex = 2),
        )

        val grouped = groupPartsByAid(
            items = input,
            aidOf = FakePart::aid,
            pageIndexOf = FakePart::pageIndex,
            cidOf = FakePart::cid,
        )

        assertEquals(listOf("a1", "a2", "a3"), grouped.map { it.first })
        assertEquals(listOf("c_16", "c_19"), grouped[0].second.map { it.cid })
        assertEquals(listOf("c_1"), grouped[1].second.map { it.cid })
        assertEquals(listOf("c_a", "c_b"), grouped[2].second.map { it.cid })
    }

    @Test
    fun matchesGroupQueryAndFilterChecksMainAndPartTitlesPlusAnyMatchingPart() {
        val parts = listOf(
            FakePart(aid = "a1", cid = "c1", pageIndex = 1, partTitle = "开场", matchesFilter = false),
            FakePart(aid = "a1", cid = "c2", pageIndex = 2, partTitle = "【附录】录音", matchesFilter = true),
        )

        assertTrue(
            matchesGroupQueryAndFilter(
                title = "全流程攻略",
                parts = parts,
                partTitleOf = FakePart::partTitle,
                query = "  录音 ",
                isFilterActive = false,
                partMatchesFilter = FakePart::matchesFilter,
            ),
        )
        assertTrue(
            matchesGroupQueryAndFilter(
                title = "全流程攻略",
                parts = parts,
                partTitleOf = FakePart::partTitle,
                query = "攻略",
                isFilterActive = true,
                partMatchesFilter = FakePart::matchesFilter,
            ),
        )
        assertFalse(
            matchesGroupQueryAndFilter(
                title = "全流程攻略",
                parts = parts,
                partTitleOf = FakePart::partTitle,
                query = "不存在",
                isFilterActive = true,
                partMatchesFilter = FakePart::matchesFilter,
            ),
        )
        val noFilterMatchParts = parts.map { it.copy(matchesFilter = false) }
        assertFalse(
            matchesGroupQueryAndFilter(
                title = "全流程攻略",
                parts = noFilterMatchParts,
                partTitleOf = FakePart::partTitle,
                query = "录音",
                isFilterActive = true,
                partMatchesFilter = FakePart::matchesFilter,
            ),
        )
        // 搜索命中 c1（未通过筛选）而筛选仅命中 c2 时，同组内无条目同时满足两者，不应误保留分组
        assertFalse(
            matchesGroupQueryAndFilter(
                title = "全流程攻略",
                parts = parts,
                partTitleOf = FakePart::partTitle,
                query = "开场",
                isFilterActive = true,
                partMatchesFilter = FakePart::matchesFilter,
            ),
        )
    }

    @Test
    fun countDistinctVideoAidsDeduplicatesMultiPartItems() {
        val items = listOf(
            FakePart(aid = "a1", cid = "c1", pageIndex = 1),
            FakePart(aid = "a1", cid = "c2", pageIndex = 2),
            FakePart(aid = "a2", cid = "c3", pageIndex = 1),
        )
        assertEquals(2, countDistinctVideoAids(items, FakePart::aid))
        assertEquals(0, countDistinctVideoAids(emptyList<FakePart>(), FakePart::aid))
    }

    @Test
    fun sortByNumberPlacesZeroOrMissingLastInBothDirections() {
        val gShort = "short" to 100L
        val gLong = "long" to 500L
        val gMissing = "missing" to 0L
        val gMid = "mid" to 300L
        val groups = listOf(gMissing, gShort, gLong, gMid)

        assertEquals(
            listOf(gLong, gMid, gShort, gMissing),
            sortByNumber(groups, descending = true) { it.second },
        )
        assertEquals(
            listOf(gShort, gMid, gLong, gMissing),
            sortByNumber(groups, descending = false) { it.second },
        )
    }

    @Test
    fun pickDefaultPartFromPrioritizesValidLastPlayedCidThenAnyResumedThenFirst() {
        val parts = listOf(
            FakePart(aid = "a1", cid = "c1", pageIndex = 1),
            FakePart(aid = "a1", cid = "c2", pageIndex = 2),
            FakePart(aid = "a1", cid = "c3", pageIndex = 3),
        )
        val saved = mutableSetOf("c1", "c2")

        assertEquals(
            "c2",
            pickDefaultPartFrom(parts, FakePart::cid, { it.cid in saved }, lastPlayedCid = "c2").cid,
        )

        // lastPlayedCid 无进度（或不属于当前集）时退回到第一个有进度的分 P
        assertEquals(
            "c1",
            pickDefaultPartFrom(parts, FakePart::cid, { it.cid in saved }, lastPlayedCid = "c3").cid,
        )

        // 全无进度时默认播放排序后的首 P
        saved.clear()
        assertEquals(
            "c1",
            pickDefaultPartFrom(parts, FakePart::cid, { it.cid in saved }, lastPlayedCid = "c2").cid,
        )
    }

    @Test
    fun flattenGroupPartsPreservesOrderAndRespectsFilterAndPartTitleSearch() {
        val g1 = "全流程攻略" to listOf(
            FakePart(aid = "a1", cid = "c1", pageIndex = 1, partTitle = "开场", matchesFilter = true),
            FakePart(aid = "a1", cid = "c2", pageIndex = 2, partTitle = "彩蛋", matchesFilter = false),
            FakePart(aid = "a1", cid = "c3", pageIndex = 3, partTitle = "彩蛋 2", matchesFilter = true),
        )
        val g2 = "单集视频" to listOf(
            FakePart(aid = "a2", cid = "c4", pageIndex = 1, partTitle = "", matchesFilter = true),
        )
        val groups = listOf(g1, g2)

        // 无筛选无搜索时按分组与分 P 顺序展平
        assertEquals(
            listOf("c1", "c2", "c3", "c4"),
            flattenGroupParts(
                groups = groups,
                titleOf = { it.first },
                partsOf = { it.second },
                partTitleOf = FakePart::partTitle,
                query = "",
                isFilterActive = false,
                partMatchesFilter = FakePart::matchesFilter,
            ).map(FakePart::cid),
        )

        // 开启筛选时剔除不符合筛选条件的分 P
        assertEquals(
            listOf("c1", "c3", "c4"),
            flattenGroupParts(
                groups = groups,
                titleOf = { it.first },
                partsOf = { it.second },
                partTitleOf = FakePart::partTitle,
                query = "",
                isFilterActive = true,
                partMatchesFilter = FakePart::matchesFilter,
            ).map(FakePart::cid),
        )

        // 仅命中子分 P 标题时，只收录匹配搜索词（且符合筛选）的分 P
        assertEquals(
            listOf("c3"),
            flattenGroupParts(
                groups = groups,
                titleOf = { it.first },
                partsOf = { it.second },
                partTitleOf = FakePart::partTitle,
                query = "彩蛋",
                isFilterActive = true,
                partMatchesFilter = FakePart::matchesFilter,
            ).map(FakePart::cid),
        )

        // 命中主标题时保留该组全部符合筛选的分 P
        assertEquals(
            listOf("c1", "c3"),
            flattenGroupParts(
                groups = groups,
                titleOf = { it.first },
                partsOf = { it.second },
                partTitleOf = FakePart::partTitle,
                query = "攻略",
                isFilterActive = true,
                partMatchesFilter = FakePart::matchesFilter,
            ).map(FakePart::cid),
        )
    }
}
