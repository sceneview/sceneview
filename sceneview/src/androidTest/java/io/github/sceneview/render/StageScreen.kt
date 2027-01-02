package io.github.sceneview.render

import android.app.UiAutomation
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.View
import io.github.sceneview.RenderedFrames
import kotlin.math.abs
import kotlin.math.min

/**
 * A real activity showing Compose content, captured from the display.
 *
 * `SceneView` is judged where an app shows it: a `SurfaceView` or a `TextureView` blended by the
 * system with the Compose UI around it. An offscreen Filament readback sees neither the app behind
 * a see-through view nor the corners a card clips, so these tests read the screen instead.
 */
internal class StageScreen(dark: Boolean) : AutoCloseable {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val scenario: ActivityScenario<ComponentActivity>
    private lateinit var composeView: ComposeView

    private var screen by mutableStateOf<(@Composable () -> Unit)?>(null)
    private var generation by mutableIntStateOf(0)

    init {
        // Before the activity exists, so that it opens with these colours.
        shell("cmd uimode night ${if (dark) "yes" else "no"}")
        // The clock and the gesture bar are drawn over the scene: a minute that passes between two
        // captures would tell them apart, and their pixels would count as the model's.
        shell("settings put secure immersive_mode_confirmations confirmed")
        Thread.sleep(500)
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario.onActivity { activity ->
            @Suppress("DEPRECATION")
            activity.actionBar?.hide()
            WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
            composeView = ComposeView(activity).apply {
                setContent {
                    val current = screen
                    key(generation) { current?.invoke() }
                }
            }
            activity.setContentView(composeView)
        }
    }

    /** Replaces everything on screen: scenes of the previous content are disposed. */
    fun show(content: @Composable () -> Unit) {
        instrumentation.runOnMainSync {
            generation++
            screen = content
        }
    }

    /** Turns the display and waits for the content to follow. */
    fun rotate(wide: Boolean) {
        // Asked of the open activity: a rotation asked before it opens can be lost on the way.
        instrumentation.uiAutomation.setRotation(
            if (wide) UiAutomation.ROTATION_FREEZE_90 else UiAutomation.ROTATION_FREEZE_0
        )
        val deadline = SystemClock.elapsedRealtime() + 10_000
        var isWide: Boolean
        do {
            Thread.sleep(100)
            isWide = !wide
            instrumentation.runOnMainSync {
                if (composeView.width > 0) isWide = composeView.width > composeView.height
            }
        } while (isWide != wide && SystemClock.elapsedRealtime() < deadline)
        check(isWide == wide) { "the screen did not turn: ${shell("settings get system user_rotation").trim()}" }
    }

    /** The content area of the activity, as the display shows it. */
    fun capture(): Bitmap {
        val shot = checkNotNull(instrumentation.uiAutomation.takeScreenshot()) { "no screenshot" }
        val software = shot.copy(Bitmap.Config.ARGB_8888, false)
        val location = IntArray(2)
        var width = 0
        var height = 0
        instrumentation.runOnMainSync {
            composeView.getLocationOnScreen(location)
            width = composeView.width
            height = composeView.height
        }
        val x = location[0].coerceIn(0, software.width - 1)
        val y = location[1].coerceIn(0, software.height - 1)
        return Bitmap.createBitmap(
            software, x, y, min(width, software.width - x), min(height, software.height - y)
        )
    }

    /** A finger drawn across the middle of the content, half its width to the right. */
    fun swipe() {
        val location = IntArray(2)
        var width = 0
        var height = 0
        instrumentation.runOnMainSync {
            composeView.getLocationOnScreen(location)
            width = composeView.width
            height = composeView.height
        }
        val y = location[1] + height / 2
        shell("input swipe ${location[0] + width / 4} $y ${location[0] + width * 3 / 4} $y 600")
    }

    private var downTime = 0L

