package io.github.sceneview

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.google.android.filament.TransformManager
import dev.romainguy.kotlin.math.Float4
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.managers.getWorldTransform
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Transform
import io.github.sceneview.math.centerPosition
import io.github.sceneview.math.copyColumnsInto
import io.github.sceneview.math.halfExtentSize
import io.github.sceneview.math.toTransform
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNodeAfterDestroyTest.Companion.allocateWithoutJni
import io.github.sceneview.node.Node
import io.github.sceneview.node.SplatNode
import io.github.sceneview.node.TextNodeTextureUpdateTest
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.math.sqrt
import io.github.sceneview.collision.Box as CollisionBox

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
        SplatNodeSizeTest.KeptTransforms::class,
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

    /** Where a [point] of the file is drawn: asked of Filament, for the entity that draws the splats. */
    private fun Node.draws(point: Position): Position {
        val transforms = engine.transformManager
        return (transforms.getWorldTransform(transforms.getInstance(sceneEntities[1])) * Float4(point, 1f)).xyz
    }

    private fun assertNear(expected: Position, actual: Position) =
        assertTrue("expected $expected but was $actual", expected.equals(actual, 0.02f))

    // ── The class ─────────────────────────────────────────────────────────────────────────────────

    @Test
    @OptIn(ExperimentalSceneViewApi::class)
    fun aVisibleScanWithItsOwnBudgetKeepsTheSceneAtFullResolution() {
        val parent = Node(engine)
        val large = SplatNode(materialLoader, scan).apply { this.parent = parent }
        val small = SplatNode(materialLoader, cloud(FloatArray(3)))
        val dispatch = SceneFrameDispatch()
        dispatch.planOnly(listOf(parent, small))
        var scale = 1f
        val quality = AdaptiveQuality(null, { scale = it.resolutionScale }, AdaptiveSavings(0.5f))
        fun drag() {
            quality.beforeFrame(true, false, true, 16_666_667L, dispatch)
        }

        drag()
        assertEquals(1f, scale, 0f)
        large.adaptiveDetail = false
        drag()
        assertEquals(0.5f, scale, 0f)
        large.adaptiveDetail = true
        drag()
        assertEquals(1f, scale, 0f)
        parent.isVisible = false
        drag()
        assertEquals(0.5f, scale, 0f)
    }

    @Test
    @OptIn(ExperimentalSceneViewApi::class)
    fun aScanUnderAnOnFrameOverrideKeepsFullResolutionAndTicksOnce() {
        val root = object : Node(engine) {
            override fun onFrame(frameTimeNanos: Long) = super.onFrame(frameTimeNanos)
        }
        val group = Node(engine).apply { parent = root }
        var ticks = 0
        val large = SplatNode(materialLoader, scan).apply {
            parent = group
            onFrame = { ticks++ }
        }
        val roots = listOf(root)
        val dispatch = SceneFrameDispatch()
        var scale = 1f
        val quality = AdaptiveQuality(null, { scale = it.resolutionScale }, AdaptiveSavings(0.5f))

        repeat(2) { dispatch.dispatch(roots, it.toLong()) }
        quality.beforeFrame(true, false, true, 16_666_667L, dispatch)
        assertEquals(2, ticks)
        assertEquals(1, dispatch.buildCount)
        assertEquals(1f, scale, 0f)

        large.parent = null
        dispatch.dispatch(roots, 2L)
        quality.beforeFrame(true, false, true, 16_666_667L, dispatch)
        assertEquals(0.5f, scale, 0f)
    }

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
        assertNear(FLOOR, node.draws(FLOOR))
        // Nor does it start to catch fingers, or to be moved by a SceneView that centers its content.
        assertNull(node.collisionShape)
        assertTrue(computeContentBounds(listOf(node)).isEmpty)
    }

    @Test
    fun `turned and scaled by hand, the scan stays on the chosen point`() {
        val node = SplatNode(materialLoader, scan, scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f))
        for (angle in listOf(0f, 90f, 180f)) {
            node.rotation = Rotation(z = angle)
            assertNear(Position(0f), node.draws(FLOOR))
        }
        assertNear(Position(0f, -1f, 0f), node.draws(TOP))

        node.scale = Scale(2f)
        node.position = Position(5f, 1f, 0f)

        assertNear(Position(5f, 1f, 0f), node.draws(FLOOR))
        assertNear(Position(5f, -3f, 0f), node.draws(TOP))
    }

    @Test
    fun `a mirrored scan stays mirrored about the chosen point`() {
        val node = SplatNode(materialLoader, scan, centerOrigin = Position(0f, -1f, 0f))
        node.scale = Scale(-1f, 1f, 1f)
        node.position = Position(x = 2f)

        assertNear(Scale(-1f, 1f, 1f), node.scale)
        assertNear(Position(x = 2f), node.draws(FLOOR))
        assertNear(Position(x = 1f), node.draws(FLOOR + Position(x = 1f)))
    }

    @Test
    fun `the box of the scan is the subject's, in the file then in the world`() {
        val node = SplatNode(materialLoader, scan, scaleToUnits = 1f, centerOrigin = Position(0f))
        assertNear(Position(0f), node.position)
        assertNear(Position(0f), node.transform.position)
        assertNear(Position(3f, 1f, 0f), node.center)
        assertNear(Position(0.5f, 1f, 0.5f), node.boundingBox.halfExtentSize)

        node.position = Position(x = 5f)
        node.rotation = Rotation(z = 90f)

        assertNear(Position(x = 5f), node.worldBoundingBox.centerPosition)
        assertNear(Position(0.5f, 0.25f, 0.25f), node.worldBoundingBox.halfExtentSize)
    }

    @Test
    fun `a finger and the camera find the subject, not what is lost around it`() {
        val node = SplatNode(materialLoader, scan, scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f))

        val framing = FramingPoints()
        computeContentBounds(listOf(node), framing = framing)
        val points = checkNotNull(framing.complete())
        assertNear(Position(0f, 0.5f, 0f), Position(
            (points.maxOf { it.x } + points.minOf { it.x }) / 2,
            (points.maxOf { it.y } + points.minOf { it.y }) / 2,
            (points.maxOf { it.z } + points.minOf { it.z }) / 2,
        ))
        val touched = node.collider?.getTransformedShape() as CollisionBox
        assertNear(Position(0f, 0.5f, 0f), touched.getCenter().let { Position(it.x, it.y, it.z) })
        assertNear(Position(0.5f, 1f, 0.5f), touched.getSize().let { Position(it.x, it.y, it.z) })

        assertNear(Position(0f, 0.5f, 0f), computeContentBounds(listOf(node)).center)
        assertNear(Position(0.25f, 0.5f, 0.25f), computeContentBounds(listOf(node)).halfExtent)

        node.position = Position(x = 5f)
        node.rotation = Rotation(z = 90f)

        assertNear(Position(4.5f, 0f, 0f), computeContentBounds(listOf(node)).center)
        assertNear(Position(0.5f, 0.25f, 0.25f), computeContentBounds(listOf(node)).halfExtent)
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
    fun `the previous scan follows scene edits without taking the next scan's fit or children`() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val file = File(context.cacheDir, "first.splat")
        file.writeBytes(ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN).apply {
            putFloat(0f).putFloat(0f).putFloat(0f)
            putFloat(1f).putFloat(1f).putFloat(1f)
            putInt(-1).putInt(0x808080ff.toInt())
        }.array())
        var path by mutableStateOf(file.absolutePath)
        val events = mutableListOf<AssetLoadState>()
        val host = HeadlessComposition(this) {
            CompositionLocalProvider(LocalContext provides context) {
                val requested = path
                scope.SplatNode(
                    requested,
                    scaleToUnits = if (requested == file.absolutePath) null else 1f,
                    position = position,
                    rotation = rotation,
                    scale = scale,
                    onState = { events += it },
                ) {
                    assertEquals(file.absolutePath, requested)
                }
            }
        }
        host.settleUntil { events.size == 2 }
        host.frame()
        val first = node
        scale = Scale(2f)
        host.frame()
        assertNear(Scale(2f), first.scale)
        scale = Scale(4f)
        position = Position(x = 3f)
        path = "missing.splat"
        host.frame()
        assertNear(position, first.position)
        assertNear(scale, first.scale)
        host.settleUntil { events.last() is AssetLoadState.Failed }
        rotation = Rotation(y = 30f)
        host.frame()
        assertTrue(events.last() is AssetLoadState.Failed)
        assertSame(first, node)
        assertNear(rotation, first.rotation)
        assertNear(scale, first.scale)
        host.dispose()
    }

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

    @Test
    fun `a twist, which recomposes nothing, turns the scan about the chosen point`() = runTest {
        position = Position(0f, 0f, -2f)
        HeadlessComposition(this) {
            scope.SplatNode(scan, scaleToUnits = 1f, centerOrigin = Position(0f, -1f, 0f), position = position)
        }

        node.rotation = Rotation(y = 90f)

        assertNear(position, node.position)
        assertNear(position, node.draws(FLOOR))
    }

    private val node get() = scope._nodes.single()

    /** Filament's transforms, kept: an entity is its own instance, and stays put until it is moved. */
    @Implements(TransformManager::class)
    class KeptTransforms {
        private val locals = HashMap<Int, Transform>()
        private val parents = HashMap<Int, Int>()
        var childBuffer: IntArray? = null

        @Implementation
        fun getInstance(entity: Int): Int = entity

        @Implementation
        fun create(entity: Int, parent: Int) = setParent(entity, parent)

        @Implementation
        fun setParent(instance: Int, parent: Int) {
            parents[instance] = parent
        }

        @Implementation
        fun getParent(instance: Int): Int = parents[instance] ?: 0

        @Implementation
        fun getChildCount(instance: Int) = parents.values.count { it == instance }

        @Implementation
        fun getChildren(instance: Int, out: IntArray, count: Int): Int {
            childBuffer = out
            val children = parents.filterValues { it == instance }.keys.take(count)
            children.forEachIndexed { index, child -> out[index] = child }
            return children.size
        }

        @Implementation
        fun setTransform(instance: Int, local: FloatArray) {
            locals[instance] = local.toTransform()
        }

        @Implementation
        fun getTransform(instance: Int, out: FloatArray): FloatArray = local(instance).copyColumnsInto(out)

        @Implementation
        fun getWorldTransform(instance: Int, out: FloatArray): FloatArray = world(instance).copyColumnsInto(out)

        private fun local(instance: Int) = locals[instance] ?: Transform()

        private fun world(instance: Int): Transform =
            if (getParent(instance) == 0) local(instance) else world(getParent(instance)) * local(instance)
    }

    private companion object {
        val SUBJECT_MIN = Position(2.5f, 0f, -0.5f)
        val FLOOR = Position(3f, 0f, 0f)
        val TOP = Position(3f, 2f, 0f)
    }
}
