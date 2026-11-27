package app.n0ull140.localbiliplayer.ui

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.n0ull140.localbiliplayer.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibrarySortTest {
    private val video = VideoItem(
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
    fun numericOrdersLeaveMissingValuesLastAndKeepTieOrder() {
        val short = video.copy(cid = "c_2", durationMs = 30_000, timeCreateStamp = 200)
        val long = video.copy(cid = "c_3", durationMs = 600_000, timeCreateStamp = 100)
        val longTie = long.copy(cid = "c_4")
        val newest = video.copy(cid = "c_5", durationMs = 120_000, timeCreateStamp = 300)
        val input = listOf(longTie, video, newest, short, long)

        assertEquals(listOf(newest, short, longTie, long, video), input.sortedWith(LibrarySort.NEWEST_FIRST.comparator()))
        assertEquals(listOf(longTie, long, short, newest, video), input.sortedWith(LibrarySort.OLDEST_FIRST.comparator()))
        assertEquals(listOf(short, newest, longTie, long, video), input.sortedWith(LibrarySort.SHORTEST_FIRST.comparator()))
        assertEquals(listOf(longTie, long, newest, short, video), input.sortedWith(LibrarySort.LONGEST_FIRST.comparator()))
    }

    @Test
    fun titleAndOwnerOrderUsePinyinInBothDirections() {
        val beijing = video.copy(cid = "c_2", title = "北京", ownerName = "上海")
        val guangzhou = video.copy(cid = "c_3", title = "广州", ownerName = "北京")
        val shanghai = video.copy(cid = "c_4", title = "上海", ownerName = "广州")
        val blank = video.copy(title = "  ")
        val input = listOf(shanghai, blank, beijing, guangzhou)

        assertEquals(listOf(beijing, guangzhou, shanghai, blank), input.sortedWith(LibrarySort.TITLE_ASCENDING.comparator()))
        assertEquals(listOf(shanghai, guangzhou, beijing, blank), input.sortedWith(LibrarySort.TITLE_DESCENDING.comparator()))
        assertEquals(listOf(guangzhou, shanghai, beijing, blank), input.sortedWith(LibrarySort.OWNER_ASCENDING.comparator()))
        assertEquals(listOf(beijing, shanghai, guangzhou, blank), input.sortedWith(LibrarySort.OWNER_DESCENDING.comparator()))
    }

    @Test
    fun englishCaseDifferencesKeepTieOrder() {
        val lowercase = video.copy(cid = "c_2", title = "alpha", ownerName = "beta")
        val uppercase = video.copy(cid = "c_3", title = "ALPHA", ownerName = "BETA")
        val input = listOf(video, lowercase, uppercase)
        val expected = listOf(lowercase, uppercase, video)

        assertEquals(expected, input.sortedWith(LibrarySort.TITLE_ASCENDING.comparator()))
        assertEquals(expected, input.sortedWith(LibrarySort.TITLE_DESCENDING.comparator()))
        assertEquals(expected, input.sortedWith(LibrarySort.OWNER_ASCENDING.comparator()))
        assertEquals(expected, input.sortedWith(LibrarySort.OWNER_DESCENDING.comparator()))
    }
}
