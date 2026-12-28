package io.github.sceneview.node

import com.google.android.filament.Box
import io.github.sceneview.FitMode
import io.github.sceneview.SceneStage
import io.github.sceneview.StageState
import io.github.sceneview.resolveAutoFraming
import io.github.sceneview.resolveStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(instrumentedPackages = ["com.google.android.filament"])
class StaticAutoFramingTest {
    @Test
    fun theDefaultOrbitFramesTheLoadedModelUnlessAnotherDriverOwnsTheCamera() {
        val state = StageState()
        val plan = resolveStage(SceneStage.None, null, null, leavesCamera = true, autoCenterContent = true)
        val engine = FilamentWithoutJni.engine()
        val model = ModelNode(FilamentWithoutJni.modelInstance(engine), autoAnimate = false)
        state.applyPlan(plan)
        assertFalse(state.wantsFraming)
        state.contentChanged(listOf(model))
        assertTrue(state.wantsFraming)
        state.applyPlan(plan) // Recomposition keeps the subject.
        assertTrue(state.plan.framing)
        state.applyPlan(resolveStage(SceneStage.None, null, null, leavesCamera = false, autoCenterContent = true))
        assertFalse(state.wantsFraming)
        state.applyPlan(plan)
        assertTrue(state.wantsFraming)
        state.contentChanged(emptyList())
        assertFalse(state.wantsFraming)
    }

    @Test
    fun `wide static content keeps the historical swept-box framing path`() {
        val product = object : RenderableNode(FilamentWithoutJni.engine(), 100) {
            override var axisAlignedBoundingBox = Box(0f, 0f, 0f, 4f, 0.2f, 0.5f)
        }

        val framing = resolveAutoFraming(listOf(product))

        assertEquals(FitMode.Corners, framing.fitMode)
        assertNull(framing.animationEnvelope)
        // A measured envelope would route maybeFit through directional fitToBounds and change
        // both camera target and distance instead of preserving frameToBounds' swept-box fit.
        assertFalse(framing.includeMeasuredPose)
        assertFalse(framing.fitShape)
    }
}
