package app.n0ull140.localbiliplayer.ui

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.n0ull140.localbiliplayer.cache.CachePlayability
import app.n0ull140.localbiliplayer.cache.ChapterSyncResult
import app.n0ull140.localbiliplayer.model.SubtitleCue
import app.n0ull140.localbiliplayer.model.SubtitleTrack
import app.n0ull140.localbiliplayer.model.VideoChapter
import app.n0ull140.localbiliplayer.model.VideoCollection
import app.n0ull140.localbiliplayer.model.VideoItem
import app.n0ull140.localbiliplayer.player.LandscapeSide
import app.n0ull140.localbiliplayer.player.MissingVideoAction
import app.n0ull140.localbiliplayer.player.PlaybackMode
import app.n0ull140.localbiliplayer.player.PlaybackPosition
import app.n0ull140.localbiliplayer.player.PlayerController
import app.n0ull140.localbiliplayer.player.ResizeMode
import app.n0ull140.localbiliplayer.player.ScreenOrientation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.lang.reflect.Proxy

@UnstableApi
@RunWith(AndroidJUnit4::class)
class PlayerSessionTest {

    @Test
    fun startHandlesMissingInitialVideoAccordingToMissingVideoAction() = runBlocking {
        val v1 = video(aid = "a_1", cid = "c_1")
        val removed = mutableListOf<VideoItem>()
        val stub = FakeSessionPlayer()
        val settings = FakeSessionSettings(missingVideoAction = MissingVideoAction.RemoveFromList)

        val session = createSession(
            initialVideo = v1,
            initialQueue = listOf(v1),
            settings = settings,
            checkPlayability = { CachePlayability.FileUnavailable },
            onMissingVideoRemoved = { removed += it },
            scope = this,
            player = stub,
        )
        try {
            session.start()
            session.awaitIdle()
            assertEquals(listOf(v1), removed)
            assertNotNull(session.ui.blockReason)
            assertTrue(session.ui.blockReason!!.contains("移除"))
            assertNull(session.controller.player.value)
        } finally {
            session.close()
        }

        // KeepInList 模式下不移除缓存，仍阻断播放
        removed.clear()
        val keepSession = createSession(
            initialVideo = v1,
            initialQueue = listOf(v1),
            settings = FakeSessionSettings(missingVideoAction = MissingVideoAction.KeepInList),
            checkPlayability = { CachePlayability.FileUnavailable },
            onMissingVideoRemoved = { removed += it },
            scope = this,
            player = FakeSessionPlayer(),
        )
        try {
            keepSession.start()
            keepSession.awaitIdle()
            assertTrue(removed.isEmpty())
            assertNotNull(keepSession.ui.blockReason)
            assertTrue(keepSession.ui.blockReason!!.contains("刷新"))
        } finally {
            keepSession.close()
        }
    }

