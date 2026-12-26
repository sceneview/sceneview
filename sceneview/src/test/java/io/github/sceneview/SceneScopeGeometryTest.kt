package io.github.sceneview

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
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
        var position by mutableStateOf(Position())
        val composition = HeadlessComposition(this) {
            scope.CubeNode(size, center, material, position)
        }
        val geometry = (scope._nodes.single() as CubeNode).geometry
        size.x = 6f
        position = Position(y = 1f)
        composition.frame()
        assertEquals(3f, geometry.boundingBox.halfExtent[0], 0f)
        center.z = -4f
        position = Position(y = 2f)
        composition.frame()
        assertEquals(-4f, geometry.boundingBox.center[2], 0f)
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
