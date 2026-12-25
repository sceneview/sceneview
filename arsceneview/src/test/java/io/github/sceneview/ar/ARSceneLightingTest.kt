package io.github.sceneview.ar

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import com.google.android.filament.Engine
import com.google.android.filament.Scene
import com.google.android.filament.View
import io.github.sceneview.SceneNodeManager
import io.github.sceneview.collision.CollisionSystem
import io.github.sceneview.math.Color
import io.github.sceneview.node.LightNode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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

    private val scene = Scene.wrap(1L)
    private val ids = Shadow.extract<SceneEntities>(scene).ids
    private val manager = SceneNodeManager(scene, CollisionSystem(
        View::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType)
            .apply { isAccessible = true }.newInstance(1L)
    ))
    private val first = Light(42)
    private val second = Light(43)
    private var main by mutableStateOf<LightNode?>(first)
    private var fill by mutableStateOf<LightNode?>(second)
    private lateinit var baselineColor: AtomicReference<Color?>
    private lateinit var baselineIntensity: AtomicReference<Float?>

    @Test
    fun `both lights leave a scene that outlives the view`() {
        compose { assertEquals(setOf(42, 43), ids) }
        assertTrue(ids.isEmpty())
    }

    @Test
    fun `replacing or removing a light takes the previous one out of the scene`() = compose { frame ->
        main = second
        fill = null
        frame()
        assertEquals(setOf(43), ids)
        main = null
        frame()
        assertTrue(ids.isEmpty())
    }

    @Test
    fun `an estimated light returns at full strength after another light or none`() = compose { frame ->
        for (replacement in listOf(second, null)) {
            // What a constant 0.6 estimate leaves on the light after one frame.
            baselineColor.set(first.color)
            baselineIntensity.set(first.intensity)
            first.intensity *= 0.6f
            first.color = first.color * Color(0.6f, 0.6f, 0.6f, 1f)
            main = replacement
            frame()
            assertEquals(10_000f, first.intensity, 0.01f)
            assertEquals(1f, first.color.r, 0.001f)
            main = first
            frame()
        }
    }

    private fun compose(test: (frame: () -> Unit) -> Unit) = runTest {
        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(backgroundScope.coroutineContext + clock)
        backgroundScope.launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        val composition = Composition(NoNodes(), recomposer)
        fun frame() {
            Snapshot.sendApplyNotifications()
            runCurrent()
            clock.sendFrame(0L)
            runCurrent()
        }
        try {
            composition.setContent {
                // As in ARSceneView: one pair of baselines per main light.
                val color = remember(main) { AtomicReference<Color?>(null) }
                val intensity = remember(main) { AtomicReference<Float?>(null) }
                baselineColor = color
                baselineIntensity = intensity
                ARSceneLight(manager, main) { light ->
                    color.getAndSet(null)?.let { light.color = it }
                    intensity.getAndSet(null)?.let { light.intensity = it }
                }
                ARSceneLight(manager, fill)
            }
            frame()
            test(::frame)
        } finally {
            composition.dispose()
            recomposer.cancel()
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
