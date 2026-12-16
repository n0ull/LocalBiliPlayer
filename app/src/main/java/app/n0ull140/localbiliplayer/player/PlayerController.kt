package app.n0ull140.localbiliplayer.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.core.os.BundleCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import app.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import android.media.session.MediaSession as PlatformMediaSession

/** 播放进度快照（用于续播落盘）。 */
data class PlaybackPosition(
    val positionMs: Long,
    val durationMs: Long,
    val ended: Boolean,
)

/** 播放器当前可选的一条音轨。 */
data class AudioTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val selected: Boolean,
)

/** 播放器音轨选择状态。 */
data class AudioTracksState(
    val tracks: List<AudioTrackOption> = emptyList(),
    val isDisabled: Boolean = false,
    val canSelect: Boolean = false,
) {
    val showMenu: Boolean get() = canSelect && tracks.isNotEmpty()
    val summary: String
        get() = when {
            isDisabled -> "关闭"
            else -> tracks.firstOrNull { it.selected }?.label ?: DEFAULT_AUDIO_TRACK_LABEL
        }
}

/**
 * 封装 Media3：通过 [PlaybackService] 托管合并后的 video.m4s + audio.m4s 播放，
 * 并在会话内复用播放器连接，统一维护播放队列、播放模式、倍速、音轨、续播起播与进度快照。
 */
