package io.github.sceneview.demo.demos

import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.demos.FramingMode.Ease
import io.github.sceneview.demo.demos.FramingMode.Snap
import org.junit.Assert.assertEquals
import org.junit.Test

class FramingStateTest {
    private val wide = IntSize(914, 411)
    private val tall = IntSize(411, 914)
    private val initial = FramingState(wide, wide, 80.dp, 24.dp)

    @Test
    fun windowThenMeasurementSnapsBothFits() {
        val configured = framingMode(initial, tall, wide, 80.dp, 24.dp)
        assertEquals(Snap, configured.mode)
        val measured = framingMode(configured.nextFrame(), tall, tall, 80.dp, 24.dp)
        assertEquals(Snap, measured.mode)
    }

    @Test
    fun measurementThenWindowSnapsBothFitsEvenWithHomeTabs() {
        val viewport = IntSize(411, 760)
        val measured = framingMode(initial, wide, viewport, 80.dp, 24.dp)
        assertEquals(Snap, measured.mode)
        assertEquals(Snap, framingMode(measured, tall, viewport, 80.dp, 24.dp).mode)
    }

    @Test
    fun landscapeMeasurementCanLeadTheWindowWithSidePadding() {
        val home = FramingState(tall, IntSize(411, 760), 80.dp, 24.dp)
        val viewport = IntSize(866, 411)
        val measured = framingMode(home, tall, viewport, 80.dp, 24.dp)
        assertEquals(Snap, measured.mode)
        assertEquals(Snap, framingMode(measured, wide, viewport, 80.dp, 24.dp).mode)
    }

    @Test
    fun sheetHeightAloneEasesEvenWhenItChangesTheAspectFromPortraitToLandscape() {
        val home = FramingState(tall, tall, 80.dp, 24.dp)
        assertEquals(Ease, framingMode(home, tall, IntSize(411, 400), 80.dp, 24.dp).mode)
    }

    @Test
    fun windowWithoutMeasurementExpiresEvenWithoutRecomposition() {
        var state = framingMode(initial, tall, wide, 80.dp, 24.dp)
        assertEquals(Snap, state.mode)
        repeat(10) { state = state.nextFrame() }
        assertEquals(Ease, framingMode(state, tall, tall, 80.dp, 24.dp).mode)
    }

    @Test
    fun lateInsetsSnapIndependentlyWithoutExtendingTheDeadline() {
        var state = framingMode(initial, tall, tall, 80.dp, 24.dp)
        state = framingMode(state.nextFrame(), tall, tall, 88.dp, 24.dp)
        assertEquals(Snap, state.mode)
        state = framingMode(state.nextFrame(), tall, tall, 88.dp, 32.dp)
        assertEquals(Snap, state.mode)
        assertEquals(Ease, framingMode(state.nextFrame(), tall, IntSize(411, 760), 88.dp, 32.dp).mode)
    }

    @Test
    fun unchangedCompositionsNeitherSnapSheetCoverNorConsumeFrames() {
        var state = framingMode(initial, tall, wide, 80.dp, 24.dp)
        repeat(5) {
            state = framingMode(state, tall, wide, 80.dp, 24.dp)
            assertEquals(Ease, state.mode)
        }
        assertEquals(Snap, framingMode(state, tall, tall, 80.dp, 24.dp).mode)
    }
}