    @Test
    fun startSelectVideoSettingsSyncAndLifecycleCoordinateEndToEnd() = runBlocking {
        val v1 = video(aid = "a_1", cid = "c_1", width = 1920, height = 1080, subtitlesDirUri = Uri.parse("content://sub/1"))
        val v2 = video(aid = "a_2", cid = "c_2", width = 1080, height = 1920, subtitlesDirUri = Uri.parse("content://sub/2"))
        val v3 = video(aid = "a_3", cid = "c_3", width = 1920, height = 1080)
        val queue = listOf(v1, v2, v3)
        val stub = FakeSessionPlayer()
        val settings = FakeSessionSettings(
            portraitDefault = ScreenOrientation.Portrait,
            landscapeDefault = ScreenOrientation.Landscape,
            autoResume = true,
            subtitlesEnabled = true,
            playbackMode = PlaybackMode.StopAfterCurrent,
            backgroundPlayback = false,
            landscapeSide = LandscapeSide.Standard,
        )
        val progress = linkedMapOf(
            "a_1_c_1" to 45_000L,
            "a_2_c_2" to 20_000L,
        )
        val clearedProgress = mutableListOf<Pair<String, String?>>()
        val removed = mutableListOf<VideoItem>()
        val messages = mutableListOf<String>()
        var playabilityByCid: Map<String, CachePlayability> = emptyMap()
        val chaptersByCid = mapOf(
            "c_1" to listOf(
                VideoChapter(0L, 60_000L, "开篇"),
                VideoChapter(60_000L, 120_000L, "正文"),
            ),
        )
        val subtitlesByCid = mapOf(
            "c_1" to listOf(
                SubtitleTrack("zh", "zh", isAi = false, label = "中文", cues = listOf(SubtitleCue(40_000L, 50_000L, "你好"))),
            ),
        )
        val collection = VideoCollection("col_1", "合集", "作者", listOf("a_1", "a_2"))
        var integratedCollection = false

        val session = createSession(
            initialVideo = v1,
            initialQueue = queue,
            settings = settings,
            groupForVideo = { target ->
                if (integratedCollection && (target.aid == "a_1" || target.aid == "a_2")) {
                    VideoGroup(aid = "a_1", parts = listOf(v1, v2), collection = collection)
                } else {
                    VideoGroup(aid = target.aid, parts = listOf(target))
                }
            },
            checkPlayability = { target -> playabilityByCid[target.cid] ?: CachePlayability.Playable },
            loadSubtitles = { target -> subtitlesByCid[target.cid].orEmpty() },
            loadChapters = { target -> chaptersByCid[target.cid].orEmpty() },
            loadProgress = { target -> progress["${target.aid}_${target.cid}"] },
            clearProgress = { target, colId -> clearedProgress += "${target.aid}_${target.cid}" to colId },
            onIntegrateCollection = {
                integratedCollection = true
                CollectionIntegrationResult.Integrated(collection, matchedCount = 2)
            },
            onMissingVideoRemoved = { removed += it },
            scope = this,
            player = stub,
        )
        val collectMsgJob = launch { session.messages.collect { messages += it } }
        try {
            // 1. 首次开播：续播起播、展示续播提示、加载本地章节与字幕并命中当前台词
            session.start()
            session.awaitIdle()
            assertEquals(v1, session.activeVideo)
            assertEquals(45_000L, stub.currentPosition)
            assertEquals(45_000L, session.ui.resumeHintPositionMs)
            assertEquals(2, session.ui.chapters.size)
            assertEquals(0, session.activeChapterIndex)
            assertEquals(listOf("你好"), session.activeSubtitleLines)

            // 2. 四项双向设置单一写入点同步更新运行时态与设置存储
            session.selectSubtitle(null)
            assertFalse(settings.subtitlesEnabled)
            assertNull(session.ui.selectedSubtitleId)
            assertTrue(session.activeSubtitleLines.isEmpty())

            session.selectPlaybackMode(PlaybackMode.SequentialParts)
            assertEquals(PlaybackMode.SequentialParts, settings.playbackMode)
            assertEquals(PlaybackMode.SequentialParts, session.controller.playbackMode.value)

            session.flipLandscapeSide()
            assertEquals(LandscapeSide.Reverse, settings.landscapeSide)
            assertEquals(LandscapeSide.Reverse, session.ui.landscapeSide)

            session.toggleBackgroundPlayback()
            assertTrue(settings.backgroundPlayback)
            assertTrue(session.backgroundPlayback)

            // 3. 整合合集：刷新队列并收到成功提示
            session.integrateCollection()
            session.awaitIdle()
            assertTrue(session.isCollectionGroup)
            assertEquals(listOf("a_1_c_1", "a_2_c_2"), stub.mediaItems.map(MediaItem::mediaId))
            assertTrue(messages.any { it.contains("已整合合集") })

            // 4. 点选章节跳转：更新当前章并清除续播提示
            session.selectChapter(1, session.ui.chapters[1])
            assertEquals(60_000L, stub.currentPosition)
            assertEquals(1, session.activeChapterIndex)
            assertNull(session.ui.resumeHintPositionMs)

            // 5. 从头播放：带 collectionId 清理进度
            session.restartFromBeginning()
            assertEquals(0L, stub.currentPosition)
            assertEquals("a_1_c_1" to "col_1", clearedProgress.last())

            // 6. 切集失效视频：移出缓存与队列并提示
            playabilityByCid = mapOf("c_3" to CachePlayability.FileUnavailable)
            session.selectVideo(v3)
            session.awaitIdle()
            assertEquals(listOf(v3), removed)
            assertEquals(listOf(v1, v2), session.controller.sessionQueue.value)
            assertTrue(messages.any { it.contains("已删除") })

            // 7. 切到竖屏视频 v2：跨 aid 切换方向为竖屏但保留 landscapeSide=Reverse，并展示续播提示
            session.selectVideo(v2)
            session.awaitIdle()
            assertEquals(v2, session.activeVideo)
            assertEquals(ScreenOrientation.Portrait, session.ui.orientation)
            assertEquals(LandscapeSide.Reverse, session.ui.landscapeSide)
            assertEquals(20_000L, session.ui.resumeHintPositionMs)

            // 8. 切后台时按 backgroundPlayback=true 保持播放（不暂停），关闭释放播放器
            stub.playWhenReady = true
            session.onStop()
            assertTrue(stub.playWhenReady)
        } finally {
            collectMsgJob.cancel()
            session.close()
        }
        assertTrue(stub.released)
    }

