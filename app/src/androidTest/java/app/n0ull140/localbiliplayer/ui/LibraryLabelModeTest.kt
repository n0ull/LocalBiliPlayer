package app.n0ull140.localbiliplayer.ui

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.n0ull140.localbiliplayer.model.VideoCollection
import app.n0ull140.localbiliplayer.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryLabelModeTest {
    private val first = VideoItem(
        aid = "1",
        cid = "11",
        title = "第一集",
        ownerName = "作者",
        durationMs = 60_000L,
        qualityLabel = "1080P",
        width = 1920,
        height = 1080,
        pageIndex = 1,
        timeCreateStamp = 0L,
        playable = true,
        videoUri = Uri.EMPTY,
        audioUri = Uri.EMPTY,
        indexUri = null,
        coverUri = null,
        sizeBytes = 300_000_000L,
    )
    private val second = first.copy(cid = "12", pageIndex = 2, qualityLabel = "4K", sizeBytes = 900_000_000L)

    @Test
    fun singleVideoShowsQualityOnlyOnTheGroupAndSizeOnBothRows() {
        val group = groupLibraryVideos(listOf(first)).single()
        assertEquals("1080P", LibraryLabelMode.Quality.groupLabel(group))
        assertNull(LibraryLabelMode.Quality.partLabel(first))
        assertEquals("300.0 MB", LibraryLabelMode.FileSize.groupLabel(group))
        assertEquals("300.0 MB", LibraryLabelMode.FileSize.partLabel(first))
    }

    @Test
    fun firstNonBlankQualityWinsAndPartLabelsStayEmpty() {
        val third = first.copy(cid = "13", pageIndex = 3, qualityLabel = " 1080P ")
        val group = groupLibraryVideos(listOf(first, second.copy(qualityLabel = " "), third)).single()
        assertEquals("1080P", LibraryLabelMode.Quality.groupLabel(group))
        for (part in group.parts) assertNull(LibraryLabelMode.Quality.partLabel(part))
    }

    @Test
    fun firstNonBlankQualityIsUsedWhenThePrimaryPartHasNoLabel() {
        val blankFirst = first.copy(cid = "10", qualityLabel = " ")
        val labeledSecond = first.copy(cid = "11", pageIndex = 2, qualityLabel = "4K")
        val group = groupLibraryVideos(listOf(blankFirst, labeledSecond)).single()
        assertEquals("4K", LibraryLabelMode.Quality.groupLabel(group))
    }

    @Test
    fun groupUsesTheFirstQualityAndSizeModeShowsBothLevels() {
        val group = groupLibraryVideos(listOf(first, second)).single()
        assertEquals("1080P", LibraryLabelMode.Quality.groupLabel(group))
        assertEquals("1.2 GB", LibraryLabelMode.FileSize.groupLabel(group))
        assertNull(LibraryLabelMode.Quality.partLabel(second))
        assertEquals("900.0 MB", LibraryLabelMode.FileSize.partLabel(second))
    }

    @Test
    fun collectionIncludesAllNestedPartsInItsSize() {
        val third = first.copy(aid = "2", cid = "21", title = "第二集", sizeBytes = 800_000_000L)
        val collection = VideoCollection("season", "合集", "作者", listOf("1", "2"))
        val group = groupLibraryVideos(listOf(first, second, third), listOf(collection)).single()
        assertEquals("2.0 GB", LibraryLabelMode.FileSize.groupLabel(group))
        assertEquals("1080P", LibraryLabelMode.Quality.groupLabel(group))
        assertEquals(
            listOf("300.0 MB", "900.0 MB", "800.0 MB"),
            group.entries.map { LibraryLabelMode.FileSize.partLabel(it.video) },
        )
        for (entry in group.entries) assertNull(LibraryLabelMode.Quality.partLabel(entry.video))
    }

    @Test
    fun missingValueDoesNotFallBackToTheOtherMode() {
        val noQuality = first.copy(qualityLabel = " ")
        val noSize = first.copy(sizeBytes = 0L)
        assertNull(LibraryLabelMode.Quality.partLabel(noQuality))
        assertNull(LibraryLabelMode.Quality.groupLabel(groupLibraryVideos(listOf(noQuality)).single()))
        assertNull(LibraryLabelMode.FileSize.partLabel(noSize))
        assertNull(LibraryLabelMode.FileSize.groupLabel(groupLibraryVideos(listOf(noSize)).single()))
    }
}
