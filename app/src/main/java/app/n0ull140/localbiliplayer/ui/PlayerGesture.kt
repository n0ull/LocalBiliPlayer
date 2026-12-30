package app.n0ull140.localbiliplayer.ui

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToLong

/** 触摸点所在的屏幕半区；双击左右和亮度/音量竖直手势共用。 */
internal enum class GestureSide {
    Left,
    Right,
}

/** 已经锁定的拖动手势类型。 */
internal enum class GestureDragKind {
    Seek,
    Brightness,
    Volume,
}

internal enum class GestureAxis {
    Horizontal,
    Vertical,
}

/**
 * 手势层向外发出的唯一语义事件集合。
 * fraction 始终是相对按下点的累计比例：水平向右为正，垂直向上为正，1.0 = 整个手势面宽度/高度。
 */
internal sealed interface PlayerGestureIntent {
    data object Tap : PlayerGestureIntent

    data class DoubleTap(val side: GestureSide) : PlayerGestureIntent

    data class DragStarted(val kind: GestureDragKind) : PlayerGestureIntent

    data class DragDelta(val fraction: Float) : PlayerGestureIntent

    data object DragEnded : PlayerGestureIntent

    data object DragCancelled : PlayerGestureIntent
}

/**
 * 纯 Kotlin 手势仲裁器：不依赖 Android/Compose，只消费像素坐标并发出语义意图。
 * 单击、双击、横拖、竖拖共享同一条消歧时间窗，避免在 Compose 回调里散落规则。
 */
internal class PlayerGestureMachine(
    private val touchSlopPx: Float,
    private val doubleTapTimeoutMs: Long,
    private val scheduleTimeout: (delayMs: Long, action: () -> Unit) -> () -> Unit,
    private val emit: (PlayerGestureIntent) -> Unit,
) {
    private sealed interface Phase {
        data object Idle : Phase

        data class TrackingFirst(
            val downX: Float,
            val downY: Float,
            val widthPx: Float,
            val heightPx: Float,
        ) : Phase

        data object AwaitingSecond : Phase

        data class TrackingSecond(
            val downX: Float,
            val downY: Float,
            val side: GestureSide,
            val widthPx: Float,
            val heightPx: Float,
        ) : Phase

        data class Dragging(
            val kind: GestureDragKind,
            val downX: Float,
            val downY: Float,
            val widthPx: Float,
            val heightPx: Float,
        ) : Phase
    }

    private var phase: Phase = Phase.Idle
    private var cancelPendingTap: (() -> Unit)? = null

    fun onPointerDown(
        xPx: Float,
        yPx: Float,
        widthPx: Float,
        heightPx: Float,
    ) {
        when (phase) {
            Phase.AwaitingSecond -> {
                cancelPendingTap?.invoke()
                cancelPendingTap = null
                phase =
                    Phase.TrackingSecond(
                        downX = xPx,
                        downY = yPx,
                        side = resolveGestureSide(xPx, widthPx),
                        widthPx = widthPx,
                        heightPx = heightPx,
                    )
            }

            Phase.Idle -> {
                phase =
                    Phase.TrackingFirst(
                        downX = xPx,
                        downY = yPx,
                        widthPx = widthPx,
                        heightPx = heightPx,
                    )
            }

            is Phase.TrackingFirst,
            is Phase.TrackingSecond,
            is Phase.Dragging,
            -> onPointerCancelled()
        }
    }

    fun onPointerMove(
        xPx: Float,
        yPx: Float,
    ) {
        when (val current = phase) {
            is Phase.TrackingFirst ->
                beginDragIfPastSlop(
                    downX = current.downX,
                    downY = current.downY,
                    widthPx = current.widthPx,
                    heightPx = current.heightPx,
                    xPx = xPx,
                    yPx = yPx,
                )

            is Phase.TrackingSecond ->
                beginDragIfPastSlop(
                    downX = current.downX,
                    downY = current.downY,
                    widthPx = current.widthPx,
                    heightPx = current.heightPx,
                    xPx = xPx,
                    yPx = yPx,
                )

            is Phase.Dragging ->
                emit(
                    PlayerGestureIntent.DragDelta(
                        fraction = resolveDragFraction(current, xPx, yPx),
                    ),
                )

            is Phase.AwaitingSecond,
            Phase.Idle,
            -> Unit
        }
    }

    fun onPointerUp() {
        when (val current = phase) {
            is Phase.TrackingFirst -> {
                phase = Phase.AwaitingSecond
                scheduleTapTimeout()
            }

            is Phase.TrackingSecond -> {
                phase = Phase.Idle
                emit(PlayerGestureIntent.DoubleTap(current.side))
            }

            is Phase.Dragging -> {
                phase = Phase.Idle
                emit(PlayerGestureIntent.DragEnded)
            }

            Phase.AwaitingSecond,
            Phase.Idle,
            -> Unit
        }
    }

    fun onPointerCancelled() {
        cancelPendingTap?.invoke()
        cancelPendingTap = null
        val wasDragging = phase is Phase.Dragging
        phase = Phase.Idle
        if (wasDragging) {
            emit(PlayerGestureIntent.DragCancelled)
        }
    }

    /** 组合销毁或视频切换时调用：只清理状态，不再发意图。 */
    fun cancel() {
        cancelPendingTap?.invoke()
        cancelPendingTap = null
        phase = Phase.Idle
    }

    private fun beginDragIfPastSlop(
        downX: Float,
        downY: Float,
        widthPx: Float,
        heightPx: Float,
        xPx: Float,
        yPx: Float,
    ) {
        val axis = resolveGestureAxis(xPx - downX, yPx - downY, touchSlopPx) ?: return
        val kind =
            when (axis) {
                GestureAxis.Horizontal -> GestureDragKind.Seek
                GestureAxis.Vertical ->
                    when (resolveGestureSide(downX, widthPx)) {
                        GestureSide.Left -> GestureDragKind.Brightness
                        GestureSide.Right -> GestureDragKind.Volume
                    }
            }
        phase = Phase.Dragging(kind, downX, downY, widthPx, heightPx)
        emit(PlayerGestureIntent.DragStarted(kind))
    }

    private fun resolveDragFraction(
        drag: Phase.Dragging,
        xPx: Float,
        yPx: Float,
    ): Float =
        when (drag.kind) {
            GestureDragKind.Seek ->
                if (drag.widthPx > 0f) {
                    (xPx - drag.downX) / drag.widthPx
                } else {
                    0f
                }

            GestureDragKind.Brightness,
            GestureDragKind.Volume,
            ->
                if (drag.heightPx > 0f) {
                    (drag.downY - yPx) / drag.heightPx
                } else {
                    0f
                }
        }

    private fun scheduleTapTimeout() {
        cancelPendingTap?.invoke()
        cancelPendingTap =
            scheduleTimeout(doubleTapTimeoutMs) {
                if (phase !== Phase.AwaitingSecond) return@scheduleTimeout
                phase = Phase.Idle
                cancelPendingTap = null
                emit(PlayerGestureIntent.Tap)
            }
    }
}

