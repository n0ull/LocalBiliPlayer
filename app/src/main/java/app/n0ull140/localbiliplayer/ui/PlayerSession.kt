package app.n0ull140.localbiliplayer.ui

import android.content.Context
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import app.n0ull140.localbiliplayer.cache.CachePlayability
import app.n0ull140.localbiliplayer.cache.CacheRepository
import app.n0ull140.localbiliplayer.cache.ChapterSyncResult
import app.n0ull140.localbiliplayer.model.SubtitleTrack
import app.n0ull140.localbiliplayer.model.VideoChapter
import app.n0ull140.localbiliplayer.model.VideoItem
import app.n0ull140.localbiliplayer.model.activeChapterIndexAt
import app.n0ull140.localbiliplayer.player.LandscapeSide
import app.n0ull140.localbiliplayer.player.MissingVideoAction
import app.n0ull140.localbiliplayer.player.PlaybackMode
import app.n0ull140.localbiliplayer.player.PlaybackPosition
import app.n0ull140.localbiliplayer.player.PlaybackProgressStore
import app.n0ull140.localbiliplayer.player.PlayerController
import app.n0ull140.localbiliplayer.player.PlayerSettings
import app.n0ull140.localbiliplayer.player.ResizeMode
import app.n0ull140.localbiliplayer.player.ScreenOrientation
import app.n0ull140.localbiliplayer.player.isSameVideo
import app.n0ull140.localbiliplayer.player.videoMediaId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.milliseconds

/** 播放会话所需设置读写接缝（生产侧绑定 [PlayerSettings]，测试侧用内存替身）。 */
internal interface PlayerSessionSettings {
    val portraitDefault: ScreenOrientation
    val landscapeDefault: ScreenOrientation
    val resizeMode: ResizeMode
    val autoResume: Boolean
    val missingVideoAction: MissingVideoAction
    var subtitlesEnabled: Boolean
    var playbackMode: PlaybackMode
    var backgroundPlayback: Boolean
    var landscapeSide: LandscapeSide
}

private class PlayerSettingsAdapter(private val settings: PlayerSettings) : PlayerSessionSettings {
    override val portraitDefault: ScreenOrientation get() = settings.portraitDefault
    override val landscapeDefault: ScreenOrientation get() = settings.landscapeDefault
    override val resizeMode: ResizeMode get() = settings.resizeMode
    override val autoResume: Boolean get() = settings.autoResume
    override val missingVideoAction: MissingVideoAction get() = settings.missingVideoAction
    override var subtitlesEnabled: Boolean
        get() = settings.subtitlesEnabled
        set(value) {
            settings.subtitlesEnabled = value
        }
    override var playbackMode: PlaybackMode
        get() = settings.playbackMode
        set(value) {
            settings.playbackMode = value
        }
    override var backgroundPlayback: Boolean
        get() = settings.backgroundPlayback
        set(value) {
            settings.backgroundPlayback = value
        }
    override var landscapeSide: LandscapeSide
        get() = settings.landscapeSide
        set(value) {
            settings.landscapeSide = value
        }
}

private data class PendingResumeHint(
    val mediaId: String,
    val positionMs: Long,
)

/**
 * 播放页会话协调模块（对标首页的 [ListState]）：
 * - 统一编排开播/切集预检、失效视频回删、自动续播、字幕与章节加载及轮询、定时存进度、前后台切换与联网增强；
 * - 作为四项双向设置（字幕开关、播放模式、后台播放、横屏朝向）写回 [PlayerSettings] 的唯一入口；
 * - 直接暴露 [ui]（纯界面状态机）与 [controller]（Media3 播放控制），不写无意义的 1 行浅转发包装。
 */
