package io.github.sceneview

import android.graphics.Bitmap
import android.media.MediaPlayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.PausableComposition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.google.android.filament.Engine
import com.google.android.filament.IndexBuffer
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.VertexBuffer
import com.google.android.filament.View
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.geometries.Cube
import io.github.sceneview.geometries.Geometry
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.material.materialOrNull
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Position2
import io.github.sceneview.math.Scale
import io.github.sceneview.math.Size
import io.github.sceneview.math.colorOf
import io.github.sceneview.math.toLinearSpace
import io.github.sceneview.node.CubeNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.GeometryNode
import io.github.sceneview.node.ImageNode
import io.github.sceneview.node.ModelNodeAfterDestroyTest.Companion.allocateWithoutJni
import io.github.sceneview.node.NodeMaterialTest
import io.github.sceneview.node.SphereNode
import io.github.sceneview.node.TextNode
import io.github.sceneview.node.TorusNode
import io.github.sceneview.node.TextNodeTextureUpdateTest
import io.github.sceneview.node.VideoNode
import io.github.sceneview.testing.HeadlessComposition
import io.github.sceneview.testing.NoNodes
import io.github.sceneview.testing.ShadowFilamentEngine
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.shadow.api.Shadow

@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SceneScopeGeometryTest.RecordingEngine::class,
        SceneScopeTransformTest.IdentityTransforms::class,
        TextNodeTextureUpdateTest.GpuTextures::class,
        TextNodeTextureUpdateTest.GpuUploads::class,
        TextNodeTextureUpdateTest.GpuSamplers::class,
        TextNodeTextureUpdateTest.GpuMaterials::class,
        TextNodeTextureUpdateTest.GpuMaterialInstances::class,
        TextNodeTextureUpdateTest.GpuVertexBuffers::class,
        TextNodeTextureUpdateTest.GpuIndexBuffers::class,
        TextNodeTextureUpdateTest.GpuRenderables::class,
        TextNodeTextureUpdateTest.GpuEntities::class,
        NodeMaterialTest.Streams::class,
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
    private val released = Shadow.extract<RecordingEngine>(engine).released

    @Implements(Engine::class)
    class RecordingEngine : ShadowFilamentEngine() {
        val released = mutableListOf<Any>()
        val stillBound = mutableListOf<Long>()

        @Implementation fun destroyVertexBuffer(buffer: VertexBuffer) { released += buffer }
        @Implementation fun destroyIndexBuffer(buffer: IndexBuffer) { released += buffer }
        @Implementation fun destroyMaterialInstance(instance: MaterialInstance) {
            released += instance
            if (TextNodeTextureUpdateTest.Gpu.renderables.values.any { instance.nativeObject in it.materials.values }) {
                stillBound += instance.nativeObject
            }
        }
    }

    @Test
    fun `round shapes adapt by default and a single explicit count locks the grid`() = runTest {
        var slices by mutableStateOf(0)
        var radius by mutableStateOf(1f)
        val composition = HeadlessComposition(this) {
            scope.SphereNode(radius = radius, slices = slices, color = Color.Red)
            scope.CylinderNode(materialInstance = material)
            scope.ConeNode(materialInstance = material)
            scope.TorusNode(materialInstance = material)
            scope.TorusNode(majorSegments = 8, materialInstance = material)
        }
        val nodes = scope._nodes.map { it as GeometryNode }
        assertTrue(nodes.take(4).all { it.adaptiveDetail })
        val torus = nodes.last() as TorusNode
        assertFalse(torus.adaptiveDetail)
        assertEquals(8, torus.geometry.majorSegments)
        assertEquals(16, torus.geometry.minorSegments)
        val sphere = nodes.first() as SphereNode
        assertEquals(25 * 13, sphere.geometry.vertices.size)
        sphere.updateGeometry(stacks = 32, slices = 64)
        radius = 2f
        composition.frame()
        assertEquals(64, sphere.geometry.slices)
        slices = 8
        composition.frame()
        assertSame(sphere, scope._nodes.first())
        assertFalse(sphere.adaptiveDetail)
        assertEquals(8, sphere.geometry.slices)
        assertEquals(24, sphere.geometry.stacks)
        slices = 0
        composition.frame()
        assertTrue(sphere.adaptiveDetail)
        assertEquals(24, sphere.geometry.slices)
        assertEquals(12, sphere.geometry.stacks)
        composition.dispose()
    }

    @Test
    fun `bare and unspecified spheres share the fallback gray but only explicit null is flat`() = runTest {
        FilamentWithoutJni.installFallbackMaterial(scope.materialLoader)
        var tint by mutableStateOf(Color.Unspecified)
        val composition = HeadlessComposition(this) {
            scope.SphereNode()
            scope.SphereNode(color = tint)
            scope.SphereNode(materialInstance = null)
        }
        val (bare, dynamic, flat) = scope._nodes.map { it as GeometryNode }
        val gray = bare.materialInstance
        val gpu = TextNodeTextureUpdateTest.Gpu
        assertEquals(0f, gpu.finish[gray.nativeObject to "metallic"])
        val actual = gpu.colors.getValue(gray.nativeObject).toLinearSpace()
        assertEquals(0.8f, actual.r, 1e-5f)
        assertEquals(actual.r, actual.g)
        assertEquals(actual.r, actual.b)
        assertEquals(1f, actual.a)
        assertEquals(engine.fallbackMaterialInstance().nativeObject, flat.materialInstance.nativeObject)
        fun checkGray() {
            assertSame(gray.materialOrNull, dynamic.materialInstance.materialOrNull)
            assertEquals(gpu.colors[gray.nativeObject], gpu.colors[dynamic.materialInstance.nativeObject])
        }
        checkGray()
        tint = Color.Transparent
        composition.frame()
        assertTrue(gray.materialOrNull !== dynamic.materialInstance.materialOrNull)
        // A wide-gamut swatch can carry alpha closer to 1 than the nearest 8-bit value.
        tint = Color(1f, 0f, 0f, 0.999f, ColorSpaces.DisplayP3)
        composition.frame()
        assertEquals(tint.alpha, gpu.colors.getValue(dynamic.materialInstance.nativeObject).a)
        tint = Color.Unspecified
        composition.frame()
        checkGray()
        composition.dispose()
        assertEquals(4, released.filterIsInstance<MaterialInstance>().size)
    }

    @Test
    fun `a colored mesh follows the normals in the buffers through edits and replacements`() = runTest {
        val flat = listOf(Position(), Position(x = 1f), Position(y = 1f)).map { Geometry.Vertex(it) }
        val smooth = flat.map { it.copy(normal = Direction(z = 1f)) }
        var vertices by mutableStateOf(flat)
        var replacement by mutableStateOf<Geometry?>(null)
        var tint by mutableStateOf(Color.Red)
        val composition = HeadlessComposition(this) {
            val mesh = scope.rememberGeometry(vertices, listOf(0, 1, 2))
            scope.GeometryNode(replacement ?: mesh, tint)
        }
        val node = scope._nodes.single() as GeometryNode
        val first = node.materialInstance
        assertSame(material.materialOrNull, first.materialOrNull)
        vertices = smooth
        composition.frame()
        val lit = node.materialInstance
        val litShader = lit.materialOrNull
        assertEquals(0f, TextNodeTextureUpdateTest.Gpu.finish[lit.nativeObject to "metallic"])
        assertFalse(scope.materialLoader.tracks(first))
        tint = Color.Blue
        composition.frame()
        assertEquals(lit.nativeObject, node.materialInstance.nativeObject)

        replacement = Geometry.Builder().vertices(flat).indices(listOf(0, 1, 2)).build(engine)
        composition.frame()
        assertSame(material.materialOrNull, node.materialInstance.materialOrNull)
        assertFalse(scope.materialLoader.tracks(lit))
        node.updateGeometry(vertices = smooth)
        assertSame(litShader, node.materialInstance.materialOrNull)
        assertSame(node, scope._nodes.single())
        composition.dispose()
        assertEquals(4, released.filterIsInstance<MaterialInstance>().size)
        assertTrue(Shadow.extract<RecordingEngine>(engine).stillBound.isEmpty())
    }

    @Test
    fun `a pending upload changes lighting only when its normals reach both nodes`() = runTest {
        val vertices = listOf(Position(), Position(x = 1f), Position(y = 1f)).map { Geometry.Vertex(it) }
        val mesh = Geometry.Builder().vertices(vertices).indices(listOf(0, 1, 2)).build(engine)
        var showSecond by mutableStateOf(false)
        val composition = HeadlessComposition(this) {
            scope.GeometryNode(mesh)
            if (showSecond) scope.GeometryNode(mesh, color = Color.Red)
        }
        // Only positions are in flight. A rebuild that adds normals must wait for them.
        mesh.setVertices(engine, vertices.reversed())
        val gpu = TextNodeTextureUpdateTest.Gpu
        val release = gpu.vertexReleases.getValue(mesh.vertexBuffer.nativeObject)
        mesh.setVertices(engine, vertices.map { it.copy(normal = Direction(z = 1f)) })
        showSecond = true
        composition.frame()
        val nodes = scope._nodes.map { it as GeometryNode }
        assertEquals(2, nodes.size)
        nodes.forEach { assertSame(material.materialOrNull, it.materialInstance.materialOrNull) }
        release.run()
        nodes.forEach { assertEquals(0f, gpu.finish[it.materialInstance.nativeObject to "metallic"]) }
        composition.dispose()
        assertEquals(4, released.filterIsInstance<MaterialInstance>().size)
        assertTrue(Shadow.extract<RecordingEngine>(engine).stillBound.isEmpty())
    }

    @Test
    fun `a polygon can still send vertex data to a custom material`() = runTest {
        val outline = listOf(Position2(0f, 0f), Position2(1f, 0f), Position2(0f, 1f))
        var data by mutableStateOf(colorOf(1f, 0f, 0f))
        val composition = HeadlessComposition(this) {
            scope.ShapeNode(outline, vertexColor = data, materialInstance = material)
        }
        val node = scope._nodes.single() as GeometryNode
        assertTrue(node.geometry.vertices.all { it.color == data })
        data = colorOf(0f, 1f, 0f)
        composition.frame()
        assertTrue(node.geometry.vertices.all { it.color == data })
        assertEquals(material.nativeObject, node.materialInstance.nativeObject)
        composition.dispose()
        assertTrue(scope.materialLoader.tracks(material))
    }

    @Test
    @Config(shadows = [SleepingSceneWakesTest.SceneEntities::class])
    fun `a sleeping sphere changes color and finish in place and switches shaders before release`() = runTest {
        var tint by mutableStateOf(Color.Red)
        var polish by mutableStateOf(0f)
        var builds = 0
        val composition = HeadlessComposition(this) {
            scope.SphereNode(
                color = tint,
                metallic = polish,
                roughness = 1f - polish,
                apply = { builds++ }
            ) {
                CubeNode(materialInstance = material)
            }
        }
        val sphere = scope._nodes.single() as GeometryNode
        val child = sphere.childNodes.single()
        val scene = Scene.wrap(1L)
        val gate = FrameRateGate()
        val invalidator = RenderInvalidator().apply { attach(gate) }
        SceneRenderInvalidators.register(scene, invalidator)
        EngineRenderInvalidators.register(engine, invalidator)
        scene.addEntities(intArrayOf(sphere.entity))
        sphere.attachedScene = scene
        var time = 0L
        fun park() {
            repeat(60) {
                time += 100_000_000L
                if (gate.shouldRender(false, time)) gate.didRender(time)
            }
            assertTrue(gate.isSettled)
        }
        val first = sphere.materialInstance
        val opaque = first.materialOrNull
        val finish = TextNodeTextureUpdateTest.Gpu.finish
        assertEquals(0.5f, finish[first.nativeObject to "reflectance"])
        try {
            park()
            tint = Color.Blue
            composition.frame()
            assertTrue("color wakes the scene", gate.isDirty)
            park()
            polish = 0.75f
            composition.frame()
            assertTrue("finish wakes the scene", gate.isDirty)
            assertEquals(0.75f, finish[first.nativeObject to "metallic"])
            assertEquals(0.25f, finish[first.nativeObject to "roughness"])
            assertEquals(0.5f, finish[first.nativeObject to "reflectance"])
            repeat(20) {
                tint = Color(it / 20f, 0f, 1f)
                composition.frame()
                assertEquals(first.nativeObject, sphere.materialInstance.nativeObject)
            }
            assertTrue(released.isEmpty())
            park()
            tint = Color.Cyan.copy(alpha = 0.5f)
            composition.frame()
            assertTrue("switching to a transparent material wakes the scene", gate.isDirty)
            val transparent = sphere.materialInstance
            assertTrue(opaque !== transparent.materialOrNull)
            assertEquals(0.75f, finish[transparent.nativeObject to "metallic"])
            assertFalse(scope.materialLoader.tracks(first))
            assertTrue(scope.materialLoader.tracks(transparent))
            tint = Color.Blue.copy(alpha = 0.2f)
            composition.frame()
            assertEquals(transparent.nativeObject, sphere.materialInstance.nativeObject)
            tint = Color.White
            composition.frame()
            assertFalse(scope.materialLoader.tracks(transparent))
            assertEquals(2, released.size)
            assertSame(opaque, sphere.materialInstance.materialOrNull)
            assertSame(sphere, scope._nodes.single())
            assertSame(child, sphere.childNodes.single())
            assertEquals(1, builds)
        } finally {
            sphere.attachedScene = null
            SceneRenderInvalidators.unregister(scene, invalidator)
            EngineRenderInvalidators.unregister(engine, invalidator)
            composition.dispose()
        }
        assertEquals(3, released.filterIsInstance<MaterialInstance>().size)
        assertTrue(Shadow.extract<RecordingEngine>(engine).stillBound.isEmpty())
        assertTrue(scope.materialLoader.tracks(material))
    }

    @Test
    fun `each colored shape owns one material even for identical colors`() = runTest {
        val outline = listOf(Position2(0f, 0f), Position2(1f, 0f), Position2(0f, 1f))
        val composition = HeadlessComposition(this) {
            with(scope) {
                CubeNode(color = Color.Red)
                SphereNode(color = Color.Red)
                CylinderNode(color = Color.Red)
                ConeNode(color = Color.Red)
                TorusNode(color = Color.Red)
                CapsuleNode(color = Color.Red)
                PlaneNode(color = Color.Red)
                ShapeNode(polygonPath = outline, color = Color.Red)
                TubeNode(color = Color.Red)
                LineNode(color = Color.Red)
                PathNode(color = Color.Red)
                val triangle = rememberGeometry(
                    outline.map { Geometry.Vertex(Position(it.x, it.y)) }, listOf(0, 1, 2)
                )
                GeometryNode(triangle, color = Color.Red)
            }
        }
        val instances = scope._nodes.map { (it as GeometryNode).materialInstance }
        val paints = instances.map { it.nativeObject }.toSet()
        instances.take(9).forEach {
            assertEquals(0f, TextNodeTextureUpdateTest.Gpu.finish[it.nativeObject to "metallic"])
        }
        instances.takeLast(3).forEach { assertSame(material.materialOrNull, it.materialOrNull) }
        assertEquals(12, paints.size)
        composition.dispose()
        assertEquals(paints, released.filterIsInstance<MaterialInstance>().map { it.nativeObject }.toSet())
    }

    @Test
    fun `abandoning a colored node releases its material before the loader goes away`() = runTest {
        val recomposer = Recomposer(backgroundScope.coroutineContext)
        val composition = PausableComposition(NoNodes(), recomposer)
        try {
            val pending = composition.setPausableContent { scope.CubeNode(color = Color.Blue) }
            assertTrue(pending.resume { false })
            pending.cancel()
        } finally {
            composition.dispose()
            recomposer.cancel()
        }
        assertEquals(1, released.filterIsInstance<MaterialInstance>().size)
        assertTrue(Shadow.extract<RecordingEngine>(engine).stillBound.isEmpty())
    }

    @Test
    fun `swapping geometry and material keeps the node and releases only the replaced buffers`() = runTest {
        val first = Cube.Builder().build(engine)
        val second = Cube.Builder().size(Size(2f)).build(engine)
        val blue = scope.materialLoader.createUnlitColorInstance(android.graphics.Color.BLUE)
        var shape by mutableStateOf(first)
        var childShape by mutableStateOf(second)
        var paint by mutableStateOf<MaterialInstance?>(material)
        val position = Position(x = 1f)
        var created = 0
        val composition = HeadlessComposition(this) {
            scope.GeometryNode(geometry = shape, materialInstance = paint, position = position, apply = {
                created++
                isEditable = true
            }) { GeometryNode(childShape, material) }
        }
        val node = scope._nodes.single() as GeometryNode
        val child = node.childNodes.single() as GeometryNode
        val rendered = TextNodeTextureUpdateTest.Gpu.renderables.getValue(node.entity)
        assertTrue(node.isEditable)
        assertEquals(1, rendered.primitiveCount)
        assertEquals(material.nativeObject, rendered.materials[0])
        node.scale = Scale(3f) // A pinch.
        paint = blue
        composition.frame()
        assertEquals(blue.nativeObject, rendered.materials[0])
        assertTrue(released.isEmpty())

        position.x = 2f
        paint = null
        composition.frame()
        assertEquals(2f, node.transform.position.x, 0f)
        assertEquals(blue.nativeObject, rendered.materials[0])

        // Both shapes have a single owner before the swap. Neither may be freed midway.
        shape = second
        childShape = first
        paint = material
        composition.frame()
        assertEquals(1, created)
        assertSame(node, scope._nodes.single())
        assertSame(child, node.childNodes.single())
        assertSame(second, node.geometry)
        assertSame(first, child.geometry)
        assertEquals(3f, node.scale.x, 0f)
        assertEquals(material.nativeObject, rendered.materials[0])
        assertTrue(released.isEmpty())

        childShape = second
        composition.frame()
        assertSame(second, child.geometry)
        assertEquals(listOf(first.vertexBuffer, first.indexBuffer), released)

        composition.dispose()
        assertTrue(scope._nodes.isEmpty())
        assertTrue(node.isDestroyed && child.isDestroyed)
        assertEquals(
            listOf(first.vertexBuffer, first.indexBuffer, second.vertexBuffer, second.indexBuffer),
            released
        )
    }

    @Test
    fun `remembered vertices survive a hidden node and a topology change releases one buffer pair`() = runTest {
        var vertices by mutableStateOf(listOf(
            Geometry.Vertex(Position()), Geometry.Vertex(Position(x = 1f)), Geometry.Vertex(Position(y = 1f))
        ))
        var indices by mutableStateOf(listOf(0, 1, 2))
        var shown by mutableStateOf(true)
        val composition = HeadlessComposition(this) {
            val shape = scope.rememberGeometry(vertices, indices)
            if (shown) scope.GeometryNode(shape, material)
        }
        val node = scope._nodes.single() as GeometryNode
        val shape = node.geometry
        val old = listOf(shape.vertexBuffer, shape.indexBuffer)
        vertices = vertices + Geometry.Vertex(Position(2f, 1f, 0f))
        indices = listOf(0, 1, 2, 1, 3, 2)
        composition.frame()
        assertSame(node, scope._nodes.single())
        assertSame(shape, node.geometry)
        assertEquals(indices, shape.indices)
        assertEquals(1f, shape.boundingBox.halfExtent[0], 0f)
        assertEquals(old, released)

        val buffer = shape.vertexBuffer
        vertices = vertices.dropLast(1) + Geometry.Vertex(Position(4f, 1f, 0f))
        composition.frame()
        assertSame(buffer, shape.vertexBuffer)
        assertEquals(2f, shape.boundingBox.halfExtent[0], 0f)

        shown = false
        composition.frame()
        assertTrue(node.isDestroyed)
        assertEquals(old, released)
        shown = true
        composition.frame()
        assertSame(shape, (scope._nodes.single() as GeometryNode).geometry)
        composition.dispose()
        assertEquals(old + listOf(shape.vertexBuffer, shape.indexBuffer), released)
    }

    @Test
    fun `abandoning a geometry node before attachment releases both buffers once`() = runTest {
        val recomposer = Recomposer(backgroundScope.coroutineContext)
        val composition = PausableComposition(NoNodes(), recomposer)
        val shape = Cube.Builder().build(engine)
        try {
            val pending = composition.setPausableContent { scope.GeometryNode(shape, material) }
            assertTrue(pending.resume { false })
            assertTrue(released.isEmpty())
            pending.cancel()
        } finally {
            composition.dispose()
            recomposer.cancel()
        }
        assertEquals(listOf(shape.vertexBuffer, shape.indexBuffer), released)
    }

    @Test
    fun `changing a label height reuses the texture and editing its color repaints it`() = runTest {
        var height by mutableStateOf(0.1f)
        var color by mutableStateOf(Color.Red)
        val composition = HeadlessComposition(this) {
            scope.TextNode("Hi", color = color, height = height, cameraPositionProvider = null)
        }
        val node = scope._nodes.single() as TextNode
        val bitmap = node.bitmap
        val width = node.geometry.size.x
        assertEquals(0.1f, node.geometry.size.y, 1e-6f)
        height = 0.2f
        composition.frame()
        assertSame(node, scope._nodes.single())
        assertSame(bitmap, node.bitmap)
        assertEquals(2f * width, node.geometry.size.x, 1e-6f)
        color = Color.Blue
        composition.frame()
        assertEquals(android.graphics.Color.BLUE, node.textColor)
        assertTrue(bitmap !== node.bitmap)
        composition.dispose()
    }

    @Test
    fun `a retained bitmap and player pick up plane edits and can return to automatic sizing`() = runTest {
        FilamentWithoutJni.installFallbackMaterial(scope.materialLoader)
        val bitmap = Bitmap.createBitmap(4, 3, Bitmap.Config.ARGB_8888)
        val player = object : MediaPlayer() {
            var released = false
            override fun getVideoWidth() = if (released) error("Player released") else 3
            override fun getVideoHeight() = 4
        }
        val size = Size(2f, 1f)
        val center = Position()
        var overrideSize by mutableStateOf<Size?>(size)
        var revision by mutableStateOf(0)
        var observed = -1
        val composition = HeadlessComposition(this) {
            observed = revision
            scope.ImageNode(bitmap, size = overrideSize, center = center)
            scope.VideoNode(player, size = overrideSize)
        }
        val image = scope._nodes.filterIsInstance<ImageNode>().single()
        val video = scope._nodes.filterIsInstance<VideoNode>().single()
        try {
            size.x = 6f
            center.z = -4f
            revision++
            composition.frame()
            assertEquals(1, observed)
            assertEquals(3f, image.geometry.boundingBox.halfExtent[0], 0f)
            assertEquals(-4f, image.geometry.boundingBox.center[2], 0f)
            assertEquals(3f, video.geometry.boundingBox.halfExtent[0], 0f)
            overrideSize = Size(4f, 4f)
            composition.frame()
            assertEquals(2f, image.geometry.boundingBox.halfExtent[0], 0f)
            assertEquals(2f, video.geometry.boundingBox.halfExtent[0], 0f)
            overrideSize = null
            composition.frame()
            assertNull(image.size)
            assertNull(video.size)
            assertEquals(0.8f, image.geometry.size.x, 1e-6f)
            assertEquals(0.6f, video.geometry.size.x, 1e-6f)
            assertSame(image, scope._nodes.filterIsInstance<ImageNode>().single())
            assertSame(video, scope._nodes.filterIsInstance<VideoNode>().single())
            overrideSize = Size(2f, 1f)
            composition.frame()
            player.released = true
            overrideSize = null
            composition.frame()
            assertNull(video.size)
            assertEquals(2f, video.geometry.size.x, 0f)
        } finally {
            composition.dispose()
            player.release()
        }
    }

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
        checkSceneChange { removed ->
            CubeNode(materialInstance = material, apply = { onRemovedFromScene = removed })
        }
    }

    @Test
    fun `a directly attached custom shape keeps its buffers when the scene changes`() = runTest {
        val shape = Cube.Builder().build(engine)
        checkSceneChange { removed ->
            GeometryNode(shape, material, apply = { onRemovedFromScene = removed })
        }
        assertEquals(listOf(shape.vertexBuffer, shape.indexBuffer), released)
    }

    private fun TestScope.checkSceneChange(content: @Composable SceneScope.((Scene) -> Unit) -> Unit) {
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
            if (visible) current.content { removed += it }
        }
        // With autoCenterContent disabled each new collector adds the current roots directly.
        val node = scope._nodes.single()
        first.addNode(node)
        manager = second
        composition.frame()
        assertSame(node, scope._nodes.single())
        second.addNode(node)
        assertEquals(listOf(first.scene), removed)
        assertFalse(node.isDestroyed)
        assertTrue(released.isEmpty())
        engine.destroyScene(first.scene)
        visible = false
        composition.frame()
        assertEquals(listOf(first.scene, second.scene), removed)
        assertTrue(node.isDestroyed)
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
