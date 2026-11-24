package com.n0ull140.localbiliplayer.ui

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.n0ull140.localbiliplayer.model.VideoItem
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
}
