package io.github.sceneview

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.View
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.geometries.Cube
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.node.CubeNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNodeAfterDestroyTest.Companion.allocateWithoutJni
import io.github.sceneview.node.TextNodeTextureUpdateTest
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        TextNodeTextureUpdateTest.GpuMaterials::class,
        TextNodeTextureUpdateTest.GpuMaterialInstances::class,
        TextNodeTextureUpdateTest.GpuVertexBuffers::class,
        TextNodeTextureUpdateTest.GpuIndexBuffers::class,
        TextNodeTextureUpdateTest.GpuRenderables::class,
        TextNodeTextureUpdateTest.GpuEntities::class,
    ]
)
class SceneScopeGeometryTest {
    private val engine = FilamentWithoutJni.engine()
    private val scope = SceneScope(
        engine, allocateWithoutJni(ModelLoader::class.java),
        MaterialLoader(engine, RuntimeEnvironment.getApplication()),
        allocateWithoutJni(EnvironmentLoader::class.java), mutableStateListOf()
    )
    private val material = scope.materialLoader.createUnlitColorInstance(android.graphics.Color.RED)

    @Test
    fun `a recomposition sees edits to the same size and center`() = runTest {
        val size = Size(2f)
        val center = Position()
        var revision by mutableStateOf(0)
        var observed = -1
        val composition = HeadlessComposition(this) {
            observed = revision
            scope.CubeNode(size, center, material)
        }
        val geometry = (scope._nodes.single() as CubeNode).geometry
        size.x = 6f
        revision++
        composition.frame()
        assertEquals(1, observed)
        assertEquals(3f, geometry.boundingBox.halfExtent[0], 0f)
        center.z = -4f
        revision++
        composition.frame()
        assertEquals(2, observed)
        assertEquals(-4f, geometry.boundingBox.center[2], 0f)
        composition.dispose()
    }

    @Test
    fun `a directly attached cube leaves the old scene before it is destroyed`() = runTest {
        val collisions = CollisionSystem(View.wrap(1L))
        val first = SceneNodeManager(Scene.wrap(1L), collisions)
        val second = SceneNodeManager(Scene.wrap(2L), collisions)
        var manager by mutableStateOf(first)
        var visible by mutableStateOf(true)
        val removed = mutableListOf<Scene>()
        val composition = HeadlessComposition(this) {
            val current = SceneScope(
                engine, scope.modelLoader, scope.materialLoader, scope.environmentLoader,
                scope._nodes, manager::removeNode
            )
            if (visible) current.CubeNode(materialInstance = material, apply = {
                onRemovedFromScene = { removed += it }
            })
        }
        // With autoCenterContent disabled each new collector adds the current roots directly.
        val cube = scope._nodes.single()
        first.addNode(cube)
        manager = second
        composition.frame()
        assertSame(cube, scope._nodes.single())
        second.addNode(cube)
        assertEquals(listOf(first.scene), removed)
        assertFalse(cube.isDestroyed)
        engine.destroyScene(first.scene)
        visible = false
        composition.frame()
        assertEquals(listOf(first.scene, second.scene), removed)
        assertTrue(cube.isDestroyed)
        composition.dispose()
    }

    @Test
    fun `a replacement mesh accepts the original material after a null binding`() = runTest {
        FilamentWithoutJni.installFallbackMaterial(scope.materialLoader)
        var cube by mutableStateOf(Cube.Builder().build(engine))
        var binding by mutableStateOf<MaterialInstance?>(material)
        val composition = HeadlessComposition(this) {
            scope.MeshNode(RenderableManager.PrimitiveType.TRIANGLES, cube.vertexBuffer, cube.indexBuffer,
                materialInstance = binding)
        }
        binding = null
        cube = Cube.Builder().build(engine)
        composition.frame()
        binding = material
        composition.frame()
        val mesh = scope._nodes.single()
        val rendered = TextNodeTextureUpdateTest.Gpu.renderables.getValue(mesh.entity)
        assertEquals(material.nativeObject, rendered.materials[0])
        composition.dispose()
    }
}
