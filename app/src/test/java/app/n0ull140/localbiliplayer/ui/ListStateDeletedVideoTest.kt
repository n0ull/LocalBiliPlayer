package app.n0ull140.localbiliplayer.ui

import app.n0ull140.localbiliplayer.cache.CachePlayability
import app.n0ull140.localbiliplayer.player.MissingVideoAction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListStateDeletedVideoTest {

    private data class FakeVideo(val aid: String, val cid: String)

    @Test
    fun removeMatchingVideosRemovesExactAidCidTargetsOnly() {
        val items = listOf(
            FakeVideo("1", "c_1"),
            FakeVideo("1", "c_2"),
            FakeVideo("2", "c_1"),
        )

        assertEquals(
            items,
            removeMatchingVideos(items, FakeVideo::aid, FakeVideo::cid, emptySet()),
        )
        assertEquals(
            listOf(FakeVideo("1", "c_2"), FakeVideo("2", "c_1")),
            removeMatchingVideos(items, FakeVideo::aid, FakeVideo::cid, setOf("1" to "c_1")),
        )
        assertEquals(
            listOf(FakeVideo("2", "c_1")),
            removeMatchingVideos(items, FakeVideo::aid, FakeVideo::cid, setOf("1" to "c_1", "1" to "c_2")),
        )
    }

    @Test
    fun resolveVideoOpenAllowsNonMissingResultsWithoutRemoving() = runBlocking {
        val video = FakeVideo("1", "c_1")
        val nonMissing = listOf(
            CachePlayability.Playable,
            CachePlayability.DrmProtected,
            CachePlayability.NoPermission,
            CachePlayability.Unreadable,
        )
        for (playability in nonMissing) {
            var removeCalled = false
            val result = resolveVideoOpen(
                clickedVideo = video,
                groupParts = listOf(video),
                fromGroupRow = true,
                missingVideoAction = MissingVideoAction.RemoveFromList,
                checkPlayability = { playability },
                onRemoveMissing = { removeCalled = true },
            )
            assertEquals(VideoOpenCheckResult.Open, result)
            assertTrue(!removeCalled)
        }
    }

    @Test
    fun resolveVideoOpenKeepsDeletedVideoWhenSettingIsKeepInList() = runBlocking {
        val part1 = FakeVideo("1", "c_1")
        val part2 = FakeVideo("1", "c_2")
        val checked = mutableListOf<FakeVideo>()
        var removeCalled = false

        val result = resolveVideoOpen(
            clickedVideo = part1,
            groupParts = listOf(part1, part2),
            fromGroupRow = true,
            missingVideoAction = MissingVideoAction.KeepInList,
            checkPlayability = { target ->
                checked += target
                CachePlayability.FileUnavailable
            },
            onRemoveMissing = { removeCalled = true },
        )

        assertEquals(
            VideoOpenCheckResult.Missing(
                removedFromCache = false,
                removedCount = 0,
                groupStillHasParts = true,
            ),
            result,
        )
        assertEquals(listOf(part1), checked)
        assertTrue(!removeCalled)
    }

    @Test
    fun resolveVideoOpenRemovesSingleDeletedVideo() = runBlocking {
        val video = FakeVideo("1", "c_1")
        val removed = mutableListOf<FakeVideo>()

        val result = resolveVideoOpen(
            clickedVideo = video,
            groupParts = listOf(video),
            fromGroupRow = true,
            missingVideoAction = MissingVideoAction.RemoveFromList,
            checkPlayability = { CachePlayability.FileUnavailable },
            onRemoveMissing = { removed += it },
        )

        assertEquals(
            VideoOpenCheckResult.Missing(
                removedFromCache = true,
                removedCount = 1,
                groupStillHasParts = false,
            ),
            result,
        )
        assertEquals(listOf(video), removed)
    }

    @Test
    fun resolveVideoOpenRemovesAllMissingPartsWhenClickingMultiPartGroupRow() = runBlocking {
        val part1 = FakeVideo("1", "c_1")
        val part2 = FakeVideo("1", "c_2")
        val part3 = FakeVideo("1", "c_3")

        val allMissingRemoved = mutableListOf<FakeVideo>()
        val allMissingResult = resolveVideoOpen(
            clickedVideo = part1,
            groupParts = listOf(part1, part2),
            fromGroupRow = true,
            missingVideoAction = MissingVideoAction.RemoveFromList,
            checkPlayability = { CachePlayability.FileUnavailable },
            onRemoveMissing = { allMissingRemoved += it },
        )
        assertEquals(
            VideoOpenCheckResult.Missing(
                removedFromCache = true,
                removedCount = 2,
                groupStillHasParts = false,
            ),
            allMissingResult,
        )
        assertEquals(listOf(part1, part2), allMissingRemoved)

        val partialRemoved = mutableListOf<FakeVideo>()
        val partialResult = resolveVideoOpen(
            clickedVideo = part1,
            groupParts = listOf(part1, part2, part3),
            fromGroupRow = true,
            missingVideoAction = MissingVideoAction.RemoveFromList,
            checkPlayability = { target ->
                if (target == part2) CachePlayability.Playable else CachePlayability.FileUnavailable
            },
            onRemoveMissing = { partialRemoved += it },
        )
        assertEquals(
            VideoOpenCheckResult.Missing(
                removedFromCache = true,
                removedCount = 2,
                groupStillHasParts = true,
            ),
            partialResult,
        )
        assertEquals(listOf(part1, part3), partialRemoved)
    }

    @Test
    fun resolveVideoOpenRemovesOnlyClickedPartWhenClickingPartRow() = runBlocking {
        val part1 = FakeVideo("1", "c_1")
        val part2 = FakeVideo("1", "c_2")
        val checked = mutableListOf<FakeVideo>()
        val removed = mutableListOf<FakeVideo>()

        val result = resolveVideoOpen(
            clickedVideo = part2,
            groupParts = listOf(part1, part2),
            fromGroupRow = false,
            missingVideoAction = MissingVideoAction.RemoveFromList,
            checkPlayability = { target ->
                checked += target
                CachePlayability.FileUnavailable
            },
            onRemoveMissing = { removed += it },
        )

        assertEquals(
            VideoOpenCheckResult.Missing(
                removedFromCache = true,
                removedCount = 1,
                groupStillHasParts = false,
            ),
            result,
        )
        assertEquals(listOf(part2), checked)
        assertEquals(listOf(part2), removed)
    }
}