@UnstableApi
class PlayerController internal constructor(
    private val connectPlayer: suspend () -> Player,
    private val releasePlayer: (Player) -> Unit = Player::release,
    private val setPauseAtEnd: (Player, Boolean) -> Unit = { _, _ -> },
    private val groupItemsFor: (VideoItem) -> List<VideoItem> = { emptyList() },
    private val onProgressCheckpoint: (VideoItem, PlaybackPosition) -> Unit = { _, _ -> },
    private val onItemPlaybackError: (VideoItem, PlaybackException) -> Unit = { _, _ -> },
    initialPlaybackMode: PlaybackMode = PlaybackMode.StopAfterCurrent,
    private val toMediaItem: (VideoItem) -> MediaItem = VideoItem::toPlaybackMediaItem,
) {
    constructor(
        context: Context,
        groupItemsFor: (VideoItem) -> List<VideoItem>,
        initialPlaybackMode: PlaybackMode = PlaybackMode.StopAfterCurrent,
        onProgressCheckpoint: (VideoItem, PlaybackPosition) -> Unit = { _, _ -> },
        onItemPlaybackError: (VideoItem, PlaybackException) -> Unit = { _, _ -> },
    ) : this(
        connectPlayer = { connectSessionPlayer(context) },
        releasePlayer = ::stopAndReleasePlayer,
        setPauseAtEnd = ::sendPauseAtEndCommand,
        groupItemsFor = groupItemsFor,
        onProgressCheckpoint = onProgressCheckpoint,
        onItemPlaybackError = onItemPlaybackError,
        initialPlaybackMode = initialPlaybackMode,
    )

    private val _player = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    private val _currentVideo = MutableStateFlow<VideoItem?>(null)
    val currentVideo: StateFlow<VideoItem?> = _currentVideo.asStateFlow()

    private val _sessionQueue = MutableStateFlow<List<VideoItem>>(emptyList())
    val sessionQueue: StateFlow<List<VideoItem>> = _sessionQueue.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _playbackMode = MutableStateFlow(initialPlaybackMode)
    val playbackMode: StateFlow<PlaybackMode> = _playbackMode.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _shouldShowPlayButton = MutableStateFlow(true)
    val shouldShowPlayButton: StateFlow<Boolean> = _shouldShowPlayButton.asStateFlow()

    private val _hasNextItem = MutableStateFlow(false)
    val hasNextItem: StateFlow<Boolean> = _hasNextItem.asStateFlow()

    private val _hasPlayerError = MutableStateFlow(false)
    val hasPlayerError: StateFlow<Boolean> = _hasPlayerError.asStateFlow()

    private val _positionDiscontinuityTick = MutableStateFlow(0)
    val positionDiscontinuityTick: StateFlow<Int> = _positionDiscontinuityTick.asStateFlow()

    private val _audioTracks = MutableStateFlow(AudioTracksState())
    val audioTracks: StateFlow<AudioTracksState> = _audioTracks.asStateFlow()

    private val _platformSessionToken = MutableStateFlow<PlatformMediaSession.Token?>(null)
    val platformSessionToken: StateFlow<PlatformMediaSession.Token?> = _platformSessionToken.asStateFlow()

    private var activeQueue: List<VideoItem> = emptyList()
    private var pausedByBackground = false
    private var mutatingQueue = false
    private var consecutiveErrorSkips = 0

    private val playerListener = object : Player.Listener {
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _playbackSpeed.value = playbackParameters.speed
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            refreshTransportState()
            if (isPlaying) {
                pausedByBackground = false
                consecutiveErrorSkips = 0
            } else {
                emitCurrentCheckpoint()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            refreshTransportState()
            if (playWhenReady) {
                pausedByBackground = false
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            refreshTransportState()
            if (playbackState == Player.STATE_ENDED) {
                emitCurrentCheckpoint()
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            refreshTransportState()
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            refreshTransportState()
        }

        override fun onPlayerError(error: PlaybackException) {
            handlePlayerError(error)
        }

        override fun onPlayerErrorChanged(error: PlaybackException?) {
            if (error == null) {
                _hasPlayerError.value = false
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            _positionDiscontinuityTick.value++
            if (mutatingQueue || oldPosition.mediaItemIndex == newPosition.mediaItemIndex) return
            val previousVideo = activeQueue.getOrNull(oldPosition.mediaItemIndex) ?: return
            val autoEnded = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION
            val durationMs = previousVideo.durationMs.coerceAtLeast(0L)
            val positionMs = if (autoEnded && durationMs > 0L) {
                durationMs
            } else {
                oldPosition.positionMs.coerceAtLeast(0L)
            }
            onProgressCheckpoint(
                previousVideo,
                PlaybackPosition(
                    positionMs = positionMs,
                    durationMs = durationMs,
                    ended = autoEnded,
                ),
            )
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (mutatingQueue) return
            val resolved = resolveTransitionedVideo(mediaItem) ?: return
            if (_currentVideo.value?.isSameVideo(resolved) == true) return
            _currentVideo.value = resolved
            _hasPlayerError.value = false
            _positionDiscontinuityTick.value++
            val current = _player.value ?: return
            applyParameters(current)
            val targetQueue = resolveActiveQueueFor(resolved, _playbackMode.value)
            if (!sameVideoSequence(activeQueue, targetQueue)) {
                syncPlayerQueueKeepingCurrent(current, targetQueue, resolved)
            }
            refreshTransportState(current)
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshAudioTracks()
        }

        override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
            refreshAudioTracks()
        }

        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
            refreshAudioTracks()
            refreshTransportState()
        }
    }

    /** 启动或重置本次播放会话，并复用已有服务连接加载对应队列。 */
    suspend fun play(
        video: VideoItem,
        queue: List<VideoItem> = listOf(video),
        startPositionMs: Long = 0L,
    ) {
        val normalizedQueue = normalizeSessionQueue(video, queue)
        _sessionQueue.value = normalizedQueue
        _currentVideo.value = video
        consecutiveErrorSkips = 0
        _hasPlayerError.value = false

        val player = ensureConnected() ?: return
        val targetQueue = resolveActiveQueueFor(video, _playbackMode.value)
        val startIndex = targetQueue.indexOfFirst { it.isSameVideo(video) }.coerceAtLeast(0)
        loadQueueIntoPlayer(
            player = player,
            targetQueue = targetQueue,
            startIndex = startIndex,
            startPositionMs = startPositionMs.coerceAtLeast(0L),
        )
    }

    /** 在当前会话内切换到指定视频，尽量复用现有连接与时间线。 */
    suspend fun selectVideo(target: VideoItem, startPositionMs: Long = 0L) {
        val previous = _currentVideo.value
        if (previous != null && !previous.isSameVideo(target)) {
            emitCurrentCheckpoint()
        }
        val existing = _player.value
        if (existing == null) {
            play(target, _sessionQueue.value, startPositionMs)
            return
        }

        _currentVideo.value = target
        consecutiveErrorSkips = 0
        _hasPlayerError.value = false
        val clampedStartMs = startPositionMs.coerceAtLeast(0L)
        val targetQueue = resolveActiveQueueFor(target, _playbackMode.value)
        val targetIndex = targetQueue.indexOfFirst { it.isSameVideo(target) }.coerceAtLeast(0)
        val canSeekInPlace = sameVideoSequence(activeQueue, targetQueue) &&
            existing.mediaItemCount == activeQueue.size &&
            targetIndex in 0 until existing.mediaItemCount &&
            existing.playerError == null &&
            existing.playbackState != Player.STATE_IDLE
        if (canSeekInPlace) {
            applyParameters(existing)
            existing.seekTo(targetIndex, clampedStartMs)
            existing.playWhenReady = true
            refreshTransportState(existing)
            _positionDiscontinuityTick.value++
        } else {
            loadQueueIntoPlayer(
                player = existing,
                targetQueue = targetQueue,
                startIndex = targetIndex,
                startPositionMs = clampedStartMs,
            )
        }
    }

    /** 将已删除的失效视频从会话队列与当前时间线移除（不打断正在播放的其他视频）。 */
    fun removeFromQueue(video: VideoItem) {
        _sessionQueue.value = _sessionQueue.value.filterNot { it.isSameVideo(video) }
        val activeIndex = activeQueue.indexOfFirst { it.isSameVideo(video) }
        if (activeIndex < 0) return
        if (_currentVideo.value?.isSameVideo(video) == true) return
        activeQueue = activeQueue.toMutableList().apply { removeAt(activeIndex) }
        val current = _player.value ?: return
        if (current.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) &&
            activeIndex in 0 until current.mediaItemCount
        ) {
            mutatingQueue = true
            try {
                current.removeMediaItem(activeIndex)
            } finally {
                mutatingQueue = false
            }
            refreshTransportState(current)
        }
    }

    internal fun attachPlayer(
        nextPlayer: Player,
        currentVideo: VideoItem? = _currentVideo.value,
        activeQueue: List<VideoItem> = this.activeQueue,
        sessionQueue: List<VideoItem> = _sessionQueue.value,
    ) {
        release()
        _currentVideo.value = currentVideo
        _sessionQueue.value = sessionQueue
        this.activeQueue = activeQueue
        applyParameters(nextPlayer)
        nextPlayer.addListener(playerListener)
        _isPlaying.value = nextPlayer.isPlaying
        _hasPlayerError.value = nextPlayer.playerError != null
        _platformSessionToken.value = (nextPlayer as? MediaController)?.let { controller ->
            BundleCompat.getParcelable(
                controller.sessionExtras,
                EXTRA_PLATFORM_SESSION_TOKEN,
                PlatformMediaSession.Token::class.java,
            )
        }
        _player.value = nextPlayer
        refreshAudioTracks(nextPlayer)
        refreshTransportState(nextPlayer)
        _positionDiscontinuityTick.value++
    }

    fun restart() {
        val current = _player.value ?: return
        current.seekTo(0L)
        current.playWhenReady = true
        refreshTransportState(current)
        _positionDiscontinuityTick.value++
    }

    fun togglePlayPause() {
        val current = _player.value ?: return
        if (current.playerError != null) return
        val showPlay = resolveShouldShowPlayButton(current)
        if (showPlay) {
            if (current.playbackState == Player.STATE_ENDED) {
                current.seekToDefaultPosition()
            } else if (current.playbackState == Player.STATE_IDLE) {
                current.prepare()
            }
            current.play()
        } else {
            current.pause()
        }
        refreshTransportState(current)
    }

    fun seekBack() {
        val current = _player.value ?: return
        if (current.playbackState == Player.STATE_IDLE || current.playerError != null) return
        current.seekBack()
        _positionDiscontinuityTick.value++
    }

    fun seekForward() {
        val current = _player.value ?: return
        if (current.playbackState == Player.STATE_IDLE || current.playerError != null) return
        current.seekForward()
        _positionDiscontinuityTick.value++
    }

    fun seekToNext() {
        val current = _player.value ?: return
        if (!current.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT) || !current.hasNextMediaItem()) return
        current.seekToNext()
        refreshTransportState(current)
        _positionDiscontinuityTick.value++
    }

    /** 切到后台时按开关决定是否暂停；仅对本次自动暂停的活跃播放记住恢复标记。 */
    fun onEnterBackground(allowBackgroundPlayback: Boolean) {
        if (allowBackgroundPlayback) {
            pausedByBackground = false
            return
        }
        val current = _player.value
        val wasActive = current != null &&
            current.playWhenReady &&
            current.playbackState != Player.STATE_IDLE &&
            current.playbackState != Player.STATE_ENDED &&
            current.playerError == null
        if (!wasActive) {
            pausedByBackground = false
            return
        }
        pausedByBackground = true
        current.playWhenReady = false
    }

    /** 切回前台时恢复此前因切后台自动暂停的播放。 */
    fun onEnterForeground() {
        if (!pausedByBackground) return
        pausedByBackground = false
        val current = _player.value ?: return
        val canResume = current.playbackState != Player.STATE_IDLE &&
            current.playbackState != Player.STATE_ENDED &&
            current.playerError == null
        if (!canResume) return
        current.playWhenReady = true
    }

    fun currentPositionMs(): Long = _player.value?.currentPosition?.coerceAtLeast(0L) ?: 0L

    fun bufferedPositionMs(): Long = _player.value?.bufferedPosition?.coerceAtLeast(0L) ?: 0L

    fun seekBackIncrementMs(): Long =
        _player.value?.seekBackIncrement?.takeIf { it > 0L } ?: DEFAULT_SEEK_BACK_INCREMENT_MS

    fun seekForwardIncrementMs(): Long =
        _player.value?.seekForwardIncrement?.takeIf { it > 0L } ?: DEFAULT_SEEK_FORWARD_INCREMENT_MS

    fun durationMs(fallbackDurationMs: Long = 0L): Long =
        effectiveDurationMs(_player.value?.duration ?: 0L, fallbackDurationMs)

    fun currentPosition(): PlaybackPosition? {
        val current = _player.value ?: return null
        if (current.playbackState == Player.STATE_IDLE || current.playerError != null) {
            return null
        }
        return PlaybackPosition(
            positionMs = current.currentPosition.coerceAtLeast(0L),
            durationMs = effectiveDurationMs(current.duration, 0L),
            ended = current.playbackState == Player.STATE_ENDED,
        )
    }

    /** 主动对当前播放条目触发一次进度落盘回调（切后台、定时或退出前调用）。 */
    fun checkpointProgress() {
        emitCurrentCheckpoint()
    }

    fun seekTo(positionMs: Long): Boolean {
        val current = _player.value ?: return false
        if (current.playbackState == Player.STATE_IDLE || current.playerError != null) {
            return false
        }
        val rawDuration = effectiveDurationMs(current.duration, 0L)
        val clamped = if (rawDuration > 0L) positionMs.coerceIn(0L, rawDuration) else positionMs.coerceAtLeast(0L)
        current.seekTo(clamped)
        _positionDiscontinuityTick.value++
        _currentVideo.value?.let { video ->
            onProgressCheckpoint(
                video,
                PlaybackPosition(
                    positionMs = clamped,
                    durationMs = rawDuration,
                    ended = rawDuration > 0L && clamped >= rawDuration,
                ),
            )
        }
        return true
    }

    fun setPlaybackSpeed(speed: Float) {
        if (!speed.isFinite() || speed <= 0f) return
        _playbackSpeed.value = speed
        val current = _player.value ?: return
        if (current.playbackParameters.speed != speed) {
            current.playbackParameters = current.playbackParameters.withSpeed(speed)
        }
    }

    /** 切换播放模式：同步更新 Media3 循环模式与片尾暂停，并在不打断当前播放的前提下调整队列。 */
    fun setPlaybackMode(mode: PlaybackMode) {
        _playbackMode.value = mode
        refreshGroupQueue()
    }

    /** 合集归组或解散后重新对齐当前播放器的循环参数与队列（不打断正在播放的视频）。 */
    fun refreshGroupQueue() {
        val current = _player.value ?: return
        applyParameters(current)
        val video = _currentVideo.value ?: return
        val targetQueue = resolveActiveQueueFor(video, _playbackMode.value)
        if (!sameVideoSequence(activeQueue, targetQueue)) {
            syncPlayerQueueKeepingCurrent(current, targetQueue, video)
        }
        refreshTransportState(current)
    }

    fun disableAudioTrack() {
        val current = _player.value ?: return
        if (!canModifyAudioTracks(current)) return
        current.trackSelectionParameters = current.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .build()
        refreshAudioTracks(current)
    }

    fun selectAudioTrack(option: AudioTrackOption) {
        val current = _player.value ?: return
        if (!canModifyAudioTracks(current)) return
        val group = current.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        val isValidAudioTrack = group.type == C.TRACK_TYPE_AUDIO &&
            option.trackIndex in 0 until group.length &&
            group.isTrackSupported(option.trackIndex)
        if (!isValidAudioTrack) return
        current.trackSelectionParameters = current.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
        refreshAudioTracks(current)
    }

    fun release() {
        pausedByBackground = false
        consecutiveErrorSkips = 0
        activeQueue = emptyList()
        val current = _player.value ?: return
        _player.value = null
        _platformSessionToken.value = null
        _isPlaying.value = false
        _shouldShowPlayButton.value = true
        _hasNextItem.value = false
        _hasPlayerError.value = false
        _audioTracks.value = AudioTracksState()
        current.removeListener(playerListener)
        releasePlayer(current)
    }

    private suspend fun ensureConnected(): Player? {
        _player.value?.let { return it }
        val connected = try {
            connectPlayer()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            _hasPlayerError.value = true
            return null
        }
        attachPlayer(
            nextPlayer = connected,
            currentVideo = _currentVideo.value,
            activeQueue = activeQueue,
            sessionQueue = _sessionQueue.value,
        )
        return connected
    }

    private fun loadQueueIntoPlayer(
        player: Player,
        targetQueue: List<VideoItem>,
        startIndex: Int,
        startPositionMs: Long,
    ) {
        activeQueue = targetQueue
        applyParameters(player)
        mutatingQueue = true
        try {
            player.setMediaItems(targetQueue.map(toMediaItem), startIndex, startPositionMs)
            player.prepare()
            player.playWhenReady = true
        } finally {
            mutatingQueue = false
        }
        refreshTransportState(player)
        _positionDiscontinuityTick.value++
    }

    private fun syncPlayerQueueKeepingCurrent(
        player: Player,
        targetQueue: List<VideoItem>,
        currentVideo: VideoItem,
    ) {
        if (!player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS) || player.mediaItemCount == 0) {
            activeQueue = targetQueue
            return
        }
        val currentIndex = player.currentMediaItemIndex
        val targetIndex = targetQueue.indexOfFirst { it.isSameVideo(currentVideo) }
        if (currentIndex !in 0 until player.mediaItemCount || targetIndex < 0) {
            activeQueue = targetQueue
            return
        }
        val beforeItems = targetQueue.subList(0, targetIndex).map(toMediaItem)
        val afterItems = targetQueue.subList(targetIndex + 1, targetQueue.size).map(toMediaItem)
        mutatingQueue = true
        try {
            val count = player.mediaItemCount
            if (currentIndex + 1 < count) {
                player.removeMediaItems(currentIndex + 1, count)
            }
            if (currentIndex > 0) {
                player.removeMediaItems(0, currentIndex)
            }
            if (beforeItems.isNotEmpty()) {
                player.addMediaItems(0, beforeItems)
            }
            if (afterItems.isNotEmpty()) {
                player.addMediaItems(afterItems)
            }
            activeQueue = targetQueue
        } finally {
            mutatingQueue = false
        }
        refreshTransportState(player)
    }

    private fun handlePlayerError(error: PlaybackException) {
        val current = _player.value
        val currentIndex = current?.currentMediaItemIndex?.takeIf { it in activeQueue.indices }
            ?: activeQueue.indexOfFirst { item -> _currentVideo.value?.isSameVideo(item) == true }
        val failedVideo = activeQueue.getOrNull(currentIndex) ?: _currentVideo.value
        val nextIndex = if (current != null && currentIndex in activeQueue.indices) {
            resolveNextIndexAfterError(
                currentIndex = currentIndex,
                queueSize = activeQueue.size,
                mode = effectiveModeFor(failedVideo),
                consecutiveSkips = consecutiveErrorSkips,
            )
        } else {
            null
        }

        if (nextIndex != null && current != null) {
            consecutiveErrorSkips++
            val nextVideo = activeQueue[nextIndex]
            _currentVideo.value = nextVideo
            _hasPlayerError.value = false
            mutatingQueue = true
            try {
                current.seekTo(nextIndex, 0L)
                current.prepare()
                current.playWhenReady = true
            } finally {
                mutatingQueue = false
            }
            _positionDiscontinuityTick.value++
            failedVideo?.let { onItemPlaybackError(it, error) }
            return
        }

        _hasPlayerError.value = true
        failedVideo?.let { onItemPlaybackError(it, error) }
    }

    private fun resolveTransitionedVideo(mediaItem: MediaItem?): VideoItem? {
        val mediaId = mediaItem?.mediaId
        if (!mediaId.isNullOrBlank()) {
            activeQueue.firstOrNull { videoMediaId(it) == mediaId }?.let { return it }
        }
        val index = _player.value?.currentMediaItemIndex ?: return null
        return activeQueue.getOrNull(index)
    }

    private fun emitCurrentCheckpoint() {
        val video = _currentVideo.value ?: return
        val position = currentPosition() ?: return
        onProgressCheckpoint(video, position)
    }

    private fun resolveActiveQueueFor(video: VideoItem, mode: PlaybackMode): List<VideoItem> =
        resolvePlaybackQueue(
            mode = mode,
            currentVideo = video,
            currentParts = groupItemsFor(video),
            sessionQueue = _sessionQueue.value,
        )

    private fun refreshTransportState(target: Player? = _player.value) {
        if (target == null) {
            _shouldShowPlayButton.value = true
            _hasNextItem.value = false
            return
        }
        _shouldShowPlayButton.value = resolveShouldShowPlayButton(target)
        _hasNextItem.value = target.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT) && target.hasNextMediaItem()
    }

    private fun resolveShouldShowPlayButton(target: Player): Boolean =
        target.playbackState == Player.STATE_IDLE ||
            target.playbackState == Player.STATE_ENDED ||
            !target.playWhenReady

    private fun refreshAudioTracks(target: Player? = _player.value) {
        if (target == null || !target.isCommandAvailable(Player.COMMAND_GET_TRACKS)) {
            _audioTracks.value = AudioTracksState()
            return
        }
        val canSelect = target.isCommandAvailable(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)
        _audioTracks.value = extractAudioTracksState(
            tracks = target.currentTracks,
            parameters = target.trackSelectionParameters,
            canSelect = canSelect,
        )
    }

    private fun canModifyAudioTracks(player: Player): Boolean =
        player.isCommandAvailable(Player.COMMAND_GET_TRACKS) &&
            player.isCommandAvailable(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)

    private fun effectiveModeFor(video: VideoItem?): PlaybackMode {
        val currentMode = _playbackMode.value
        if (video == null) return currentMode
        val groupItems = groupItemsFor(video)
        val hasMultipleItems = groupItems.size > 1 && groupItems.any { it.isSameVideo(video) }
        return currentMode.effectiveFor(hasMultipleItems)
    }

    private fun applyParameters(target: Player) {
        val speed = _playbackSpeed.value
        if (target.playbackParameters.speed != speed) {
            target.playbackParameters = target.playbackParameters.withSpeed(speed)
        }
        val effectiveMode = effectiveModeFor(_currentVideo.value)
        val targetRepeat = effectiveMode.toMedia3RepeatMode()
        if (target.repeatMode != targetRepeat) {
            target.repeatMode = targetRepeat
        }
        setPauseAtEnd(target, effectiveMode == PlaybackMode.StopAfterCurrent)
    }
}

