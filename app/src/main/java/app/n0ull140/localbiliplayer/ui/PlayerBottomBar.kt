package app.n0ull140.localbiliplayer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import app.n0ull140.localbiliplayer.R
import app.n0ull140.localbiliplayer.model.VideoChapter
import app.n0ull140.localbiliplayer.model.activeChapterIndexAt
import kotlin.math.roundToInt

/**
 * 播放页底部控制栏（纯 Compose 实现）：
 * - 通过 [onContentHeightMeasured] 上报不含系统栏 inset 的实测内容高度（dp），作为字幕避让契约的唯一高度来源；
 * - 进度条支持章节分段刻度与拖动实时预览（拖动气泡不计入底栏静态高度，避免拖动时抖动字幕）；
 * - 横屏有章节时将章节入口内嵌至按钮行中间空位（纵向零增高），竖屏置于进度条正上方紧凑一行。
 */
@UnstableApi
@Composable
internal fun PlayerBottomBar(
    session: PlayerSession,
    insets: WindowInsets,
    onContentHeightMeasured: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = session.ui
    val controller = session.controller
    val shouldShowPlayButton by controller.shouldShowPlayButton.collectAsState()
    val hasNextItem by controller.hasNextItem.collectAsState()
    val playbackSpeed by controller.playbackSpeed.collectAsState()
    val chapters = state.chapters
    val durationMs = session.playbackDurationMs
    val positionMs = session.playbackPositionMs
    val bufferedMs = session.bufferedPositionMs
    val rewindSeconds = formatSeekIncrementSeconds(controller.seekBackIncrementMs())
    val forwardSeconds = formatSeekIncrementSeconds(controller.seekForwardIncrementMs())

    var scrubbingPositionMs by remember(session.activeVideo) { mutableStateOf<Long?>(null) }
    DisposableEffect(session, session.activeVideo) {
        onDispose {
            session.onScrubbingChanged(false)
        }
    }

    val displayedPositionMs = scrubbingPositionMs ?: positionMs
    val density = LocalDensity.current

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val activeScrubMs = scrubbingPositionMs
        if (activeScrubMs != null) {
            ScrubPreviewChip(
                positionMs = activeScrubMs,
                chapters = chapters,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.32f to Color(0x99000000),
                        1f to Color(0xD9000000),
                    ),
                )
                .pointerInput(session) {
                    detectTapGestures { session.keepControlsAlive() }
                }
                .windowInsetsPadding(insets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { size ->
                        val heightDp = with(density) { size.height.toDp().value.roundToInt() }
                        onContentHeightMeasured(heightDp)
                    }
                    .padding(horizontal = if (state.isLandscape) 12.dp else 8.dp)
                    .padding(top = 4.dp, bottom = 4.dp),
            ) {
                if (!state.isLandscape && state.showChapterChip) {
                    CurrentChapterChip(
                        chapters = chapters,
                        activeIndex = session.activeChapterIndex,
                        onClick = { session.openPanel(PlaybackPanel.Chapters) },
                        modifier = Modifier
                            .padding(start = 4.dp, bottom = 2.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val seekTimeLabel = stringResource(R.string.player_seek_time)
                    Box(
                        modifier = Modifier
                            .widthIn(min = 48.dp)
                            .heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(
                                role = Role.Button,
                                onClickLabel = seekTimeLabel,
                                onClick = { session.openPanel(PlaybackPanel.Seek) },
                            )
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = formatTimestamp(displayedPositionMs),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                    }

                    PlaybackSeekBar(
                        positionMs = displayedPositionMs,
                        durationMs = durationMs,
                        bufferedPositionMs = bufferedMs,
                        chapters = chapters,
                        isScrubbing = scrubbingPositionMs != null,
                        canSeek = state.canSeek && durationMs > 0L,
                        onScrubStart = { targetMs ->
                            scrubbingPositionMs = targetMs
                            session.onScrubbingChanged(true)
                        },
                        onScrubMove = { targetMs ->
                            scrubbingPositionMs = targetMs
                        },
                        onScrubCommit = { targetMs ->
                            scrubbingPositionMs = null
                            session.onScrubbingChanged(false)
                            session.seekTo(targetMs)
                        },
                        onScrubCancel = {
                            scrubbingPositionMs = null
                            session.onScrubbingChanged(false)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .padding(horizontal = 4.dp),
                    )

                    Text(
                        text = formatTimestamp(durationMs),
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = session::togglePlayPause,
                        modifier = Modifier.size(44.dp),
                    ) {
                        if (shouldShowPlayButton) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = stringResource(R.string.player_play_description),
                                tint = Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                        } else {
                            Icon(
                                imageVector = ImageVector.vectorResource(R.drawable.ic_player_pause),
                                contentDescription = stringResource(R.string.player_pause_description),
                                tint = Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }

                    SeekStepButton(
                        icon = ImageVector.vectorResource(R.drawable.ic_player_replay),
                        seconds = rewindSeconds,
                        description = stringResource(R.string.player_rewind_description, rewindSeconds),
                        onClick = session::seekBack,
                    )

                    SeekStepButton(
                        icon = ImageVector.vectorResource(R.drawable.ic_player_forward),
                        seconds = forwardSeconds,
                        description = stringResource(R.string.player_forward_description, forwardSeconds),
                        onClick = session::seekForward,
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (state.isLandscape && state.showChapterChip) {
                            CurrentChapterChip(
                                chapters = chapters,
                                activeIndex = session.activeChapterIndex,
                                onClick = { session.openPanel(PlaybackPanel.Chapters) },
                            )
                        }
                    }

                    IconButton(
                        onClick = session::seekToNext,
                        enabled = hasNextItem,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = ImageVector.vectorResource(R.drawable.ic_player_skip_next),
                            contentDescription = stringResource(R.string.player_next_description),
                            tint = if (hasNextItem) Color.White else Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(24.dp),
                        )
                    }

                    val speedText = formatSpeed(playbackSpeed)
                    val speedDescription = stringResource(R.string.player_speed, speedText)
                    Box(
                        modifier = Modifier
                            .widthIn(min = 44.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .semantics { contentDescription = speedDescription }
                            .clickable(role = Role.Button) {
                                session.openPanel(PlaybackPanel.Speed)
                            }
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = speedText,
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }

                    IconButton(
                        onClick = { session.openPanel(PlaybackPanel.Media) },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(R.string.player_media_settings_description),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SeekStepButton(
    icon: ImageVector,
    seconds: Int,
    description: String,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = Color.White,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = seconds.toString(),
                color = Color.White,
                fontSize = 8.sp,
                lineHeight = 8.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.offset(y = 1.dp),
            )
        }
    }
}

@Composable
private fun PlaybackSeekBar(
    positionMs: Long,
    durationMs: Long,
    bufferedPositionMs: Long,
    chapters: List<VideoChapter>,
    isScrubbing: Boolean,
    canSeek: Boolean,
    onScrubStart: (Long) -> Unit,
    onScrubMove: (Long) -> Unit,
    onScrubCommit: (Long) -> Unit,
    onScrubCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var widthPx by remember { mutableFloatStateOf(0f) }
    val latestDurationMs by rememberUpdatedState(durationMs)
    val latestOnStart by rememberUpdatedState(onScrubStart)
    val latestOnMove by rememberUpdatedState(onScrubMove)
    val latestOnCommit by rememberUpdatedState(onScrubCommit)
    val latestOnCancel by rememberUpdatedState(onScrubCancel)

    val playedFraction = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val bufferedFraction = if (durationMs > 0L) {
        (bufferedPositionMs.toFloat() / durationMs.toFloat()).coerceIn(playedFraction, 1f)
    } else {
        0f
    }
    val chapterDividers = remember(chapters, durationMs) {
        resolveChapterDividerFractions(chapters, durationMs)
    }

    Box(
        modifier = modifier
            .onSizeChanged { widthPx = it.width.toFloat() }
            .pointerInput(canSeek) {
                if (!canSeek) return@pointerInput
                detectTapGestures { offset ->
                    val target = resolveSeekPositionMs(
                        fraction = resolveSeekFraction(offset.x, widthPx),
                        durationMs = latestDurationMs,
                    )
                    latestOnCommit(target)
                }
            }
            .pointerInput(canSeek) {
                if (!canSeek) return@pointerInput
                var lastDragPositionMs = 0L
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        lastDragPositionMs = resolveSeekPositionMs(
                            fraction = resolveSeekFraction(offset.x, widthPx),
                            durationMs = latestDurationMs,
                        )
                        latestOnStart(lastDragPositionMs)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        lastDragPositionMs = resolveSeekPositionMs(
                            fraction = resolveSeekFraction(change.position.x, widthPx),
                            durationMs = latestDurationMs,
                        )
                        latestOnMove(lastDragPositionMs)
                    },
                    onDragEnd = {
                        latestOnCommit(lastDragPositionMs)
                    },
                    onDragCancel = {
                        latestOnCancel()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp),
        ) {
            val centerY = size.height / 2f
            val trackHeight = if (isScrubbing) 4.dp.toPx() else 2.5.dp.toPx()
            val thumbRadius = if (isScrubbing) 6.dp.toPx() else 4.dp.toPx()
            val startX = thumbRadius
            val endX = (size.width - thumbRadius).coerceAtLeast(startX)
            val usableWidth = endX - startX

            drawLine(
                color = Color.White.copy(alpha = 0.24f),
                start = Offset(startX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = trackHeight,
                cap = StrokeCap.Round,
            )

            if (bufferedFraction > 0f && usableWidth > 0f) {
                drawLine(
                    color = Color.White.copy(alpha = 0.42f),
                    start = Offset(startX, centerY),
                    end = Offset(startX + usableWidth * bufferedFraction, centerY),
                    strokeWidth = trackHeight,
                    cap = StrokeCap.Round,
                )
            }

            val playedEndX = startX + usableWidth * playedFraction
            if (playedFraction > 0f && usableWidth > 0f) {
                drawLine(
                    color = PLAYER_ACCENT,
                    start = Offset(startX, centerY),
                    end = Offset(playedEndX, centerY),
                    strokeWidth = trackHeight,
                    cap = StrokeCap.Round,
                )
            }

            if (chapterDividers.isNotEmpty() && usableWidth > 0f) {
                val gapWidth = 2.dp.toPx()
                val gapHalfHeight = trackHeight / 2f + 1.dp.toPx()
                chapterDividers.forEach { fraction ->
                    val dividerX = startX + usableWidth * fraction
                    drawLine(
                        color = Color(0xE6000000),
                        start = Offset(dividerX, centerY - gapHalfHeight),
                        end = Offset(dividerX, centerY + gapHalfHeight),
                        strokeWidth = gapWidth,
                    )
                }
            }

            drawCircle(
                color = Color.White,
                radius = thumbRadius,
                center = Offset(playedEndX, centerY),
            )
        }
    }
}

@Composable
private fun ScrubPreviewChip(
    positionMs: Long,
    chapters: List<VideoChapter>,
    modifier: Modifier = Modifier,
) {
    val chapterTitle = remember(chapters, positionMs) {
        val index = activeChapterIndexAt(chapters, positionMs)
        chapters.getOrNull(index)?.title
    }
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xD9202020))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = formatTimestamp(positionMs),
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
        if (!chapterTitle.isNullOrBlank()) {
            Text(
                text = "·",
                color = Color.White.copy(alpha = 0.5f),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
            Text(
                text = chapterTitle,
                color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 240.dp),
            )
        }
    }
}

@Composable
private fun CurrentChapterChip(
    chapters: List<VideoChapter>,
    activeIndex: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeChapter = chapters.getOrNull(activeIndex)
    val indexText = if (activeChapter != null) {
        "${activeIndex + 1}/${chapters.size}"
    } else {
        "共 ${chapters.size} 章"
    }
    val titleText = activeChapter?.title ?: "查看章节"
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x8C202020))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 32.dp)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(PLAYER_ACCENT),
        )
        Text(
            text = indexText,
            color = Color.White.copy(alpha = 0.72f),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
        Text(
            text = titleText,
            color = Color.White,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = "▸",
            color = Color.White.copy(alpha = 0.72f),
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
        )
    }
}

