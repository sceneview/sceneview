package io.github.sceneview.gesture

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.android.filament.Box
import com.google.android.filament.Camera
import com.google.android.filament.RenderableManager
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.FilamentInstance
import io.github.sceneview.HotspotState
import io.github.sceneview.SceneComposeParentInterceptionTest
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneScopeTransformTest
import io.github.sceneview.SceneTapEffect
import io.github.sceneview.SplatNodeSizeTest
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.collision.HitResult
import io.github.sceneview.collision.PartFrames
import io.github.sceneview.collision.Sphere
import io.github.sceneview.loaders.EnvironmentLoader
import io.github.sceneview.loaders.GltfPickGeometry
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.loaders.ModelLoader
import io.github.sceneview.math.Position
import io.github.sceneview.model.PickGeometries
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelNodeAfterDestroyTest.Companion.allocateWithoutJni
import io.github.sceneview.node.ModelNodeRenderableFrameWorkTest
import io.github.sceneview.node.ModelPartHit
import io.github.sceneview.node.Node
import io.github.sceneview.testing.HeadlessComposition
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [34], instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SceneComposeParentInterceptionTest.PickingCamera::class,
        SceneScopeTransformTest.IdentityTransforms::class,
        ModelNodeRenderableFrameWorkTest.OneEntityInstance::class,
        SceneTapTest.Asset::class,
        SceneTapTest.OnePart::class,
    ],
)
class SceneTapTest {
    @Implements(FilamentAsset::class)
    class Asset {
        lateinit var primary: FilamentInstance
        @Implementation fun getInstance() = primary
    }

    @Suppress("UnusedParameter", "FunctionOnlyReturningConstant")
    @Implements(RenderableManager::class)
    class OnePart {
        var lastBox: Box? = null
        @Implementation fun hasComponent(entity: Int) = true
        @Implementation fun getInstance(entity: Int) = 1
        @Implementation fun getPrimitiveCount(instance: Int) = 1
        @Implementation fun getAxisAlignedBoundingBox(instance: Int, out: Box?): Box {
            lastBox = out
            return (out ?: Box()).apply {
                setCenter(0f, 0f, 0f)
                setHalfExtent(0.1f, 0.1f, 0.1f)
            }
        }
    }

