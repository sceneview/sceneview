package io.github.sceneview.render

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.filament.Camera
import io.github.sceneview.math.Position
import io.github.sceneview.utils.screenToPlane
import io.github.sceneview.utils.worldToScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScreenToPlaneRenderTest {
    @Test
    fun aShiftedCameraAndAnOffCenterTouchRoundTripInSurfacePixels() {
        val harness = RenderTestHarness(320, 160)
        try {
            harness.runOnMain {
                val view = harness.view
                assertNull(view.screenToPlane(20f, 50f, through = Position()))
                val entity = harness.engine.entityManager.create()
                val camera = harness.engine.createCamera(entity)
                try {
                    view.camera = camera
                    camera.setProjection(55.0, 2.0, 0.05, 50.0, Camera.Fov.VERTICAL)
                    camera.lookAt(3.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)
                    camera.setShift(0.1, -0.15)
                    val centered = checkNotNull(view.screenToPlane(30f, 60f, through = Position()))
                    assertEquals(0f, centered.x, 1e-4f)
                    // Walk past the AR session origin and draw 35 cm in front of the phone.
                    camera.lookAt(-1.0, 0.0, 0.0, -2.0, 0.0, 0.0, 0.0, 1.0, 0.0)
                    assertNull(view.screenToPlane(30f, 60f, through = Position()))
                    val hit = checkNotNull(view.screenToPlane(30f, 60f, through = Position(x = -1.35f)))
                    assertEquals(-1.35f, hit.x, 1e-4f)
                    val pixel = checkNotNull(view.worldToScreen(hit))
                    assertEquals(30f, pixel.x, 0.02f)
                    assertEquals(60f, pixel.y, 0.02f)
                } finally {
                    harness.engine.destroyCameraComponent(entity)
                    harness.engine.entityManager.destroy(entity)
                }
            }
        } finally {
            harness.destroy()
        }
    }
}