@UnstableApi
internal class PlayerSession internal constructor(
    private val initialVideo: VideoItem,
    private val initialQueue: List<VideoItem>,
    initialLandscape: Boolean,
    private val settings: PlayerSessionSettings,
    private val groupForVideo: (VideoItem) -> VideoGroup?,
    private val checkPlayability: suspend (VideoItem) -> CachePlayability,
    private val loadSubtitles: suspend (VideoItem) -> List<SubtitleTrack>,
    private val loadChapters: suspend (VideoItem) -> List<VideoChapter>,
    private val syncChapters: suspend (VideoItem) -> ChapterSyncResult,
    private val clearChapters: suspend (VideoItem) -> Unit,
    private val loadProgress: (VideoItem) -> Long?,
    private val saveProgress: (VideoItem, PlaybackPosition, String?) -> Unit,
    private val clearProgress: (VideoItem, String?) -> Unit,
    private val onIntegrateCollection: suspend (String) -> CollectionIntegrationResult,
    private val onMissingVideoRemoved: (VideoItem) -> Unit,
    private val scope: CoroutineScope,
    private val controlsTimeoutMs: Long = CONTROLS_TIMEOUT_MS,
    private val resumeHintDurationMs: Long = RESUME_HINT_DURATION_MS,
    createController: (
        groupItemsFor: (VideoItem) -> List<VideoItem>,
        initialPlaybackMode: PlaybackMode,
        onProgressCheckpoint: (VideoItem, PlaybackPosition) -> Unit,
        onItemPlaybackError: (VideoItem, PlaybackException) -> Unit,
    ) -> PlayerController,
) {
    constructor(
        context: Context,
        initialVideo: VideoItem,
        initialQueue: List<VideoItem>,
        initialLandscape: Boolean,
        repository: CacheRepository,
        settings: PlayerSettings,
        progressStore: PlaybackProgressStore,
        groupForVideo: (VideoItem) -> VideoGroup?,
        onIntegrateCollection: suspend (String) -> CollectionIntegrationResult,
        onMissingVideoRemoved: (VideoItem) -> Unit,
        scope: CoroutineScope,
    ) : this(
        initialVideo = initialVideo,
        initialQueue = initialQueue,
        initialLandscape = initialLandscape,
        settings = PlayerSettingsAdapter(settings),
        groupForVideo = groupForVideo,
        checkPlayability = repository::checkPlayability,
        loadSubtitles = repository::loadSubtitles,
        loadChapters = repository::loadChapters,
        syncChapters = repository::syncChaptersFor,
        clearChapters = repository::clearChaptersFor,
        loadProgress = progressStore::load,
        saveProgress = { target, position, collectionId ->
            progressStore.save(
                video = target,
                positionMs = position.positionMs,
                durationMs = position.durationMs,
                ended = position.ended,
                collectionId = collectionId,
            )
        },
        clearProgress = { target, collectionId ->
            progressStore.clear(target, collectionId = collectionId)
        },
        onIntegrateCollection = onIntegrateCollection,
        onMissingVideoRemoved = onMissingVideoRemoved,
        scope = scope,
        createController = { groupItemsFor, initialMode, onCheckpoint, onItemError ->
            PlayerController(
                context = context,
                groupItemsFor = groupItemsFor,
                initialPlaybackMode = initialMode,
                onProgressCheckpoint = onCheckpoint,
                onItemPlaybackError = onItemError,
            )
        },
    )

    val ui = PlayerState(
        initialOrientation = defaultOrientationFor(initialVideo),
        initialResizeMode = settings.resizeMode,
        initialLandscape = initialLandscape,
        initialSubtitlesEnabled = settings.subtitlesEnabled,
        initialLandscapeSide = settings.landscapeSide,
    )

    val controller: PlayerController = createController(
        { video -> groupForVideo(video)?.parts.orEmpty() },
        settings.playbackMode,
        ::handleProgressCheckpoint,
        ::handleItemPlaybackError,
    )

    private var currentVideoState by mutableStateOf<VideoItem?>(null)
    private var sessionQueueState by mutableStateOf<List<VideoItem>>(emptyList())

    val activeVideo: VideoItem by derivedStateOf { currentVideoState ?: initialVideo }
    val displayQueue: List<VideoItem> by derivedStateOf {
        sessionQueueState.ifEmpty { initialQueue.ifEmpty { listOf(activeVideo) } }
    }
    val activeGroup: VideoGroup? by derivedStateOf { groupForVideo(activeVideo) }
    val isCollectionGroup: Boolean get() = activeGroup?.isCollection == true
    val orderedEntries: List<GroupVideoEntry> by derivedStateOf {
        val current = activeVideo
        activeGroup?.entries?.takeIf { it.isNotEmpty() } ?: listOf(
            GroupVideoEntry(
                video = current,
                badge = "P${current.pageIndex}",
                displayTitle = current.partTitle.trim(),
            ),
        )
    }
    val activeEntry: GroupVideoEntry by derivedStateOf {
        val current = activeVideo
        orderedEntries.firstOrNull { it.video.isSameVideo(current) } ?: orderedEntries.first()
    }
    val hasMultipleParts: Boolean by derivedStateOf {
        val current = activeVideo
        orderedEntries.size > 1 || orderedEntries.any { !it.video.isSameVideo(current) }
    }
    val hasPlaylist: Boolean get() = displayQueue.size > 1
    val hasManagedCollection: Boolean get() = activeGroup?.managedCollectionId != null
    val currentQueueIndex: Int by derivedStateOf {
        val current = activeVideo
        displayQueue.indexOfFirst { it.isSameVideo(current) }
    }
    private val isScrubbing: Boolean get() = scrubOwner != null

    var activeSubtitleLines by mutableStateOf<List<String>>(emptyList())
        private set
    var activeChapterIndex by mutableIntStateOf(-1)
        private set
    var playbackPositionMs by mutableLongStateOf(0L)
        private set
    var playbackDurationMs by mutableLongStateOf(initialVideo.durationMs.coerceAtLeast(0L))
        private set
    var bufferedPositionMs by mutableLongStateOf(0L)
        private set
    var backgroundPlayback by mutableStateOf(settings.backgroundPlayback)
        private set

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var started = false
    private var closed = false
    private var fetchingChapters = false
    private var scrubOwner: Any? = null
    private var startupResumeAutoHideActive = false
    private var pendingResumeHint: PendingResumeHint? = null
    private var previousVideoKey = videoMediaId(initialVideo)
    private var previousAid = initialVideo.aid

    private val observerJobs = mutableListOf<Job>()
    private var openJob: Job? = null
    private var selectJob: Job? = null
    private var mediaLoadJob: Job? = null
    private var progressSaveJob: Job? = null
    private var subtitlePollJob: Job? = null
    private var chapterPollJob: Job? = null
    private var timelinePollJob: Job? = null
    private var controlsHideJob: Job? = null
    private var unlockButtonHideJob: Job? = null
    private var resumeHintJob: Job? = null
    private var collectionJob: Job? = null
    private var chapterJob: Job? = null

    fun start() {
        if (started || closed) return
        started = true
        observeControllerFlows()
        loadSidecarsFor(initialVideo)
        openJob = scope.launch { openInitialVideo() }
    }

    fun onStart() {
        if (closed) return
        controller.onEnterForeground()
    }

    fun onStop() {
        if (closed) return
        clearScrub()
        controller.checkpointProgress()
        controller.onEnterBackground(allowBackgroundPlayback = backgroundPlayback)
    }

    fun onConfigurationChanged(landscape: Boolean) {
        ui.onConfigurationChanged(landscape)
        clearScrub()
        syncUnlockButtonAutoHide()
    }

    fun checkpointBeforeExit() {
        controller.checkpointProgress()
    }

    fun close() {
        if (closed) return
        closed = true
        clearScrub()
        controller.checkpointProgress()
        cancelAllJobs()
        controller.release()
    }

    fun selectVideo(target: VideoItem) {
        if (closed || target.isSameVideo(activeVideo)) return
        clearScrub()
        selectJob?.cancel()
        selectJob = scope.launch {
            val problem = checkAndHandlePlayability(target, removeFromControllerQueue = true)
            if (problem != null) {
                emitMessage(problem)
                return@launch
            }
            val resumePositionMs = resolveAutoResumeMs(target)
            pendingResumeHint = resumePositionMs?.let { PendingResumeHint(videoMediaId(target), it) }
            controller.selectVideo(target, startPositionMs = resumePositionMs ?: 0L)
        }
    }

    fun toggleControls() {
        if (closed || !ui.canToggleControls) return
        ui.toggleControls()
        if (!ui.controlsVisible) {
            dismissResumeHint()
        } else {
            startupResumeAutoHideActive = false
        }
        syncControlsLifecycle()
    }

    fun keepControlsAlive() {
        if (closed || !ui.controlsVisible) return
        startupResumeAutoHideActive = false
        syncControlsAutoHide()
    }

    /** 进入拖动：owner 决定谁有权更新和结束本次 scrub，后来的 owner 直接接管。 */
    fun beginScrub(
        owner: Any,
        targetMs: Long,
    ) {
        if (closed) return
        scrubOwner = owner
        startupResumeAutoHideActive = false
        dismissResumeHint()
        updateScrubPreview(owner, targetMs)
        syncControlsLifecycle()
    }

    fun updateScrubPreview(
        owner: Any,
        targetMs: Long,
    ) {
        if (closed || scrubOwner !== owner) return
        ui.onScrubPreviewChanged(clampScrubTargetMs(targetMs))
    }

    /** commitMs 为 null 表示取消；只有 owner 匹配的结束调用才生效。 */
    fun finishScrub(
        owner: Any,
        commitMs: Long?,
    ) {
        if (closed || scrubOwner !== owner) return
        scrubOwner = null
        ui.onScrubPreviewChanged(null)
        if (commitMs != null) {
            seekTo(commitMs)
        } else {
            syncControlsLifecycle()
        }
    }

    private fun clearScrub() {
        if (scrubOwner == null && ui.scrubPreviewMs == null) return
        scrubOwner = null
        ui.onScrubPreviewChanged(null)
        if (!closed) syncControlsLifecycle()
    }

    private fun clampScrubTargetMs(positionMs: Long): Long {
        val durationMs = controller.durationMs(activeVideo.durationMs)
        return if (durationMs > 0L) {
            positionMs.coerceIn(0L, durationMs)
        } else {
            positionMs.coerceAtLeast(0L)
        }
    }

    fun openPanel(target: PlaybackPanel) {
        if (closed) return
        clearScrub()
        startupResumeAutoHideActive = false
        ui.openPanel(target)
        syncControlsLifecycle()
    }

    fun dismissPanel() {
        if (closed) return
        ui.dismissPanel()
        syncControlsLifecycle()
    }

    fun handleBack(): Boolean {
        if (closed || !ui.handleBack()) return false
        syncControlsLifecycle()
        return true
    }

    fun lock() {
        if (closed) return
        clearScrub()
        dismissResumeHint()
        ui.lock()
        syncControlsLifecycle()
        syncUnlockButtonAutoHide()
    }

    fun unlock() {
        if (closed) return
        ui.unlock()
        syncControlsLifecycle()
        cancelUnlockButtonAutoHide()
    }

    fun revealUnlockButton() {
        if (closed || !ui.locked) return
        ui.revealUnlockButton()
        syncUnlockButtonAutoHide()
    }

    fun toggleOrientation() {
        if (closed) return
        startupResumeAutoHideActive = false
        ui.toggleOrientation()
        syncControlsLifecycle()
    }

    fun selectResizeMode(mode: ResizeMode) {
        if (closed) return
        startupResumeAutoHideActive = false
        ui.selectResizeMode(mode)
        syncControlsLifecycle()
    }

    fun togglePlayPause() {
        if (closed) return
        startupResumeAutoHideActive = false
        controller.togglePlayPause()
        // 全屏手势可能在控制栏隐藏时发起切换：统一唤出，让暂停/播放结果可见并留下恢复入口。
        ui.showControls()
        syncControlsLifecycle()
    }

    fun seekBack() {
        if (closed) return
        startupResumeAutoHideActive = false
        dismissResumeHint()
        controller.seekBack()
        syncControlsLifecycle()
    }

    fun seekForward() {
        if (closed) return
        startupResumeAutoHideActive = false
        dismissResumeHint()
        controller.seekForward()
        syncControlsLifecycle()
    }

    fun seekToNext() {
        if (closed) return
        startupResumeAutoHideActive = false
        controller.seekToNext()
        syncControlsLifecycle()
    }

    fun seekTo(positionMs: Long): Boolean {
        if (!controller.seekTo(positionMs)) return false
        dismissResumeHint()
        ui.dismissPanel()
        syncSubtitlePolling()
        syncChapterPolling()
        syncControlsLifecycle()
        return true
    }

    fun selectChapter(index: Int, chapter: VideoChapter) {
        if (controller.seekTo(chapter.startMs)) {
            activeChapterIndex = index
            dismissResumeHint()
            ui.dismissPanel()
            syncSubtitlePolling()
            syncControlsLifecycle()
        }
    }

    fun restartFromBeginning() {
        val current = activeVideo
        controller.restart()
        clearProgress(current, activeGroup?.collection?.id)
        dismissResumeHint()
        syncControlsLifecycle()
    }

    fun selectSubtitle(trackId: String?) {
        settings.subtitlesEnabled = trackId != null
        ui.selectSubtitle(trackId)
        syncSubtitlePolling()
        syncControlsLifecycle()
    }

    fun selectPlaybackMode(mode: PlaybackMode) {
        controller.setPlaybackMode(mode)
        settings.playbackMode = mode
        ui.dismissPanel()
        syncControlsLifecycle()
    }

    fun flipLandscapeSide() {
        val next = ui.flipLandscapeSide()
        settings.landscapeSide = next
        syncControlsLifecycle()
    }

    fun toggleBackgroundPlayback() {
        val next = !backgroundPlayback
        backgroundPlayback = next
        settings.backgroundPlayback = next
        ui.dismissPanel()
        syncControlsLifecycle()
    }

    fun integrateCollection() {
        if (closed) return
        ui.dismissPanel()
        syncControlsLifecycle()
        val targetAid = activeVideo.aid
        emitMessage("正在查询所属合集…")
        collectionJob?.cancel()
        collectionJob = scope.launch {
            val result = onIntegrateCollection(targetAid)
            val message = when (result) {
                is CollectionIntegrationResult.Integrated -> {
                    controller.refreshGroupQueue()
                    "已整合合集「${result.collection.title}」，本地命中 ${result.matchedCount} 集"
                }
                is CollectionIntegrationResult.RecordedPending ->
                    "已记录合集「${result.collection.title}」（本地仅命中 ${result.matchedCount} 集）"
                CollectionIntegrationResult.NotInCollection -> "该视频不属于任何合集"
                is CollectionIntegrationResult.Failed -> result.message
            }
            emitMessage(message)
        }
    }

    fun fetchChapters() {
        if (closed) return
        if (fetchingChapters) {
            emitMessage("正在查询章节，请稍候")
            return
        }
        ui.dismissPanel()
        syncControlsLifecycle()
        fetchingChapters = true
        val targetVideo = activeVideo
        emitMessage("正在查询视频章节…")
        chapterJob = scope.launch {
            try {
                val result = syncChapters(targetVideo)
                val message = when (result) {
                    is ChapterSyncResult.Updated -> {
                        if (activeVideo.isSameVideo(targetVideo)) {
                            ui.onChaptersLoaded(result.chapters)
                            syncChapterPolling()
                        }
                        "已拉取 ${result.chapters.size} 个章节"
                    }
                    ChapterSyncResult.NoChapters -> {
                        if (activeVideo.isSameVideo(targetVideo)) {
                            ui.onChaptersLoaded(emptyList())
                            syncChapterPolling()
                        }
                        "该视频没有官方章节"
                    }
                    is ChapterSyncResult.Failed -> result.message
                }
                emitMessage(message)
            } finally {
                fetchingChapters = false
            }
        }
    }

    fun clearChapters() {
        if (closed) return
        ui.dismissPanel()
        syncControlsLifecycle()
        val targetVideo = activeVideo
        chapterJob?.cancel()
        chapterJob = scope.launch {
            clearChapters(targetVideo)
            if (activeVideo.isSameVideo(targetVideo)) {
                ui.onChaptersLoaded(emptyList())
                syncChapterPolling()
            }
            emitMessage("已清除本视频章节")
        }
    }

    internal suspend fun awaitIdle(includeChapters: Boolean = true) {
        repeat(3) {
            yield()
            openJob?.join()
            selectJob?.join()
            mediaLoadJob?.join()
            collectionJob?.join()
            if (includeChapters) chapterJob?.join()
        }
    }

    private fun observeControllerFlows() {
        observerJobs += scope.launch {
            controller.player.collect { player ->
                ui.onPlayerReadyChanged(player != null)
                syncControlsLifecycle()
                syncUnlockButtonAutoHide()
            }
        }
        observerJobs += scope.launch {
            controller.hasPlayerError.collect { hasError ->
                ui.onPlayerErrorChanged(hasError)
                if (hasError) clearScrub()
                syncControlsLifecycle()
                syncUnlockButtonAutoHide()
            }
        }
        observerJobs += scope.launch {
            controller.sessionQueue.collect { queue ->
                sessionQueueState = queue
            }
        }
        observerJobs += scope.launch {
            controller.currentVideo.collect { nextVideo ->
                currentVideoState = nextVideo
                if (nextVideo != null) {
                    handleActiveVideoTransition(nextVideo)
                }
            }
        }
        observerJobs += scope.launch {
            controller.isPlaying.collect { playing ->
                syncProgressSavePolling(playing)
                syncSubtitlePolling()
                syncChapterPolling()
                syncControlsLifecycle()
            }
        }
        observerJobs += scope.launch {
            controller.positionDiscontinuityTick.collect {
                syncSubtitlePolling()
                syncChapterPolling()
                refreshTimelineSnapshot()
            }
        }
    }

    private suspend fun openInitialVideo() {
        val problem = checkAndHandlePlayability(initialVideo, removeFromControllerQueue = false)
        ui.onBlockReasonResolved(problem)
        if (problem != null) {
            syncControlsLifecycle()
            cancelUnlockButtonAutoHide()
            return
        }
        val resumePositionMs = resolveAutoResumeMs(initialVideo)
        if (resumePositionMs != null) {
            showResumeHint(resumePositionMs)
        }
        controller.play(
            video = initialVideo,
            queue = initialQueue,
            startPositionMs = resumePositionMs ?: 0L,
        )
    }

    private suspend fun checkAndHandlePlayability(
        target: VideoItem,
        removeFromControllerQueue: Boolean,
    ): String? {
        val playability = checkPlayability(target)
        val removedFromCache = playability == CachePlayability.FileUnavailable &&
            settings.missingVideoAction.shouldRemoveFromList
        if (removedFromCache) {
            onMissingVideoRemoved(target)
            if (removeFromControllerQueue) {
                controller.removeFromQueue(target)
            }
        }
        return playability.toBlockReason(removedFromCache = removedFromCache)
    }

    private fun handleActiveVideoTransition(nextVideo: VideoItem) {
        val currentKey = videoMediaId(nextVideo)
        if (currentKey == previousVideoKey) return
        val nextOrientation = if (nextVideo.aid != previousAid) {
            defaultOrientationFor(nextVideo)
        } else {
            null
        }
        previousVideoKey = currentKey
        previousAid = nextVideo.aid
        clearScrub()
        ui.onVideoChanged(nextOrientation)
        activeSubtitleLines = emptyList()
        activeChapterIndex = -1
        startupResumeAutoHideActive = false
        resumeHintJob?.cancel()
        resumeHintJob = null
        val pending = pendingResumeHint
        if (pending != null && pending.mediaId == currentKey) {
            showResumeHint(pending.positionMs)
            pendingResumeHint = null
        }
        syncControlsLifecycle()
        loadSidecarsFor(nextVideo)
    }

    private fun loadSidecarsFor(targetVideo: VideoItem) {
        mediaLoadJob?.cancel()
        mediaLoadJob = scope.launch {
            val loadedChapters = loadChapters(targetVideo)
            if (activeVideo.isSameVideo(targetVideo)) {
                ui.onChaptersLoaded(loadedChapters)
                syncChapterPolling()
            }
            if (targetVideo.subtitlesDirUri != null) {
                val loadedSubtitles = loadSubtitles(targetVideo)
                if (activeVideo.isSameVideo(targetVideo)) {
                    ui.onSubtitlesLoaded(loadedSubtitles)
                    syncSubtitlePolling()
                }
            }
        }
    }

    private fun syncProgressSavePolling(isPlaying: Boolean) {
        progressSaveJob?.cancel()
        progressSaveJob = null
        if (!isPlaying || closed) return
        progressSaveJob = scope.launch {
            while (true) {
                delay(PROGRESS_SAVE_INTERVAL_MS.milliseconds)
                controller.checkpointProgress()
            }
        }
    }

    private fun syncSubtitlePolling() {
        subtitlePollJob?.cancel()
        subtitlePollJob = null
        val track = ui.activeSubtitleTrack
        if (track == null || closed) {
            activeSubtitleLines = emptyList()
            return
        }
        activeSubtitleLines = activeSubtitleCuesAt(track.cues, controller.currentPositionMs())
        if (!controller.isPlaying.value) return
        subtitlePollJob = scope.launch {
            while (true) {
                delay(SUBTITLE_POLL_INTERVAL_MS.milliseconds)
                val nextLines = activeSubtitleCuesAt(track.cues, controller.currentPositionMs())
                if (nextLines != activeSubtitleLines) {
                    activeSubtitleLines = nextLines
                }
            }
        }
    }

    private fun syncChapterPolling() {
        chapterPollJob?.cancel()
        chapterPollJob = null
        val chapters = ui.chapters
        if (chapters.isEmpty() || closed) {
            activeChapterIndex = -1
            return
        }
        activeChapterIndex = activeChapterIndexAt(chapters, controller.currentPositionMs())
        if (!controller.isPlaying.value) return
        chapterPollJob = scope.launch {
            while (true) {
                delay(CHAPTER_POLL_INTERVAL_MS.milliseconds)
                val nextIndex = activeChapterIndexAt(chapters, controller.currentPositionMs())
                if (nextIndex != activeChapterIndex) {
                    activeChapterIndex = nextIndex
                }
            }
        }
    }

    private fun syncControlsLifecycle() {
        syncTimelinePolling()
        syncControlsAutoHide()
    }

    private fun refreshTimelineSnapshot() {
        playbackPositionMs = controller.currentPositionMs()
        playbackDurationMs = controller.durationMs(activeVideo.durationMs)
        bufferedPositionMs = controller.bufferedPositionMs()
    }

    private fun syncTimelinePolling() {
        timelinePollJob?.cancel()
        timelinePollJob = null
        refreshTimelineSnapshot()
        if (closed || !ui.showBottomControls || isScrubbing || !controller.isPlaying.value) return
        timelinePollJob = scope.launch {
            while (true) {
                delay(TIMELINE_POLL_INTERVAL_MS.milliseconds)
                refreshTimelineSnapshot()
            }
        }
    }

    private fun syncControlsAutoHide() {
        controlsHideJob?.cancel()
        controlsHideJob = null
        if (closed || !ui.showBottomControls || isScrubbing || !controller.isPlaying.value) return
        if (startupResumeAutoHideActive && resumeHintJob?.isActive == true) return
        controlsHideJob = scope.launch {
            delay(controlsTimeoutMs.milliseconds)
            if (!closed && ui.showBottomControls && !isScrubbing && controller.isPlaying.value) {
                ui.hideControls()
                syncTimelinePolling()
            }
        }
    }

    private fun syncUnlockButtonAutoHide() {
        cancelUnlockButtonAutoHide()
        if (closed || !ui.showUnlockButton) return
        unlockButtonHideJob = scope.launch {
            delay(controlsTimeoutMs.milliseconds)
            ui.hideUnlockButton()
        }
    }

    private fun cancelUnlockButtonAutoHide() {
        unlockButtonHideJob?.cancel()
        unlockButtonHideJob = null
    }

    private fun showResumeHint(positionMs: Long) {
        ui.showResumeHint(positionMs)
        resumeHintJob?.cancel()
        startupResumeAutoHideActive = false
        if (ui.resumeHintPositionMs == null || closed) return
        startupResumeAutoHideActive = true
        controlsHideJob?.cancel()
        controlsHideJob = null
        resumeHintJob = scope.launch {
            delay(resumeHintDurationMs.milliseconds)
            val shouldHideControlsTogether = startupResumeAutoHideActive
            startupResumeAutoHideActive = false
            ui.dismissResumeHint()
            if (shouldHideControlsTogether && controller.isPlaying.value && !isScrubbing && ui.controlsVisible) {
                ui.hideControls()
                syncTimelinePolling()
            } else {
                syncControlsAutoHide()
            }
        }
    }

    private fun dismissResumeHint() {
        startupResumeAutoHideActive = false
        resumeHintJob?.cancel()
        resumeHintJob = null
        ui.dismissResumeHint()
    }

    private fun handleProgressCheckpoint(target: VideoItem, position: PlaybackPosition) {
        if (!settings.autoResume) return
        val collectionId = groupForVideo(target)?.collection?.id
        saveProgress(target, position, collectionId)
    }

    private fun handleItemPlaybackError(failedVideo: VideoItem, error: PlaybackException) {
        if (error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND &&
            settings.missingVideoAction.shouldRemoveFromList
        ) {
            onMissingVideoRemoved(failedVideo)
            controller.removeFromQueue(failedVideo)
        }
        val active = controller.currentVideo.value
        if (active != null && !active.isSameVideo(failedVideo)) {
            val skippedTitle = failedVideo.title.ifBlank { "未命名视频" }
            emitMessage("已跳过无法播放的视频：$skippedTitle")
        }
    }

    private fun resolveAutoResumeMs(video: VideoItem): Long? =
        if (settings.autoResume) loadProgress(video) else null

    private fun defaultOrientationFor(video: VideoItem): ScreenOrientation =
        if (video.isPortrait) settings.portraitDefault else settings.landscapeDefault

    private fun emitMessage(message: String) {
        _messages.tryEmit(message)
    }

    private fun cancelAllJobs() {
        observerJobs.forEach(Job::cancel)
        observerJobs.clear()
        openJob?.cancel()
        selectJob?.cancel()
        mediaLoadJob?.cancel()
        progressSaveJob?.cancel()
        subtitlePollJob?.cancel()
        chapterPollJob?.cancel()
        timelinePollJob?.cancel()
        controlsHideJob?.cancel()
        unlockButtonHideJob?.cancel()
        resumeHintJob?.cancel()
        collectionJob?.cancel()
        chapterJob?.cancel()
    }
}

internal fun CachePlayability.toBlockReason(removedFromCache: Boolean): String? = when (this) {
    CachePlayability.Playable -> null
    CachePlayability.NoPermission -> "无法读取缓存，请在设置中重新授权"
    CachePlayability.FileUnavailable -> if (removedFromCache) {
        "视频已删除，已从缓存列表中移除"
    } else {
        "视频已删除，请返回列表刷新"
    }
    CachePlayability.Unreadable -> "无法读取缓存，请返回列表刷新后重试"
    CachePlayability.DrmProtected -> "此缓存受 DRM 保护，无法播放"
}
