package app.n0ull140.localbiliplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 播放页全屏手势桥：只做指针事件搬运、消费和意图应用。
 * 所有仲裁规则在 [PlayerGestureMachine]，本层不复制业务判断。
 */
@UnstableApi
@Composable
internal fun PlayerGestureLayer(
    session: PlayerSession,
    deviceControls: PlayerDeviceControls?,
    modifier: Modifier = Modifier,
) {
    val state = session.ui
    val scope = rememberCoroutineScope()
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var scrubOwner by remember(session, session.activeVideo) { mutableStateOf<Any?>(null) }
    var deviceFeedback by remember(session, session.activeVideo) { mutableStateOf<DeviceFeedback?>(null) }
    var seekConfirmation by remember(session, session.activeVideo) { mutableStateOf<String?>(null) }
    var gestureActive by remember(session, session.activeVideo) { mutableStateOf(false) }
    var clearToken by remember(session, session.activeVideo) { mutableIntStateOf(0) }

    LaunchedEffect(clearToken) {
        if (clearToken == 0) return@LaunchedEffect
        delay(GESTURE_FEEDBACK_LINGER_MS)
        if (!gestureActive) {
            deviceFeedback = null
            seekConfirmation = null
        }
    }

    DisposableEffect(session, session.activeVideo) {
        onDispose {
            scrubOwner?.let { session.finishScrub(it, null) }
            scrubOwner = null
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .onSizeChanged { viewportSize = it }
                .semantics {
                    onClick(label = "显示或隐藏控制栏") {
                        session.toggleControls()
                        true
                    }
                }.pointerInput(session, deviceControls, session.activeVideo, viewportSize) {
                    var anchorMs = 0L
                    var durationMs = 0L
                    var lastSeekTargetMs: Long? = null
                    var deviceStartFraction = 0f
                    var activeKind: GestureDragKind? = null

                    val machine =
                        PlayerGestureMachine(
                            touchSlopPx = viewConfiguration.touchSlop,
                            doubleTapTimeoutMs = viewConfiguration.doubleTapTimeoutMillis,
                            scheduleTimeout = { delayMs, action ->
                                val job =
                                    scope.launch {
                                        delay(delayMs)
                                        action()
                                    }
                                val cancel: () -> Unit = { job.cancel() }
                                cancel
                            },
                            emit = { intent ->
                                when (intent) {
                                    PlayerGestureIntent.Tap -> session.toggleControls()

                                    is PlayerGestureIntent.DoubleTap -> {
                                        if (state.canSeek) {
                                            val left = intent.side == GestureSide.Left
                                            val seconds =
                                                if (left) {
                                                    formatSeekIncrementSeconds(session.controller.seekBackIncrementMs())
                                                } else {
                                                    formatSeekIncrementSeconds(session.controller.seekForwardIncrementMs())
                                                }
                                            if (left) session.seekBack() else session.seekForward()
                                            seekConfirmation = (if (left) "−" else "+") + "${seconds}秒"
                                            gestureActive = false
                                            clearToken++
                                        }
                                    }

                                    is PlayerGestureIntent.DragStarted -> {
                                        activeKind = intent.kind
                                        gestureActive = true
                                        clearToken++
                                        deviceFeedback = null
                                        seekConfirmation = null
                                        when (intent.kind) {
                                            GestureDragKind.Seek -> {
                                                val duration =
                                                    session.controller.durationMs(session.activeVideo.durationMs)
                                                if (!state.canSeek || duration <= 0L) {
                                                    activeKind = null
                                                } else {
                                                    durationMs = duration
                                                    anchorMs = session.controller.currentPositionMs()
                                                    lastSeekTargetMs = anchorMs
                                                    val owner = Any()
                                                    scrubOwner = owner
                                                    session.beginScrub(owner, anchorMs)
                                                }
                                            }

                                            GestureDragKind.Brightness,
                                            GestureDragKind.Volume,
                                            -> {
                                                session.keepControlsAlive()
                                                val channel =
                                                    if (intent.kind == GestureDragKind.Brightness) {
                                                        DeviceChannel.Brightness
                                                    } else {
                                                        DeviceChannel.Volume
                                                    }
                                                val start = deviceControls?.currentFraction(channel)
                                                if (start == null) {
                                                    deviceFeedback = DeviceFeedback(intent.kind, 0f, available = false)
                                                } else {
                                                    deviceStartFraction = start
                                                    deviceFeedback = DeviceFeedback(intent.kind, start, available = true)
                                                }
                                            }
                                        }
                                    }

                                    is PlayerGestureIntent.DragDelta ->
                                        when (activeKind) {
                                            GestureDragKind.Seek -> {
                                                val owner = scrubOwner
                                                if (owner != null) {
                                                    val target =
                                                        resolveSeekTargetMs(
                                                            anchorMs = anchorMs,
                                                            deltaFraction = intent.fraction,
                                                            durationMs = durationMs,
                                                        )
                                                    lastSeekTargetMs = target
                                                    session.updateScrubPreview(owner, target)
                                                }
                                            }

                                            GestureDragKind.Brightness -> {
                                                val feedback = deviceFeedback
                                                if (feedback != null && feedback.available) {
                                                    val target =
                                                        resolveDeviceTargetFraction(
                                                            startFraction = deviceStartFraction,
                                                            deltaFraction = intent.fraction,
                                                            minFraction = GESTURE_MIN_BRIGHTNESS,
                                                        )
                                                    val actual =
                                                        deviceControls?.applyFraction(
                                                            DeviceChannel.Brightness,
                                                            target,
                                                        ) ?: target
                                                    deviceFeedback =
                                                        DeviceFeedback(GestureDragKind.Brightness, actual, true)
                                                }
                                            }

                                            GestureDragKind.Volume -> {
                                                val feedback = deviceFeedback
                                                if (feedback != null && feedback.available) {
                                                    val target =
                                                        resolveDeviceTargetFraction(
                                                            startFraction = deviceStartFraction,
                                                            deltaFraction = intent.fraction,
                                                        )
                                                    val actual =
                                                        deviceControls?.applyFraction(
                                                            DeviceChannel.Volume,
                                                            target,
                                                        ) ?: target
                                                    deviceFeedback =
                                                        DeviceFeedback(GestureDragKind.Volume, actual, true)
                                                }
                                            }

                                            null -> Unit
                                        }

                                    PlayerGestureIntent.DragEnded -> {
                                        gestureActive = false
                                        when (activeKind) {
                                            GestureDragKind.Seek -> {
                                                val owner = scrubOwner
                                                if (owner != null) {
                                                    val target = lastSeekTargetMs ?: anchorMs
                                                    scrubOwner = null
                                                    session.finishScrub(owner, target)
                                                }
                                            }

                                            GestureDragKind.Brightness,
                                            GestureDragKind.Volume,
                                            -> clearToken++

                                            null -> Unit
                                        }
                                        activeKind = null
                                        lastSeekTargetMs = null
                                    }

                                    PlayerGestureIntent.DragCancelled -> {
                                        gestureActive = false
                                        val owner = scrubOwner
                                        if (owner != null) {
                                            scrubOwner = null
                                            session.finishScrub(owner, null)
                                        }
                                        deviceFeedback = null
                                        seekConfirmation = null
                                        activeKind = null
                                        lastSeekTargetMs = null
                                    }
                                }
                            },
                        )

                    try {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (down.isConsumed) return@awaitEachGesture
                            down.consume()
                            val primaryId = down.id
                            machine.onPointerDown(
                                xPx = down.position.x,
                                yPx = down.position.y,
                                widthPx = size.width.toFloat(),
                                heightPx = size.height.toFloat(),
                            )

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressedChanges = event.changes.count { it.pressed }
                                if (pressedChanges > 1) {
                                    machine.onPointerCancelled()
                                    break
                                }
                                val primary = event.changes.firstOrNull { it.id == primaryId }
                                if (primary == null || primary.isConsumed) {
                                    machine.onPointerCancelled()
                                    break
                                }
                                if (!primary.pressed) {
                                    primary.consume()
                                    if (event.changes.any { it.id != primaryId && it.pressed }) {
                                        machine.onPointerCancelled()
                                    } else {
                                        machine.onPointerUp()
                                    }
                                    break
                                }
                                primary.consume()
                                machine.onPointerMove(primary.position.x, primary.position.y)
                            }
                        }
                    } finally {
                        machine.cancel()
                        val owner = scrubOwner
                        if (owner != null) {
                            scrubOwner = null
                            session.finishScrub(owner, null)
                        }
                        deviceFeedback = null
                        seekConfirmation = null
                        gestureActive = false
                    }
                },
    ) {
        val previewMs = state.scrubPreviewMs
        if (previewMs != null && !state.showBottomControls) {
            ScrubPreviewChip(
                positionMs = previewMs,
                chapters = state.chapters,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        deviceFeedback?.let { feedback ->
            VerticalControlIndicator(
                feedback = feedback,
                modifier =
                    Modifier
                        .align(
                            if (feedback.kind == GestureDragKind.Brightness) {
                                Alignment.CenterStart
                            } else {
                                Alignment.CenterEnd
                            },
                        ).padding(
                            start = if (feedback.kind == GestureDragKind.Brightness) 24.dp else 0.dp,
                            end =
                                if (feedback.kind == GestureDragKind.Volume) {
                                    if (state.showSideControls) 120.dp else 24.dp
                                } else {
                                    0.dp
                                },
                        ),
            )
        }
        seekConfirmation?.let { text ->
            Text(
                text = text,
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
                modifier =
                    Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xD9202020))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

private data class DeviceFeedback(
    val kind: GestureDragKind,
    val fraction: Float,
    val available: Boolean,
)

@Composable
private fun VerticalControlIndicator(
    feedback: DeviceFeedback,
    modifier: Modifier = Modifier,
) {
    val label = if (feedback.kind == GestureDragKind.Brightness) "亮度" else "音量"
    val percentText = if (feedback.available) "${(feedback.fraction * 100).roundToInt()}%" else "不可调"
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xCC202020))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.85f),
            style = MaterialTheme.typography.labelMedium,
        )
        Box(
            modifier =
                Modifier
                    .width(6.dp)
                    .height(120.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.22f)),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(if (feedback.available) feedback.fraction.coerceIn(0f, 1f) else 0f)
                        .background(PLAYER_ACCENT),
            )
        }
        Text(
            text = percentText,
            color = Color.White,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}
