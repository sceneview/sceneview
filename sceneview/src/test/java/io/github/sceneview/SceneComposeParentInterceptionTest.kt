package io.github.sceneview

import android.content.ComponentName
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.android.filament.Camera
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.View
import com.google.android.filament.Viewport
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.collision.Sphere
import io.github.sceneview.environment.Environment
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.FilamentWithoutJni
import io.github.sceneview.node.Node
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * Regression for #5133 / #3898: real SceneRenderer touch listeners on SurfaceView and TextureView,
 * through AndroidView's interop filter in the test rule's ComposeView, inside a verticalScroll.
 * Gestures are injected through Compose, never dispatched directly to the surface listener.
 *
 * The collision tests also compose SceneView with an injected engine and a paused render loop.
 * Filament's camera and world matrices are identity transforms, so a centre tap hits the sphere.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], instrumentedPackages = ["com.google.android.filament"])
class SceneComposeParentInterceptionTest {
    @get:Rule(order = 0)
    val registerActivity = object : ExternalResource() {
        override fun before() {
            val context = RuntimeEnvironment.getApplication()
            shadowOf(context.packageManager).addActivityIfNotPresent(
                ComponentName(context.packageName, ComponentActivity::class.java.name),
            )
        }
    }

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @Test
    @Config(shadows = [PickingCamera::class, SceneScopeTransformTest.IdentityTransforms::class])
    fun surfaceViewPicksAfterReplacingCollisions() = assertPicksAfterSwap(SurfaceType.Surface)

    @Test
    @Config(shadows = [PickingCamera::class, SceneScopeTransformTest.IdentityTransforms::class])
    fun textureViewPicksAfterReplacingCollisions() = assertPicksAfterSwap(SurfaceType.TextureSurface)

    private fun assertPicksAfterSwap(surfaceType: SurfaceType) {
        val engine = FilamentWithoutJni.engine()
        val view = View.wrap(1L).apply { viewport = Viewport(0, 0, 200, 200) }
        val renderer = Renderer.wrap(1L, engine)
        val scene = Scene.wrap(1L)
        val cameraNode = object : CameraNode(engine, 1) {
            override val camera = Camera.wrap(1L)
        }
        val paused = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val first = CollisionSystem(view)
        var collisions by mutableStateOf(first)
        lateinit var target: Node
        val firstHits = mutableListOf<Node?>()
        val secondHits = mutableListOf<Node?>()
        composeRule.setContent {
            val hits = if (collisions === first) firstHits else secondHits
            SceneView(
                modifier = Modifier.size(200.dp).testTag("scene"),
                surfaceType = surfaceType, engine = engine, view = view, renderer = renderer,
                scene = scene, environment = Environment(), mainLightNode = null, fillLightNode = null,
                cameraNode = cameraNode, cameraManipulator = null, collisionSystem = collisions,
                lifecycle = paused.lifecycle,
                onTouchEvent = { event, hit ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) hits += hit?.node
                    true
                },
            ) {
                Node(isEditable = true, apply = {
                    target = this
                    collisionShape = Sphere(1f)
                })
            }
        }
        val surface = composeRule.onNodeWithTag("scene")
        surface.performTouchInput { click() }
        composeRule.runOnIdle {
            assertSame(target, firstHits.single())
            collisions = CollisionSystem(view)
        }
        surface.performTouchInput { click() }
        composeRule.runOnIdle {
            assertSame(collisions, target.collisionSystem)
            assertSame(target, firstHits.single())
            assertSame(target, secondHits.single())
        }
    }

    @Implements(Camera::class)
    class PickingCamera {
        @Implementation fun getScaling(out: DoubleArray) = out.apply { fill(1.0) }
        @Implementation fun getViewMatrix(out: DoubleArray) = identity(out)
        @Implementation fun getCullingProjectionMatrix(out: DoubleArray) = identity(out)

        private fun identity(out: DoubleArray) = out.apply { for (i in 0..15 step 5) this[i] = 1.0 }
    }

    @Test
    fun surfaceViewOptInKeepsComposeParentStill() =
        assertDragPriority(SurfaceType.Surface, disallowParentIntercept = true)

    @Test
    fun surfaceViewDefaultLetsComposeParentScroll() =
        assertDragPriority(SurfaceType.Surface, disallowParentIntercept = false)

    @Test
    fun textureViewOptInKeepsComposeParentStill() =
        assertDragPriority(SurfaceType.TextureSurface, disallowParentIntercept = true)

    @Test
    fun textureViewDefaultLetsComposeParentScroll() =
        assertDragPriority(SurfaceType.TextureSurface, disallowParentIntercept = false)

    private fun assertDragPriority(surfaceType: SurfaceType, disallowParentIntercept: Boolean) {
        lateinit var scroll: ScrollState
        lateinit var renderer: SceneRenderer
        val events = mutableListOf<Int>()
        composeRule.setContent {
            scroll = rememberScrollState()
            Column(Modifier.size(300.dp).verticalScroll(scroll)) {
                AndroidView(
                    modifier = Modifier.size(200.dp).testTag("scene"),
                    factory = { context ->
                        renderer = createRenderer().apply {
                            this.disallowParentIntercept = disallowParentIntercept
                        }
                        @Suppress("DEPRECATION")
                        val display = context.getSystemService(WindowManager::class.java).defaultDisplay
                        val onTouch: (MotionEvent) -> Unit = { events += it.actionMasked }
                        when (surfaceType) {
                            SurfaceType.Surface -> SurfaceView(context).also {
                                renderer.attachToSurfaceView(it, true, context, display, onTouch)
                            }
                            SurfaceType.TextureSurface -> TextureView(context).also {
                                renderer.attachToTextureView(it, true, context, display, onTouch)
                            }
                        }
                    },
                    onRelease = { renderer.destroy() },
                )
                Spacer(Modifier.height(900.dp))
            }
        }
        composeRule.runOnIdle {
            assertTrue("The parent must have room to scroll", scroll.maxValue > 0)
            assertEquals(0, scroll.value)
        }

        composeRule.onNodeWithTag("scene").performTouchInput { swipeUp() }

        composeRule.runOnIdle {
            assertEquals(MotionEvent.ACTION_DOWN, events.first())
            if (disallowParentIntercept) {
                assertEquals("The scene must keep the vertical drag", 0, scroll.value)
                assertTrue(MotionEvent.ACTION_MOVE in events)
                assertEquals(MotionEvent.ACTION_UP, events.last())
                assertFalse(MotionEvent.ACTION_CANCEL in events)
            } else {
                assertTrue("The Compose parent must scroll", scroll.value > 0)
                assertEquals(MotionEvent.ACTION_CANCEL, events.last())
                assertFalse(MotionEvent.ACTION_UP in events)
            }
        }
    }

    private fun createRenderer(): SceneRenderer {
        val engine = FilamentWithoutJni.engine()
        val view = com.google.android.filament.View::class.java
            .getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(1L)
        val renderer = Renderer::class.java.getDeclaredConstructor(
            Long::class.javaPrimitiveType, com.google.android.filament.Engine::class.java,
        ).apply { isAccessible = true }.newInstance(1L, engine)
        return SceneRenderer(engine, view, renderer)
    }
}
