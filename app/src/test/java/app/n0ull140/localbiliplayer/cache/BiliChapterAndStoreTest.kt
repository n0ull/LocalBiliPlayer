package app.n0ull140.localbiliplayer.cache

import app.n0ull140.localbiliplayer.model.VideoChapter
import app.n0ull140.localbiliplayer.model.activeChapterIndexAt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BiliChapterAndStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun normalizeNumericCidStripsPrefixAndRejectsInvalidValues() {
        assertEquals("44467618760", normalizeNumericCid("c_44467618760"))
        assertEquals("44467618760", normalizeNumericCid("C_44467618760"))
        assertEquals("44467618760", normalizeNumericCid(" 44467618760 "))
        assertNull(normalizeNumericCid(""))
        assertNull(normalizeNumericCid("c_"))
        assertNull(normalizeNumericCid("c_12ab"))
    }

    @Test
    fun parseBiliChapterResponseFiltersOfficialChaptersDecodesEscapesAndSorts() {
        val json =
            """
            {
              "code": 0,
              "message": "OK",
              "data": {
                "aid": 117788958002745,
                "cid": 44467618760,
                "ip_info": { "ip": "127.0.0.1" },
                "view_points": [
                  { "type": 1, "from": 10, "to": 20, "content": "非章节看点" },
                  { "type": 2, "from": 1020, "to": 2305, "content": "管理的金字塔" },
                  { "type": 2, "from": 0, "to": 1020, "content": "Review \u0026 Comments" },
                  { "type": 2, "from": 2305, "to": 5711, "content": "办公室政治" },
                  { "type": 2, "from": 2305, "to": 5711, "content": "办公室政治" }
                ]
              }
            }
            """.trimIndent()

        val result = parseBiliChapterResponse(json)
        assertTrue(result is ChapterFetchResult.Found)
        val chapters = (result as ChapterFetchResult.Found).chapters
        assertEquals(
            listOf(
                VideoChapter(startMs = 0L, endMs = 1_020_000L, title = "Review & Comments"),
                VideoChapter(startMs = 1_020_000L, endMs = 2_305_000L, title = "管理的金字塔"),
                VideoChapter(startMs = 2_305_000L, endMs = 5_711_000L, title = "办公室政治"),
            ),
            chapters,
        )
    }

    @Test
    fun parseBiliChapterResponseHandlesNoChaptersErrorsAndMalformedJson() {
        val emptyPoints = """{"code": 0, "data": {"view_points": []}}"""
        assertEquals(ChapterFetchResult.NoChapters, parseBiliChapterResponse(emptyPoints))

        val onlyNonOfficial = """{"code": 0, "data": {"view_points": [{"type": 1, "from": 0, "to": 30, "content": "看点"}]}}"""
        assertEquals(ChapterFetchResult.NoChapters, parseBiliChapterResponse(onlyNonOfficial))

        val notFound = parseBiliChapterResponse("""{"code": -404, "message": "啥都木有"}""")
        assertTrue(notFound is ChapterFetchResult.Failed)
        assertTrue((notFound as ChapterFetchResult.Failed).message.contains("失效"))

        val rateLimited = parseBiliChapterResponse("""{"code": -412, "message": "风控"}""")
        assertTrue(rateLimited is ChapterFetchResult.Failed)
        assertTrue((rateLimited as ChapterFetchResult.Failed).message.contains("412"))

        val malformed = parseBiliChapterResponse("{broken")
        assertTrue(malformed is ChapterFetchResult.Failed)
    }

    @Test
    fun chapterStorePersistsMultipleVideosWithEscapingAndDeletesFileWhenEmptied() {
        val file = File(tempFolder.root, "chapters.json")
        val store = ChapterStore(file)
        assertEquals(emptyList<VideoChapter>(), store.load("a1", "c_1"))

        val chaptersA = listOf(
            VideoChapter(0L, 60_000L, "第1章 \"引子\" \\ 换行\n说明"),
            VideoChapter(60_000L, 180_000L, "第2章 正文"),
        )
        val chaptersB = listOf(
            VideoChapter(30_000L, 90_000L, "单章"),
        )

        store.save("a1", "c_1", chaptersA)
        store.save("a2", "c_2", chaptersB)
        assertEquals(chaptersA, store.load("a1", "c_1"))
        assertEquals(chaptersB, store.load("a2", "c_2"))

        store.remove("a1", "c_1")
        assertEquals(emptyList<VideoChapter>(), store.load("a1", "c_1"))
        assertEquals(chaptersB, store.load("a2", "c_2"))
        assertTrue(file.exists())

        store.remove("a2", "c_2")
        assertEquals(emptyList<VideoChapter>(), store.load("a2", "c_2"))
        assertFalse(file.exists())
    }

    @Test
    fun activeChapterIndexAtTracksBoundariesAndBeforeFirstChapter() {
        val chapters = listOf(
            VideoChapter(10_000L, 60_000L, "开篇"),
            VideoChapter(60_000L, 120_000L, "展开"),
            VideoChapter(120_000L, 200_000L, "总结"),
        )
        assertEquals(-1, activeChapterIndexAt(emptyList(), 50_000L))
        assertEquals(-1, activeChapterIndexAt(chapters, -1L))
        assertEquals(-1, activeChapterIndexAt(chapters, 9_999L))
        assertEquals(0, activeChapterIndexAt(chapters, 10_000L))
        assertEquals(0, activeChapterIndexAt(chapters, 59_999L))
        assertEquals(1, activeChapterIndexAt(chapters, 60_000L))
        assertEquals(2, activeChapterIndexAt(chapters, 120_000L))
        assertEquals(2, activeChapterIndexAt(chapters, 200_000L))
    }
}
