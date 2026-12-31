package io.github.sceneview.demo.common.placement

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The placement flow's decisions, as pure functions: the emulator has no camera, so it never runs
 * an ARCore session ([#2754](https://github.com/sceneview/sceneview/issues/2754)). The placement
 * itself is the SDK's, tested by `AutoPlacementStateTest` in `arsceneview`.
 */
class PlacementFlowTest {

    // ---------------------------------------------------------------- back ladder

    @Test
    fun `back out of the camera returns to the chooser, not out of the demo`() {
        assertEquals(
            PlacementBackAction.RETURN_TO_CHOOSER,
            placementBackAction(PlacementFlowPhase.PLACING),
        )
    }

    @Test
    fun `back out of a View in AR handoff returns to the viewer, not to an unseen chooser`() {
        assertEquals(
            PlacementBackAction.LEAVE_DEMO,
            placementBackAction(PlacementFlowPhase.PLACING, handoff = true),
        )
    }

    @Test
    fun `back on the chooser leaves the demo, because it is the flow's ground floor`() {
        assertEquals(
            PlacementBackAction.LEAVE_DEMO,
            placementBackAction(PlacementFlowPhase.CHOOSING),
        )
    }

    // ------------------------------------------------------------------- the CTA gate

    @Test
    fun `the CTA waits while ARCore availability is still resolving`() {
        assertEquals(
            PlacementCtaState.CHECKING,
            placementCtaState(arSupported = null, hasArmedModel = true),
        )
    }

    @Test
    fun `an unsupported device is told that, not told to pick a model`() {
        // Precedence matters: "pick a model first" on a device that can never open the
        // camera sends the user to fix the wrong thing.
        assertEquals(
            PlacementCtaState.AR_UNSUPPORTED,
            placementCtaState(arSupported = false, hasArmedModel = false),
        )
        assertEquals(
            PlacementCtaState.AR_UNSUPPORTED,
            placementCtaState(arSupported = false, hasArmedModel = true),
        )
    }

    @Test
    fun `an empty catalogue refuses rather than entering AR with nothing armed`() {
        assertEquals(
            PlacementCtaState.NO_MODEL,
            placementCtaState(arSupported = true, hasArmedModel = false),
        )
    }

    @Test
    fun `a supported device with a model armed is the only way in`() {
        assertEquals(
            PlacementCtaState.READY,
            placementCtaState(arSupported = true, hasArmedModel = true),
        )
    }
}
