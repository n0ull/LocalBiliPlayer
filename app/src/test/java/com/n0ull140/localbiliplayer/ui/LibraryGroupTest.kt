package com.n0ull140.localbiliplayer.ui

import com.n0ull140.localbiliplayer.model.formatPartDisplayLabel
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
        val timestamp: Long = 0L,
        val duration: Long = 0L,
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
    }

    @Test
    fun sortGroupsByNumberPlacesZeroOrMissingLastInBothDirections() {
        val gShort = "short" to 100L
        val gLong = "long" to 500L
        val gMissing = "missing" to 0L
        val gMid = "mid" to 300L
        val groups = listOf(gMissing, gShort, gLong, gMid)

        assertEquals(
            listOf(gLong, gMid, gShort, gMissing),
            sortGroupsByNumber(groups, descending = true) { it.second },
        )
        assertEquals(
            listOf(gShort, gMid, gLong, gMissing),
            sortGroupsByNumber(groups, descending = false) { it.second },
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
}
