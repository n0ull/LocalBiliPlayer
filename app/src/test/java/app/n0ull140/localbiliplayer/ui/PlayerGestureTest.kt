package app.n0ull140.localbiliplayer.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerGestureTest {

    @Test
    fun singleTapFiresOnlyAfterDoubleTapTimeout() {
        val harness = Harness()
        harness.machine.onPointerDown(xPx = 500f, yPx = 300f, widthPx = 1_000f, heightPx = 600f)
        harness.machine.onPointerUp()

        assertTrue(harness.intents.isEmpty())
        harness.fireTimeout()
        assertEquals(listOf(PlayerGestureIntent.Tap), harness.intents)
    }

    @Test
    fun doubleTapUsesSecondDownSideAndSuppressesSingleTap() {
        val harness = Harness()
        harness.tap(200f, 300f)
        harness.tap(800f, 300f)

        assertEquals(listOf(PlayerGestureIntent.DoubleTap(GestureSide.Right)), harness.intents)
        assertTrue(harness.timeoutCanceled)
        harness.fireTimeout()
        assertEquals(listOf(PlayerGestureIntent.DoubleTap(GestureSide.Right)), harness.intents)
    }

    @Test
    fun secondGesturePastSlopCancelsPendingTapAndStartsDragFromSecondDown() {
        val harness = Harness()
        harness.tap(500f, 300f)
        harness.down(800f, 300f)
        harness.move(900f, 300f)

        assertEquals(listOf(PlayerGestureIntent.DragStarted(GestureDragKind.Seek)), harness.intents)
        harness.fireTimeout()
        assertEquals(listOf(PlayerGestureIntent.DragStarted(GestureDragKind.Seek)), harness.intents)

        harness.move(950f, 300f)
        harness.up()
        assertEquals(
            listOf(
                PlayerGestureIntent.DragStarted(GestureDragKind.Seek),
                PlayerGestureIntent.DragDelta(0.15f),
                PlayerGestureIntent.DragEnded,
            ),
            harness.intents,
        )
    }

    @Test
    fun verticalDragUsesDownSideForBrightnessAndVolume() {
        val brightness = Harness()
        brightness.down(200f, 300f)
        brightness.move(200f, 100f)
        assertEquals(listOf(PlayerGestureIntent.DragStarted(GestureDragKind.Brightness)), brightness.intents)
        brightness.up()
        assertEquals(PlayerGestureIntent.DragEnded, brightness.intents.last())

        val volume = Harness()
        volume.down(800f, 300f)
        volume.move(800f, 100f)
        assertEquals(listOf(PlayerGestureIntent.DragStarted(GestureDragKind.Volume)), volume.intents)
    }

    @Test
    fun diagonalTieChoosesHorizontalAndDragDeltaIsCumulative() {
        val harness = Harness()
        harness.down(500f, 300f)
        harness.move(550f, 350f)
        assertEquals(listOf(PlayerGestureIntent.DragStarted(GestureDragKind.Seek)), harness.intents)

        harness.move(700f, 350f)
        harness.move(700f, 350f)
        assertEquals(
            listOf(
                PlayerGestureIntent.DragStarted(GestureDragKind.Seek),
                PlayerGestureIntent.DragDelta(0.2f),
                PlayerGestureIntent.DragDelta(0.2f),
            ),
            harness.intents,
        )
    }

    @Test
    fun secondPointerCancelsPendingTapAndActiveDrag() {
        val pendingTap = Harness()
        pendingTap.tap(500f, 300f)
        pendingTap.machine.onPointerCancelled()
        pendingTap.fireTimeout()
        assertTrue(pendingTap.intents.isEmpty())

        val dragging = Harness()
        dragging.down(500f, 300f)
        dragging.move(700f, 300f)
        dragging.machine.onPointerCancelled()
        assertEquals(
            listOf(
                PlayerGestureIntent.DragStarted(GestureDragKind.Seek),
                PlayerGestureIntent.DragCancelled,
            ),
            dragging.intents,
        )
    }

    @Test
    fun cancelClearsPendingTapWithoutEmitting() {
        val harness = Harness()
        harness.tap(500f, 300f)
        harness.machine.cancel()
        harness.fireTimeout()
        assertTrue(harness.intents.isEmpty())
    }

    @Test
    fun dragEndsAndAcceptsANewTap() {
        val harness = Harness()
        harness.down(500f, 300f)
        harness.move(700f, 300f)
        harness.up()
        assertEquals(
            listOf(
                PlayerGestureIntent.DragStarted(GestureDragKind.Seek),
                PlayerGestureIntent.DragEnded,
            ),
            harness.intents,
        )

        harness.tap(500f, 300f)
        harness.fireTimeout()
        assertEquals(PlayerGestureIntent.Tap, harness.intents.last())
    }

    @Test
    fun axisResolutionUsesEuclideanSlopAndHorizontalTieBreak() {
        assertNull(resolveGestureAxis(10f, 10f, 24f))
        assertEquals(GestureAxis.Horizontal, resolveGestureAxis(30f, 10f, 24f))
        assertEquals(GestureAxis.Vertical, resolveGestureAxis(10f, 30f, 24f))
        assertEquals(GestureAxis.Horizontal, resolveGestureAxis(30f, 30f, 24f))
        assertNull(resolveGestureAxis(Float.NaN, 30f, 24f))
    }

    @Test
    fun sideResolutionPutsExactHalfOnRight() {
        assertEquals(GestureSide.Left, resolveGestureSide(0f, 1_000f))
        assertEquals(GestureSide.Left, resolveGestureSide(499f, 1_000f))
        assertEquals(GestureSide.Right, resolveGestureSide(500f, 1_000f))
        assertEquals(GestureSide.Right, resolveGestureSide(1_000f, 1_000f))
    }

    @Test
    fun seekRateScalesWithDurationAndStaysBounded() {
        assertEquals(15_000L, resolveSeekRateMsPerFullWidth(0L))
        assertEquals(15_000L, resolveSeekRateMsPerFullWidth(120_000L))
        assertEquals(60_000L, resolveSeekRateMsPerFullWidth(600_000L))
        assertEquals(360_000L, resolveSeekRateMsPerFullWidth(3_600_000L))
        assertEquals(600_000L, resolveSeekRateMsPerFullWidth(7_200_000L))
    }

    @Test
    fun seekTargetUsesSignedFractionAndClampsToDuration() {
        assertEquals(130_000L, resolveSeekTargetMs(anchorMs = 100_000L, deltaFraction = 0.5f, durationMs = 600_000L))
        assertEquals(70_000L, resolveSeekTargetMs(anchorMs = 100_000L, deltaFraction = -0.5f, durationMs = 600_000L))
        assertEquals(0L, resolveSeekTargetMs(anchorMs = 5_000L, deltaFraction = -1f, durationMs = 600_000L))
        assertEquals(600_000L, resolveSeekTargetMs(anchorMs = 590_000L, deltaFraction = 1f, durationMs = 600_000L))
        assertEquals(100_000L, resolveSeekTargetMs(anchorMs = 100_000L, deltaFraction = Float.NaN, durationMs = 600_000L))
    }

    @Test
    fun deviceTargetClampsToChannelBounds() {
        assertEquals(0.7f, resolveDeviceTargetFraction(0.5f, 0.2f), 0.0001f)
        assertEquals(1f, resolveDeviceTargetFraction(0.9f, 0.5f), 0.0001f)
        assertEquals(0f, resolveDeviceTargetFraction(0.1f, -0.5f), 0.0001f)
        assertEquals(GESTURE_MIN_BRIGHTNESS, resolveDeviceTargetFraction(0.01f, -0.5f, GESTURE_MIN_BRIGHTNESS), 0.0001f)
        assertEquals(0.5f, resolveDeviceTargetFraction(0.5f, Float.NaN), 0.0001f)
    }

    private class Harness {
        val intents = mutableListOf<PlayerGestureIntent>()
        private var pendingAction: (() -> Unit)? = null
        var timeoutCanceled = false
            private set

        val machine =
            PlayerGestureMachine(
                touchSlopPx = 24f,
                doubleTapTimeoutMs = 300L,
                scheduleTimeout = { _, action ->
                    pendingAction = action
                    timeoutCanceled = false
                    val cancel: () -> Unit = {
                        timeoutCanceled = true
                        pendingAction = null
                    }
                    cancel
                },
                emit = { intents += it },
            )

        fun down(
            x: Float,
            y: Float,
        ) {
            machine.onPointerDown(xPx = x, yPx = y, widthPx = 1_000f, heightPx = 600f)
        }

        fun move(
            x: Float,
            y: Float,
        ) {
            machine.onPointerMove(xPx = x, yPx = y)
        }

        fun up() {
            machine.onPointerUp()
        }

        fun tap(
            x: Float,
            y: Float,
        ) {
            down(x, y)
            up()
        }

        fun fireTimeout() {
            val action = pendingAction ?: return
            pendingAction = null
            action()
        }
    }
}
