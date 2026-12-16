package app.n0ull140.localbiliplayer.ui

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.n0ull140.localbiliplayer.cache.CachePlayability
import app.n0ull140.localbiliplayer.cache.CollectionSyncResult
import app.n0ull140.localbiliplayer.cache.ScanResult
import app.n0ull140.localbiliplayer.model.VideoCollection
import app.n0ull140.localbiliplayer.model.VideoItem
import app.n0ull140.localbiliplayer.player.MissingVideoAction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            loadSavedCollections = {
                listOf(VideoCollection("col_1", "合集", "作者", listOf("1", "2")))
            },
            scope = this,
        )

        // 首次加载快照不应弹出“缓存已更新”提示
        state.showSavedDirectory()
        state.awaitDirectoryJob()
        assertEquals(LibraryStatus.READY, state.status)
        assertNull(state.refreshCompletedNotice)

        // 手动刷新成功后按不同 aid 的视频数统计，不受分 P 或合集归组影响，且与首页顶部计数口径一致
        state.refresh()
        state.awaitDirectoryJob()
        val firstNotice = state.refreshCompletedNotice
        assertNotNull(firstNotice)
        firstNotice!!
        assertEquals(2, firstNotice.videoCount)
        assertEquals(2, state.totalVideoCount)
        assertEquals(2, state.visibleVideoCount)
        assertEquals(1, state.groups.size)

        // 搜索仅命中合集内单条视频时，顶部可见数与展平播放队列一致
        state.openSearch()
        state.titleSearch!!.edit { append("测试视频 2") }
        assertEquals(1, state.visibleVideoCount)
        assertEquals(2, state.totalVideoCount)
        state.closeSearch()
        assertEquals(2, state.visibleVideoCount)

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

    @Test
    fun collectionIntegrationDissolveAndDeletingMemberBelowThresholdUpdateGroups() = runBlocking {
        val dir = Uri.parse("content://tree/dir1")
        val v1 = video(aid = "10", cid = "c_1", pageIndex = 1)
        val v2 = video(aid = "20", cid = "c_2", pageIndex = 1)
        val v3 = video(aid = "30", cid = "c_3", pageIndex = 1)
        val storedCollections = mutableListOf<VideoCollection>()
        var nextSyncResult: CollectionSyncResult = CollectionSyncResult.NotInCollection
        var playabilityByCid: Map<String, CachePlayability> = emptyMap()

        val state = ListState(
            savedTreeUri = { dir },
            hasReadAccess = { true },
            loadSavedVideos = { listOf(v1, v2, v3) },
            saveVideos = { _, _ -> },
            scanDirectory = { ScanResult.Success(listOf(v1, v2, v3), 1L) },
            checkPlayability = { item -> playabilityByCid[item.cid] ?: CachePlayability.Playable },
            loadSavedCollections = { storedCollections.toList() },
            integrateCollectionForAid = {
                val res = nextSyncResult
                if (res is CollectionSyncResult.Updated) {
                    storedCollections.clear()
                    storedCollections.addAll(res.collections)
                }
                res
            },
            removeSavedCollection = { id ->
                storedCollections.removeAll { it.id == id }
                storedCollections.toList()
            },
            clearSavedCollections = {
                storedCollections.clear()
                emptyList()
            },
            scope = this,
        )

        state.showSavedDirectory()
        state.awaitDirectoryJob()
        assertEquals(3, state.groups.size)

        // 1. 整合成功且本地命中 2 条 -> 归为合集并自动展开
        val colMain = VideoCollection("col_1", "主合集", "作者", listOf("10", "20"))
        nextSyncResult = CollectionSyncResult.Updated(colMain, listOf(colMain))
        val integrated = state.integrateCollection("10")
        assertEquals(CollectionIntegrationResult.Integrated(colMain, matchedCount = 2), integrated)
        assertEquals(2, state.groups.size)
        assertTrue(state.groups.first().isCollection)
        assertTrue("col_col_1" in state.expandedKeys)

        // 2. 整合仅命中 1 条 -> 记录待凑齐，退回普通卡片
        val colPending = VideoCollection("col_2", "待凑齐", "作者", listOf("30", "999"))
        nextSyncResult = CollectionSyncResult.Updated(colPending, listOf(colMain, colPending))
        val pending = state.integrateCollection("30")
        assertEquals(CollectionIntegrationResult.RecordedPending(colPending, matchedCount = 1), pending)
        assertFalse(state.groups.last().isCollection)
        assertEquals("col_2", state.groups.last().managedCollectionId)

        // 3. 删除合集中的一条视频使本地命中降为 1 条 -> 自动退回普通卡片并清理展开态
        playabilityByCid = mapOf("c_2" to CachePlayability.FileUnavailable)
        val openCheck = state.checkBeforeOpen(
            video = v2,
            groupParts = listOf(v1, v2),
            fromGroupRow = false,
            missingVideoAction = MissingVideoAction.RemoveFromList,
        )
        assertTrue(openCheck is VideoOpenCheckResult.Missing)
        assertFalse(state.groups.first().isCollection)
        assertEquals("col_1", state.groups.first().managedCollectionId)
        assertFalse("col_col_1" in state.expandedKeys)

        // 4. 解散单个合集与全部清除
        state.removeCollection("col_1")
        state.awaitCollectionJob()
        assertEquals(listOf("col_2"), state.collections.map(VideoCollection::id))
        assertNull(state.groups.first().managedCollectionId)

        state.clearCollections()
        state.awaitCollectionJob()
        assertTrue(state.collections.isEmpty())
        assertNull(state.groups.last().managedCollectionId)

        // 5. 未归属合集与失败透传
        nextSyncResult = CollectionSyncResult.NotInCollection
        assertEquals(CollectionIntegrationResult.NotInCollection, state.integrateCollection("30"))
        nextSyncResult = CollectionSyncResult.Failed("412 限流")
        assertEquals(CollectionIntegrationResult.Failed("412 限流"), state.integrateCollection("30"))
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
