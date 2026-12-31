package app.n0ull140.localbiliplayer.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.n0ull140.localbiliplayer.model.SubtitleCue
import app.n0ull140.localbiliplayer.model.SubtitleTrack
import app.n0ull140.localbiliplayer.model.VideoChapter
import app.n0ull140.localbiliplayer.player.LandscapeSide
import app.n0ull140.localbiliplayer.player.ResizeMode
import app.n0ull140.localbiliplayer.player.ScreenOrientation
import java.util.Locale

internal enum class PlaybackPanel(val title: String) {
    More("播放设置"),
    Media("媒体设置"),
    PlaybackMode("播放模式"),
    Resize("画面比例"),
    Subtitle("字幕"),
    SubtitleStyle("字幕样式"),
    AudioTrack("音轨"),
    Parts("选集"),
    Playlist("播放列表"),
    Chapters("章节"),
    Speed("倍速"),
    Seek("跳转时间"),
}

internal class PlayerState(
    initialOrientation: ScreenOrientation,
    initialResizeMode: ResizeMode,
    initialLandscape: Boolean = initialOrientation == ScreenOrientation.Landscape,
    initialSubtitlesEnabled: Boolean = true,
    initialLandscapeSide: LandscapeSide = LandscapeSide.Standard,
) {
    var orientation by mutableStateOf(initialOrientation)
        private set
    var landscapeSide by mutableStateOf(initialLandscapeSide)
        private set
    var resizeMode by mutableStateOf(initialResizeMode)
        private set
    var isLandscape by mutableStateOf(initialLandscape)
        private set
    var isPlayerReady by mutableStateOf(false)
        private set
    var controlsVisible by mutableStateOf(false)
        private set
    var panel by mutableStateOf<PlaybackPanel?>(null)
        private set
    var locked by mutableStateOf(false)
        private set
    var unlockButtonVisible by mutableStateOf(false)
        private set
    var blockReason by mutableStateOf<String?>(null)
        private set
    var hasPlayerError by mutableStateOf(false)
        private set
    var resumeHintPositionMs by mutableStateOf<Long?>(null)
        private set
    var scrubPreviewMs by mutableStateOf<Long?>(null)
        private set
    var subtitles by mutableStateOf<List<SubtitleTrack>>(emptyList())
        private set
    var selectedSubtitleId by mutableStateOf<String?>(null)
        private set
    var subtitlesPreferredEnabled by mutableStateOf(initialSubtitlesEnabled)
        private set
    var chapters by mutableStateOf<List<VideoChapter>>(emptyList())
        private set

    val hasPlaybackError: Boolean get() = blockReason != null || hasPlayerError
    val panelOpen: Boolean get() = panel != null
    val nextOrientation: ScreenOrientation
        get() = if (orientation == ScreenOrientation.Portrait) {
            ScreenOrientation.Landscape
        } else {
            ScreenOrientation.Portrait
        }
    val canFlipLandscapeSide: Boolean get() = orientation == ScreenOrientation.Landscape
    val canToggleControls: Boolean get() = !locked && !panelOpen && isPlayerReady && !hasPlaybackError
    val showSystemBars: Boolean get() = !locked && (!isPlayerReady || hasPlaybackError || controlsVisible || panelOpen)
    val showTopBar: Boolean get() = !locked && !panelOpen && (!isPlayerReady || hasPlaybackError || controlsVisible)
    val showBottomControls: Boolean get() = canToggleControls && controlsVisible
    val showSideControls: Boolean get() = showBottomControls
    val showLockButton: Boolean get() = isLandscape && showSideControls
    val showUnlockButton: Boolean get() = locked && unlockButtonVisible
    val showLoading: Boolean get() = !isPlayerReady && !hasPlaybackError
    val showResumeHint: Boolean get() = !locked && !panelOpen && !hasPlaybackError && resumeHintPositionMs != null
    val hasSubtitles: Boolean get() = subtitles.isNotEmpty()
    val activeSubtitleTrack: SubtitleTrack?
        get() = selectedSubtitleId?.let { id -> subtitles.firstOrNull { it.id == id } }
    val subtitleSummary: String get() = activeSubtitleTrack?.label ?: "关闭"
    val showSubtitles: Boolean get() = activeSubtitleTrack != null && !hasPlaybackError
    val hasChapters: Boolean get() = chapters.isNotEmpty()
    val showChapterChip: Boolean get() = showBottomControls && hasChapters
    val canSeek: Boolean get() = isPlayerReady && !hasPlaybackError && !locked

    fun onConfigurationChanged(landscape: Boolean) {
        isLandscape = landscape
        if (!landscape && locked) {
            locked = false
            unlockButtonVisible = false
        }
    }

    fun onBlockReasonResolved(reason: String?) {
        blockReason = reason
        if (reason != null) {
            clearOverlaysOnError()
        }
    }

    fun onPlayerErrorChanged(hasError: Boolean) {
        if (hasPlayerError == hasError) return
        hasPlayerError = hasError
        if (hasError) {
            clearOverlaysOnError()
        }
    }

    private fun clearOverlaysOnError() {
        locked = false
        panel = null
        controlsVisible = false
        resumeHintPositionMs = null
        unlockButtonVisible = false
    }

    fun onPlayerReadyChanged(ready: Boolean) {
        if (isPlayerReady == ready) return
        isPlayerReady = ready
        if (ready) {
            if (!locked && !panelOpen) revealControls()
        } else {
            controlsVisible = false
            locked = false
            unlockButtonVisible = false
        }
    }

    fun toggleControls() {
        if (!canToggleControls) return
        controlsVisible = !controlsVisible
    }

    fun showControls() {
        if (!canToggleControls) return
        controlsVisible = true
    }

    fun hideControls() {
        controlsVisible = false
    }

    fun onSubtitlesLoaded(tracks: List<SubtitleTrack>) {
        subtitles = tracks
        selectedSubtitleId = if (subtitlesPreferredEnabled) tracks.firstOrNull()?.id else null
    }

    fun onChaptersLoaded(items: List<VideoChapter>) {
        chapters = items
        if (items.isEmpty() && panel == PlaybackPanel.Chapters) {
            panel = null
        }
    }

    /** 同一播放会话内切换到另一条视频时重置单集态，跨 aid 时按新视频默认方向更新。 */
    fun onVideoChanged(newOrientation: ScreenOrientation?) {
        subtitles = emptyList()
        selectedSubtitleId = null
        chapters = emptyList()
        if (panel == PlaybackPanel.Chapters) {
            panel = null
        }
        blockReason = null
        resumeHintPositionMs = null
        if (newOrientation != null && orientation != newOrientation) {
            orientation = newOrientation
        }
    }

    fun selectSubtitle(trackId: String?) {
        val resolvedId = trackId?.takeIf { id -> subtitles.any { it.id == id } }
        selectedSubtitleId = resolvedId
        subtitlesPreferredEnabled = resolvedId != null
        panel = null
        revealControls()
    }

    fun showResumeHint(positionMs: Long) {
        resumeHintPositionMs = positionMs.takeIf { it > 0L }
    }

    fun dismissResumeHint() {
        resumeHintPositionMs = null
    }

    /** 拖动预览由 PlayerSession 统一写入，底栏与全屏手势共用同一份状态。 */
    fun onScrubPreviewChanged(positionMs: Long?) {
        scrubPreviewMs = positionMs
    }

    fun openPanel(target: PlaybackPanel) {
        if (locked) return
        if (target == PlaybackPanel.Seek && !canSeek) return
        if (target == PlaybackPanel.Chapters && !hasChapters) return
        panel = target
        controlsVisible = false
    }

    fun dismissPanel() {
        if (panel == null) return
        panel = null
        revealControls()
    }

    fun handleBack(): Boolean {
        if (panel == null) return false
        dismissPanel()
        return true
    }

    fun toggleOrientation() {
        orientation = nextOrientation
        panel = null
        revealControls()
    }

    fun flipLandscapeSide(): LandscapeSide {
        if (!canFlipLandscapeSide) return landscapeSide
        val next = landscapeSide.opposite
        landscapeSide = next
        panel = null
        revealControls()
        return next
    }

    fun selectResizeMode(mode: ResizeMode) {
        resizeMode = mode
        panel = null
        revealControls()
    }

    fun lock() {
        if (!isLandscape || !isPlayerReady || hasPlaybackError) return
        locked = true
        panel = null
        controlsVisible = false
        resumeHintPositionMs = null
        unlockButtonVisible = true
    }

    fun unlock() {
        if (!locked) return
        locked = false
        unlockButtonVisible = false
        revealControls()
    }

    fun revealUnlockButton() {
        if (!locked) return
        unlockButtonVisible = true
    }

    fun hideUnlockButton() {
        if (!unlockButtonVisible) return
        unlockButtonVisible = false
    }

    private fun revealControls() {
        if (isPlayerReady && !hasPlaybackError) {
            controlsVisible = true
        }
    }
}

