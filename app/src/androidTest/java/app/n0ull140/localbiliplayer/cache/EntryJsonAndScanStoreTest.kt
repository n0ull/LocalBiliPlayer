package app.n0ull140.localbiliplayer.cache

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.n0ull140.localbiliplayer.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EntryJsonAndScanStoreTest {

    @Test
    fun parseEntryReadsTrimmedPartTitleAndHandlesMissingOrNullPart() {
        val withPart =
            """
            {
              "title": "主标题",
              "owner_name": "UP",
              "total_time_milli": 120000,
              "quality_pithy_description": "1080P",
              "time_create_stamp": 999,
              "page_data": {"width": 1920, "height": 1080, "page": 16, "part": "  【附录】影院  "}
            }
            """.trimIndent()
        val parsed = EntryJsonParser.parseEntry(withPart)
        assertNotNull(parsed)
        parsed!!
        assertEquals(16, parsed.pageIndex)
        assertEquals("【附录】影院", parsed.partTitle)

        val withNullPart =
            """
            {
              "title": "主标题",
              "page_data": {"page": 2, "part": null}
            }
            """.trimIndent()
        val parsedNull = EntryJsonParser.parseEntry(withNullPart)!!
        assertEquals(2, parsedNull.pageIndex)
        assertEquals("", parsedNull.partTitle)

        val omittedPart = """{"title": "主标题", "page_data": {"page": 1}}"""
        assertEquals("", EntryJsonParser.parseEntry(omittedPart)!!.partTitle)
    }

    @Test
    fun scanResultStoreInvalidatesLegacyV2SnapshotsAndRoundTripsV3Fields() {
        val cacheDir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val tempFile = File.createTempFile("scan_result_test", ".json", cacheDir)
        val sourceUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3Adownload")
        try {
            val store = ScanResultStore(tempFile)
            tempFile.writeText(
                """{"schemaVersion":2,"sourceUri":"$sourceUri","videos":[]}""",
            )
            assertNull(store.load(sourceUri))

            val expected = listOf(
                VideoItem(
                    aid = "114829943641265",
                    cid = "c_31598709898",
                    title = "全流程攻略",
                    ownerName = "作者",
                    durationMs = 8_410_517L,
                    qualityLabel = "1080P",
                    width = 1920,
                    height = 1080,
                    pageIndex = 16,
                    timeCreateStamp = 1_792_820_839_973L,
                    playable = true,
                    videoUri = Uri.parse("content://video/1"),
                    audioUri = Uri.parse("content://audio/1"),
                    indexUri = Uri.parse("content://index/1"),
                    coverUri = Uri.parse("content://cover/1"),
                    subtitlesDirUri = Uri.parse("content://subtitles/1"),
                    partTitle = "【附录】影院",
                ),
            )
            store.save(sourceUri, expected)

            val loaded = store.load(sourceUri)
            assertEquals(expected, loaded)
        } finally {
            tempFile.delete()
        }
    }
}
