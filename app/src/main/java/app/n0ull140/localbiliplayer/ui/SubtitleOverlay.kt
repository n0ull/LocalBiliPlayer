package app.n0ull140.localbiliplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n0ull140.localbiliplayer.model.SubtitleAppearance
import app.n0ull140.localbiliplayer.model.SubtitlePosition
import app.n0ull140.localbiliplayer.model.SubtitleStyleProfile

private val SUBTITLE_YELLOW = Color(0xFFFFE55C)

internal fun subtitleBaseBottomPaddingDp(position: SubtitlePosition, isLandscape: Boolean): Int = when (position) {
    SubtitlePosition.Low -> if (isLandscape) 12 else 20
    SubtitlePosition.Standard -> if (isLandscape) 24 else 40
    SubtitlePosition.High -> if (isLandscape) 72 else 100
}

internal const val SUBTITLE_CONTROLS_GAP_DP = 8
internal const val DEFAULT_BOTTOM_BAR_HEIGHT_DP = 88
internal const val DEFAULT_PORTRAIT_CHAPTER_ROW_DP = 36

internal fun defaultBottomBarFallbackDp(
    isLandscape: Boolean,
    showChapterChip: Boolean,
): Int = if (!isLandscape && showChapterChip) {
    DEFAULT_BOTTOM_BAR_HEIGHT_DP + DEFAULT_PORTRAIT_CHAPTER_ROW_DP
} else {
    DEFAULT_BOTTOM_BAR_HEIGHT_DP
}

internal fun resolveSubtitleBottomPaddingDp(
    position: SubtitlePosition,
    isLandscape: Boolean,
    controlsVisible: Boolean,
    measuredBottomBarDp: Int,
    showChapterChip: Boolean = false,
): Int {
    val base = subtitleBaseBottomPaddingDp(position, isLandscape)
    if (!controlsVisible) return base
    val effectiveBarDp = if (measuredBottomBarDp > 0) {
        measuredBottomBarDp
    } else {
        defaultBottomBarFallbackDp(isLandscape, showChapterChip)
    }
    return maxOf(base, effectiveBarDp + SUBTITLE_CONTROLS_GAP_DP)
}

internal fun previewSubtitleBottomPaddingDp(position: SubtitlePosition): Int = when (position) {
    SubtitlePosition.Low -> 6
    SubtitlePosition.Standard -> 14
    SubtitlePosition.High -> 36
}

/**
 * 字幕叠加层（播放页与设置页实时预览共用）。
 * 字号与行高基于固定密度换算，避免叠加系统大字号缩放后在全屏播放中撑爆屏幕。
 */
@Composable
internal fun SubtitleOverlay(
    lines: List<String>,
    style: SubtitleStyleProfile,
    insets: WindowInsets,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val fontSize = with(density) { style.fontSizeSp.dp.toSp() }
    val lineHeight = with(density) { (style.fontSizeSp * 1.35f).dp.toSp() }
    val baseTextStyle = MaterialTheme.typography.bodyLarge.copy(
        fontSize = fontSize,
        lineHeight = lineHeight,
    )
    val horizontalPadding = (style.fontSizeSp * 0.6f).dp.coerceIn(8.dp, 16.dp)
    val verticalPadding = (style.fontSizeSp * 0.25f).dp.coerceIn(4.dp, 8.dp)
    val cornerRadius = (style.fontSizeSp * 0.35f).dp.coerceIn(6.dp, 10.dp)

    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val maxLineWidth = (maxWidth * 0.88f).coerceAtMost(760.dp)
        Column(
            modifier = Modifier
                .windowInsetsPadding(insets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = 16.dp)
                .padding(bottom = bottomPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            lines.forEach { line ->
                SubtitleLine(
                    line = line,
                    style = style,
                    baseTextStyle = baseTextStyle,
                    maxLineWidth = maxLineWidth,
                    horizontalPadding = horizontalPadding,
                    verticalPadding = verticalPadding,
                    cornerRadius = cornerRadius,
                )
            }
        }
    }
}

@Composable
private fun SubtitleLine(
    line: String,
    style: SubtitleStyleProfile,
    baseTextStyle: TextStyle,
    maxLineWidth: Dp,
    horizontalPadding: Dp,
    verticalPadding: Dp,
    cornerRadius: Dp,
) {
    when (style.appearance) {
        SubtitleAppearance.TranslucentBlack,
        SubtitleAppearance.SolidBlack,
        -> {
            val backgroundColor = if (style.appearance == SubtitleAppearance.SolidBlack) {
                Color(0xE6000000)
            } else {
                Color(0xB3000000)
            }
            Text(
                text = line,
                color = Color.White,
                style = baseTextStyle,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(max = maxLineWidth)
                    .background(backgroundColor, RoundedCornerShape(cornerRadius))
                    .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            )
        }

        SubtitleAppearance.OutlineWhite,
        SubtitleAppearance.OutlineYellow,
        -> {
            val density = LocalDensity.current
            val strokeWidthPx = with(density) { (style.fontSizeSp * 0.16f).dp.toPx() }
            val shadowOffsetPx = with(density) { 1.5.dp.toPx() }
            val shadowBlurPx = with(density) { 3.dp.toPx() }
            val textColor = if (style.appearance == SubtitleAppearance.OutlineYellow) {
                SUBTITLE_YELLOW
            } else {
                Color.White
            }
            val strokeStyle = baseTextStyle.copy(
                color = Color.Black,
                drawStyle = Stroke(width = strokeWidthPx, join = StrokeJoin.Round),
            )
            val foregroundStyle = baseTextStyle.copy(
                color = textColor,
                shadow = Shadow(
                    color = Color(0xCC000000),
                    offset = Offset(0f, shadowOffsetPx),
                    blurRadius = shadowBlurPx,
                ),
            )
            Box(
                modifier = Modifier
                    .widthIn(max = maxLineWidth)
                    .padding(horizontal = horizontalPadding, vertical = verticalPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = line,
                    style = strokeStyle,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.clearAndSetSemantics {},
                )
                Text(
                    text = line,
                    style = foregroundStyle,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