    @Test
    fun fetchChaptersGuardsStaleResultAfterVideoSwitchAndClearChaptersUpdatesState() = runBlocking {
        val v1 = video(aid = "a_1", cid = "c_1")
        val v2 = video(aid = "a_2", cid = "c_2")
        val v1Gate = CompletableDeferred<ChapterSyncResult>()
        val v2Result: ChapterSyncResult = ChapterSyncResult.Updated(
            listOf(VideoChapter(0L, 40_000L, "当前视频章节")),
        )
        val stub = FakeSessionPlayer()
        val clearedVideos = mutableListOf<VideoItem>()
        val session = createSession(
            initialVideo = v1,
            initialQueue = listOf(v1, v2),
            syncChapters = { target ->
                if (target == v1) v1Gate.await() else v2Result
            },
            clearChapters = { clearedVideos += it },
            scope = this,
            player = stub,
        )
        try {
            session.start()
            session.awaitIdle()

            // 在 v1 上触发章节拉取，但响应返回前切到 v2 -> 过期结果不应覆盖 v2
            session.fetchChapters()
            session.selectVideo(v2)
            session.awaitIdle(includeChapters = false)
            assertEquals(v2, session.activeVideo)

            v1Gate.complete(ChapterSyncResult.Updated(listOf(VideoChapter(0L, 30_000L, "旧视频章节"))))
            session.awaitIdle()
            assertTrue(session.ui.chapters.isEmpty())

            // 在 v2 上通过 fetchChapters 加载章节后再清除
            session.fetchChapters()
            session.awaitIdle()
            assertEquals(
                listOf(VideoChapter(0L, 40_000L, "当前视频章节")),
                session.ui.chapters,
            )
            session.clearChapters()
            session.awaitIdle()
            assertEquals(listOf(v2), clearedVideos)
            assertTrue(session.ui.chapters.isEmpty())
        } finally {
            session.close()
        }
    }

    @Test
    fun startupResumeHintExtendsControlsAutoHideAndManualToggleDismissesBoth() = runBlocking {
        val v1 = video(aid = "a_1", cid = "c_1")
        val v2 = video(aid = "a_2", cid = "c_2")
        val stub = FakeSessionPlayer()
        val session = createSession(
            initialVideo = v1,
            initialQueue = listOf(v1, v2),
            loadProgress = { 30_000L },
            controlsTimeoutMs = 80L,
            resumeHintDurationMs = 220L,
            scope = this,
            player = stub,
        )
        try {
            session.start()
            session.awaitIdle()
            assertTrue(session.ui.controlsVisible)
            assertTrue(session.ui.showResumeHint)

            // 超过普通 80ms 控制栏超时后，仍随续播提示一并保持可见
            delay(130L)
            assertTrue(session.ui.controlsVisible)
            assertTrue(session.ui.showResumeHint)

            // 到达 220ms 后，控制栏与续播提示同步收起
            delay(150L)
            assertFalse(session.ui.controlsVisible)
            assertFalse(session.ui.showResumeHint)
        } finally {
            session.close()
        }

        // 手动点击隐藏控制栏时，同步收起续播提示避免悬空
        val manualStub = FakeSessionPlayer()
        val manualSession = createSession(
            initialVideo = v1,
            initialQueue = listOf(v1, v2),
            loadProgress = { 30_000L },
            controlsTimeoutMs = 80L,
            resumeHintDurationMs = 500L,
            scope = this,
            player = manualStub,
        )
        try {
            manualSession.start()
            manualSession.awaitIdle()
            assertTrue(manualSession.ui.controlsVisible)
            assertTrue(manualSession.ui.showResumeHint)

            manualSession.toggleControls()
            assertFalse(manualSession.ui.controlsVisible)
            assertFalse(manualSession.ui.showResumeHint)
        } finally {
            manualSession.close()
        }
    }

