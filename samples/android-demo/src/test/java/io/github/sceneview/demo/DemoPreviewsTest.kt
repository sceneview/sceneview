package io.github.sceneview.demo

import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.os.Looper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A cold preview cache must not hold up the first frame of Back from an AR demo (#4461). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DemoPreviewsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val decodeThreads = CopyOnWriteArrayList<Thread>()
    private var decodeGate: CountDownLatch? = null
    private var previewBackground = Color.Unspecified
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val baseResources = context.resources

    @Suppress("DEPRECATION")
    private val resources = object : Resources(
        baseResources.assets, baseResources.displayMetrics, baseResources.configuration,
    ) {
        override fun getDrawable(id: Int, theme: Theme?): Drawable {
            decodeThreads += Thread.currentThread()
            check(decodeGate?.await(TIMEOUT_MS, TimeUnit.MILLISECONDS) != false) { "decode gate timed out" }
            return super.getDrawable(id, theme)
        }
    }

    @Before
    fun clearCache() = DemoPreviews.trimMemory()

    @After
    fun releaseCache() {
        decodeGate?.countDown()
        DemoPreviews.trimMemory()
    }

    @Test
    fun `a cache miss decodes off the main thread`() = runBlocking {
        val bitmap = DemoPreviews.bitmap(resources, requireNotNull(DemoPreviews.resourceFor("ar-rerun")))

        assertTrue(bitmap.width > 0)
        assertFalse("the probe must observe the real drawable decode", decodeThreads.isEmpty())
        assertTrue("decoding must leave the UI thread", decodeThreads.all { it != Looper.getMainLooper().thread })
    }

    @Test
    fun `a cached bitmap is reused until memory is trimmed`() = runBlocking {
        val res = requireNotNull(DemoPreviews.resourceFor("ar-rerun"))
        val first = DemoPreviews.bitmap(resources, res)
        val decodes = decodeThreads.size

        assertSame(first, DemoPreviews.bitmap(resources, res))
        assertEquals("a cache hit must not decode again", decodes, decodeThreads.size)

        DemoPreviews.trimMemory()
        DemoPreviews.bitmap(resources, res)
        assertTrue("trimmed previews must be decoded again", decodeThreads.size > decodes)
    }

    @Test
    fun `a cold preview fades from a neutral placeholder to the picture`() {
        composeRule.mainClock.autoAdvance = false
        decodeGate = CountDownLatch(1)
        val observed = observePreview()

        val placeholder = List(64) { previewBackground }
        assertEquals(
            "the first frame must be neutral without waiting for a decode",
            placeholder,
            pixels(observed.first()!!),
        )
        decodeGate!!.countDown()
        composeRule.waitUntil(timeoutMillis = TIMEOUT_MS) {
            DemoPreviews.cachedBitmap(requireNotNull(DemoPreviews.resourceFor("ar-rerun"))) != null
        }
        composeRule.waitUntil(timeoutMillis = TIMEOUT_MS) {
            composeRule.mainClock.advanceTimeByFrame()
            observed.size > 1
        }
        val expected = pixels(
            BitmapPainter(DemoPreviews.cachedBitmap(requireNotNull(DemoPreviews.resourceFor("ar-rerun")))!!),
            background = previewBackground,
        )
        assertEquals("a newly decoded picture must start at zero opacity", placeholder, pixels(observed.last()!!))
        composeRule.mainClock.advanceTimeBy(SceneViewTokens.Motion.fadeMillis / 2L)
        val halfway = pixels(observed.last()!!)
        assertFalse("the picture must become visible during the fade", halfway == placeholder)
        assertFalse("the picture must not jump to full opacity", halfway == expected)
        composeRule.mainClock.advanceTimeBy(SceneViewTokens.Motion.fadeMillis.toLong())
        assertEquals(expected, pixels(observed.last()!!))
        assertFalse(decodeThreads.isEmpty())
        assertTrue(decodeThreads.all { it != Looper.getMainLooper().thread })
    }

    @Test
    fun `a warm preview is available in the first composition`() {
        runBlocking { DemoPreviews.bitmap(resources, requireNotNull(DemoPreviews.resourceFor("ar-rerun"))) }
        val decodes = decodeThreads.size

        val observed = observePreview()

        assertNotNull(observed.first())
        assertEquals(
            "a cache hit must be fully visible without a fade",
            pixels(
                BitmapPainter(DemoPreviews.cachedBitmap(requireNotNull(DemoPreviews.resourceFor("ar-rerun")))!!),
                previewBackground,
            ),
            pixels(observed.first()!!),
        )
        assertEquals("the first frame reuses the cache", decodes, decodeThreads.size)
    }

    @Test
    fun `a theme change keeps the visible rail picture until its replacement is decoded`() {
        val light = requireNotNull(DemoPreviews.resourceFor("cosmos", dark = false))
        val dark = requireNotNull(DemoPreviews.resourceFor("cosmos", dark = true))
        val initial = runBlocking { DemoPreviews.bitmap(resources, light) }
        val gate = CountDownLatch(1)
        decodeGate = gate
        var useDark by mutableStateOf(false)
        val observed = CopyOnWriteArrayList<Painter>()
        composeRule.setContent {
            CompositionLocalProvider(LocalContext provides previewContext) {
                SceneViewDemoTheme(darkTheme = useDark) {
                    val painter = requireNotNull(previewPainterFor("cosmos", useDark))
                    SideEffect { observed += painter }
                }
            }
        }
        val expected = pixels(BitmapPainter(initial))
        assertEquals(expected, pixels(observed.first()))
        // The card itself must keep the picture even if the LRU has evicted it.
        DemoPreviews.trimMemory()
        composeRule.runOnIdle { useDark = true }
        composeRule.waitForIdle()
        assertNull(DemoPreviews.cachedBitmap(dark))
        assertEquals(expected, pixels(observed.last()))

        val beforeDecode = observed.size
        gate.countDown()
        composeRule.waitUntil(timeoutMillis = TIMEOUT_MS) {
            DemoPreviews.cachedBitmap(dark) != null && observed.size > beforeDecode
        }
        val replacement = requireNotNull(DemoPreviews.cachedBitmap(dark))
        assertEquals(pixels(BitmapPainter(replacement)), pixels(observed.last()))
    }

    @Test
    fun `a shared model poster is reused across themes`() {
        val res = requireNotNull(DemoPreviews.resourceFor("ar-plane-node"))
        runBlocking { DemoPreviews.bitmap(resources, res) }
        val decodes = decodeThreads.size
        var dark by mutableStateOf(false)
        val observed = CopyOnWriteArrayList<Pair<Boolean, Painter?>>()
        val demo = ALL_DEMOS.first { it.id == "ar-plane-node" }
        composeRule.setContent {
            CompositionLocalProvider(LocalContext provides previewContext) {
                val painter = demo.previewPainter(dark = dark)
                SideEffect { observed += dark to painter }
            }
        }
        composeRule.waitForIdle()
        composeRule.runOnIdle { dark = true }
        composeRule.waitForIdle()

        assertEquals(pixels(observed.first().second!!), pixels(observed.first { it.first }.second!!))
        assertEquals("changing theme must not decode another picture", decodes, decodeThreads.size)
    }

    @Test
    fun `a demo without a capture leaves the card background visible`() {
        val demo = ALL_DEMOS.first { it.id == "point-and-ask" }.copy(id = "synthetic-missing-demo")
        assertNull("synthetic fixture has no registered preview", DemoPreviews.previews[demo.id])
        val observed = CopyOnWriteArrayList<Painter?>()
        composeRule.setContent {
            val painter = demo.previewPainter(dark = false)
            SideEffect { observed += painter }
        }

        assertFalse(observed.isEmpty())
        observed.forEach { assertNull(it) }
    }

    @Test
    fun `theme variants keep the same subject and choose the matching resource`() {
        assertEquals(R.drawable.preview_ar_splat_room_light, DemoPreviews.resourceFor("ar-splat-room", false))
        assertEquals(R.drawable.preview_ar_splat_room_dark, DemoPreviews.resourceFor("ar-splat-room", true))
        assertEquals(R.drawable.preview_point_and_ask_light, DemoPreviews.resourceFor("point-and-ask", false))
        assertEquals(R.drawable.preview_point_and_ask_dark, DemoPreviews.resourceFor("point-and-ask", true))
        assertEquals(R.drawable.preview_custom_geometry_light, DemoPreviews.resourceFor("custom-geometry", false))
        assertEquals(R.drawable.preview_custom_geometry_dark, DemoPreviews.resourceFor("custom-geometry", true))
        assertFalse(DemoPreviews.isCutout("custom-geometry"))
        assertNull(DemoPreviews.resourceFor("synthetic-missing-demo", false))
        assertNull(DemoPreviews.resourceFor("synthetic-missing-demo", true))
    }

    @Test
    fun `set A cards use their supplied theme captures while blocked AR sessions show generated cards`() {
        val captures = mapOf(
            "model-viewer" to (R.drawable.preview_model_viewer_light to R.drawable.preview_model_viewer_dark),
            "lighting" to (R.drawable.preview_lighting_light to R.drawable.preview_lighting_dark),
            "camera-gestures" to (R.drawable.preview_camera_gestures_light to R.drawable.preview_camera_gestures_dark),
            "camera-path" to (R.drawable.preview_camera_path_light to R.drawable.preview_camera_path_dark),
            "model-thumbnails" to (R.drawable.preview_model_thumbnails_light to R.drawable.preview_model_thumbnails_dark),
            "animation-physics" to (R.drawable.preview_animation_physics_light to R.drawable.preview_animation_physics_dark),
            "contact-shadow-preview" to (R.drawable.preview_contact_shadow_preview_light to R.drawable.preview_contact_shadow_preview_dark),
            "ar-placement" to (R.drawable.preview_ar_placement_light to R.drawable.preview_ar_placement_dark),
            "ar-surfaces" to (R.drawable.preview_ar_surfaces_light to R.drawable.preview_ar_surfaces_dark),
        )
        captures.forEach { (id, pair) ->
            assertEquals(id, pair.first, DemoPreviews.resourceFor(id, false))
            assertEquals(id, pair.second, DemoPreviews.resourceFor(id, true))
            assertFalse("$id is a scene capture", DemoPreviews.isCutout(id))
        }
        val generated = mapOf(
            "ar-cloud-anchor" to (R.drawable.preview_ar_cloud_anchor_light to R.drawable.preview_ar_cloud_anchor_dark),
            "ar-geospatial-anchors" to (R.drawable.preview_ar_geospatial_anchors_light to R.drawable.preview_ar_geospatial_anchors_dark),
            "ar-image-stabilization" to (R.drawable.preview_ar_image_stabilization_light to R.drawable.preview_ar_image_stabilization_dark),
        )
        generated.forEach { (id, pair) ->
            assertEquals(id, pair.first, DemoPreviews.resourceFor(id, false))
            assertEquals(id, pair.second, DemoPreviews.resourceFor(id, true))
        }
    }

    @Test
    fun `a cutout leaves its margin transparent on any card background`() {
        val res = R.drawable.demo_image_custom_geometry
        runBlocking { DemoPreviews.bitmap(resources, res) }
        val observed = CopyOnWriteArrayList<Painter?>()
        composeRule.setContent {
            CompositionLocalProvider(LocalContext provides previewContext) {
                val painter = previewPainterForResource(res, cutout = true)
                SideEffect { observed += painter }
            }
        }
        val painter = observed.first()!!
        for (ground in listOf(Color.White, Color.DarkGray)) {
            val rendered = pixels(painter, ground)
            assertEquals(ground, rendered.first())
            assertEquals(ground, rendered.last())
            assertTrue("the fitted product is visible", rendered.any { it != ground })
        }
    }

    private val previewContext: Context
        get() = object : ContextWrapper(context) {
            override fun getResources(): Resources = this@DemoPreviewsTest.resources
        }

    private fun observePreview(): List<Painter?> {
        val observed = CopyOnWriteArrayList<Painter?>()
        val demo = ALL_DEMOS.first { it.id == "ar-rerun" }
        composeRule.setContent {
            CompositionLocalProvider(LocalContext provides previewContext) {
                SceneViewDemoTheme(darkTheme = false) {
                    val background = MaterialTheme.colorScheme.surfaceContainer
                    val painter = demo.previewPainter(dark = false)
                    SideEffect {
                        previewBackground = background
                        observed += painter
                    }
                }
            }
        }
        return observed
    }

    /** Draw the actual painter, including animation opacity, without a device screenshot. */
    private fun pixels(painter: Painter, background: Color = Color.Transparent): List<Color> {
        val image = ImageBitmap(8, 8)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(8f, 8f)) {
            drawRect(background)
            with(painter) { draw(size) }
        }
        val pixels = image.toPixelMap()
        return List(64) { pixels[it % 8, it / 8] }
    }

    private companion object {
        const val TIMEOUT_MS = 5_000L
    }
}
