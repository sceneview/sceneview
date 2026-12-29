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
import io.github.sceneview.math.Color
import io.github.sceneview.node.CameraNode
import io.github.sceneview.node.LightNode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicReference

/** Compose runs the effects. Only the light and camera values are simulated. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [
        SessionDependencyShadows.EngineHandles::class,
        SessionDependencyShadows.EntityHandles::class,
    ],
)
class ARSceneLightingTest {
    private val engine = Engine::class.java.getDeclaredConstructor(Long::class.javaPrimitiveType, Engine.Config::class.java)
        .apply { isAccessible = true }.newInstance(1L, null)
    private inner class Light(id: Int) : LightNode(engine, id) {
        override var color = Color(1f, 1f, 1f, 1f)
        override var intensity = 10_000f
    }

    private inner class Camera(id: Int, iso: Float) : CameraNode(engine, id) {
        override var aperture = 8f
        override var shutterSpeed = 1f / 60f
        override var sensitivity = iso
        var writes = 0

        override fun setExposure(aperture: Float, shutterSpeed: Float, sensitivity: Float) {
            writes++
            this.aperture = aperture
            this.shutterSpeed = shutterSpeed
            this.sensitivity = sensitivity
        }
    }

    private var camera by mutableStateOf(Camera(44, ARDefaultCameraNode.DEFAULT_ISO))
    private var stops by mutableStateOf(0f)

    @Test
    fun `each slider position is relative to the original ISO even after clipping`() = compose { frame ->
        assertEquals(0, camera.writes)
        for ((value, iso) in listOf(
            1f to 400f, -1f to 100f, 0.5f to 282.8427f, 0f to 200f,
            Float.MAX_VALUE to 204_800f, -Float.MAX_VALUE to 10f, 1f to 400f, Float.NaN to 200f,
        )) {
            stops = value
            frame()
            assertEquals("ISO at $value stops", iso, camera.sensitivity, 0.001f)
            assertEquals(8f, camera.aperture, 0f)
            assertEquals(1f / 60f, camera.shutterSpeed, 0f)
        }
    }

    @Test
    fun `a custom camera gets its exposure back on replacement and disposal`() {
        val original = camera
        stops = 1f
        compose { frame ->
            assertEquals(400f, original.sensitivity, 0f)
            camera = Camera(45, 640f)
            frame()
            assertEquals(200f, original.sensitivity, 0f)
            assertEquals(1280f, camera.sensitivity, 0f)
        }
        assertEquals(640f, camera.sensitivity, 0f)
    }

    private val first = Light(42)
    private val second = Light(43)
    private var main by mutableStateOf<LightNode?>(first)
    private lateinit var baselineColor: AtomicReference<Color?>
    private lateinit var baselineIntensity: AtomicReference<Float?>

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
                ARObjectExposure(camera, stops)
                // As in ARSceneView: one pair of baselines per main light.
                val color = remember(main) { AtomicReference<Color?>(null) }
                val intensity = remember(main) { AtomicReference<Float?>(null) }
                baselineColor = color
                baselineIntensity = intensity
                ARMainLightBaseline(main, color, intensity)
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
