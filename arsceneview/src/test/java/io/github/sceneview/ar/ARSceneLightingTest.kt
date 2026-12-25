package io.github.sceneview.ar

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import com.google.android.filament.View
import io.github.sceneview.FrameRateGate
import io.github.sceneview.RenderInvalidator
import io.github.sceneview.SceneNodeManager
import io.github.sceneview.SceneRenderInvalidators
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.math.Color
import io.github.sceneview.node.LightNode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import java.util.concurrent.atomic.AtomicReference

/** Compose runs the light effects. Only Filament's entity set and the light values are simulated. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SessionDependencyShadows.EngineHandles::class,
        SessionDependencyShadows.EntityHandles::class,
        ARSceneLightingTest.SceneEntities::class,
    ],
)
class ARSceneLightingTest {
    @Implements(Scene::class)
    class SceneEntities {
        val ids = mutableSetOf<Int>()
        @Implementation protected fun addEntities(entities: IntArray) { ids.addAll(entities.toList()) }
        @Implementation protected fun removeEntities(entities: IntArray) { ids.removeAll(entities.toSet()) }
    }

    private val engine = Engine::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType, Engine.Config::class.java)
        .apply { isAccessible = true }.newInstance(1L, null)
    private inner class Light(id: Int) : LightNode(engine, id) {
        override var color = Color(1f, 1f, 1f, 1f)
        override var intensity = 10_000f
    }

    private fun manager(id: Long) = SceneNodeManager(scene, CollisionSystem(
        View::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(id)
    ))

    private val scene = Scene.wrap(1L)
    private val ids = Shadow.extract<SceneEntities>(scene).ids
    private var arManager by mutableStateOf(manager(1))
    private val other = manager(2)
    private val first = Light(42)
    private val second = Light(43)
    private var main by mutableStateOf<LightNode?>(first)
    private var fill by mutableStateOf<LightNode?>(null)
    private var sibling by mutableStateOf<LightNode?>(null)
    private val gate = FrameRateGate()
    private lateinit var baselineColor: AtomicReference<Color?>
    private lateinit var baselineIntensity: AtomicReference<Float?>

    @Test
    fun `the light stays attached until the last view leaves in either order`() = compose { frame ->
        var removals = 0
        first.onRemovedFromScene = { removals++ }
        sibling = first
        frame()
        main = null
        frame()
        assertEquals(setOf(42), ids)
        assertSame(other.collisionSystem, first.collisionSystem)
        main = first
        frame()
        sibling = null
        frame()
        assertSame(arManager.collisionSystem, first.collisionSystem)
        assertEquals(0, removals)
        main = null
        frame()
        assertEquals(1, removals)
        assertTrue(ids.isEmpty())
        assertFalse(first.isDestroyed)
    }

    @Test
    fun `main and fill can use the same light and change managers`() = compose { frame ->
        fill = first
        frame()
        main = null
        frame()
        assertEquals(setOf(42), ids)
        arManager = manager(3)
        frame()
        assertSame(arManager.collisionSystem, first.collisionSystem)
        fill = null
        frame()
        assertTrue(ids.isEmpty())
    }

    @Test
    fun `changing either slot or another view wakes an idle sibling`() = compose { frame ->
        fun change(update: () -> Unit) {
            gate.shouldRender(false, 0)
            assertFalse(gate.isDirty)
            update()
            frame()
            assertTrue(gate.isDirty)
        }
        change { main = null }
        change { fill = second }
        change { fill = null }
        change { sibling = first }
        change { sibling = null }
    }

    @Test
    fun `an estimated light returns at full strength after another light or null`() = compose { frame ->
        for (replacement in listOf(second, null)) {
            // What a constant 0.6 estimate leaves on the retained light after one frame.
            baselineColor.set(first.color)
            baselineIntensity.set(first.intensity)
            first.intensity *= 0.6f
            first.color = first.color * Color(0.6f, 0.6f, 0.6f, 1f)
            assertEquals(6_000f, first.intensity, 0.01f)
            assertEquals(0.6f, first.color.r, 0.001f)
            main = replacement
            frame()
            assertEquals(10_000f, first.intensity, 0.01f)
            assertEquals(1f, first.color.r, 0.001f)
            main = first
            frame()
        }
    }

    private fun compose(test: (() -> Unit) -> Unit) = runTest {
        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(backgroundScope.coroutineContext + clock)
        backgroundScope.launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        val composition = Composition(NoNodes(), recomposer)
        val invalidator = RenderInvalidator().apply { attach(gate) }
        SceneRenderInvalidators.register(scene, invalidator)
        fun frame() {
            Snapshot.sendApplyNotifications()
            runCurrent()
            clock.sendFrame(0L)
            runCurrent()
        }
        try {
            composition.setContent {
                baselineColor = remember(main) { AtomicReference(null) }
                baselineIntensity = remember(main) { AtomicReference(null) }
                ARSceneLight(arManager, main, baselineColor, baselineIntensity)
                ARSceneLight(arManager, fill)
                sibling?.let { light ->
                    DisposableEffect(other, light) {
                        val release = SceneLighting.bindLight(other, light)
                        onDispose { release.run() }
                    }
                }
            }
            frame()
            test(::frame)
        } finally {
            composition.dispose()
            recomposer.cancel()
            SceneRenderInvalidators.unregister(scene, invalidator)
        }
    }

    private class NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}