internal fun videoMediaId(video: VideoItem): String = "${video.aid}_${video.cid}"

internal fun VideoItem.isSameVideo(other: VideoItem): Boolean =
    aid == other.aid && cid == other.cid

internal fun normalizeSessionQueue(video: VideoItem, queue: List<VideoItem>): List<VideoItem> =
    if (queue.any { it.isSameVideo(video) }) queue else listOf(video) + queue

/** 单 P 视频在用户心智中是单个视频而非分 P，分 P 模式按对应单集语义生效。 */
internal fun PlaybackMode.effectiveFor(hasMultipleParts: Boolean): PlaybackMode = when {
    hasMultipleParts -> this
    this == PlaybackMode.SequentialParts -> PlaybackMode.StopAfterCurrent
    this == PlaybackMode.LoopParts -> PlaybackMode.RepeatOne
    else -> this
}

internal fun resolvePlaybackQueue(
    mode: PlaybackMode,
    currentVideo: VideoItem,
    currentParts: List<VideoItem>,
    sessionQueue: List<VideoItem>,
): List<VideoItem> {
    val hasMultipleParts = currentParts.size > 1 && currentParts.any { it.isSameVideo(currentVideo) }
    val effectiveMode = mode.effectiveFor(hasMultipleParts)
    return when (effectiveMode.scope) {
        PlaybackScope.Parts -> currentParts
        PlaybackScope.Single, PlaybackScope.List ->
            sessionQueue.takeIf { queue -> queue.any { it.isSameVideo(currentVideo) } }
                ?: listOf(currentVideo)
    }
}