/** 未过 slop 返回 null；平局固定按水平处理，让对角线行为可预测。 */
internal fun resolveGestureAxis(
    dxPx: Float,
    dyPx: Float,
    touchSlopPx: Float,
): GestureAxis? {
    if (!dxPx.isFinite() || !dyPx.isFinite() || !touchSlopPx.isFinite()) return null
    if (hypot(dxPx, dyPx) <= touchSlopPx) return null
    return if (abs(dxPx) >= abs(dyPx)) GestureAxis.Horizontal else GestureAxis.Vertical
}

/** 恰好半屏归右，和 B 站实现保持一致。 */
internal fun resolveGestureSide(
    xPx: Float,
    widthPx: Float,
): GestureSide = if (xPx < widthPx / 2f) GestureSide.Left else GestureSide.Right

/** 整屏宽约等于视频时长的 1/10，并限制在 15 秒到 10 分钟之间。 */
internal fun resolveSeekRateMsPerFullWidth(durationMs: Long): Long =
    (durationMs / GESTURE_SEEK_FULL_WIDTH_DIVISOR).coerceIn(
        GESTURE_SEEK_MIN_MS_PER_FULL_WIDTH,
        GESTURE_SEEK_MAX_MS_PER_FULL_WIDTH,
    )

internal fun resolveSeekTargetMs(
    anchorMs: Long,
    deltaFraction: Float,
    durationMs: Long,
    rateMsPerFullWidth: Long = resolveSeekRateMsPerFullWidth(durationMs),
): Long {
    val anchor = anchorMs.coerceAtLeast(0L)
    if (!deltaFraction.isFinite()) return anchor
    val boundedFraction = deltaFraction.coerceIn(-1f, 1f)
    val deltaMs = (boundedFraction * rateMsPerFullWidth).roundToLong()
    val target = anchor + deltaMs
    return if (durationMs > 0L) target.coerceIn(0L, durationMs) else target.coerceAtLeast(0L)
}

internal fun resolveDeviceTargetFraction(
    startFraction: Float,
    deltaFraction: Float,
    minFraction: Float = 0f,
): Float {
    val lower = minFraction.coerceIn(0f, 1f)
    if (!startFraction.isFinite()) return lower
    if (!deltaFraction.isFinite()) return startFraction.coerceIn(lower, 1f)
    return (startFraction + deltaFraction).coerceIn(lower, 1f)
}

internal const val GESTURE_FEEDBACK_LINGER_MS = 600L
internal const val GESTURE_MIN_BRIGHTNESS = 0.02f
internal const val GESTURE_SEEK_FULL_WIDTH_DIVISOR = 10L
internal const val GESTURE_SEEK_MIN_MS_PER_FULL_WIDTH = 15_000L
internal const val GESTURE_SEEK_MAX_MS_PER_FULL_WIDTH = 600_000L
