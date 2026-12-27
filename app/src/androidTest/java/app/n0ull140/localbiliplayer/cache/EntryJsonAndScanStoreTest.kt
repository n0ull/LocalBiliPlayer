package app.n0ull140.localbiliplayer.cache

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.n0ull140.localbiliplayer.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EntryJsonAndScanStoreTest {

    @Test
    fun scanResultStoreInvalidatesLegacyV3SnapshotsAndRoundTripsV4Fields() {
        val cacheDir = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val tempFile = File.createTempFile("scan_result_test", ".json", cacheDir)
        val sourceUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3Adownload")
        try {
            val store = ScanResultStore(tempFile)
            tempFile.writeText(
                """{"schemaVersion":3,"sourceUri":"$sourceUri","videos":[]}""",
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
                    sizeBytes = 745_192_351L,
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
