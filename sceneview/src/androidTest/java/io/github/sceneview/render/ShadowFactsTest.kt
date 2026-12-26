package io.github.sceneview.render

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as PxSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberModelInstance
import io.github.sceneview.rememberView
import kotlinx.coroutines.delay
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.URL

/** TEMPORARY, never merged: the dark series of the stage's ground. */
@RunWith(AndroidJUnit4::class)
class ShadowFactsTest {
    private val comparator = GoldenImageComparator()
    private val night = Color(0xFF14161B)
    private val navy = Color(0xFF0B1E4A)

    private fun fetch(name: String, url: String): String? = runCatching {
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val file = File(cache, "$name.glb")
        URL(url).openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
        Uri.fromFile(file).toString()
    }.getOrNull()

    private fun shoot(
        name: String,
        behind: Modifier = Modifier.background(night),
        still: Boolean = true,
        tweak: ((View, Engine) -> Unit)? = null,
        scene: @Composable SceneScope.() -> Unit,
    ) {
        StageScreen(dark = true).use { screen ->
            screen.show {
                Box(Modifier.fillMaxSize().then(behind)) {
                    val engine = rememberEngine()
                    val view = rememberView(engine)
                    if (tweak != null) LaunchedEffect(view) {
                        delay(1_500)
                        tweak(view, engine)
                    }
                    SceneView(
                        Modifier.fillMaxSize(),
                        engine = engine,
                        view = view,
                        stage = SceneStage(darkBackground = true),
                        frameRatePolicy = FrameRatePolicy.Continuous(),
                    ) { scene() }
                }
            }
            Thread.sleep(40_000)
            val shot = if (still) screen.captureWhenStill(timeoutMillis = 30_000) { true } else screen.capture()
            comparator.saveToDisk(shot, "facts_$name")
        }
    }

    @Composable
    private fun SceneScope.Model(location: String?, animate: Boolean = false) {
        location ?: return
        rememberModelInstance(modelLoader, location)?.let { instance ->
            ModelNode(modelInstance = instance, autoAnimate = animate, scaleToUnits = 1f)
        }
    }

    @Composable
    private fun SceneScope.Table() {
        CubeNode(size = Size(1f, 0.08f, 0.7f), position = Position(0f, 0.5f, 0f))
        for (x in listOf(-0.44f, 0.44f)) for (z in listOf(-0.29f, 0.29f)) {
            CubeNode(size = Size(0.07f, 0.46f, 0.07f), position = Position(x, 0.23f, z))
        }
    }

    @Test
    fun facts() {
        val khronos = "https://raw.githubusercontent.com/KhronosGroup/glTF-Sample-Assets/main/Models/"
        val chair = fetch("chair", khronos + "SheenChair/glTF-Binary/SheenChair.glb")
        val flowers = fetch("flowers", khronos + "GlassVaseFlowers/glTF-Binary/GlassVaseFlowers.glb")
        val lantern = fetch("lantern", khronos + "Lantern/glTF-Binary/Lantern.glb")
        StageScreen.shell("wm size 720x1280")
        StageScreen.shell("wm density 280")
        Thread.sleep(2_000)
        val picture = Modifier.drawBehind {
            drawRect(Brush.linearGradient(listOf(Color(0xFF3A1C4A), Color(0xFF0E3B43), Color(0xFF5A3A12))))
            val cell = size.width / 9f
            for (i in 0 until 9) for (j in 0 until 18) if ((i + j) % 2 == 0) {
                drawRect(Color(0x30FFFFFF), Offset(i * cell, j * cell), PxSize(cell, cell))
            }
        }
        try {
            shoot("chair") { Model(chair) }
            shoot("vase") { Model(flowers) }
            shoot("lantern") { Model(lantern) }
            shoot("two_apart") {
                CubeNode(size = Size(0.4f), position = Position(x = -1.2f, y = 0.2f))
                CubeNode(size = Size(0.4f), position = Position(x = 1.2f, y = 0.2f), rotation = Rotation(y = 30f))
            }
            shoot("robot", still = false) { Model("robot_expressive.glb", animate = true) }
            shoot("table") { Table() }
            shoot("chair_navy", behind = Modifier.background(navy)) { Model(chair) }
            shoot("table_navy", behind = Modifier.background(navy)) { Table() }
            shoot("chair_picture", behind = picture) { Model(chair) }
            shoot("table_picture", behind = picture) { Table() }
            shoot("table_linear", tweak = { view, engine ->
                view.colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.Linear()).build(engine)
            }) { Table() }
            shoot("table_aces", tweak = { view, engine ->
                view.colorGrading = ColorGrading.Builder().toneMapper(ToneMapper.ACESLegacy()).build(engine)
            }) { Table() }
            shoot("table_no_post", tweak = { view, _ -> view.isPostProcessingEnabled = false }) { Table() }
        } finally {
            StageScreen.shell("wm size reset")
            StageScreen.shell("wm density reset")
        }
    }
}
