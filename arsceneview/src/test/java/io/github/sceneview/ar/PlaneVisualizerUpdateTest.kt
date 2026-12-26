package io.github.sceneview.ar

import com.google.android.filament.Engine
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Scene
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.TrackingState
import io.github.sceneview.ar.physics.DepthColliderWiringTest
import io.github.sceneview.ar.scene.PlaneRenderer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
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
        PlaneVisualizerUpdateTest.SceneEntities::class,
        PlaneVisualizerUpdateTest.Parameters::class,
    ]
)
class PlaneVisualizerUpdateTest {
    @Test
    fun `a plane with a material appears on its first public update`() = checkMarks(materialFirst = true)

    @Test
    fun `a late material shows the plane without another update`() = checkMarks(materialFirst = false)

    private fun checkMarks(materialFirst: Boolean) {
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
        val entities = Shadow.extract<SceneEntities>(scene).entities
        val parameters = Shadow.extract<Parameters>(material)
        visualizer.setVisible(true)
        if (materialFirst) visualizer.setPlaneMaterial(material)
        visualizer.updatePlane()
        if (!materialFirst) {
            assertTrue(entities.isEmpty())
            visualizer.setPlaneMaterial(material)
        }
        assertEquals(1, entities.size)
        assertTrue(parameters.scalars.getValue(PlaneRenderer.MATERIAL_OPACITY) > 0f)
        assertTrue(parameters.scalars.getValue(PlaneRenderer.MATERIAL_SCAN_PLANE_RADIUS) > 0f)
        assertArrayEquals(floatArrayOf(1f, 0f, 0f), parameters.vectors.getValue("patternU"), 0f)
        assertArrayEquals(floatArrayOf(0f, 0f, 1f), parameters.vectors.getValue("patternV"), 0f)
        visualizer.setVisible(false)
        assertTrue(entities.isEmpty())
        assertEquals(0f, parameters.scalars.getValue(PlaneRenderer.MATERIAL_OPACITY), 0f)
        visualizer.destroy()
    }

    @Implements(Scene::class)
    class SceneEntities {
        val entities = mutableSetOf<Int>()
        @Implementation fun addEntity(entity: Int) { entities += entity }
        @Implementation fun remove(entity: Int) { entities -= entity }
    }

    @Implements(MaterialInstance::class)
    class Parameters {
        val scalars = mutableMapOf<String, Float>()
        val vectors = mutableMapOf<String, FloatArray>()
        @Implementation fun setParameter(name: String, value: Float) { scalars[name] = value }
        @Implementation fun setParameter(name: String, x: Float, y: Float, z: Float) {
            vectors[name] = floatArrayOf(x, y, z)
        }
    }
}