internal fun activeSubtitleCuesAt(cues: List<SubtitleCue>, positionMs: Long): List<String> {
    if (cues.isEmpty() || positionMs < 0L) return emptyList()
    val result = mutableListOf<String>()
    for ((startMs, endMs, text) in cues) {
        if (startMs > positionMs) break
        if (positionMs < endMs) {
            result += text
        }
    }
    return result
}

internal fun formatSpeed(speed: Float): String {
    val value = if (speed == speed.toInt().toFloat()) {
        String.format(Locale.US, "%.1f", speed)
    } else {
        speed.toString()
    }
    return "${value}x"
}

internal fun formatTimestamp(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }
}

internal val PLAYBACK_SPEEDS = listOf(3f, 2f, 1.5f, 1.25f, 1f, 0.75f, 0.5f, 0.25f)

internal const val CONTROLS_TIMEOUT_MS = 3_500L
internal const val RESUME_HINT_DURATION_MS = 4_500L
internal const val TIMELINE_POLL_INTERVAL_MS = 250L
internal const val PROGRESS_SAVE_INTERVAL_MS = 5_000L
internal const val SUBTITLE_POLL_INTERVAL_MS = 100L
internal const val CHAPTER_POLL_INTERVAL_MS = 500L
internal const val ONE_HOUR_MS = 3_600_000L