    private val engine = FilamentWithoutJni.engine()
    private val collisions = CollisionSystem(View.wrap(1L).apply {
        viewport = Viewport(0, 0, 200, 200)
        camera = Camera.wrap(1L)
    })
    private val legacy = mutableListOf<Node?>()
    private val scene = mutableListOf<HitResult?>()
    private val gestures = GestureDetector(
        RuntimeEnvironment.getApplication(),
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent, node: Node?) { legacy += node }
        },
    ).apply { collisionSystem = collisions }
    private val dispatch = SceneTouchDispatcher(
        gestures, collisions::hitTest, { event, hit ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) rawDown(hit)
            false
        }, { null },
    )
    private var rawDown: (HitResult?) -> Unit = {}

    private fun tap(now: Long = SystemClock.uptimeMillis()) {
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now, action, 100f, 100f, 0)
            dispatch(event)
            event.recycle()
        }
    }

    private fun confirm() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))

    @Test
    fun `a hidden touch target stays with legacy listeners while the scene picks behind it at DOWN`() {
        var nodeTaps = 0
        val group = Node(engine, 1).apply { isVisible = false }
        val front = Node(engine, 2).apply {
            parent = group
            collisionShape = Sphere(0.5f)
            collisionSystem = collisions
            onSingleTapConfirmed = {
                nodeTaps++
                true
            }
        }
        val back = model()
        gestures.onSceneTap = { { hit, _ -> scene += hit } }
        tap()
        group.isVisible = true
        confirm()
        val hit = checkNotNull(scene.single())
        assertSame(back, hit.node)
        assertEquals(-0.2f, hit.getWorldPosition().z, 0.001f)
        assertEquals(1, partTaps)

        front.isVisible = false
        back.isTouchable = false
        tap()
        confirm()
        assertNull(scene.last())
        assertEquals(listOf(front, front), legacy)
        assertEquals(2, nodeTaps)
        assertEquals(1, partTaps)

        back.isTouchable = true
        tap()
        back.destroy()
        confirm()
        assertEquals("a destroyed target cannot turn into a miss", 2, scene.size)
    }

    private val host = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.RESUMED }
    }
    private var partTaps = 0
    private fun model() = ModelNode(FilamentWithoutJni.modelInstance(engine)).apply {
        collisionShape = Sphere(0.2f)
        collisionSystem = collisions
        onPartTap = { partTaps++ }
    }

    @Test
    fun `a hotspot clicked before confirmation wins over the earlier scene and part tap`() {
        val watch = model()
        val crown = hotspot(watch)
        gestures.onSceneTap = { { hit, _ -> scene += hit } }
        tap()
        crown.toggle()
        confirm()
        assertTrue(crown.expanded)
        assertEquals(0, partTaps)
        assertTrue(scene.isEmpty())
        assertSame(watch, legacy.single())

        tap()
        crown.hide()
        crown.click { error("The button disappeared before the click") }
        confirm()
        assertEquals(1, partTaps)
        assertSame(watch, scene.single()!!.node)
    }

    private fun hotspot(model: ModelNode) = HotspotState(mutableStateOf(null), 48, model).apply {
        show(IntOffset(50, 50), IntRect(0, 0, 100, 100))
    }

    @Test
    fun `a hotspot in a second scene leaves the first scene's tap alone`() {
        model()
        val other = model().apply { collisionSystem = CollisionSystem(View.wrap(2L)) }
        tap()
        hotspot(other).toggle()
        confirm()
        assertEquals(1, partTaps)
    }

    @Test
    fun `raw touch cannot change the scene hit or enable a part listener for this tap`() {
        val target = model()
        val listener = target.onPartTap
        target.onPartTap = null
        gestures.onSceneTap = { { hit, _ -> scene += hit } }
        rawDown = { hit ->
            hit!!.setDistance(100f)
            target.onPartTap = listener
        }
        tap()
        confirm()
        assertEquals(0, partTaps)
        assertEquals(0.8f, scene.single()!!.getDistance(), 0.001f)
    }

    @Test
    fun `removing and reinstalling a part listener cannot claim a pending tap`() {
        val target = model()
        val listener = target.onPartTap
        tap()
        target.onPartTap = null
        target.onPartTap = listener
        confirm()
        assertEquals(0, partTaps)
        tap()
        confirm()
        assertEquals(1, partTaps)
    }

    @Test
    fun `a newly supplied parameter cannot take a tap from apply`() = runTest {
        val scope = SceneScope(
            engine, allocateWithoutJni(ModelLoader::class.java), allocateWithoutJni(MaterialLoader::class.java),
            allocateWithoutJni(EnvironmentLoader::class.java), mutableStateListOf(),
        )
        val instance = FilamentWithoutJni.modelInstance(engine)
        val callback = mutableStateOf<((ModelPartHit) -> Unit)?>(null)
        val heard = mutableListOf<String>()
        val composition = HeadlessComposition(this) {
            scope.ModelNode(instance, onPartTap = callback.value, apply = {
                collisionShape = Sphere(0.2f)
                collisionSystem = collisions
                onPartTap = { heard += "apply" }
            })
        }
        try {
            tap()
            confirm()
            tap()
            callback.value = { heard += "parameter" }
            composition.frame()
            confirm()
            tap()
            callback.value = { heard += "updated" }
            composition.frame()
            confirm()
            assertEquals(listOf("apply", "updated"), heard)
        } finally {
            composition.dispose()
        }
    }

    @Test
    fun `hiding the picked node cancels the scene and part taps without reporting a miss`() {
        val target = model()
        gestures.onSceneTap = { { hit, _ -> scene += hit } }
        tap()
        target.isVisible = false
        confirm()
        assertTrue(scene.isEmpty())
        assertEquals(0, partTaps)
    }

    @Test
    fun `taking the picked node out of the scene cancels the scene and part taps`() {
        val target = model()
        gestures.onSceneTap = { { hit, _ -> scene += hit } }
        tap()
        target.collisionSystem = null // What removeChildNode does. The app keeps the model for later.
        confirm()
        assertTrue(scene.isEmpty())
        assertEquals(0, partTaps)
        target.collisionSystem = collisions
        tap()
        confirm()
        assertSame(target, scene.single()!!.node)
        assertEquals(1, partTaps)
    }

    // Two overlapping triangles. The one in front only becomes available after confirmation.
    private fun triangle(z: Float) = GltfPickGeometry.read(JSONObject("""
        {"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],"accessors":[{"count":3}],
        "meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}]}
    """)) { floatArrayOf(-0.1f, -0.1f, z, 0.1f, -0.1f, z, 0f, 0.1f, z) }

    private fun behindSlowModel(
        listening: Boolean = true,
        expected: Int = 0,
        session: () -> Any? = { Unit },
        beforeDown: (ModelNode) -> Unit = {},
        change: (ModelNode) -> Unit,
    ) = runTest {
        val front = model()
        if (!listening) front.onPartTap = null
        val back = model()
        val file = CountDownLatch(1)
        Shadow.extract<Asset>(front.model).primary = front.modelInstance
        Shadow.extract<Asset>(back.model).primary = back.modelInstance
        PickGeometries.read(back.model) { triangle(0.05f) }
        PickGeometries.record(front.model) {
            file.await(5, TimeUnit.SECONDS)
            triangle(-0.05f)
        }
        val composition = HeadlessComposition(this) { SceneTapEffect(gestures, host.lifecycle, session, null) }
        try {
            beforeDown(front)
            tap()
            confirm()
            assertTrue(PickGeometries.isReading(front.model))
            assertEquals(0, partTaps)
            change(front)
            file.countDown()
            composition.settleUntil { !PickGeometries.isReading(front.model) }
            confirm()
            assertTrue(checkNotNull(PickGeometries[front.model]).byteCount > 0)
            assertEquals(expected, partTaps)
            front.collisionSystem = null
            tap()
            confirm()
            assertEquals("a fresh tap can reach the back", expected + 1, partTaps)
        } finally {
            file.countDown()
            PickGeometries.forget(front.model)
            PickGeometries.forget(back.model)
            composition.dispose()
        }
    }

    @Test
    @Config(shadows = [SplatNodeSizeTest.KeptTransforms::class])
    fun `a delayed read starts and resolves against the displayed triangles`() =
        behindSlowModel(expected = 2, beforeDown = { front ->
            collisions.partFrames = PartFrames().apply { submit(collisions.partFrame(10), texture = false) }
            front.renderableNodes.single().position = Position(x = 2f)
        }) { front ->
            // A new picture arrived after DOWN, while the front model was still loading.
            collisions.partFrames!!.submit(collisions.partFrame(20), texture = false)
            front.onPartTap = { hit ->
                assertTrue(hit.isExact)
                assertEquals(-0.05f, hit.worldPosition.z, 0.001f)
                partTaps += 2
            }
            collisions.partFrames = null
            front.renderableNodes.single().position = Position()
        }

    @Test
    fun `a continuous registration gets the updated callback and the original triangle`() =
        behindSlowModel(expected = 2) { front ->
            front.onPartTap = { hit ->
                assertSame(front, hit.part.node)
                assertTrue(hit.isExact)
                partTaps += 2
            }
        }

    @Test
    fun `a hotspot on another model wins while a confirmed tap waits for triangles`() =
        behindSlowModel {
            var clicks = 0
            hotspot(model().apply { isTouchable = false }).click { clicks++ }
            assertEquals(1, clicks)
        }

    @Test
    fun `losing the camera cancels a part-only tap after confirmation`() {
        var run = Any()
        behindSlowModel(session = { run }) { run = Any() }
    }

    @Test
    fun `hiding a mesh while it loads cannot send its tap through to another model`() =
        behindSlowModel { it.renderableNodes.single().isVisible = false }

    @Test
    fun `a model without a listener still blocks the original ray after it disappears`() =
        behindSlowModel(listening = false) { it.isVisible = false }

    @Test
    fun `a new listener cannot take the tap while triangles are loading`() =
        behindSlowModel(listening = false) { it.onPartTap = { partTaps++ } }

    @Test
    fun `destroying a possible obstruction during a read cancels the tap`() =
        behindSlowModel(listening = false) {
            FilamentAsset::class.java.getDeclaredMethod("clearNativeObject")
                .apply { isAccessible = true }.invoke(it.model)
        }

    @Test
    fun `a part tap cannot cross a pause even if the scene resumes before confirmation`() = runTest {
        model()
        val callback = mutableStateOf<((MotionEvent, HitResult?) -> Unit)?>(null)
        val composition = HeadlessComposition(this) {
            SceneTapEffect(gestures, host.lifecycle, callback.value)
        }
        try {
            tap()
            callback.value = { _, hit -> scene += hit }
            composition.frame()
            confirm()
            assertTrue("a newly enabled listener cannot claim an earlier tap", scene.isEmpty())
            assertEquals(1, partTaps)
            callback.value = null
            composition.frame()
            tap()
            host.lifecycle.currentState = Lifecycle.State.STARTED
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            host.lifecycle.currentState = Lifecycle.State.RESUMED
            confirm()
            assertEquals(1, partTaps)
            tap()
            confirm()
            assertEquals(2, partTaps)
            tap()
        } finally {
            composition.dispose()
        }
        confirm()
        assertEquals(2, partTaps)
    }

    @Test
    fun `a tap from a Compose test counts, though its clock starts at zero`() = runTest {
        model()
        val composition = HeadlessComposition(this) {
            SceneTapEffect(gestures, host.lifecycle) { _, hit -> scene += hit }
        }
        try {
            tap(now = 0L)
            confirm()
            assertEquals(1, scene.size)
            assertEquals(1, partTaps)
        } finally {
            composition.dispose()
        }
    }

    @Test
    fun `a pause cancels a confirmed tap still waiting for the mesh`() = runTest {
        val node = model()
        val file = CountDownLatch(1)
        Shadow.extract<Asset>(node.model).primary = node.modelInstance
        PickGeometries.record(node.model) {
            file.await(5, TimeUnit.SECONDS)
            null // Use the part's box once the read completes.
        }
        val composition = HeadlessComposition(this) {
            SceneTapEffect(gestures, host.lifecycle) { _, hit -> scene += hit }
        }
        try {
            tap()
            confirm()
            assertEquals(1, scene.size)
            assertTrue(PickGeometries.isReading(node.model))
            assertEquals(0, partTaps)
            host.lifecycle.currentState = Lifecycle.State.STARTED
            host.lifecycle.currentState = Lifecycle.State.RESUMED
            file.countDown()
            composition.settleUntil { !PickGeometries.isReading(node.model) }
            confirm()
            assertEquals(0, partTaps)
            tap()
            confirm()
            assertEquals(1, partTaps)
        } finally {
            file.countDown()
            PickGeometries.forget(node.model)
            composition.dispose()
        }
    }
}
