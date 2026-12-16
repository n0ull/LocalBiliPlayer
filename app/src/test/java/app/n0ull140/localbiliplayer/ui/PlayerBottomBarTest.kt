package app.n0ull140.localbiliplayer.ui

import app.n0ull140.localbiliplayer.model.VideoChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerBottomBarTest {

    @Test
    fun resolveSeekFractionAndPositionClampOutOfRangeAndInvalidValues() {
        assertEquals(0f, resolveSeekFraction(-20f, 400f), 0.0001f)
        assertEquals(0.5f, resolveSeekFraction(200f, 400f), 0.0001f)
        assertEquals(1f, resolveSeekFraction(600f, 400f), 0.0001f)
        assertEquals(0f, resolveSeekFraction(100f, 0f), 0.0001f)
        assertEquals(0f, resolveSeekFraction(Float.NaN, 400f), 0.0001f)

        assertEquals(0L, resolveSeekPositionMs(-0.2f, 100_000L))
        assertEquals(50_000L, resolveSeekPositionMs(0.5f, 100_000L))
        assertEquals(100_000L, resolveSeekPositionMs(1.5f, 100_000L))
        assertEquals(0L, resolveSeekPositionMs(0.5f, 0L))
        assertEquals(0L, resolveSeekPositionMs(Float.NaN, 100_000L))
    }

    @Test
    fun resolveChapterDividerFractionsDropsFirstChapterAndEdgeOutliers() {
        assertTrue(resolveChapterDividerFractions(emptyList(), 100_000L).isEmpty())
        assertTrue(
            resolveChapterDividerFractions(
                listOf(VideoChapter(0L, 100_000L, "唯一章节")),
                100_000L,
            ).isEmpty(),
        )
        assertTrue(
            resolveChapterDividerFractions(
                listOf(
                    VideoChapter(0L, 30_000L, "开篇"),
                    VideoChapter(30_000L, 100_000L, "正文"),
                ),
                0L,
            ).isEmpty(),
        )

        val chapters = listOf(
            VideoChapter(0L, 100L, "片头"),
            VideoChapter(100L, 25_000L, "接近起点应忽略"),
            VideoChapter(25_000L, 75_000L, "中段"),
            VideoChapter(75_000L, 99_900L, "尾段"),
            VideoChapter(99_900L, 100_000L, "接近终点应忽略"),
        )
        val dividers = resolveChapterDividerFractions(chapters, 100_000L)
        assertEquals(2, dividers.size)
        assertEquals(0.25f, dividers[0], 0.0001f)
        assertEquals(0.75f, dividers[1], 0.0001f)
    }

    @Test
    fun formatSeekIncrementSecondsEnforcesMinimumOneSecond() {
        assertEquals(5, formatSeekIncrementSeconds(5_000L))
        assertEquals(15, formatSeekIncrementSeconds(15_000L))
        assertEquals(1, formatSeekIncrementSeconds(0L))
    }
}