internal fun PlaybackMode.toMedia3RepeatMode(): Int = when {
    !loops -> Player.REPEAT_MODE_OFF
    scope == PlaybackScope.Single -> Player.REPEAT_MODE_ONE
    else -> Player.REPEAT_MODE_ALL
}

internal fun resolveNextIndexAfterError(
    currentIndex: Int,
    queueSize: Int,
    mode: PlaybackMode,
    consecutiveSkips: Int,
): Int? {
    if (mode.scope == PlaybackScope.Single) return null
    if (queueSize <= 1 || currentIndex !in 0 until queueSize) return null
    if (consecutiveSkips >= queueSize - 1) return null
    if (currentIndex + 1 < queueSize) return currentIndex + 1
    return if (mode.loops) 0 else null
}

private fun sameVideoSequence(first: List<VideoItem>, second: List<VideoItem>): Boolean {
    if (first.size != second.size) return false
    for (i in first.indices) {
        if (!first[i].isSameVideo(second[i])) return false
    }
    return true
}

@UnstableApi
private fun sendPauseAtEndCommand(player: Player, enabled: Boolean) {
    val controller = player as? MediaController ?: return
    val command = SessionCommand(ACTION_SET_PAUSE_AT_END, Bundle.EMPTY)
    val args = Bundle().apply { putBoolean(EXTRA_PAUSE_AT_END, enabled) }
    controller.sendCustomCommand(command, args)
}