internal sealed interface SeekTimeResult {
    data class Valid(val positionMs: Long) : SeekTimeResult

    data object Empty : SeekTimeResult

    data class Invalid(val message: String) : SeekTimeResult
}

internal fun shouldShowHourField(durationMs: Long): Boolean =
    durationMs <= 0L || durationMs >= ONE_HOUR_MS

internal fun sanitizeTimeDigits(input: String, maxDigits: Int): String =
    input.filter(Char::isDigit).take(maxDigits)

internal fun resolveSeekTarget(
    hoursText: String,
    minutesText: String,
    secondsText: String,
    showHours: Boolean,
    durationMs: Long,
): SeekTimeResult {
    val rawHours = if (showHours) hoursText.trim() else ""
    val rawMinutes = minutesText.trim()
    val rawSeconds = secondsText.trim()
    if (rawHours.isEmpty() && rawMinutes.isEmpty() && rawSeconds.isEmpty()) {
        return SeekTimeResult.Empty
    }

    val hours = parseNonNegativePart(rawHours) ?: return SeekTimeResult.Invalid("请输入有效数字")
    val minutes = parseNonNegativePart(rawMinutes) ?: return SeekTimeResult.Invalid("请输入有效数字")
    val seconds = parseNonNegativePart(rawSeconds) ?: return SeekTimeResult.Invalid("请输入有效数字")

    if (minutes >= 60L) return SeekTimeResult.Invalid("分钟需在 0–59 之间")
    if (seconds >= 60L) return SeekTimeResult.Invalid("秒数需在 0–59 之间")

    val maxHours = (Long.MAX_VALUE - 3_599_000L) / ONE_HOUR_MS
    if (hours > maxHours) return SeekTimeResult.Invalid("时间超出范围")

    val targetMs = (hours * 3_600L + minutes * 60L + seconds) * 1_000L
    if (durationMs > 0L && targetMs > durationMs) {
        return SeekTimeResult.Invalid("不能超过总时长 ${formatTimestamp(durationMs)}")
    }
    return SeekTimeResult.Valid(targetMs)
}

private fun parseNonNegativePart(text: String): Long? {
    if (text.isEmpty()) return 0L
    val value = text.toLongOrNull() ?: return null
    return value.takeIf { it >= 0L }
}
