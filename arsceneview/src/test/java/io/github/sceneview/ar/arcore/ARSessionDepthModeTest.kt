package io.github.sceneview.ar.arcore

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.WindowManager
import com.google.ar.core.Config
import com.google.ar.core.Config.DepthMode.AUTOMATIC
import com.google.ar.core.Config.DepthMode.DISABLED
import com.google.ar.core.Config.DepthMode.RAW_DEPTH_ONLY
import com.google.ar.core.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * ARCore dies when its depth mode changes while its depth thread works (#5931). This is the real
 * [ARSession] over an ARCore that only remembers the mode it was given; the android-demo's
 * `ARDepthSwitchTest` plays the same changes on a phone.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(
    instrumentedPackages = ["com.google.ar.core"],
    shadows = [ARSessionDepthModeTest.NativeSession::class, ARSessionDepthModeTest.NativeConfig::class],
)
class ARSessionDepthModeTest {

    private lateinit var session: ARSession
    private var onPaused: () -> Unit = {}

    @Before
    fun setUp() {
        arCoreDepth = DISABLED
        depthWhenResumed = null
        cameraHasDepth = true
        refusal = null
        val app = RuntimeEnvironment.getApplication()
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        session = ARSession(
            context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null),
            onResumed = {},
            onPaused = { onPaused() },
            onConfigChanged = { _, _ -> },
        )
        elapse(DEPTH_DRAIN_MILLIS) // Robolectric's clock starts at zero, as if the phone just booted.
    }

    private fun elapse(millis: Long) = ShadowSystemClock.advanceBy(Duration.ofMillis(millis))

    private fun ask(mode: Config.DepthMode) = session.configure { it.depthMode = mode }

    private fun startWith(mode: Config.DepthMode) {
        ask(mode)
        session.resume()
        assertEquals(mode, arCoreDepth)
    }

    private fun assertKept(running: Config.DepthMode, requested: Config.DepthMode) {
        assertEquals("ARCore's own mode", running, arCoreDepth)
        assertEquals("getConfig()", requested, session.config.depthMode)
        assertEquals("getConfig(config)", requested, Config(session).also(session::getConfig).depthMode)
        assertEquals("session.keptDepth", KeptDepth(running, requested), session.keptDepth)
    }

    private fun assertRuns(mode: Config.DepthMode) {
        assertEquals("ARCore's own mode", mode, arCoreDepth)
        assertEquals("getConfig()", mode, session.config.depthMode)
        assertEquals("session.keptDepth", null, session.keptDepth)
    }

    @Test
    fun `a running camera keeps its depth, whatever else the app then changes`() {
        for (running in listOf(AUTOMATIC, RAW_DEPTH_ONLY)) for (requested in Config.DepthMode.values()) {
            if (requested == running) continue
            setUp()
            startWith(running)

            ask(requested)
            assertKept(running, requested)
            elapse(10 * DEPTH_DRAIN_MILLIS)
            session.configure { it.flashMode = Config.FlashMode.TORCH }
            assertKept(running, requested)

            ask(running)
            assertRuns(running)
        }
    }

    @Test
    fun `depth turns on at once`() {
        startWith(DISABLED)
        ask(AUTOMATIC)
        assertRuns(AUTOMATIC)
    }

    @Test
    fun `depth changes before the camera is back from a long enough pause`() {
        startWith(AUTOMATIC)
        ask(DISABLED)

        session.pause()
        elapse(DEPTH_DRAIN_MILLIS - 1)
        session.resume()
        assertKept(running = AUTOMATIC, requested = DISABLED)

        session.pause()
        elapse(DEPTH_DRAIN_MILLIS)
        session.resume()
        assertRuns(DISABLED)
        assertEquals("a running camera saw the change", DISABLED, depthWhenResumed)
    }

    @Test
    fun `a paused session changes its depth once the camera has been off for long enough`() {
        startWith(AUTOMATIC)
        session.pause()
        ask(DISABLED)
        assertKept(running = AUTOMATIC, requested = DISABLED)

        elapse(DEPTH_DRAIN_MILLIS)
        ask(DISABLED)
        assertRuns(DISABLED)
    }

    @Test
    fun `a closing session still has its camera on when the app hears about the pause`() {
        startWith(AUTOMATIC)
        onPaused = { ask(DISABLED) }
        session.beginClose()
        assertEquals(AUTOMATIC, arCoreDepth)
    }

    @Test
    fun `the session resumes in the mode it ran when ARCore refuses the change`() {
        startWith(AUTOMATIC)
        ask(DISABLED)
        session.pause()
        elapse(DEPTH_DRAIN_MILLIS)

        refusal = IllegalStateException("refused")
        session.resume()
        assertTrue(session.isResumed)
        assertKept(running = AUTOMATIC, requested = DISABLED)
    }

    @Test
    fun `the app's own config keeps the mode it asked for`() {
        startWith(AUTOMATIC)
        val config = session.config.setDepthMode(DISABLED)

        refusal = IllegalStateException("refused")
        assertSame(refusal, assertThrows(IllegalStateException::class.java) { session.configure(config) })
        assertEquals(DISABLED, config.depthMode)
        assertRuns(AUTOMATIC)

        refusal = null
        session.configure(config)
        assertEquals(DISABLED, config.depthMode)
        assertKept(running = AUTOMATIC, requested = DISABLED)
    }

    /** The one change that cannot wait: ARCore refuses any depth with such a camera. */
    @Test
    fun `a camera without depth takes it away at once`() {
        startWith(AUTOMATIC)
        session.pause()
        cameraHasDepth = false
        ask(AUTOMATIC)
        assertRuns(DISABLED)
    }

    @Test
    fun `only a running depth waits, and for a second`() {
        val modes = Config.DepthMode.values()
        for (running in modes) for (requested in modes) {
            val kept = KeptDepth(running, requested)
            val changesRunningDepth = running != DISABLED && requested != running
            assertEquals("$kept, camera on", changesRunningDepth, kept.isNeeded(cameraOffMillis = 0))
            assertEquals("$kept, draining", changesRunningDepth, kept.isNeeded(DEPTH_DRAIN_MILLIS - 1))
            assertEquals("$kept, drained", false, kept.isNeeded(DEPTH_DRAIN_MILLIS))
        }
    }

    @Test
    fun `SceneView reads nothing once the app turned depth off, else the raw depth both modes have`() {
        assertEquals(DISABLED, KeptDepth(running = AUTOMATIC, requested = DISABLED).readable)
        assertEquals(DISABLED, KeptDepth(running = RAW_DEPTH_ONLY, requested = DISABLED).readable)
        assertEquals(RAW_DEPTH_ONLY, KeptDepth(running = AUTOMATIC, requested = RAW_DEPTH_ONLY).readable)
        assertEquals(RAW_DEPTH_ONLY, KeptDepth(running = RAW_DEPTH_ONLY, requested = AUTOMATIC).readable)
    }

    @Test
    fun `every depth reader of the SDK goes by what the app asked for`() {
        val sources = File("src/main/java/io/github/sceneview/ar").walk()
            .filter { it.extension == "kt" }
            .associate { it.name to it.readText().replace(Regex("""/\*[\s\S]*?\*/|//[^\n]*"""), "") }
        // These calls give the depth of the mode ARCore runs, whatever the app asked for.
        val arCoreDepth = Regex("""acquire(Raw)?Depth\w*\(|hitTestDepth\(\w+, \w+\)""")
        // Public functions on a Frame, which does not know its session: the app calls them itself.
        val calledByTheApp = setOf("Frame.kt", "ARDepthOfField.kt")
        val readers = mapOf(
            "ArSession.kt" to "if (kept == Config.DepthMode.DISABLED) return null",
            "ARCameraStream.kt" to "when (session.readableDepthMode(session.config))",
            "PlaneDepthOcclusion.kt" to "session.readableDepthMode(config)",
        )
        assertEquals(calledByTheApp + readers.keys, sources.filterValues { arCoreDepth in it }.keys)

        val nodes = mapOf(
            "DepthHitResult.kt" to "acquireRequestedDepthImage(session)",
            "DepthMeshNode.kt" to "frame.acquireRequestedDepthImage(session)",
            "DepthHitResultNode.kt" to "frame.hitTestDepth(xPx, yPx, session)",
            "HitResultNode.kt" to "depthPoint && !depthOff",
            "DragSurface.kt" to "!planeOnly || it.trackable !is DepthPoint",
        )
        for ((file, guard) in readers + nodes) {
            assertTrue("$file must read depth through: $guard", guard in sources.getValue(file))
        }
    }

    @Suppress("UNUSED_PARAMETER")
    @Implements(Session::class)
    class NativeSession {
        @Suppress("FunctionName")
        @Implementation
        protected fun __constructor__(context: Context, features: Set<Session.Feature>) = Unit

        @Implementation
        protected fun configure(config: Config) {
            refusal?.let { throw it }
            arCoreDepth = config.depthMode
        }

        @Implementation
        protected fun getConfig(config: Config) {
            config.depthMode = arCoreDepth
        }

        @Implementation
        protected fun isDepthModeSupported(mode: Config.DepthMode) = mode == DISABLED || cameraHasDepth

        @Implementation
        protected fun resume() {
            depthWhenResumed = arCoreDepth
        }

        @Implementation
        protected fun pause() = Unit

        @Implementation
        protected fun setDisplayGeometry(rotation: Int, width: Int, height: Int) = Unit
    }

    @Implements(Config::class)
    class NativeConfig {
        @RealObject
        private lateinit var config: Config
        private var depthMode = DISABLED

        @Implementation
        protected fun getDepthMode() = depthMode

        @Implementation
        protected fun setDepthMode(mode: Config.DepthMode): Config = config.also { depthMode = mode }
    }

    private companion object {
        var arCoreDepth = DISABLED
        var depthWhenResumed: Config.DepthMode? = null
        var cameraHasDepth = true
        var refusal: Exception? = null
    }
}
