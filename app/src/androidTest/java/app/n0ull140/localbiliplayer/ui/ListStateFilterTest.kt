package app.n0ull140.localbiliplayer.ui

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.n0ull140.localbiliplayer.cache.CachePlayability
import app.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ListStateFilterTest {

    @Test
    fun filterByOwnerReplacesOtherCriteriaAndStillAllowsAddingThemBack() = runBlocking {
        val state = loadedState(this)

        state.applyFilter(LibraryFilter(quality = "720P", duration = LibraryDuration.UNDER_FIVE))
        assertEquals(listOf("乙频道"), state.visibleGroups.map(VideoGroup::ownerName))

        state.filterByOwner("甲频道")

        assertEquals(LibraryFilter(ownerName = "甲频道"), state.filter)
        assertEquals(listOf("甲频道"), state.visibleGroups.map(VideoGroup::ownerName))
        assertEquals(1, state.visibleVideoCount)

        state.applyFilter(
            state.filter.copy(
                quality = "1080P",
                duration = LibraryDuration.TWENTY_OR_MORE,
                orientation = LibraryOrientation.LANDSCAPE,
            ),
        )
        assertEquals(
            LibraryFilter(
                ownerName = "甲频道",
                quality = "1080P",
                duration = LibraryDuration.TWENTY_OR_MORE,
                orientation = LibraryOrientation.LANDSCAPE,
            ),
            state.filter,
        )
        assertEquals(1, state.visibleGroups.size)
    }

    @Test
    fun filterByOwnerIgnoresBlankOwner() = runBlocking {
        val state = loadedState(this)
        state.applyFilter(LibraryFilter(quality = "720P"))

        state.filterByOwner("   ")

        assertEquals(LibraryFilter(quality = "720P"), state.filter)
    }

    @Test
    fun filterByOwnerKeepsActiveTitleSearch() = runBlocking {
        val state = loadedState(this)
        state.openSearch()
        state.titleSearch!!.edit { append("甲") }

        state.filterByOwner("甲频道")

        assertEquals("甲", state.titleQuery)
        assertEquals(listOf("甲频道"), state.visibleGroups.map(VideoGroup::ownerName))
    }

    private suspend fun loadedState(scope: CoroutineScope): ListState {
        val state = newState(scope)
        state.showSavedDirectory()
        state.awaitDirectoryJob()
        return state
    }

    private fun newState(scope: CoroutineScope): ListState = ListState(
        savedTreeUri = { Uri.parse("content://tree/dir1") },
        hasReadAccess = { true },
        loadSavedVideos = {
            listOf(
                video(aid = "1", ownerName = "甲频道", qualityLabel = "1080P", durationMs = 1_200_000),
                video(aid = "2", ownerName = "乙频道", qualityLabel = "720P", durationMs = 120_000),
            )
        },
        saveVideos = { _, _ -> },
        scanDirectory = { error("not used") },
        checkPlayability = { CachePlayability.Playable },
        scope = scope,
    )

    private fun video(
        aid: String,
        ownerName: String,
        qualityLabel: String,
        durationMs: Long,
    ) = VideoItem(
        aid = aid,
        cid = "c_1",
        title = "$ownerName 的视频",
        ownerName = ownerName,
        durationMs = durationMs,
        qualityLabel = qualityLabel,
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
}