    @Test
    fun pausedOrScrubbingKeepsControlsVisibleAndTransportActionsDelegateToPlayer() = runBlocking {
        val v1 = video(aid = "a_1", cid = "c_1")
        val v2 = video(aid = "a_2", cid = "c_2")
        val stub = FakeSessionPlayer()
        val session = createSession(
            initialVideo = v1,
            initialQueue = listOf(v1, v2),
            controlsTimeoutMs = 100L,
            resumeHintDurationMs = 200L,
            scope = this,
            player = stub,
        )
        try {
            session.start()
            session.awaitIdle()
            assertTrue(session.ui.controlsVisible)

            // 拖动进度条期间控制栏不自动隐藏
            val scrubOwner = Any()
            session.beginScrub(scrubOwner, 0L)
            delay(160L)
            assertTrue(session.ui.controlsVisible)

            // 暂停播放后结束拖动，控制栏保持常显
            session.togglePlayPause()
            session.finishScrub(scrubOwner, null)
            assertTrue(session.controller.shouldShowPlayButton.value)
            delay(160L)
            assertTrue(session.ui.controlsVisible)

            // 快退、快进、下一集均委托到 Player
            session.seekBack()
            session.seekForward()
            session.seekToNext()
            assertEquals(1, stub.seekBackCalls)
            assertEquals(1, stub.seekForwardCalls)
            assertEquals(1, stub.seekToNextCalls)

            // 恢复播放后按普通超时自动隐藏
            session.togglePlayPause()
            assertFalse(session.controller.shouldShowPlayButton.value)
            delay(160L)
            assertFalse(session.ui.controlsVisible)
        } finally {
            session.close()
        }
    }

    @Test
    fun togglePlayPauseRevealsControlsWhenTheyWereHidden() = runBlocking {
        val v1 = video(aid = "a_1", cid = "c_1")
        val session = createSession(
            initialVideo = v1,
            initialQueue = listOf(v1),
            scope = this,
            player = FakeSessionPlayer(),
        )
        try {
            session.start()
            session.awaitIdle()
            assertTrue(session.ui.controlsVisible)

            // 控制栏自动隐藏后，全屏手势双击发起播放/暂停切换，必须把控制栏唤回
            session.toggleControls()
            assertFalse(session.ui.controlsVisible)

            session.togglePlayPause()
            assertTrue(session.ui.controlsVisible)
            assertTrue(session.controller.shouldShowPlayButton.value)
        } finally {
            session.close()
        }
    }

    @Test
    fun scrubPreviewHasSingleOwnerAndClampsToVideoDuration() = runBlocking {
        val v1 = video(aid = "a_1", cid = "c_1")
        val session = createSession(
            initialVideo = v1,
            initialQueue = listOf(v1),
            scope = this,
            player = FakeSessionPlayer(),
        )
        try {
            session.start()
            session.awaitIdle()

            val firstOwner = Any()
            val secondOwner = Any()
            session.beginScrub(firstOwner, 10_000L)
            assertEquals(10_000L, session.ui.scrubPreviewMs)

            session.updateScrubPreview(secondOwner, 20_000L)
            assertEquals(10_000L, session.ui.scrubPreviewMs)
            session.finishScrub(secondOwner, null)
            assertEquals(10_000L, session.ui.scrubPreviewMs)

            session.updateScrubPreview(firstOwner, 999_999L)
            assertEquals(120_000L, session.ui.scrubPreviewMs)
            session.finishScrub(firstOwner, null)
            assertNull(session.ui.scrubPreviewMs)
        } finally {
            session.close()
        }
    }

