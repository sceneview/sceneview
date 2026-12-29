package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sceneview.readme.BikeScreen
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNoException
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * "The next calls" of README.md, pasted into a new app and opened on a phone held upright:
 * [BikeScreen] is the README's own file. Its model has to come from sceneview.dev, all of it has to
 * show, and each tap has to do what the file says. Look at the pictures too: `next_calls_*.png`.
 */
@RunWith(AndroidJUnit4::class)
class NextCallsRenderTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Before
    fun requireRendering() = RenderTestCapabilities.assumeGpuReadbackAvailable()

    @Test
    fun the_file_shows_what_it_says_in_a_light_theme() = follow(dark = false)

    @Test
    fun the_file_shows_what_it_says_in_a_dark_theme() = follow(dark = true)

    private fun follow(dark: Boolean) {
        assumeOnline()
        StageScreen(dark).use { screen ->
            fun save(shot: Bitmap, step: String) = shot.also {
                GoldenImageComparator().saveToDisk(it, "next_calls_${if (dark) "dark" else "light"}_$step")
            }
            screen.show {
                // What the project template of Android Studio puts around a first screen.
                MaterialTheme(if (dark) darkColorScheme() else lightColorScheme()) {
                    Scaffold(Modifier.fillMaxSize()) { padding -> Box(Modifier.padding(padding)) { BikeScreen() } }
                }
            }
            val opened = save(screen.captureWhenStill(120_000) { frameOfTheBike(screen.capture()) != null }, "opened")
            val bike = checkNotNull(frameOfTheBike(opened)) { "No red bike on the screen" }
            assertTrue("The bike is whole, and fills the width: $bike", bike.left > opened.width / 20 &&
                bike.right < opened.width * 19 / 20 && bike.width() > opened.width / 3)

            tap("Leather saddle")
            val note = save(screen.captureOnceItChanges(opened), "saddle")
            assertNotNull("A note opened", on("Leather saddle") { it.text != null })
            tap("Leather saddle")
            val closed = screen.captureOnceItChanges(note)

            tap("Pedals")
            val pedals = save(screen.captureOnceItChanges(closed), "pedals")
            assertNull("No note", on("Pedals") { it.text != null })

            StageScreen.shell("input tap ${opened.width / 2} ${opened.height * 9 / 10}")
            save(screen.captureOnceItChanges(pedals), "background")
        }
    }

    /** Without a network the file shows its Retry button, and there is nothing to judge. */
    private fun assumeOnline() = try {
        (URL("https://sceneview.dev/").openConnection() as HttpURLConnection).run { responseCode; disconnect() }
    } catch (offline: IOException) {
        assumeNoException(offline)
    }

    private fun StageScreen.captureOnceItChanges(before: Bitmap): Bitmap =
        captureWhenStill { !StageScreen.same(before, capture()) }
            .also { assertTrue("The picture changed", !StageScreen.same(before, it)) }

    /** The box around its frame, the only thing this red. */
    private fun frameOfTheBike(shot: Bitmap): Rect? {
        val box = Rect()
        var count = 0
        for (y in 0 until shot.height step 2) for (x in 0 until shot.width step 2) {
            val pixel = shot.getPixel(x, y)
            if (Color.red(pixel) < 70 || Color.red(pixel) < 2 * maxOf(Color.green(pixel), Color.blue(pixel))) continue
            if (count++ == 0) box.set(x, y, x + 1, y + 1) else box.union(x, y)
        }
        return box.takeIf { count > shot.width * shot.height / 2000 }
    }

    private fun tap(name: String) {
        val box = Rect()
        checkNotNull(on(name) { it.text == null }) { "No \"$name\" on the screen" }.getBoundsInScreen(box)
        StageScreen.shell("input tap ${box.centerX()} ${box.centerY()}")
    }

    /** What TalkBack finds: Compose does not answer `findAccessibilityNodeInfosByText`. */
    private fun on(name: String, where: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        fun AccessibilityNodeInfo.search(): AccessibilityNodeInfo? {
            if ((contentDescription ?: text)?.toString() == name && where(this)) return this
            for (i in 0 until childCount) getChild(i)?.search()?.let { return it }
            return null
        }
        return instrumentation.uiAutomation.rootInActiveWindow?.search()
    }
}