internal fun resolveSeekFraction(xPx: Float, widthPx: Float): Float {
    if (widthPx <= 0f || !xPx.isFinite()) return 0f
    return (xPx / widthPx).coerceIn(0f, 1f)
}

internal fun resolveSeekPositionMs(fraction: Float, durationMs: Long): Long {
    if (durationMs <= 0L || !fraction.isFinite()) return 0L
    return (fraction.coerceIn(0f, 1f) * durationMs).toLong().coerceIn(0L, durationMs)
}

internal fun resolveChapterDividerFractions(
    chapters: List<VideoChapter>,
    durationMs: Long,
): List<Float> {
    if (chapters.size <= 1 || durationMs <= 0L) return emptyList()
    return chapters
        .drop(1)
        .map { chapter -> chapter.startMs.toFloat() / durationMs.toFloat() }
        .filter { fraction -> fraction > CHAPTER_DIVIDER_EDGE_MARGIN && fraction < 1f - CHAPTER_DIVIDER_EDGE_MARGIN }
        .distinct()
        .sorted()
}

internal fun formatSeekIncrementSeconds(incrementMs: Long): Int =
    (incrementMs / 1_000L).toInt().coerceAtLeast(1)

private const val CHAPTER_DIVIDER_EDGE_MARGIN = 0.005f