    @Test
    fun finishScrubWithCommitSeeksOnceAndCancelDoesNotSeek() = runBlocking {
        val v1 = video(aid = "a_1", cid = "c_1")
        val stub = FakeSessionPlayer()
        val session = createSession(
            initialVideo = v1,
            initialQueue = listOf(v1),
            scope = this,
            player = stub,
        )
        try {
            session.start()
            session.awaitIdle()

            val commitOwner = Any()
            session.beginScrub(commitOwner, 5_000L)
            session.finishScrub(commitOwner, 30_000L)
            assertEquals(30_000L, stub.currentPosition)
            assertNull(session.ui.scrubPreviewMs)

            val cancelOwner = Any()
            session.beginScrub(cancelOwner, 7_000L)
            session.finishScrub(cancelOwner, null)
            assertEquals(30_000L, stub.currentPosition)
            assertNull(session.ui.scrubPreviewMs)
        } finally {
            session.close()
        }
    }

    @Test
    fun lockClearsActiveScrubPreview() = runBlocking {
        val v1 = video(aid = "a_1", cid = "c_1", width = 1920, height = 1080)
        val session = createSession(
            initialVideo = v1,
            initialQueue = listOf(v1),
            scope = this,
            player = FakeSessionPlayer(),
        )
        try {
            session.start()
            session.awaitIdle()
            session.beginScrub(Any(), 10_000L)
            assertEquals(10_000L, session.ui.scrubPreviewMs)

            session.lock()
            assertTrue(session.ui.locked)
            assertNull(session.ui.scrubPreviewMs)
        } finally {
            session.close()
        }
    }

    @Test
    fun lockedUnlockButtonAutoHidesAndRevealRestartsTimer() = runBlocking {
        val v1 = video(aid = "a_1", cid = "c_1")
        val session = createSession(
            initialVideo = v1,
            initialQueue = listOf(v1),
            controlsTimeoutMs = 80L,
            scope = this,
            player = FakeSessionPlayer(),
        )
        try {
            session.start()
            session.awaitIdle()
            session.lock()
            assertTrue(session.ui.showUnlockButton)

            delay(140L)
            assertFalse(session.ui.showUnlockButton)

            session.revealUnlockButton()
            assertTrue(session.ui.showUnlockButton)
            delay(140L)
            assertFalse(session.ui.showUnlockButton)
        } finally {
            session.close()
        }
    }

    private fun createSession(
        initialVideo: VideoItem,
        initialQueue: List<VideoItem>,
        settings: FakeSessionSettings = FakeSessionSettings(),
        groupForVideo: (VideoItem) -> VideoGroup? = { VideoGroup(aid = it.aid, parts = listOf(it)) },
        checkPlayability: suspend (VideoItem) -> CachePlayability = { CachePlayability.Playable },
        loadSubtitles: suspend (VideoItem) -> List<SubtitleTrack> = { emptyList() },
        loadChapters: suspend (VideoItem) -> List<VideoChapter> = { emptyList() },
        syncChapters: suspend (VideoItem) -> ChapterSyncResult = { ChapterSyncResult.NoChapters },
        clearChapters: suspend (VideoItem) -> Unit = {},
        loadProgress: (VideoItem) -> Long? = { null },
        saveProgress: (VideoItem, PlaybackPosition, String?) -> Unit = { _, _, _ -> },
        clearProgress: (VideoItem, String?) -> Unit = { _, _ -> },
        onIntegrateCollection: suspend (String) -> CollectionIntegrationResult = { CollectionIntegrationResult.NotInCollection },
        onMissingVideoRemoved: (VideoItem) -> Unit = {},
        controlsTimeoutMs: Long = CONTROLS_TIMEOUT_MS,
        resumeHintDurationMs: Long = RESUME_HINT_DURATION_MS,
        scope: kotlinx.coroutines.CoroutineScope,
        player: FakeSessionPlayer,
    ): PlayerSession = PlayerSession(
        initialVideo = initialVideo,
        initialQueue = initialQueue,
        initialLandscape = !initialVideo.isPortrait,
        settings = settings,
        groupForVideo = groupForVideo,
        checkPlayability = checkPlayability,
        loadSubtitles = loadSubtitles,
        loadChapters = loadChapters,
        syncChapters = syncChapters,
        clearChapters = clearChapters,
        loadProgress = loadProgress,
        saveProgress = saveProgress,
        clearProgress = clearProgress,
        onIntegrateCollection = onIntegrateCollection,
        onMissingVideoRemoved = onMissingVideoRemoved,
        scope = scope,
        controlsTimeoutMs = controlsTimeoutMs,
        resumeHintDurationMs = resumeHintDurationMs,
        createController = { groupItemsFor, initialMode, onCheckpoint, onItemError ->
            PlayerController(
                connectPlayer = { player.proxy },
                initialPlaybackMode = initialMode,
                groupItemsFor = groupItemsFor,
                onProgressCheckpoint = onCheckpoint,
                onItemPlaybackError = onItemError,
            )
        },
    )

