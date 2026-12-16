package app.n0ull140.localbiliplayer.ui

import app.n0ull140.localbiliplayer.model.SubtitlePosition
import app.n0ull140.localbiliplayer.model.SubtitleStyleDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleOverlayTest {

    @Test
    fun resolveSubtitleBottomPaddingRespectsPositionOrderingAndMeasuredBottomBarContract() {
        for (isLandscape in listOf(false, true)) {
            val low = resolveSubtitleBottomPaddingDp(
                position = SubtitlePosition.Low,
                isLandscape = isLandscape,
                controlsVisible = false,
                measuredBottomBarDp = 88,
            )
            val standard = resolveSubtitleBottomPaddingDp(
                position = SubtitlePosition.Standard,
                isLandscape = isLandscape,
                controlsVisible = false,
                measuredBottomBarDp = 88,
            )
            val high = resolveSubtitleBottomPaddingDp(
                position = SubtitlePosition.High,
                isLandscape = isLandscape,
                controlsVisible = false,
                measuredBottomBarDp = 88,
            )
            assertTrue(low in 1 until standard)
            assertTrue(standard < high)
        }

        for (position in SubtitlePosition.entries) {
            val landscapeBase = resolveSubtitleBottomPaddingDp(
                position = position,
                isLandscape = true,
                controlsVisible = false,
                measuredBottomBarDp = 0,
            )
            val portraitBase = resolveSubtitleBottomPaddingDp(
                position = position,
                isLandscape = false,
                controlsVisible = false,
                measuredBottomBarDp = 0,
            )
            assertTrue(portraitBase > landscapeBase)

            for (isLandscape in listOf(false, true)) {
                val base = resolveSubtitleBottomPaddingDp(
                    position = position,
                    isLandscape = isLandscape,
                    controlsVisible = false,
                    measuredBottomBarDp = 90,
                )
                val withMeasuredBar = resolveSubtitleBottomPaddingDp(
                    position = position,
                    isLandscape = isLandscape,
                    controlsVisible = true,
                    measuredBottomBarDp = 90,
                )
                val withTallerBar = resolveSubtitleBottomPaddingDp(
                    position = position,
                    isLandscape = isLandscape,
                    controlsVisible = true,
                    measuredBottomBarDp = 124,
                )
                assertEquals(maxOf(base, 90 + SUBTITLE_CONTROLS_GAP_DP), withMeasuredBar)
                assertEquals(maxOf(base, 124 + SUBTITLE_CONTROLS_GAP_DP), withTallerBar)
                assertTrue(withMeasuredBar >= base)
                assertTrue(withTallerBar >= withMeasuredBar)
            }
        }

        // 首帧未完成实测（measuredBottomBarDp == 0）时回退至默认底栏高度，防止闪烁
        assertEquals(
            DEFAULT_BOTTOM_BAR_HEIGHT_DP + SUBTITLE_CONTROLS_GAP_DP,
            resolveSubtitleBottomPaddingDp(
                position = SubtitlePosition.Standard,
                isLandscape = true,
                controlsVisible = true,
                measuredBottomBarDp = 0,
                showChapterChip = true,
            ),
        )
        assertEquals(
            DEFAULT_BOTTOM_BAR_HEIGHT_DP + DEFAULT_PORTRAIT_CHAPTER_ROW_DP + SUBTITLE_CONTROLS_GAP_DP,
            resolveSubtitleBottomPaddingDp(
                position = SubtitlePosition.Standard,
                isLandscape = false,
                controlsVisible = true,
                measuredBottomBarDp = 0,
                showChapterChip = true,
            ),
        )

        val previewLow = previewSubtitleBottomPaddingDp(SubtitlePosition.Low)
        val previewStandard = previewSubtitleBottomPaddingDp(SubtitlePosition.Standard)
        val previewHigh = previewSubtitleBottomPaddingDp(SubtitlePosition.High)
        assertTrue(previewLow in 1 until previewStandard)
        assertTrue(previewStandard < previewHigh)
    }

    @Test
    fun styleDefaultsSanitizeFontSizeNameAndFormatSummary() {
        assertTrue(SubtitleStyleDefaults.sanitizeFontSize(4) == SubtitleStyleDefaults.MIN_FONT_SIZE)
        assertTrue(SubtitleStyleDefaults.sanitizeFontSize(14) == 14)
        assertTrue(SubtitleStyleDefaults.sanitizeFontSize(15) == 16)
        assertTrue(SubtitleStyleDefaults.sanitizeFontSize(17) == 18)
        assertTrue(SubtitleStyleDefaults.sanitizeFontSize(31) == 32)
        assertTrue(SubtitleStyleDefaults.sanitizeFontSize(50) == SubtitleStyleDefaults.MAX_FONT_SIZE)

        assertTrue(SubtitleStyleDefaults.sanitizeName("  中文方案  ") == "中文方案")
        assertTrue(
            SubtitleStyleDefaults.sanitizeName("1234567890123456789012345").length ==
                SubtitleStyleDefaults.MAX_PROFILE_NAME_LENGTH,
        )

        val summary = SubtitleStyleDefaults.summary(SubtitleStyleDefaults.Large)
        assertTrue(summary.contains(SubtitleStyleDefaults.Large.name))
        assertTrue(summary.contains(SubtitleStyleDefaults.Large.fontSizeSp.toString()))
        assertTrue(summary.contains(SubtitleStyleDefaults.Large.appearance.label))
    }

    @Test
    fun sanitizeNameAndFormatCopyNamePreserveSurrogatePairsAtBoundary() {
        val boundaryWithEmoji = "a".repeat(19) + "😀" + "b"
        val sanitized = SubtitleStyleDefaults.sanitizeName(boundaryWithEmoji)
        assertTrue(sanitized == "a".repeat(19) + "😀")
        assertTrue(SubtitleStyleDefaults.nameLength(sanitized) == SubtitleStyleDefaults.MAX_PROFILE_NAME_LENGTH)
        assertFalse(Character.isHighSurrogate(sanitized.last()))

        val beyondEmoji = "a".repeat(20) + "😀"
        assertTrue(SubtitleStyleDefaults.sanitizeName(beyondEmoji) == "a".repeat(20))

        val longBase = "a".repeat(20)
        val copy = SubtitleStyleDefaults.formatCopyName(longBase, " 副本 2")
        assertTrue(SubtitleStyleDefaults.nameLength(copy) == SubtitleStyleDefaults.MAX_PROFILE_NAME_LENGTH)
        assertTrue(copy.endsWith(" 副本 2"))
    }
}
