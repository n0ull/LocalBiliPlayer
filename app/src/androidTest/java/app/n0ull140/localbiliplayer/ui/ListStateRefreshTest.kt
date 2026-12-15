package app.n0ull140.localbiliplayer.ui

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.n0ull140.localbiliplayer.cache.CachePlayability
import app.n0ull140.localbiliplayer.cache.ScanResult
import app.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ListStateRefreshTest {

    @Test
    fun refreshEmitsNoticeWithGroupCountIncrementsIdAndRespectsConsumeAndFailures() = runBlocking {
        var currentDirectory: Uri? = Uri.parse("content://tree/dir1")
        var nextScanResult: ScanResult = ScanResult.Success(
            videos = listOf(
                video(aid = "1", cid = "c_1", pageIndex = 1),
                video(aid = "1", cid = "c_2", pageIndex = 2),
                video(aid = "2", cid = "c_1", pageIndex = 1),
            ),
            elapsedMs = 10L,
        )
        val state = ListState(
            savedTreeUri = { currentDirectory },
            hasReadAccess = { true },
            loadSavedVideos = { listOf(video(aid = "1", cid = "c_1", pageIndex = 1)) },
            saveVideos = { _, _ -> },
            scanDirectory = { nextScanResult },
            checkPlayability = { CachePlayability.Playable },
            scope = this,
        )

        // 首次加载快照不应弹出“缓存已更新”提示
        state.showSavedDirectory()
        state.awaitDirectoryJob()
        assertEquals(LibraryStatus.READY, state.status)
        assertNull(state.refreshCompletedNotice)

        // 手动刷新成功后按去重后的视频组数（2 个视频而非 3 个分 P）生成提示
        state.refresh()
        state.awaitDirectoryJob()
        val firstNotice = state.refreshCompletedNotice
        assertNotNull(firstNotice)
        firstNotice!!
        assertEquals(2, firstNotice.videoCount)

        // 消费过期 id 不应清除当前提示，消费匹配 id 后清零
        state.consumeRefreshCompletedNotice(firstNotice.id + 99)
        assertEquals(firstNotice, state.refreshCompletedNotice)
        state.consumeRefreshCompletedNotice(firstNotice.id)
        assertNull(state.refreshCompletedNotice)

        // 连续两次结果数量相同的刷新应产生不同 id，确保仍能触发提示
        state.refresh()
        state.awaitDirectoryJob()
        val secondNotice = state.refreshCompletedNotice
        assertNotNull(secondNotice)
        secondNotice!!
        assertTrue(secondNotice.id > firstNotice.id)
        assertEquals(2, secondNotice.videoCount)

        // 切换目录会清理尚未消费的提示
        currentDirectory = Uri.parse("content://tree/dir2")
        state.showSavedDirectory()
        state.awaitDirectoryJob()
        assertNull(state.refreshCompletedNotice)

        // 扫描失败或无权限不生成完成提示
        nextScanResult = ScanResult.Error("io error")
        state.refresh()
        state.awaitDirectoryJob()
        assertEquals(LibraryStatus.SCAN_FAILED, state.status)
        assertNull(state.refreshCompletedNotice)

        nextScanResult = ScanResult.NoPermission
        state.refresh()
        state.awaitDirectoryJob()
        assertEquals(LibraryStatus.NEEDS_DIRECTORY, state.status)
        assertNull(state.refreshCompletedNotice)
    }

    private fun video(aid: String, cid: String, pageIndex: Int) = VideoItem(
        aid = aid,
        cid = cid,
        title = "测试视频 $aid",
        ownerName = "作者",
        durationMs = 60_000L,
        qualityLabel = "1080P",
        width = 1920,
        height = 1080,
        pageIndex = pageIndex,
        timeCreateStamp = 1_000L,
        playable = true,
        videoUri = Uri.EMPTY,
        audioUri = Uri.EMPTY,
        indexUri = null,
        coverUri = null,
    )
}