    private fun video(
        aid: String,
        cid: String,
        width: Int = 1920,
        height: Int = 1080,
        subtitlesDirUri: Uri? = null,
    ) = VideoItem(
        aid = aid,
        cid = cid,
        title = "测试视频 $aid",
        ownerName = "作者",
        durationMs = 120_000L,
        qualityLabel = "1080P",
        width = width,
        height = height,
        pageIndex = 1,
        timeCreateStamp = 1_000L,
        playable = true,
        videoUri = Uri.EMPTY,
        audioUri = Uri.EMPTY,
        indexUri = null,
        coverUri = null,
        subtitlesDirUri = subtitlesDirUri,
    )

    private class FakeSessionSettings(
        override val portraitDefault: ScreenOrientation = ScreenOrientation.Portrait,
        override val landscapeDefault: ScreenOrientation = ScreenOrientation.Landscape,
        override val resizeMode: ResizeMode = ResizeMode.Fit,
        override val autoResume: Boolean = true,
        override val missingVideoAction: MissingVideoAction = MissingVideoAction.RemoveFromList,
        override var subtitlesEnabled: Boolean = true,
        override var playbackMode: PlaybackMode = PlaybackMode.StopAfterCurrent,
        override var backgroundPlayback: Boolean = false,
        override var landscapeSide: LandscapeSide = LandscapeSide.Standard,
    ) : PlayerSessionSettings

    private class FakeSessionPlayer {
        private val commands = Player.Commands.Builder()
            .add(Player.COMMAND_CHANGE_MEDIA_ITEMS)
            .add(Player.COMMAND_SEEK_TO_NEXT)
            .add(Player.COMMAND_STOP)
            .build()
        var playbackParameters: PlaybackParameters = PlaybackParameters.DEFAULT
        var repeatMode: Int = Player.REPEAT_MODE_OFF
        var playbackState: Int = Player.STATE_READY
        var currentPosition: Long = 0L
        var duration: Long = 120_000L
        var playWhenReady: Boolean = false
        var playerError: PlaybackException? = null
        var currentMediaItemIndex: Int = 0
        val mediaItems = mutableListOf<MediaItem>()
        var released: Boolean = false
        var seekBackCalls: Int = 0
        var seekForwardCalls: Int = 0
        var seekToNextCalls: Int = 0
        val listeners = mutableListOf<Player.Listener>()

        private fun currentIsPlaying(): Boolean =
            playWhenReady && playbackState == Player.STATE_READY && playerError == null

