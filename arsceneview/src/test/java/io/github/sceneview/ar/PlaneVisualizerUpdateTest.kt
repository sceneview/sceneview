package io.github.sceneview.ar

import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.physics.DepthColliderWiringTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.nio.FloatBuffer

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34], instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SessionDependencyShadows.EngineHandles::class,
        SessionDependencyShadows.EntityHandles::class,
        DepthColliderWiringTest.VertexBuffers::class,
        DepthColliderWiringTest.IndexBuffers::class,
        DepthColliderWiringTest.Renderables::class,
    ]
)
class PlaneVisualizerUpdateTest {
    @Test
    fun `an app can show a plane using only public updates`() {
        val engine = Engine::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType, Engine.Config::class.java)
            .apply { isAccessible = true }.newInstance(1L, null)
        val scene = Scene::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(1L)
        val material = MaterialInstance::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(1L)
        val plane = object : Plane() {
            override fun getTrackingState() = TrackingState.TRACKING
            override fun getSubsumedBy(): Plane? = null
            override fun getType() = Type.HORIZONTAL_UPWARD_FACING
            override fun getCenterPose(): Pose = Pose.IDENTITY
            override fun getPolygon(): FloatBuffer = FloatBuffer.wrap(floatArrayOf(0f, 0f, 0f, 1f, 1f, 0f))
        }
        val visualizer = PlaneVisualizer(engine, scene, plane)
        visualizer.setPlaneMaterial(material)
        visualizer.setVisible(true)
        visualizer.updatePlane()
        assertTrue(ReflectionHelpers.getField<Float>(visualizer, "pushedOpacity") > 0f)
        assertTrue(ReflectionHelpers.getField<Float>(visualizer, "pushedRadius") > 0f)
        visualizer.setVisible(false)
        assertEquals(0f, ReflectionHelpers.getField<Float>(visualizer, "pushedOpacity"), 0f)
    }
}
