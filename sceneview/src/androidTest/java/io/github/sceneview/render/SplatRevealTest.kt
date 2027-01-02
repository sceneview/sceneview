@file:OptIn(ExperimentalSceneViewApi::class)

package io.github.sceneview.render

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.SceneView
import io.github.sceneview.core.splat.SplatCloud
import io.github.sceneview.math.Position
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SplatRevealTest {
    private val output = GoldenImageComparator()
    private val areas = linkedMapOf<String, Int>()

    @Test
    fun wallUpdatesDuringReveal() {
        val cloud = wall()
        StageScreen(dark = true).use { screen ->
            val mask = animate(screen, cloud, byHeight = true)
            val count = animate(screen, cloud, byHeight = false)
            val full = areas.getValue("shownSplats-reference")
            val noise = full / 100
            var previous = 0
            var growing = 0
            for (area in mask) {
                if (area > previous + noise && area < full - noise) {
                    growing++
                    previous = area
                }
            }
            assertTrue("Expected three growing partial masks: $areas", growing >= 3)
            // Fewer splats are larger ones: the wall stays whole. If no sort lands during the
            // sweep, only its first rows show.
            assertTrue("Expected three whole walls: $areas", count.count { it > full * 9 / 10 } >= 3)
            assertTrue("Empty mask left visible splats: $areas", areas.getValue("shownSplats-empty") <= noise)
            for (name in listOf("shownSplats-final", "shownSplats-restored", "splatCount-final")) {
                assertTrue(
                    "$name should show the entire wall: $areas",
                    areas.getValue(name) in full * 9 / 10..full * 11 / 10,
                )
            }
        }
    }

    private fun animate(screen: StageScreen, cloud: SplatCloud, byHeight: Boolean): List<Int> {
        val name = if (byHeight) "shownSplats" else "splatCount"
        var limit by mutableIntStateOf(if (byHeight) 0 else 200)
        var start = -1L
        var finished = false
        screen.show {
            Box(
                Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                val engine = rememberEngine()
                val camera = rememberCameraNode(engine) {
                    position = Position(z = 3f)
                    lookAt(Position(0f))
                    focalLength = 35.0
                }
                SceneView(
                    modifier = Modifier.aspectRatio(1f),
                    engine = engine,
                    cameraNode = camera,
                    cameraManipulator = null,
                    autoCenterContent = false,
                    frameRatePolicy = FrameRatePolicy.Continuous(),
                    // Write after submission so Compose applies the next mask between renders.
                    onFrame = { now ->
                        if (!finished) {
                            if (start < 0) start = now
                            val elapsed = now - start
                            val fraction = (elapsed.toFloat() / SWEEP_NANOS).coerceIn(0f, 1f)
                            limit = (200 + (TOTAL - 200) * fraction).toInt()
                            finished = limit == TOTAL
                        }
                    },
                ) {
                    val n = limit
                    val mask = remember(n) {
                        if (byHeight && n >= 0) BooleanArray(TOTAL) { it < n } else null
                    }
                    SplatNode(
                        splatCloud = cloud,
                        shownSplats = mask,
                        splatCount = if (byHeight) TOTAL else n,
                        apply = { adaptiveDetail = false },
                    )
                }
            }
        }

        // Encoding PNGs during the sweep can cost several frames on a software GPU.
        val shots = linkedMapOf<String, Bitmap>()
        val deadline = SystemClock.elapsedRealtime() + 30_000
        for (percent in 10..90 step 10) {
            while (limit < TOTAL * percent / 100 && SystemClock.elapsedRealtime() < deadline) {
                Thread.sleep(10)
            }
            if (limit == TOTAL || SystemClock.elapsedRealtime() >= deadline) break
            val requested = limit
            if (shots.containsKey("$name-during-$requested")) continue
            val shot = screen.capture()
            if (limit == TOTAL) {
                shot.recycle()
                break
            }
            shots["$name-during-$requested"] = shot
        }
        val during = shots.map { (key, shot) -> measure(key, shot) }
        while (limit < TOTAL && SystemClock.elapsedRealtime() < deadline) Thread.sleep(20)
        assertTrue("$name stalled at $limit: $areas", limit == TOTAL)
        fun settled(label: String) {
            val shot = screen.captureWhenStill(timeoutMillis = 8_000) { true }
            val side = minOf(shot.width, shot.height)
            val area = measure("$name-$label", shot)
            if (label == "reference") {
                // The wall spans about three quarters of the square viewport in each direction.
                assertTrue("Reference wall too small: $areas", area > side * side / 4)
            }
        }
        settled("final")
        if (byHeight) {
            limit = 0
            settled("empty")
            limit = TOTAL
            settled("restored")
            limit = -1 // Unfiltered reference, independent of the mask.
            settled("reference")
        }
        return during
    }

    private fun measure(name: String, shot: Bitmap): Int {
        val row = IntArray(shot.width)
        var area = 0
        for (y in 0 until shot.height) {
            shot.getPixels(row, 0, row.size, 0, y, row.size, 1)
            for (pixel in row) {
                if (maxOf(Color.red(pixel), Color.blue(pixel)) > Color.green(pixel) + 35) area++
            }
        }
        areas[name] = area
        Log.i("SplatReveal", "$name pixels=$area")
        output.saveToDisk(shot, name)
        shot.recycle()
        return area
    }

    private fun wall(): SplatCloud {
        val positions = FloatArray(TOTAL * 3)
        val colors = FloatArray(TOTAL * 3)
        for (i in 0 until TOTAL) {
            val height = (i / 140) / 139f
            positions[3 * i] = (i % 140 / 139f - 0.5f) * 1.6f
            positions[3 * i + 1] = (height - 0.5f) * 1.6f
            colors[3 * i] = 1f - height
            colors[3 * i + 1] = 0.03f
            colors[3 * i + 2] = height
        }
        return SplatCloud(
            count = TOTAL,
            positions = positions,
            scales = FloatArray(TOTAL * 3) { 0.009f },
            rotations = FloatArray(TOTAL * 4) { if (it % 4 == 3) 1f else 0f },
            colors = colors,
            opacities = FloatArray(TOTAL) { 1f },
        )
    }

    private companion object {
        const val TOTAL = 140 * 140

        // The limit still changes on every frame. On a slow emulator the first sort can take 0.4 s and
        // a picture 0.8 s: a 2 s sweep then ended with only two pictures after that sort.
        const val SWEEP_NANOS = 6_000_000_000L
    }
}
