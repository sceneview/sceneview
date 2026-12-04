package io.github.sceneview.demo

import android.content.res.Resources
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.md_theme_dark_surfaceContainer
import io.github.sceneview.demo.theme.md_theme_light_surfaceContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One truthful image per registered demo, shared by every discovery surface and theme.
 * See DEMO_IMAGES.md for the model/capture provenance and the outstanding capture list.
 * A missing capture is an explicit entry, never an illustration or an icon fallback.
 */
object DemoPreviews {
    sealed interface Preview {
        data class Image(@DrawableRes val resource: Int) : Preview
        data class Missing(val capture: String) : Preview
    }

    internal val previews: Map<String, Preview> = mapOf(
        "animation-physics" to Preview.Image(R.drawable.model_thumb_hd_dyson_hot_cool_fan),
        "ar-body-tracker" to Preview.Missing("Capture the live front-camera pose skeleton over a person."),
        "ar-cloud-anchor" to Preview.Image(R.drawable.model_thumb_hd_rivet_arc_floor_lamp),
        "ar-depth-occlusion" to Preview.Image(R.drawable.model_thumb_hd_rivet_aiden_armchair),
        "ar-depth-of-field" to Preview.Image(R.drawable.model_thumb_hd_dyson_hot_cool_fan),
        "ar-depth-visualization" to Preview.Missing("Capture the real depth overlay on a room with near and far surfaces."),
        "ar-face" to Preview.Missing("Capture the tracked front-camera face mesh."),
        "ar-geospatial-anchors" to Preview.Image(R.drawable.model_thumb_polyhaven_metal_stool_02),
        "ar-image" to Preview.Missing("Capture the cobalt butterfly rising from the tracked picture."),
        "ar-image-stabilization" to Preview.Image(R.drawable.model_thumb_hd_rivet_aiden_armchair),
        "ar-measure" to Preview.Missing("Capture two measured points and their dimension in a real room."),
        "ar-ml-object-label" to Preview.Missing("Capture a detected real object with its ML Kit label."),
        "ar-orbital" to Preview.Image(R.drawable.preview_ar_orbital_light),
        "ar-people-occlusion" to Preview.Image(R.drawable.model_thumb_hd_rivet_aiden_armchair),
        "ar-placement" to Preview.Image(R.drawable.model_thumb_hd_rivet_aiden_armchair),
        "ar-plane-node" to Preview.Missing("Capture the cube markers on detected real planes."),
        "ar-point-cloud" to Preview.Missing("Capture the live feature points over the camera feed."),
        "ar-pool" to Preview.Image(R.drawable.preview_ar_pool_light),
        "ar-raw-depth-point-cloud" to Preview.Missing("Capture the reconstructed raw-depth points in a real room."),
        "ar-rerun" to Preview.Image(R.drawable.preview_ar_rerun_light),
        "ar-scene-semantics" to Preview.Missing("Capture the semantic overlay and legend in a real outdoor scene."),
        "ar-splat-room" to Preview.Image(R.drawable.preview_ar_splat_room_light),
        "ar-surfaces" to Preview.Image(R.drawable.model_thumb_hd_ikea_nockeby_sofa),
        "ar-xr" to Preview.Missing("Capture the default static reference hand skeleton on the phone."),
        "ask-ar" to Preview.Image(R.drawable.preview_ask_ar_light),
        "camera-gestures" to Preview.Image(R.drawable.model_thumb_hd_rivet_sloane_sofa),
        "camera-path" to Preview.Image(R.drawable.model_thumb_polyhaven_mid_century_lounge_chair),
        "contact-shadow-preview" to Preview.Image(R.drawable.model_thumb_polyhaven_wall_clock),
        "cosmos" to Preview.Image(R.drawable.preview_cosmos_light),
        "custom-geometry" to Preview.Image(R.drawable.demo_image_custom_geometry),
        "debug-overlay" to Preview.Image(R.drawable.preview_debug_overlay_light),
        "finger-drawing" to Preview.Image(R.drawable.preview_finger_drawing_light),
        "geometry" to Preview.Image(R.drawable.preview_geometry_light),
        "lighting" to Preview.Image(R.drawable.model_thumb_polyhaven_green_chair_01),
        "lines-paths" to Preview.Image(R.drawable.demo_image_lines_paths),
        "materials" to Preview.Image(R.drawable.preview_materials_light),
        "matter" to Preview.Image(R.drawable.preview_matter_light),
        "model-thumbnails" to Preview.Image(R.drawable.model_thumb_polyhaven_mid_century_lounge_chair),
        "model-viewer" to Preview.Image(R.drawable.model_thumb_polyhaven_modern_arm_chair_01),
        "picking-collision" to Preview.Image(R.drawable.demo_image_picking_collision),
        "point-and-ask" to Preview.Missing("Capture a real camera question and its supported on-device answer."),
        "rolling-balls" to Preview.Image(R.drawable.preview_rolling_balls_light),
        "spatial-answer" to Preview.Missing("Capture the default 80 by 40 cm desk, 75 cm high, with dimensions."),
        "spatial-audio" to Preview.Missing("Capture the procedural emitter sphere, orbit and sound-wave shells."),
        "splat-preview" to Preview.Image(R.drawable.preview_splat_preview_light),
        "two-d-in-three-d" to Preview.Image(R.drawable.preview_two_d_in_three_d_light),
    )

