package io.github.sceneview

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.romainguy.kotlin.math.Float4
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNodeAfterDestroyTest.Companion.allocateWithoutJni
import io.github.sceneview.node.Node
import io.github.sceneview.node.SplatNode
import io.github.sceneview.node.TextNodeTextureUpdateTest
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Random
import kotlin.math.sqrt

/** `scaleToUnits` and `centerOrigin` of a splat scan: the class, then the [SceneScope] composable. */
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        TextNodeTextureUpdateTest.GpuTextures::class,
        TextNodeTextureUpdateTest.GpuMaterials::class,
        TextNodeTextureUpdateTest.GpuMaterialInstances::class,
        TextNodeTextureUpdateTest.GpuSamplers::class,
        TextNodeTextureUpdateTest.GpuVertexBuffers::class,
        TextNodeTextureUpdateTest.GpuIndexBuffers::class,
        TextNodeTextureUpdateTest.GpuRenderables::class,
        TextNodeTextureUpdateTest.GpuEntities::class,
        SceneScopeTransformTest.IdentityTransforms::class,
    ],
)
class SplatNodeSizeTest {

    private val engine = FilamentWithoutJni.engine()
    private val materialLoader = MaterialLoader(engine, RuntimeEnvironment.getApplication())
    private val scan = phoneScan()

    private val scope = SceneScope(
        engine = engine,
        modelLoader = allocateWithoutJni(ModelLoader::class.java),
        materialLoader = materialLoader,
        environmentLoader = allocateWithoutJni(EnvironmentLoader::class.java),
        _nodes = mutableStateListOf(),
    )
    private var position by mutableStateOf(Position(0f))
    private var rotation by mutableStateOf(Rotation(0f))
    private var scale by mutableStateOf(Scale(1f))

    /**
     * What a phone hands over: a subject of 1 × 2 × 1 m that stands at x = 3, and six splats in a
     * thousand lost under its floor or up to 30 m around it.
     */
    private fun phoneScan(): SplatCloud {
        val random = Random(1)
        val count = 30_000
        val positions = FloatArray(count * 3)
        for (i in 0 until count) {
            val splat = when {
                i % 1000 < 3 -> Position(3f + random.nextFloat(), -1f - 5f * random.nextFloat(), random.nextFloat())
                i % 1000 < 6 -> {
                    val way = FloatArray(3) { random.nextGaussian().toFloat() }
                    val far = (5f + 25f * random.nextFloat()) / sqrt(way.sumOf { (it * it).toDouble() }).toFloat()
                    Position(way[0], way[1], way[2]) * far
                }
                else -> SUBJECT_MIN + Position(random.nextFloat(), 2f * random.nextFloat(), random.nextFloat())
            }
            positions[i * 3] = splat.x
            positions[i * 3 + 1] = splat.y
            positions[i * 3 + 2] = splat.z
        }
        return cloud(positions)
    }

    private fun cloud(positions: FloatArray) = (positions.size / 3).let { count ->
        SplatCloud(
            count = count,
            positions = positions,
            scales = FloatArray(count * 3) { 0.01f },
            rotations = FloatArray(count * 4) { if (it % 4 == 3) 1f else 0f },
            colors = FloatArray(count * 3) { 0.5f },
            opacities = FloatArray(count) { 1f },
        )
    }

    /** Where the node draws a [point] of the file. */
    private fun Node.draws(point: Position): Position = (transform * Float4(point, 1f)).let { Position(it.x, it.y, it.z) }

    private fun assertNear(expected: Position, actual: Position) =
        assertTrue("expected $expected but was $actual", expected.equals(actual, 0.02f))

    // ── The class ─────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `scaleToUnits is the size of the subject, whatever is lost around it`() {
        assertEquals(0.5f, SplatNode(materialLoader, scan, scaleToUnits = 1f).scale.x, 0.01f)
        assertEquals(0.15f, SplatNode(materialLoader, scan, scaleToUnits = 0.3f).scale.y, 0.003f)
    }

    @Test
    fun `centerOrigin stands the subject on the node origin, whatever is lost under it`() {
        val standing = SplatNode(materialLoader, scan, scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f))
        assertNear(Position(0f), standing.draws(FLOOR))
        assertNear(Position(0f, 1f, 0f), standing.draws(TOP))

        val centered = SplatNode(materialLoader, scan, centerOrigin = Position(0f))
        assertNear(Position(0f, -1f, 0f), centered.draws(FLOOR))
    }

    @Test
    fun `a scan keeps its own size and origin when nothing is asked`() {
        val node = SplatNode(materialLoader, scan)
        assertNear(Scale(1f), node.scale)
        assertNear(Position(0f), node.position)
    }

    @Test
    fun `a cloud of a few splats counts them all, with their thickness`() {
        val two = cloud(floatArrayOf(0f, 0f, 0f, 0f, 3.94f, 0f))
        val node = SplatNode(materialLoader, two, scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f))
        assertEquals(0.25f, node.scale.y, 1e-4f)
        assertNear(Position(0f), node.draws(Position(0f, -0.03f, 0f)))
    }

    // ── The composable ────────────────────────────────────────────────────────────────────────────

    @Test
    fun `scale is ignored when scaleToUnits is set, as for a model`() = runTest {
        scale = Scale(3f)
        val composition = HeadlessComposition(this) {
            scope.SplatNode(scan, scaleToUnits = 1f, position = position, scale = scale)
        }
        assertEquals(0.5f, node.scale.x, 0.01f)

        scale = Scale(5f)
        position = Position(1f)
        composition.frame()

        assertEquals("the recomposition reached the node", 1f, node.position.x, 1e-4f)
        assertEquals(0.5f, node.scale.x, 0.01f)
    }

    @Test
    fun `the subject stands where position says, at any scale`() = runTest {
        position = Position(0f, 0f, -2f)
        val composition = HeadlessComposition(this) {
            scope.SplatNode(scan, centerOrigin = Position(0f, -1f, 0f), position = position, scale = scale)
        }
        assertNear(position, node.draws(FLOOR))

        position = Position(1f, 0.5f, -3f)
        scale = Scale(0.1f)
        composition.frame()

        assertNear(position, node.draws(FLOOR))
        assertNear(position + Position(y = 0.2f), node.draws(TOP))
    }

    @Test
    fun `a scan stored Y down stands on its origin once turned over`() = runTest {
        rotation = Rotation(x = 180f)
        val composition = HeadlessComposition(this) {
            // The bottom of what is shown is the top of the file.
            scope.SplatNode(scan, scaleToUnits = 1f, centerOrigin = Position(0f, 1f, 0f), rotation = rotation)
        }
        assertNear(Position(0f), node.draws(TOP))
        assertNear(Position(0f, 1f, 0f), node.draws(FLOOR))

        rotation = Rotation(x = 180f, y = 90f)
        composition.frame()

        assertNear(Position(0f), node.draws(TOP))
    }

    private val node get() = scope._nodes.single()

    private companion object {
        val SUBJECT_MIN = Position(2.5f, 0f, -0.5f)
        val FLOOR = Position(3f, 0f, 0f)
        val TOP = Position(3f, 2f, 0f)
    }
}