@UnstableApi
private suspend fun connectSessionPlayer(context: Context): MediaController {
    val controller = connectMediaController(context)
    if (controller.isCommandAvailable(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)) {
        controller.trackSelectionParameters = controller.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .build()
    }
    return controller
}

@UnstableApi
private suspend fun connectMediaController(context: Context): MediaController {
    val appContext = context.applicationContext
    val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
    val future = MediaController.Builder(appContext, token).buildAsync()
    return suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation {
            MediaController.releaseFuture(future)
        }
        future.addListener(
            {
                try {
                    val controller = future.get()
                    if (continuation.isActive) {
                        continuation.resume(controller)
                    } else {
                        controller.release()
                    }
                } catch (error: CancellationException) {
                    continuation.cancel(error)
                } catch (error: Exception) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(error)
                    }
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }
}

internal fun stopAndReleasePlayer(player: Player) {
    if (player.isCommandAvailable(Player.COMMAND_STOP)) {
        player.stop()
    }
    if (player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) {
        player.clearMediaItems()
    }
    player.release()
}

internal fun extractAudioTracksState(
    tracks: Tracks,
    parameters: TrackSelectionParameters,
    canSelect: Boolean,
): AudioTracksState {
    val isDisabled = C.TRACK_TYPE_AUDIO in parameters.disabledTrackTypes
    val hasAudioOverride = parameters.overrides.values.any { it.type == C.TRACK_TYPE_AUDIO }
    val rawOptions = buildList {
        tracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != C.TRACK_TYPE_AUDIO) return@forEachIndexed
            val override = parameters.overrides[group.mediaTrackGroup]
            for (trackIndex in 0 until group.length) {
                if (!group.isTrackSupported(trackIndex)) continue
                val format = group.getTrackFormat(trackIndex)
                val selected = when {
                    isDisabled -> false
                    hasAudioOverride -> override != null && trackIndex in override.trackIndices
                    else -> group.isTrackSelected(trackIndex)
                }
                add(
                    AudioTrackOption(
                        groupIndex = groupIndex,
                        trackIndex = trackIndex,
                        label = formatAudioTrackLabel(
                            label = format.label,
                            language = format.language,
                            channelCount = format.channelCount,
                            bitrate = format.bitrate,
                        ),
                        selected = selected,
                    ),
                )
            }
        }
    }
    return AudioTracksState(
        tracks = disambiguateAudioTrackLabels(rawOptions),
        isDisabled = isDisabled,
        canSelect = canSelect,
    )
}

