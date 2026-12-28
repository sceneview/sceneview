package io.github.sceneview.node

import com.google.android.filament.Box
import io.github.sceneview.FitMode
import io.github.sceneview.SceneStage
import io.github.sceneview.SplatNodeSizeTest
import io.github.sceneview.StageState
import io.github.sceneview.math.Scale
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
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [SplatNodeSizeTest.KeptTransforms::class],
)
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
    fun aFloorAGroupOrAnotherModelKeepsTheOriginalOrbit() {
        val state = StageState()
        val engine = FilamentWithoutJni.engine()
        val model = ModelNode(FilamentWithoutJni.modelInstance(engine), autoAnimate = false)
        val floor = object : RenderableNode(engine, 2) {
            override var axisAlignedBoundingBox = Box(0f, 0f, 0f, 2f, 0f, 2f)
        }
        val light = LightNode(engine, 3)
        state.applyPlan(resolveStage(SceneStage.None, null, null, true, autoCenterContent = true))
        state.contentChanged(listOf(model, light))
        assertTrue(state.wantsFraming)
        state.contentChanged(listOf(model, floor))
        assertFalse(state.wantsFraming)
        state.contentChanged(listOf(floor, light, model))
        assertFalse(state.wantsFraming)
        state.contentChanged(listOf(model, ModelNode(FilamentWithoutJni.modelInstance(engine), false)))
        assertFalse(state.wantsFraming)
        val group = Node(engine, 4)
        floor.parent = group
        state.contentChanged(listOf(group, model))
        assertFalse(state.wantsFraming)
        floor.parent = model
        state.contentChanged(listOf(model))
        assertFalse(state.wantsFraming)
        state.applyPlan(resolveStage(SceneStage.Studio, null, null, true))
        assertTrue(state.wantsFraming)
    }

    @Test
    fun scaleToUnitsKeepsTheOriginalOrbitEvenWhenTheFileAlreadyHasThatSize() {
        val state = StageState()
        val model = ModelNode(
            FilamentWithoutJni.modelInstance(FilamentWithoutJni.engine()),
            autoAnimate = false, scaleToUnits = 1f,
        )
        model.scale = Scale(1f)
        state.applyPlan(resolveStage(SceneStage.None, null, null, true, autoCenterContent = true))
        state.contentChanged(listOf(model))
        assertFalse(state.wantsFraming)
    }

    @Test
    fun anEntranceScaleBelongsToTheAppEvenAfterItReachesOne() {
        val state = StageState()
        val plan = resolveStage(SceneStage.None, null, null, true, autoCenterContent = true)
        val engine = FilamentWithoutJni.engine()
        val model = ModelNode(FilamentWithoutJni.modelInstance(engine), autoAnimate = false)
        model.scale = Scale(0.2f)
        state.applyPlan(plan)
        state.contentChanged(listOf(model))
        for (frame in 0..40) {
            model.scale = Scale(0.2f + frame / 50f)
            state.applyPlan(plan)
            assertFalse("camera moved on frame $frame", state.wantsFraming)
        }
        state.contentChanged(listOf(model, LightNode(engine, 3)))
        assertFalse("a light arriving after the animation must not reframe it", state.wantsFraming)
        state.contentChanged(listOf(ModelNode(FilamentWithoutJni.modelInstance(engine), false)))
        assertTrue("a new, unscaled subject gets its own fit", state.wantsFraming)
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
