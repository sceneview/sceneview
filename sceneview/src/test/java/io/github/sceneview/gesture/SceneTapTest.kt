package io.github.sceneview.gesture

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.runtime.mutableStateOf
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
import io.github.sceneview.SceneComposeParentInterceptionTest
import io.github.sceneview.SceneScopeTransformTest
import io.github.sceneview.SceneTapEffect
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.collision.HitResult
import io.github.sceneview.collision.Sphere
import io.github.sceneview.model.PickGeometries
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.ModelNode
import io.github.sceneview.node.ModelNodeRenderableFrameWorkTest
import io.github.sceneview.node.Node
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
        @Implementation fun hasComponent(entity: Int) = true
        @Implementation fun getInstance(entity: Int) = 1
        @Implementation fun getPrimitiveCount(instance: Int) = 1
        @Implementation fun getAxisAlignedBoundingBox(instance: Int, out: Box?) =
            Box(0f, 0f, 0f, 0.1f, 0.1f, 0.1f)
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
        gestures, collisions::hitTest, { _, _ -> false }, { null },
    )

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
        gestures.onSceneTap = { _, hit -> scene += hit }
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