        private fun updatePlayWhenReady(next: Boolean) {
            val wasPlaying = currentIsPlaying()
            playWhenReady = next
            val nowPlaying = currentIsPlaying()
            listeners.toList().forEach {
                it.onPlayWhenReadyChanged(next, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                if (wasPlaying != nowPlaying) {
                    it.onIsPlayingChanged(nowPlaying)
                }
            }
        }

        val proxy: Player = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { proxyInstance, method, args ->
            when (method.name) {
                "getPlaybackParameters" -> playbackParameters
                "setPlaybackParameters" -> {
                    playbackParameters = args[0] as PlaybackParameters
                    Unit
                }
                "getRepeatMode" -> repeatMode
                "setRepeatMode" -> {
                    repeatMode = args[0] as Int
                    Unit
                }
                "addListener" -> {
                    listeners += args[0] as Player.Listener
                    Unit
                }
                "removeListener" -> {
                    listeners -= args[0] as Player.Listener
                    Unit
                }
                "isPlaying" -> currentIsPlaying()
                "getPlayWhenReady" -> playWhenReady
                "setPlayWhenReady" -> {
                    updatePlayWhenReady(args[0] as Boolean)
                    Unit
                }
                "pause" -> {
                    updatePlayWhenReady(false)
                    Unit
                }
                "play" -> {
                    updatePlayWhenReady(true)
                    Unit
                }
                "seekBack" -> {
                    seekBackCalls++
                    Unit
                }
                "seekForward" -> {
                    seekForwardCalls++
                    Unit
                }
                "seekToNext" -> {
                    seekToNextCalls++
                    Unit
                }
                "seekToDefaultPosition" -> {
                    currentPosition = 0L
                    Unit
                }
                "hasNextMediaItem" -> when {
                    mediaItems.isEmpty() -> false
                    repeatMode == Player.REPEAT_MODE_ALL -> true
                    else -> currentMediaItemIndex + 1 < mediaItems.size
                }
                "getPlayerError" -> playerError
                "isCommandAvailable" -> commands.contains(args[0] as Int)
                "getCurrentTracks" -> Tracks.EMPTY
                "getTrackSelectionParameters" -> TrackSelectionParameters.DEFAULT
                "getDuration" -> duration
                "getPlaybackState" -> playbackState
                "getCurrentPosition" -> currentPosition
                "getBufferedPosition" -> currentPosition
                "getSeekBackIncrement" -> 5_000L
                "getSeekForwardIncrement" -> 15_000L
                "getMaxSeekToPreviousPosition" -> 3_000L
                "getMediaItemCount" -> mediaItems.size
                "getCurrentMediaItemIndex" -> currentMediaItemIndex
                "setMediaItems" -> {
                    mediaItems.clear()
                    mediaItems.addAll(asMediaItems(args[0]))
                    currentMediaItemIndex = (args.getOrNull(1) as? Int) ?: 0
                    currentPosition = (args.getOrNull(2) as? Long) ?: 0L
                    Unit
                }
                "addMediaItems" -> {
                    if (args.size == 2) {
                        val index = args[0] as Int
                        val items = asMediaItems(args[1])
                        mediaItems.addAll(index, items)
                        if (index <= currentMediaItemIndex) {
                            currentMediaItemIndex += items.size
                        }
                    } else {
                        mediaItems.addAll(asMediaItems(args[0]))
                    }
                    Unit
                }
                "removeMediaItems" -> {
                    val from = args[0] as Int
                    val to = args[1] as Int
                    mediaItems.subList(from, to).clear()
                    if (to <= currentMediaItemIndex) {
                        currentMediaItemIndex -= (to - from)
                    }
                    Unit
                }
                "removeMediaItem" -> {
                    val index = args[0] as Int
                    mediaItems.removeAt(index)
                    if (index < currentMediaItemIndex) {
                        currentMediaItemIndex--
                    }
                    Unit
                }
                "seekTo" -> {
                    val oldIndex = currentMediaItemIndex
                    val oldPosition = currentPosition
                    val newIndex: Int
                    val newPosition: Long
                    if (args.size == 2) {
                        newIndex = args[0] as Int
                        newPosition = args[1] as Long
                    } else {
                        newIndex = oldIndex
                        newPosition = args[0] as Long
                    }
                    currentMediaItemIndex = newIndex
                    currentPosition = newPosition
                    val oldInfo = Player.PositionInfo(null, oldIndex, null, null, oldIndex, oldPosition, oldPosition, 0, 0)
                    val newInfo = Player.PositionInfo(null, newIndex, null, null, newIndex, newPosition, newPosition, 0, 0)
                    listeners.toList().forEach {
                        it.onPositionDiscontinuity(oldInfo, newInfo, Player.DISCONTINUITY_REASON_SEEK)
                    }
                    Unit
                }
                "prepare" -> {
                    playerError = null
                    playbackState = Player.STATE_READY
                    Unit
                }
                "stop", "clearMediaItems" -> {
                    if (method.name == "clearMediaItems") mediaItems.clear()
                    Unit
                }
                "release" -> {
                    released = true
                    Unit
                }
                "equals" -> args?.getOrNull(0) === proxyInstance
                "hashCode" -> System.identityHashCode(this)
                "toString" -> "FakeSessionPlayer"
                else -> throw UnsupportedOperationException("Unexpected Player method: ${method.name}")
            }
        } as Player

        @Suppress("UNCHECKED_CAST")
        private fun asMediaItems(raw: Any?): List<MediaItem> = raw as List<MediaItem>
    }
}