    /** The same image in every theme and surface; null means explicitly awaiting a capture. */
    @DrawableRes
    fun resourceFor(id: String): Int? = (previews[id] as? Preview.Image)?.resource

    /**
     * The pictures already decoded, most recently drawn last (#4461).
     *
     * `painterResource` keeps a picture only as long as the card that asked for it: the
     * platform's own drawable cache holds weak references, so by the time a demo is closed
     * the list behind it has lost every picture and decodes them again, on the main thread,
     * in the one frame that starts the exit transition (about 8 ms a card on a Pixel 4a).
     * Holding the last few screens of pictures here avoids decoding again on Back. A cache
     * miss (including after memory pressure) is decoded off the main thread by [bitmap].
     *
     * Bounded by size, not by count: [PREVIEW_CACHE_BYTES] is about sixteen 800x640 captures.
     */
    private val decoded = object : LruCache<Int, ImageBitmap>(PREVIEW_CACHE_BYTES) {
        override fun sizeOf(key: Int, value: ImageBitmap): Int = value.asAndroidBitmap().allocationByteCount
    }

    /** A picture that can be drawn immediately, without decoding on the composition thread. */
    internal fun cachedBitmap(@DrawableRes res: Int): ImageBitmap? = decoded[res]

    /** The picture for [res], decoded off the main thread and kept while the cache has room. */
    internal suspend fun bitmap(resources: Resources, @DrawableRes res: Int): ImageBitmap =
        withContext(Dispatchers.IO) {
            decoded[res] ?: ImageBitmap.imageResource(resources, res).also { decoded.put(res, it) }
        }

    /** Lets go of every decoded picture; the next card to need one decodes it again. */
    fun trimMemory() = decoded.evictAll()

    private const val PREVIEW_CACHE_BYTES = 32 * 1024 * 1024
}

/**
 * The shared image for this demo, or `null` when no
 * capture exists. An uncached picture fades in over a neutral placeholder after loading.
 * Cached pictures are available in the first composition, including on Back.
 *
 * [dark] selects only the neutral loading background. The image is independent of theme.
 */
@Composable
fun DemoEntry.previewPainter(dark: Boolean = isSystemInDarkTheme()): Painter? =
    DemoPreviews.resourceFor(id)?.let { res ->
        val resources = LocalContext.current.resources
        key(res, resources) {
            val bitmap by produceState<ImageBitmap?>(initialValue = DemoPreviews.cachedBitmap(res)) {
                if (value == null) value = DemoPreviews.bitmap(resources, res)
            }
            val alpha = animateFloatAsState(
                targetValue = if (bitmap == null) 0f else 1f,
                animationSpec = SceneViewTokens.Motion.fade(),
                label = "previewFade",
            )
            val placeholder = if (dark) md_theme_dark_surfaceContainer else md_theme_light_surfaceContainer
            remember(bitmap, placeholder) {
                PreviewPainter(bitmap?.let { BitmapPainter(it) }, placeholder, alpha)
            }
        }
    }

/** The same loading treatment for grid, carousel and pager, without changing their layout. */
private class PreviewPainter(
    private val image: Painter?,
    private val placeholder: Color,
    private val alpha: State<Float>,
) : Painter() {
    override val intrinsicSize: Size = image?.intrinsicSize ?: Size.Unspecified

    override fun DrawScope.onDraw() {
        drawRect(placeholder)
        image?.let { with(it) { draw(size, alpha = alpha.value) } }
    }
}
