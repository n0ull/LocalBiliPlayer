package app.n0ull140.localbiliplayer.ui

import android.content.pm.ActivityInfo
import app.n0ull140.localbiliplayer.cache.CachePlayability
import app.n0ull140.localbiliplayer.model.SubtitleCue
import app.n0ull140.localbiliplayer.model.SubtitleTrack
import app.n0ull140.localbiliplayer.model.VideoChapter
import app.n0ull140.localbiliplayer.player.LandscapeSide
import app.n0ull140.localbiliplayer.player.ResizeMode
import app.n0ull140.localbiliplayer.player.ScreenOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerStateTest {

    @Test
    fun initialUnreadyStateShowsLoadingTopBarAndSystemBarsWithoutLockButton() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
        )

        assertTrue(state.showLoading)
        assertTrue(state.showTopBar)
        assertTrue(state.showSystemBars)
        assertFalse(state.canToggleControls)
        assertFalse(state.showBottomControls)
        assertFalse(state.showLockButton)
        assertFalse(state.locked)
        assertNull(state.panel)
    }

    @Test
    fun playerReadyRevealsControlsAndShowsLockButtonOnlyInLandscape() {
        val landscapeState = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
        )
        landscapeState.onPlayerReadyChanged(true)

        assertFalse(landscapeState.showLoading)
        assertTrue(landscapeState.controlsVisible)
        assertTrue(landscapeState.canToggleControls)
        assertTrue(landscapeState.showBottomControls)
        assertTrue(landscapeState.showTopBar)
        assertTrue(landscapeState.showLockButton)

        val portraitState = PlayerState(
            initialOrientation = ScreenOrientation.Portrait,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = false,
        )
        portraitState.onPlayerReadyChanged(true)

        assertFalse(portraitState.showLoading)
        assertTrue(portraitState.controlsVisible)
        assertTrue(portraitState.showBottomControls)
        assertTrue(portraitState.showTopBar)
        assertFalse(portraitState.showLockButton)
    }

    @Test
    fun lockOnlyWorksInLandscapeAndBlocksControlsAndPanels() {
        val portraitState = PlayerState(
            initialOrientation = ScreenOrientation.Portrait,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = false,
        )
        portraitState.onPlayerReadyChanged(true)
        portraitState.lock()
        assertFalse(portraitState.locked)

        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
        )
        state.onPlayerReadyChanged(true)
        state.lock()

        assertTrue(state.locked)
        assertTrue(state.showUnlockButton)
        assertFalse(state.canToggleControls)
        assertFalse(state.showBottomControls)
        assertFalse(state.showTopBar)
        assertFalse(state.showSystemBars)
        assertFalse(state.showLockButton)
        assertFalse(state.controlsVisible)

        // 锁定态下显隐切换与打开面板均无效
        state.showControls()
        state.toggleControls()
        state.openPanel(PlaybackPanel.More)
        assertFalse(state.controlsVisible)
        assertNull(state.panel)
    }

    @Test
    fun screenshotFollowsControlVisibilityAndIsHiddenWhileLocked() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
        )
        state.onPlayerReadyChanged(true)
        assertTrue(state.showSideControls)

        state.hideControls()
        assertFalse(state.showSideControls)
        state.toggleControls()
        assertTrue(state.showSideControls)
        state.lock()
        state.showControls()
        assertFalse(state.showSideControls)

        state.unlock()
        assertTrue(state.showSideControls)
        state.onConfigurationChanged(landscape = false)
        assertTrue(state.showSideControls)
        assertFalse(state.showLockButton)
    }

    @Test
    fun unlockRestoresControllerAndRevealsControls() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
        )
        state.onPlayerReadyChanged(true)
        state.lock()
        state.unlock()

        assertFalse(state.locked)
        assertFalse(state.showUnlockButton)
        assertTrue(state.canToggleControls)
        assertTrue(state.showBottomControls)
        assertTrue(state.controlsVisible)
        assertTrue(state.showTopBar)
        assertTrue(state.showSystemBars)
        assertTrue(state.showLockButton)
    }

    @Test
    fun unlockButtonStartsVisibleWhenLockedAndCanBeRevealedAfterHiding() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
        )
        state.onPlayerReadyChanged(true)
        state.lock()
        assertTrue(state.showUnlockButton)

        state.hideUnlockButton()
        assertFalse(state.showUnlockButton)

        state.revealUnlockButton()
        assertTrue(state.showUnlockButton)

        // 未锁定时显隐请求无效
        state.unlock()
        state.revealUnlockButton()
        assertFalse(state.showUnlockButton)

        // 播放实例丢失时锁定态与解锁按钮一起复位
        state.lock()
        state.onPlayerReadyChanged(false)
        assertFalse(state.showUnlockButton)
    }

    @Test
    fun switchingToPortraitAutomaticallyUnlocks() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
        )
        state.onPlayerReadyChanged(true)
        state.lock()
        assertTrue(state.locked)

        state.onConfigurationChanged(false)

        assertFalse(state.isLandscape)
        assertFalse(state.locked)
        assertFalse(state.showUnlockButton)
        assertTrue(state.canToggleControls)
        assertFalse(state.showLockButton)
    }

    @Test
    fun openingPanelDisablesControllerKeepsSystemBarsAndHidesTopBar() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Portrait,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = false,
        )
        state.onPlayerReadyChanged(true)
        state.openPanel(PlaybackPanel.Speed)

        assertEquals(PlaybackPanel.Speed, state.panel)
        assertTrue(state.panelOpen)
        assertFalse(state.canToggleControls)
        assertFalse(state.showBottomControls)
        assertFalse(state.controlsVisible)
        assertFalse(state.showTopBar)
        assertFalse(state.showLockButton)
        assertTrue(state.showSystemBars)
    }

    @Test
    fun backDismissesOpenPanelFirstInBothOrientationsAndDelegatesOtherwise() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Portrait,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = false,
        )
        state.onPlayerReadyChanged(true)
        assertFalse(state.handleBack())

        state.openPanel(PlaybackPanel.More)
        assertTrue(state.handleBack())
        assertNull(state.panel)
        assertTrue(state.controlsVisible)

        state.onConfigurationChanged(true)
        state.openPanel(PlaybackPanel.Media)
        assertTrue(state.handleBack())
        assertNull(state.panel)

        // 锁定态无面板时不拦截返回
        state.lock()
        assertFalse(state.handleBack())
    }

    @Test
    fun panelActionsUpdateStateDismissPanelAndRevealControls() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
        )
        state.onPlayerReadyChanged(true)

        state.openPanel(PlaybackPanel.More)
        state.toggleOrientation()
        assertEquals(ScreenOrientation.Portrait, state.orientation)
        assertNull(state.panel)
        assertTrue(state.controlsVisible)

        state.openPanel(PlaybackPanel.Resize)
        state.selectResizeMode(ResizeMode.Zoom)
        assertEquals(ResizeMode.Zoom, state.resizeMode)
        assertNull(state.panel)
        assertTrue(state.controlsVisible)

        state.openPanel(PlaybackPanel.Speed)
        state.dismissPanel()
        assertNull(state.panel)
        assertTrue(state.controlsVisible)
    }

    @Test
    fun cachePlayabilityMapsPlayableToNullAndAllErrorsToDistinctNonBlankMessages() {
        assertNull(CachePlayability.Playable.toBlockReason(removedFromCache = false))
        assertNull(CachePlayability.Playable.toBlockReason(removedFromCache = true))

        val errorReasons = CachePlayability.entries
            .filter { it != CachePlayability.Playable }
            .map { it.toBlockReason(removedFromCache = false) }
        assertTrue(errorReasons.all { !it.isNullOrBlank() })
        assertEquals(errorReasons.size, errorReasons.toSet().size)

        val removedReason = CachePlayability.FileUnavailable.toBlockReason(removedFromCache = true)
        val keptReason = CachePlayability.FileUnavailable.toBlockReason(removedFromCache = false)
        assertTrue(!removedReason.isNullOrBlank())
        assertTrue(!keptReason.isNullOrBlank())
        assertTrue(removedReason != keptReason)
    }

    @Test
    fun formatTimestampFormatsSecondsMinutesAndHours() {
        assertEquals("00:00", formatTimestamp(-100L))
        assertEquals("01:25", formatTimestamp(85_000L))
        assertEquals("1:05:09", formatTimestamp(3_909_000L))
    }

    @Test
    fun resumeHintShowsAndHidesOnPanelLockErrorOrDismiss() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
        )
        state.onPlayerReadyChanged(true)

        state.showResumeHint(0L)
        assertFalse(state.showResumeHint)

        state.showResumeHint(85_000L)
        assertEquals(85_000L, state.resumeHintPositionMs)
        assertTrue(state.showResumeHint)

        state.openPanel(PlaybackPanel.More)
        assertFalse(state.showResumeHint)
        state.dismissPanel()
        assertTrue(state.showResumeHint)

        state.lock()
        assertFalse(state.showResumeHint)
        assertNull(state.resumeHintPositionMs)

        state.unlock()
        state.showResumeHint(90_000L)
        assertTrue(state.showResumeHint)
        state.dismissResumeHint()
        assertFalse(state.showResumeHint)

        state.showResumeHint(90_000L)
        state.onBlockReasonResolved("无法播放此缓存")
        assertFalse(state.showResumeHint)
        assertNull(state.resumeHintPositionMs)
    }

    @Test
    fun subtitlesLoadRespectPreferenceAndStayVisibleWhenLocked() {
        val tracks = listOf(
            SubtitleTrack("human", null, isAi = false, label = "字幕", cues = listOf(SubtitleCue(0L, 1000L, "a"))),
            SubtitleTrack("zh_ai", "zh", isAi = true, label = "中文（AI）", cues = listOf(SubtitleCue(0L, 1000L, "b"))),
        )

        val disabledState = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
            initialSubtitlesEnabled = false,
        )
        disabledState.onSubtitlesLoaded(tracks)
        assertTrue(disabledState.hasSubtitles)
        assertNull(disabledState.selectedSubtitleId)
        assertTrue(disabledState.subtitleSummary.isNotBlank())
        assertTrue(disabledState.subtitleSummary !in tracks.map { it.label })
        assertFalse(disabledState.showSubtitles)

        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
            initialSubtitlesEnabled = true,
        )
        state.onPlayerReadyChanged(true)
        state.onSubtitlesLoaded(tracks)
        assertEquals("human", state.selectedSubtitleId)
        assertEquals("字幕", state.subtitleSummary)
        assertTrue(state.showSubtitles)

        state.selectSubtitle("zh_ai")
        assertEquals("zh_ai", state.selectedSubtitleId)
        assertEquals("中文（AI）", state.subtitleSummary)
        assertTrue(state.subtitlesPreferredEnabled)

        state.lock()
        assertTrue(state.showSubtitles)

        state.unlock()
        state.selectSubtitle(null)
        assertNull(state.selectedSubtitleId)
        assertFalse(state.subtitlesPreferredEnabled)
        assertFalse(state.showSubtitles)

        state.selectSubtitle("zh_ai")
        state.onBlockReasonResolved("无法播放此缓存")
        assertFalse(state.showSubtitles)
    }

    @Test
    fun playerErrorHidesSubtitlesAndOverlaysAndClearsLockWhilePreservingSelection() {
        val track = SubtitleTrack(
            id = "zh_ai",
            languageCode = "zh",
            isAi = true,
            label = "中文（AI）",
            cues = listOf(SubtitleCue(0L, 1000L, "b")),
        )
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
            initialSubtitlesEnabled = true,
        )
        state.onPlayerReadyChanged(true)
        state.onSubtitlesLoaded(listOf(track))
        state.showResumeHint(30_000L)
        state.lock()
        assertTrue(state.locked)
        assertTrue(state.showSubtitles)

        state.onPlayerErrorChanged(true)
        assertTrue(state.hasPlayerError)
        assertFalse(state.showSubtitles)
        assertNull(state.resumeHintPositionMs)
        assertFalse(state.showResumeHint)
        assertFalse(state.locked)
        assertNull(state.panel)
        assertTrue(state.showTopBar)
        assertTrue(state.showSystemBars)
        assertEquals("zh_ai", state.selectedSubtitleId)

        // 报错期间不允许再次锁屏
        state.lock()
        assertFalse(state.locked)

        state.onPlayerErrorChanged(false)
        assertFalse(state.hasPlayerError)
        assertTrue(state.showSubtitles)
    }

    @Test
    fun activeSubtitleCuesAtRespectsHalfOpenIntervalsAndOverlaps() {
        val cues = listOf(
            SubtitleCue(0L, 1667L, "第一行"),
            SubtitleCue(1034L, 2726L, "第二行"),
            SubtitleCue(3000L, 4000L, "第三行"),
        )

        assertEquals(listOf("第一行"), activeSubtitleCuesAt(cues, 0L))
        assertEquals(listOf("第一行", "第二行"), activeSubtitleCuesAt(cues, 1034L))
        assertEquals(listOf("第二行"), activeSubtitleCuesAt(cues, 1667L))
        assertEquals(emptyList<String>(), activeSubtitleCuesAt(cues, 2726L))
        assertEquals(listOf("第三行"), activeSubtitleCuesAt(cues, 3500L))
        assertEquals(emptyList<String>(), activeSubtitleCuesAt(cues, 4000L))
        assertEquals(emptyList<String>(), activeSubtitleCuesAt(cues, -1L))
    }

    @Test
    fun blockReasonClearsLoadingLockAndPanelWhileKeepingTopBar() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
        )
        state.onPlayerReadyChanged(true)
        state.lock()
        assertTrue(state.locked)

        state.onBlockReasonResolved("此缓存受 DRM 保护，无法播放")

        assertEquals("此缓存受 DRM 保护，无法播放", state.blockReason)
        assertFalse(state.showLoading)
        assertFalse(state.locked)
        assertNull(state.panel)
        assertFalse(state.showLockButton)
        assertTrue(state.showTopBar)
        assertTrue(state.showSystemBars)
    }

    @Test
    fun playbackSpeedsAreDescendingFinitePositiveWithNormalAndQuarterAndFormatSpeedWorks() {
        assertTrue(1f in PLAYBACK_SPEEDS)
        assertTrue(0.25f in PLAYBACK_SPEEDS)
        assertTrue(PLAYBACK_SPEEDS.all { it.isFinite() && it > 0f })
        assertTrue(PLAYBACK_SPEEDS.zipWithNext().all { (higher, lower) -> higher > lower })

        assertEquals("1.0x", formatSpeed(1f))
        assertEquals("3.0x", formatSpeed(3f))
        assertEquals("1.25x", formatSpeed(1.25f))
        assertEquals("0.25x", formatSpeed(0.25f))
    }

    @Test
    fun openingSubtitleStylePanelKeepsSubtitlesVisibleWhileHidingControlsAndBackDismisses() {
        val track = SubtitleTrack("zh", "zh", isAi = false, label = "中文", cues = listOf(SubtitleCue(0L, 1000L, "a")))
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
            initialSubtitlesEnabled = true,
        )
        state.onPlayerReadyChanged(true)
        state.onSubtitlesLoaded(listOf(track))

        state.openPanel(PlaybackPanel.SubtitleStyle)
        assertEquals(PlaybackPanel.SubtitleStyle, state.panel)
        assertTrue(state.showSubtitles)
        assertFalse(state.canToggleControls)
        assertFalse(state.showTopBar)

        assertTrue(state.handleBack())
        assertNull(state.panel)
        assertTrue(state.canToggleControls)
        assertTrue(state.showSubtitles)
    }

    @Test
    fun openingAudioTrackPanelHidesControllerAndBackDismisses() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
        )
        state.onPlayerReadyChanged(true)

        state.openPanel(PlaybackPanel.AudioTrack)
        assertEquals(PlaybackPanel.AudioTrack, state.panel)
        assertTrue(state.panelOpen)
        assertFalse(state.canToggleControls)
        assertFalse(state.showTopBar)
        assertTrue(state.showSystemBars)

        assertTrue(state.handleBack())
        assertNull(state.panel)
        assertTrue(state.canToggleControls)
        assertTrue(state.controlsVisible)
    }

    @Test
    fun openingPartsPanelHidesControllerAndBackDismisses() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
        )
        state.onPlayerReadyChanged(true)

        state.openPanel(PlaybackPanel.Parts)
        assertEquals(PlaybackPanel.Parts, state.panel)
        assertTrue(state.panelOpen)
        assertFalse(state.canToggleControls)
        assertFalse(state.showTopBar)
        assertTrue(state.showSystemBars)

        assertTrue(state.handleBack())
        assertNull(state.panel)
        assertTrue(state.canToggleControls)
        assertTrue(state.controlsVisible)
    }

    @Test
    fun seekPanelRequiresReadyUnlockedErrorFreeStateAndDismissesOnBackOrError() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
        )

        assertFalse(state.canSeek)
        state.openPanel(PlaybackPanel.Seek)
        assertNull(state.panel)

        state.onPlayerReadyChanged(true)
        assertTrue(state.canSeek)
        state.openPanel(PlaybackPanel.Seek)
        assertEquals(PlaybackPanel.Seek, state.panel)
        assertFalse(state.canToggleControls)
        assertFalse(state.showTopBar)
        assertTrue(state.showSystemBars)

        assertTrue(state.handleBack())
        assertNull(state.panel)
        assertTrue(state.canToggleControls)

        state.lock()
        assertFalse(state.canSeek)
        state.openPanel(PlaybackPanel.Seek)
        assertNull(state.panel)

        state.unlock()
        state.openPanel(PlaybackPanel.Seek)
        assertEquals(PlaybackPanel.Seek, state.panel)
        state.onPlayerErrorChanged(true)
        assertFalse(state.canSeek)
        assertNull(state.panel)
        state.openPanel(PlaybackPanel.Seek)
        assertNull(state.panel)
    }

    @Test
    fun seekTimeHelpersSanitizeDigitsControlHourVisibilityAndValidateInputs() {
        assertTrue(shouldShowHourField(0L))
        assertTrue(shouldShowHourField(-1L))
        assertFalse(shouldShowHourField(3_599_999L))
        assertTrue(shouldShowHourField(3_600_000L))
        assertTrue(shouldShowHourField(7_200_000L))

        assertEquals("12", sanitizeTimeDigits("1a:2b3", 2))
        assertEquals("123", sanitizeTimeDigits("1234", 3))

        assertEquals(SeekTimeResult.Empty, resolveSeekTarget("", " ", "", showHours = true, durationMs = 0L))
        assertEquals(SeekTimeResult.Empty, resolveSeekTarget("1", "", "", showHours = false, durationMs = 300_000L))

        assertEquals(
            SeekTimeResult.Valid(180_000L),
            resolveSeekTarget("", "3", "", showHours = false, durationMs = 300_000L),
        )
        assertEquals(
            SeekTimeResult.Valid(605_000L),
            resolveSeekTarget("2", "10", "5", showHours = false, durationMs = 900_000L),
        )
        assertEquals(
            SeekTimeResult.Valid(3_605_000L),
            resolveSeekTarget("1", "", "5", showHours = true, durationMs = 7_200_000L),
        )
        assertEquals(
            SeekTimeResult.Valid(300_000L),
            resolveSeekTarget("", "5", "0", showHours = false, durationMs = 300_000L),
        )
        assertEquals(
            SeekTimeResult.Valid(3_920_000L),
            resolveSeekTarget("1", "5", "20", showHours = true, durationMs = 0L),
        )

        val invalidInputs = listOf(
            resolveSeekTarget("", "1a", "", showHours = false, durationMs = 300_000L),
            resolveSeekTarget("", "60", "0", showHours = false, durationMs = 5_000_000L),
            resolveSeekTarget("", "1", "60", showHours = false, durationMs = 300_000L),
            resolveSeekTarget("9999999999999", "0", "0", showHours = true, durationMs = 0L),
        )
        invalidInputs.forEach { result ->
            assertTrue(result is SeekTimeResult.Invalid && result.message.isNotBlank())
        }

        val overShortDuration = resolveSeekTarget("", "5", "1", showHours = false, durationMs = 300_000L)
        assertTrue(overShortDuration is SeekTimeResult.Invalid)
        assertTrue((overShortDuration as SeekTimeResult.Invalid).message.contains(formatTimestamp(300_000L)))

        val overHourDuration = resolveSeekTarget("1", "0", "1", showHours = true, durationMs = 3_600_000L)
        assertTrue(overHourDuration is SeekTimeResult.Invalid)
        assertTrue((overHourDuration as SeekTimeResult.Invalid).message.contains(formatTimestamp(3_600_000L)))
    }

    @Test
    fun onVideoChangedResetsPerVideoStateKeepsSubtitlePreferenceAndUpdatesOrientationWhenRequested() {
        val track = SubtitleTrack("zh", "zh", isAi = false, label = "中文", cues = listOf(SubtitleCue(0L, 1000L, "a")))
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
            initialSubtitlesEnabled = true,
        )
        state.onPlayerReadyChanged(true)
        state.onSubtitlesLoaded(listOf(track))
        state.showResumeHint(25_000L)
        state.onBlockReasonResolved("临时错误")

        // 同 aid 切分 P 不改变方向，清空单集字幕、阻断提示与续播提示，但保留字幕偏好
        state.onVideoChanged(newOrientation = null)
        assertEquals(ScreenOrientation.Landscape, state.orientation)
        assertFalse(state.hasSubtitles)
        assertNull(state.selectedSubtitleId)
        assertNull(state.blockReason)
        assertNull(state.resumeHintPositionMs)
        assertTrue(state.subtitlesPreferredEnabled)

        // 跨 aid 切视频时按传入默认方向更新
        state.onVideoChanged(newOrientation = ScreenOrientation.Portrait)
        assertEquals(ScreenOrientation.Portrait, state.orientation)

        // 播放模式与播放列表面板打开关闭行为与既有面板一致
        state.openPanel(PlaybackPanel.PlaybackMode)
        assertEquals(PlaybackPanel.PlaybackMode, state.panel)
        assertTrue(state.handleBack())
        state.openPanel(PlaybackPanel.Playlist)
        assertEquals(PlaybackPanel.Playlist, state.panel)
        assertTrue(state.handleBack())
    }

    @Test
    fun flipLandscapeSideOnlyWorksInLandscapePreservesAcrossVideosAndResolvesActivityOrientation() {
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Portrait,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = false,
            initialLandscapeSide = LandscapeSide.Standard,
        )
        state.onPlayerReadyChanged(true)

        // 竖屏态下不展示且不响应换边
        assertFalse(state.canFlipLandscapeSide)
        assertEquals(LandscapeSide.Standard, state.flipLandscapeSide())
        assertEquals(LandscapeSide.Standard, state.landscapeSide)

        // 切到横屏后支持换边，并收起面板、唤起控制栏
        state.toggleOrientation()
        assertEquals(ScreenOrientation.Landscape, state.orientation)
        assertTrue(state.canFlipLandscapeSide)

        state.openPanel(PlaybackPanel.More)
        val flipped = state.flipLandscapeSide()
        assertEquals(LandscapeSide.Reverse, flipped)
        assertEquals(LandscapeSide.Reverse, state.landscapeSide)
        assertNull(state.panel)
        assertTrue(state.controlsVisible)

        // 跨视频切到竖屏再切回横屏，仍保留上次选择的横屏朝向
        state.onVideoChanged(newOrientation = ScreenOrientation.Portrait)
        assertEquals(ScreenOrientation.Portrait, state.orientation)
        assertEquals(LandscapeSide.Reverse, state.landscapeSide)
        state.onVideoChanged(newOrientation = ScreenOrientation.Landscape)
        assertEquals(ScreenOrientation.Landscape, state.orientation)
        assertEquals(LandscapeSide.Reverse, state.landscapeSide)

        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            resolveRequestedOrientation(ScreenOrientation.Portrait, LandscapeSide.Standard),
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            resolveRequestedOrientation(ScreenOrientation.Portrait, LandscapeSide.Reverse),
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            resolveRequestedOrientation(ScreenOrientation.Landscape, LandscapeSide.Standard),
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
            resolveRequestedOrientation(ScreenOrientation.Landscape, LandscapeSide.Reverse),
        )
    }

    @Test
    fun chapterChipAndPanelFollowControlVisibilityAndResetOnVideoChangeOrClear() {
        val chapters = listOf(
            VideoChapter(0L, 60_000L, "开篇"),
            VideoChapter(60_000L, 180_000L, "正文"),
        )
        val state = PlayerState(
            initialOrientation = ScreenOrientation.Landscape,
            initialResizeMode = ResizeMode.Fit,
            initialLandscape = true,
        )
        state.onPlayerReadyChanged(true)

        // 无章节时不显示胶囊且不允许打开章节面板
        assertFalse(state.hasChapters)
        assertFalse(state.showChapterChip)
        state.openPanel(PlaybackPanel.Chapters)
        assertNull(state.panel)

        // 加载章节后随控制栏显隐与锁定状态同步
        state.onChaptersLoaded(chapters)
        assertTrue(state.hasChapters)
        assertTrue(state.showChapterChip)
        state.hideControls()
        assertFalse(state.showChapterChip)
        state.showControls()
        assertTrue(state.showChapterChip)

        // 打开章节面板时隐藏胶囊，返回关闭后恢复
        state.openPanel(PlaybackPanel.Chapters)
        assertEquals(PlaybackPanel.Chapters, state.panel)
        assertFalse(state.showChapterChip)
        assertTrue(state.handleBack())
        assertNull(state.panel)
        assertTrue(state.showChapterChip)

        // 清除章节会自动关闭已打开的章节面板
        state.openPanel(PlaybackPanel.Chapters)
        state.onChaptersLoaded(emptyList())
        assertFalse(state.hasChapters)
        assertNull(state.panel)

        // 切换视频时重置章节列表并关闭章节面板
        state.onChaptersLoaded(chapters)
        state.openPanel(PlaybackPanel.Chapters)
        state.onVideoChanged(newOrientation = null)
        assertFalse(state.hasChapters)
        assertNull(state.panel)
    }
}
