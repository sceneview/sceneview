package io.github.sceneview.render

import android.net.Uri
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.google.android.filament.View
import io.github.sceneview.RenderInvalidator
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.sceneview.SceneScope
import io.github.sceneview.SceneStage
import io.github.sceneview.SceneView
import io.github.sceneview.StageLook
import io.github.sceneview.rememberModelInstance
import org.junit.AfterClass
import org.junit.BeforeClass
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * TEMPORARY — not for merge. Renders the default look on real products, before and after, in a
 * full screen, in cards and in a list, for a human to judge. Downloads its models from the
 * `assets-v1` release.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class DefaultLookJudgeTest {

    private class Product(val label: String, val location: String?)

    private class Palette(
        val dark: Boolean,
        val top: Color,
        val bottom: Color,
        val card: Color,
        val text: Color,
        val muted: Color,
    )

    private val comparator = GoldenImageComparator()

    @Test
    fun a_after_light() = sheets(LIGHT, after = true, full = true)

    @Test
    fun b_after_dark() = sheets(DARK, after = true, full = true)

    @Test
    fun c_before_light() = sheets(LIGHT, after = false, full = false)

    @Test
    fun d_before_dark() = sheets(DARK, after = false, full = false)

    @Test
    fun e_variants() {
        val vase = products.first { it.label == "vase_light" }
        val headphones = products.first { it.label == "headphones_black" }
        val lamp = products.first { it.label == "lamp_tall" }
        val defaults = Look()
        StageScreen(dark = false).use { screen ->
            fun variant(name: String, product: Product = vase, change: () -> Unit) {
                InstrumentationRegistry.getInstrumentation().runOnMainSync {
                    defaults.apply()
                    change()
                }
                screen.full(LIGHT, product, after = true, name = "variant_$name")
            }
            variant("a_dpcf_soft_0.05") {
                StageLook.shadowType = View.ShadowType.DPCF
                StageLook.shadowSoftness = 0.05f
            }
            variant("b_dpcf_soft_0.4") {
                StageLook.shadowType = View.ShadowType.DPCF
                StageLook.shadowSoftness = 0.4f
            }
            variant("c_pcss_soft_0.1") { StageLook.shadowSoftness = 0.1f }
            variant("d_pcss_soft_0.3") { }
            variant("e_pcss_soft_0.8") { StageLook.shadowSoftness = 0.8f }
            variant("f_pcss_soft_0.3_scale_3") { StageLook.penumbraScale = 3f }
            variant("g_vsm_blur_8") {
                StageLook.shadowType = View.ShadowType.VSM
                StageLook.vsmBlurWidth = 8f
            }
            variant("h_vsm_blur_24") {
                StageLook.shadowType = View.ShadowType.VSM
                StageLook.vsmBlurWidth = 24f
            }
            variant("i_pcss_el_80") { StageLook.keyElevationDegrees = 80f }
            variant("j_pcss_el_60") { StageLook.keyElevationDegrees = 60f }
            variant("k_pcss_az_-60") { StageLook.keyAzimuthDegrees = -60f }
            variant("l_pcss_map_2048") { StageLook.shadowMapSize = 2048 }
            variant("m_pcss_shadow_0.4") { StageLook.shadowIntensityOnLight = 0.4f }
            variant("n_slack_1") { StageLook.orbitSlack = 1f }
            variant("o_headphones_vsm_24", headphones) {
                StageLook.shadowType = View.ShadowType.VSM
                StageLook.vsmBlurWidth = 24f
            }
            variant("p_lamp_vsm_24", lamp) {
                StageLook.shadowType = View.ShadowType.VSM
                StageLook.vsmBlurWidth = 24f
            }
            variant("q_lamp_pcss_el_80", lamp) { StageLook.keyElevationDegrees = 80f }
            variant("r_camera_az_40") { StageLook.cameraAzimuthDegrees = 40f }
            InstrumentationRegistry.getInstrumentation().runOnMainSync { defaults.apply() }
        }
    }

    /** The numbers of [StageLook] as the library ships them. */
    private class Look {
        val softness = StageLook.shadowSoftness
        val onLight = StageLook.shadowIntensityOnLight
        val keyElevation = StageLook.keyElevationDegrees
        val keyAzimuth = StageLook.keyAzimuthDegrees
        val cameraAzimuth = StageLook.cameraAzimuthDegrees
        val slack = StageLook.orbitSlack
        val type = StageLook.shadowType
        fun apply() {
            StageLook.shadowSoftness = softness
            StageLook.shadowIntensityOnLight = onLight
            StageLook.keyElevationDegrees = keyElevation
            StageLook.keyAzimuthDegrees = keyAzimuth
            StageLook.cameraAzimuthDegrees = cameraAzimuth
            StageLook.orbitSlack = slack
            StageLook.shadowType = type
            StageLook.penumbraScale = 1f
            StageLook.vsmBlurWidth = 0f
            StageLook.shadowMapSize = 0
        }
    }

    /**
     * Time to the first frame presented with the model, and frames presented at rest, with the
     * stage and without, in alternation. On a software GPU: read the difference, not the values.
     */
    @Test
    fun f_cost() {
        val lines = StringBuilder("stage,trial,firstModelFrameMs,framesInThreeSecondsAtRest\n")
        StageScreen(dark = false).use { screen ->
            for (trial in 0 until 8) {
                val staged = trial % 2 == 1
                val modelAt = AtomicLong(0)
                val firstFrameAt = AtomicLong(0)
                val frames = AtomicInteger()
                screen.show {
                    val onFrame: (Long) -> Unit = {
                        if (modelAt.get() != 0L) {
                            firstFrameAt.compareAndSet(0, System.nanoTime())
                            frames.incrementAndGet()
                        }
                    }
                    Box(Modifier.fillMaxSize().background(LIGHT.top)) {
                        val content: @Composable SceneScope.() -> Unit = {
                            rememberModelInstance(modelLoader, "khronos_fox.glb")?.let { instance ->
                                LaunchedEffect(instance) { modelAt.set(System.nanoTime()) }
                                ModelNode(modelInstance = instance, autoAnimate = false)
                            }
                        }
                        if (staged) {
                            SceneView(Modifier.fillMaxSize(), onFrame = onFrame, content = content)
                        } else {
                            SceneView(
                                Modifier.fillMaxSize(), onFrame = onFrame,
                                stage = SceneStage.None, content = content
                            )
                        }
                    }
                }
                val deadline = System.currentTimeMillis() + 90_000
                while (firstFrameAt.get() == 0L && System.currentTimeMillis() < deadline) Thread.sleep(50)
                Thread.sleep(4_000)
                val settled = frames.get()
                Thread.sleep(3_000)
                val first = (firstFrameAt.get() - modelAt.get()) / 1_000_000.0
                lines.append("${if (staged) "studio" else "none"},$trial,$first,${frames.get() - settled}\n")
            }
        }
        Log.i(TAG, lines.toString())
        File(GoldenImageComparator.outputDir(), "judge_cost.csv").writeText(lines.toString())
    }

    private fun sheets(palette: Palette, after: Boolean, full: Boolean) {
        StageScreen(palette.dark).use { screen ->
            val tag = "${if (after) "after" else "before"}_${if (palette.dark) "dark" else "light"}"
            screen.sheet("${tag}_cards", products.size) { loaded ->
                Page(palette, "Cards") {
                    for (pair in products.chunked(2)) {
                        Row(
                            Modifier.fillMaxWidth().weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            for (product in pair) {
                                Box(
                                    Modifier.weight(1f).fillMaxSize()
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(palette.card)
                                ) {
                                    Stage(Modifier.fillMaxSize(), product, after, loaded, units = 1f)
                                    Label(product.label, palette.muted, Modifier.padding(10.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
            screen.sheet("${tag}_list", products.size) { loaded ->
                Page(palette, "List") {
                    for (product in products) {
                        Row(
                            Modifier.fillMaxWidth().weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
                                    .background(palette.card)
                            ) {
                                Stage(Modifier.fillMaxSize(), product, after, loaded, units = 1f)
                            }
                            Spacer(Modifier.width(16.dp))
                            Column {
                                BasicText(
                                    product.label,
                                    style = TextStyle(palette.text, 17.sp, FontWeight.Medium)
                                )
                                BasicText("In stock", style = TextStyle(palette.muted, 14.sp))
                            }
                        }
                    }
                }
            }
            screen.sheet("${tag}_banners", 3) { loaded ->
                Page(palette, "Banners") {
                    for (product in listOf(products[2], products[5], products[0])) {
                        Box(
                            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(20.dp))
                                .background(palette.card)
                        ) {
                            Stage(Modifier.fillMaxSize(), product, after, loaded, units = null)
                            Label(product.label, palette.muted, Modifier.padding(10.dp))
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
            if (full) {
                for (product in products) {
                    screen.full(palette, product, after, "${tag}_full_${product.label}")
                }
            }
        }
    }

    private fun StageScreen.full(palette: Palette, product: Product, after: Boolean, name: String) =
        sheet(name, 1) { loaded ->
            Box(
                Modifier.fillMaxSize()
                    .background(Brush.verticalGradient(listOf(palette.top, palette.bottom)))
            ) {
                Stage(Modifier.fillMaxSize(), product, after, loaded, units = null)
                Label(name, palette.muted, Modifier.padding(16.dp))
            }
        }

    private fun StageScreen.sheet(
        name: String,
        models: Int,
        content: @Composable (loaded: AtomicInteger) -> Unit
    ) {
        val loaded = AtomicInteger()
        try {
            show { content(loaded) }
            val started = System.currentTimeMillis()
            val deadline = started + 60_000
            while (loaded.get() < models && System.currentTimeMillis() < deadline) Thread.sleep(250)
            Thread.sleep(5_000)
            val image = captureWhenStill(timeoutMillis = 30_000) { true }
            comparator.saveToDisk(image, "judge_$name")
            Log.i(
                TAG,
                "$name: ${loaded.get()}/$models models, ${image.width}x${image.height}, " +
                    "${System.currentTimeMillis() - started} ms"
            )
        } catch (failure: Throwable) {
            Log.e(TAG, "$name failed", failure)
        }
    }

    @Composable
    private fun Page(palette: Palette, title: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
        Column(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(palette.top, palette.bottom)))
                .padding(16.dp)
        ) {
            BasicText(title, style = TextStyle(palette.text, 24.sp, FontWeight.SemiBold))
            Spacer(Modifier.height(12.dp))
            content()
        }
    }

    @Composable
    private fun Label(text: String, color: Color, modifier: Modifier) {
        BasicText(text, modifier, style = TextStyle(color, 12.sp))
    }

    /** The first example of the README, with nothing set — or the same call without a stage. */
    @Composable
    private fun Stage(
        modifier: Modifier,
        product: Product,
        after: Boolean,
        loaded: AtomicInteger,
        units: Float?,
    ) {
        // `loaded` counts the scenes that presented a frame with their model in them. An on-demand
        // scene presents two and parks.
        val state = remember { IntArray(2) }
        val onFrame: (Long) -> Unit = {
            if (state[0] == 1 && ++state[1] == 1) loaded.incrementAndGet()
        }
        val mark = { state[0] = 1 }
        // A software GPU builds the programs of a model over seconds, longer than the settle
        // tail of an on-demand scene: the sheet asks for frames until the picture is finished.
        val invalidator = remember { RenderInvalidator() }
        LaunchedEffect(invalidator) {
            repeat(30) {
                delay(500)
                invalidator.requestRender()
            }
        }
        if (after) {
            SceneView(modifier, onFrame = onFrame, renderInvalidator = invalidator) {
                Model(product, mark, units)
            }
        } else {
            SceneView(
                modifier, onFrame = onFrame, renderInvalidator = invalidator,
                stage = SceneStage.None
            ) { Model(product, mark, units) }
        }
    }

    @Composable
    private fun SceneScope.Model(product: Product, loaded: () -> Unit, units: Float?) {
        val location = product.location ?: return
        rememberModelInstance(modelLoader, location)?.let { instance ->
            LaunchedEffect(instance) { loaded() }
            ModelNode(modelInstance = instance, autoAnimate = false, scaleToUnits = units)
        }
    }

    companion object {
        private const val TAG = "DefaultLookJudge"
        private const val RELEASE = "https://github.com/sceneview/sceneview/releases/download/assets-v1/"

        private val LIGHT = Palette(
            dark = false,
            top = Color(0xFFFBF8F3), bottom = Color(0xFFEDE6DA), card = Color(0xFFFFFFFF),
            text = Color(0xFF1C1B1A), muted = Color(0xFF6F6A62),
        )
        private val DARK = Palette(
            dark = true,
            top = Color(0xFF17181C), bottom = Color(0xFF0E0F12), card = Color(0xFF24262C),
            text = Color(0xFFF1F1F3), muted = Color(0xFF9A9CA5),
        )

        private lateinit var products: List<Product>

        @JvmStatic
        @BeforeClass
        fun prepare() {
            Log.i(TAG, "display before: " + StageScreen.shell("wm size") + StageScreen.shell("wm density"))
            StageScreen.shell("wm size 720x1280")
            StageScreen.shell("wm density 280")
            Thread.sleep(2_000)
            val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
            fun remote(label: String, sha256: String): Product {
                val file = File(cache, "judge_$label.glb")
                val location = runCatching {
                    if (!file.exists() || file.length() == 0L) {
                        URL(RELEASE + sha256).openStream().use { input ->
                            file.outputStream().use { input.copyTo(it) }
                        }
                    }
                    Uri.fromFile(file).toString()
                }.onFailure { Log.e(TAG, "download of $label failed", it) }.getOrNull()
                Log.i(TAG, "$label: ${file.length()} bytes")
                return Product(label, location)
            }
            products = listOf(
                remote("vase_light", "78491964f91c50434c32ac20abd4ec2185537008b1e399bb62bb139a8c62bd26"),
                remote("headphones_black", "ee80c833c6604c73b398c9d3f552342bc0339a1c1ad47da6e639d996c9030be7"),
                remote("trumpet_metal", "78c20f012089c2b011ae58df8fef34ce3d7674ba15eaa9fdb3b9097e91f79d4b"),
                remote("sunglasses_glass", "25d72dd0869c99f94a3c0d6dfe0707714eca056e531f6ff77e7545719c86ab8c"),
                remote("laptop_flat", "a7a8e9aa65bf7844f399c02772f72c4bd44e8dd02da846042c73c6d227ee2fb5"),
                remote("lamp_tall", "b4454ea0337324fa21e90dc8bc8455b108de9d6d6c8d6d0a61b392e23f40f296"),
                remote("toycar_tiny", "8f5bd4830ee22b310c4b84cfe9cd82b818704d24dd2530dcc3f4a428665d945f"),
                Product("fox_huge", "khronos_fox.glb"),
                remote("kettle_glass", "512b170f6ca6273b4b1f986610fd4162df53210781fa29852e7a6ed8eac9a5ef"),
                remote("airpods_white", "3dc5fe166ad944f7e47e0e4aa39806390f954be749635d8ea08677629fe8c5e2"),
            )
        }

        @JvmStatic
        @AfterClass
        fun restore() {
            StageScreen.shell("wm size reset")
            StageScreen.shell("wm density reset")
            StageScreen.shell("cmd uimode night no")
        }
    }
}