internal fun formatAudioTrackLabel(
    label: String?,
    language: String?,
    channelCount: Int,
    bitrate: Int,
): String {
    val cleanLabel = label?.trim()?.ifEmpty { null }
    val languageLabel = resolveAudioLanguageLabel(language)
    val channelLabel = when {
        channelCount == 1 -> "单声道"
        channelCount == 2 -> "立体声"
        channelCount == 6 -> "5.1 声道"
        channelCount == 8 -> "7.1 声道"
        channelCount >= 3 -> "$channelCount 声道"
        else -> null
    }
    val bitrateLabel = if (bitrate > 0) "${(bitrate + 500) / 1000} kbps" else null
    val parts = buildList {
        if (cleanLabel != null) add(cleanLabel)
        if (languageLabel != null && cleanLabel?.contains(languageLabel, ignoreCase = true) != true) {
            add(languageLabel)
        }
        if (channelLabel != null) add(channelLabel)
        if (bitrateLabel != null) add(bitrateLabel)
    }
    return parts.joinToString(" · ").ifEmpty { DEFAULT_AUDIO_TRACK_LABEL }
}

internal fun disambiguateAudioTrackLabels(options: List<AudioTrackOption>): List<AudioTrackOption> {
    if (options.size <= 1) return options
    val totalByLabel = options.groupingBy(AudioTrackOption::label).eachCount()
    val seenByLabel = mutableMapOf<String, Int>()
    return options.map { option ->
        val count = totalByLabel[option.label] ?: 1
        if (count <= 1) {
            option
        } else {
            val index = (seenByLabel[option.label] ?: 0) + 1
            seenByLabel[option.label] = index
            option.copy(label = "${option.label} $index")
        }
    }
}

private fun resolveAudioLanguageLabel(language: String?): String? {
    val raw = language?.trim()?.ifEmpty { null } ?: return null
    if (raw.equals(C.LANGUAGE_UNDETERMINED, ignoreCase = true)) return null
    val tag = raw.replace('_', '-')
    val locale = Locale.forLanguageTag(tag)
    val primary = locale.language
    if (primary.isEmpty()) return raw
    val display = locale.getDisplayLanguage(Locale.SIMPLIFIED_CHINESE).trim()
    val sameAsCode = display.equals(primary, ignoreCase = true) || display.equals(tag, ignoreCase = true)
    return if (display.isEmpty() || sameAsCode) raw else display
}

private const val DEFAULT_AUDIO_TRACK_LABEL = "默认音轨"
private const val DEFAULT_SEEK_BACK_INCREMENT_MS = 5_000L
private const val DEFAULT_SEEK_FORWARD_INCREMENT_MS = 15_000L