    /**
     * One event of the fingers at [points], in shares of the content's size. They stay on the
     * screen until an `ACTION_UP`, so a test can change the scene under them.
     */
    fun touch(action: Int, vararg points: Pair<Float, Float>) {
        val location = IntArray(2)
        var width = 0
        var height = 0
        instrumentation.runOnMainSync {
            composeView.getLocationOnScreen(location)
            width = composeView.width
            height = composeView.height
        }
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) downTime = now
        val event = MotionEvent.obtain(
            downTime, now, action, points.size,
            Array(points.size) {
                MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER }
            },
            Array(points.size) {
                MotionEvent.PointerCoords().apply {
                    x = location[0] + points[it].first * width
                    y = location[1] + points[it].second * height
                    pressure = 1f
                    size = 1f
                }
            },
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
        )
        check(instrumentation.uiAutomation.injectInputEvent(event, true)) { "touch refused: $event" }
        event.recycle()
        Thread.sleep(16)
    }

    /**
     * The fingers at [from] go by ([dx], [dy]) and rest there: lifted now, they fling nothing.
     */
    fun drag(from: List<Pair<Float, Float>>, dx: Float, dy: Float = 0f) {
        fun at(share: Float) = from.map { (x, y) -> x + dx * share to y + dy * share }.toTypedArray()
        for (step in 1..20) touch(MotionEvent.ACTION_MOVE, *at(step / 20f))
        repeat(20) { touch(MotionEvent.ACTION_MOVE, *at(1f)) }
    }

    /**
     * Waits for [ready], then for two captures in a row to show the same picture: the models are
     * decoded, framed, and the on-demand loop has parked.
     *
     * Two empty captures are the same picture too, so neither counts while the GPU is still on the
     * first frames. That check reads the last frame but one, so the 1.5 s between two captures
     * covers the last. A scene that stays empty is returned as it is.
     */
    fun captureWhenStill(timeoutMillis: Long = 60_000, ready: () -> Boolean): Bitmap {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (!ready() && System.currentTimeMillis() < deadline) Thread.sleep(250)
        Thread.sleep(1_500)
        var previousIsDrawn = !isGpuBehind()
        var previous = capture()
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(1_500)
            val nextIsDrawn = !isGpuBehind()
            val next = capture()
            if (previousIsDrawn && nextIsDrawn && same(previous, next)) return next
            previousIsDrawn = nextIsDrawn
            previous = next
        }
        return previous
    }

    /** Whether a view on screen waits for the GPU, read before the capture it judges. */
    private fun isGpuBehind(): Boolean {
        var behind = false
        instrumentation.runOnMainSync { behind = RenderedFrames.isAnyGpuBehind() }
        return behind
    }

    /**
     * The two opening scenes have a subject against a flat background. System icons and the
     * gesture bar can be the only marks on an edge-to-edge screen. Check the original capture
     * before leaving the scene. Later pictures only explain a failure and can never pass it.
     */
    fun assertPicture(name: String, shot: Bitmap, contentOnFirstSubmit: Boolean, view: () -> View?) {
        fun hasSubject(image: Bitmap): Boolean {
            val background = image.getPixel(image.width / 8, image.height / 4)
            for (y in image.height / 4 until image.height * 3 / 4 step 8) {
                for (x in image.width / 10 until image.width * 9 / 10 step 8) {
                    if (distance(image.getPixel(x, y), background) > 12) return true
                }
            }
            return false
        }
        if (hasSubject(shot)) {
            if (!contentOnFirstSubmit) throw AssertionError("$name missed content on the first submission")
            return
        }

        fun state(): String {
            var result = "no view"
            instrumentation.runOnMainSync {
                val current = view() ?: return@runOnMainSync
                val frames = RenderedFrames.of(current)
                result = "objects=${current.scene?.renderableCount} submitted=${frames?.submitted} " +
                    "refused=${frames?.refused} busy=${frames?.isGpuBehind}"
            }
            return result
        }
        val start = SystemClock.elapsedRealtime()
        val before = state()
        var later: Bitmap
        var visible: Boolean
        do {
            Thread.sleep(250)
            later = capture()
            visible = hasSubject(later)
        } while (!visible && SystemClock.elapsedRealtime() - start < 10_000)
        val elapsed = SystemClock.elapsedRealtime() - start
        val outcome = if (visible) "visible" else "still empty"
        val after = state()
        GoldenImageComparator().saveToDisk(later, "${name}_later")
        throw AssertionError(
            "$name empty (first content=$contentOnFirstSubmit, $before), $outcome after +${elapsed}ms ($after)"
        )
    }

    override fun close() {
        show { }
        Thread.sleep(300)
        scenario.close()
    }

    companion object {
        fun shell(command: String): String {
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            return ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command))
                .use { it.readBytes().decodeToString() }
        }

        /** Same picture, to the noise of a software compositor: 0.1 % of the sampled pixels. */
        fun same(a: Bitmap, b: Bitmap): Boolean {
            if (a.width != b.width || a.height != b.height) return false
            var sampled = 0
            var different = 0
            for (y in 0 until a.height step 3) {
                for (x in 0 until a.width step 3) {
                    sampled++
                    if (distance(a.getPixel(x, y), b.getPixel(x, y)) > 6) different++
                }
            }
            return different * 1000 <= sampled
        }

        /** Largest channel difference between two colours, alpha left out. */
        fun distance(a: Int, b: Int): Int = maxOf(
            abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)),
            abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)),
            abs((a and 0xFF) - (b and 0xFF)),
        )
    }
}
