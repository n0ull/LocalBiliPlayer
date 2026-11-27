package com.n0ull140.localbiliplayer.ui

import com.n0ull140.localbiliplayer.model.SubtitlePosition
import com.n0ull140.localbiliplayer.model.SubtitleStyleDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SubtitleOverlayTest {

    @Test
    fun resolveSubtitleBottomPaddingDpRespectsPositionOrientationAndControlsAvoidance() {
        assertEquals(
            12,
            resolveSubtitleBottomPaddingDp(
                position = SubtitlePosition.Low,
                isLandscape = true,
                controlsVisible = false,
                showResumeHint = false,
            ),
        )
        assertEquals(
            20,
            resolveSubtitleBottomPaddingDp(
                position = SubtitlePosition.Low,
                isLandscape = false,
                controlsVisible = false,
                showResumeHint = false,
            ),
        )
        assertEquals(
            24,
            resolveSubtitleBottomPaddingDp(
                position = SubtitlePosition.Standard,
                isLandscape = true,
                controlsVisible = false,
                showResumeHint = false,
            ),
        )
        assertEquals(
            40,
            resolveSubtitleBottomPaddingDp(
                position = SubtitlePosition.Standard,
                isLandscape = false,
                controlsVisible = false,
                showResumeHint = false,
            ),
        )
        assertEquals(
            72,
            resolveSubtitleBottomPaddingDp(
                position = SubtitlePosition.High,
                isLandscape = true,
                controlsVisible = false,
                showResumeHint = false,
            ),
        )
        assertEquals(
            100,
            resolveSubtitleBottomPaddingDp(
                position = SubtitlePosition.High,
                isLandscape = false,
                controlsVisible = false,
                showResumeHint = false,
            ),
        )

        // 控制栏和续播提示条显隐避让优先于偏低/标准/偏高档位
        assertEquals(
            112,
            resolveSubtitleBottomPaddingDp(
                position = SubtitlePosition.High,
                isLandscape = false,
                controlsVisible = true,
                showResumeHint = false,
            ),
        )
        assertEquals(
            164,
            resolveSubtitleBottomPaddingDp(
                position = SubtitlePosition.Low,
                isLandscape = true,
                controlsVisible = true,
                showResumeHint = true,
            ),
        )

        assertEquals(6, previewSubtitleBottomPaddingDp(SubtitlePosition.Low))
        assertEquals(14, previewSubtitleBottomPaddingDp(SubtitlePosition.Standard))
        assertEquals(36, previewSubtitleBottomPaddingDp(SubtitlePosition.High))
    }

    @Test
    fun styleDefaultsSanitizeFontSizeNameAndFormatSummary() {
        assertEquals(14, SubtitleStyleDefaults.sanitizeFontSize(4))
        assertEquals(14, SubtitleStyleDefaults.sanitizeFontSize(14))
        assertEquals(16, SubtitleStyleDefaults.sanitizeFontSize(15))
        assertEquals(18, SubtitleStyleDefaults.sanitizeFontSize(17))
        assertEquals(32, SubtitleStyleDefaults.sanitizeFontSize(31))
        assertEquals(32, SubtitleStyleDefaults.sanitizeFontSize(50))

        assertEquals("中文方案", SubtitleStyleDefaults.sanitizeName("  中文方案  "))
        assertEquals(20, SubtitleStyleDefaults.sanitizeName("1234567890123456789012345").length)

        assertEquals("默认大字号 · 22 · 半透明黑底", SubtitleStyleDefaults.summary(SubtitleStyleDefaults.Large))
    }

    @Test
    fun sanitizeNameAndFormatCopyNamePreserveSurrogatePairsAtBoundary() {
        val boundaryWithEmoji = "a".repeat(19) + "😀" + "b"
        val sanitized = SubtitleStyleDefaults.sanitizeName(boundaryWithEmoji)
        assertEquals("a".repeat(19) + "😀", sanitized)
        assertEquals(20, SubtitleStyleDefaults.nameLength(sanitized))
        assertFalse(Character.isHighSurrogate(sanitized.last()))

        val beyondEmoji = "a".repeat(20) + "😀"
        assertEquals("a".repeat(20), SubtitleStyleDefaults.sanitizeName(beyondEmoji))

        val longBase = "a".repeat(20)
        val copy = SubtitleStyleDefaults.formatCopyName(longBase, " 副本 2")
        assertTrueOrEquals20AndSuffix(copy, " 副本 2")
    }

    private fun assertTrueOrEquals20AndSuffix(value: String, expectedSuffix: String) {
        assertEquals(20, SubtitleStyleDefaults.nameLength(value))
        assertEquals(expectedSuffix, value.takeLast(expectedSuffix.length))
    }
}
