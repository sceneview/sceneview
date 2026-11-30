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
 * Captured preview images for the home grid, keyed by [DemoEntry.id].
 *
 * The map is empty until the preview-image pipeline (design spec §5) lands the
 * rendered `res/drawable-nodpi/preview_<id_with_underscores>_light.webp` /
 * `_dark.webp` pairs — 800×640 (5:4), q80. That pipeline fills [previews] in
 * the same PR it adds the drawables; nothing else writes here. Until then every
 * card falls back to its [DemoEntry.icon] tile (see `DemoMediaCard`), which is
 * why [resourceFor] returns `null` rather than a placeholder drawable: a missing
 * capture must read as "no capture yet", not as a fake one.
 */
object DemoPreviews {
    private class PreviewPair(@DrawableRes val light: Int, @DrawableRes val dark: Int)

    /** `id` → light/dark drawable pair. Filled by the image pipeline. */
    private val previews: Map<String, PreviewPair> = mapOf(
        // A real capture of the demo's galaxy, the same frame in both themes: space is black either way.
        "cosmos" to PreviewPair(R.drawable.preview_cosmos_light, R.drawable.preview_cosmos_dark),
        // A real Pixel 4a capture (30/11): a finger-deep well in the memory foam, midnight studio either way.
        "matter" to PreviewPair(R.drawable.preview_matter_light, R.drawable.preview_matter_dark),
        "animation-physics" to PreviewPair(R.drawable.preview_animation_physics_light, R.drawable.preview_animation_physics_dark),
        "rolling-balls" to PreviewPair(R.drawable.preview_rolling_balls_light, R.drawable.preview_rolling_balls_dark),
        "ar-body-tracker" to PreviewPair(R.drawable.preview_ar_body_tracker_light, R.drawable.preview_ar_body_tracker_dark),
        "ar-cloud-anchor" to PreviewPair(R.drawable.preview_ar_cloud_anchor_light, R.drawable.preview_ar_cloud_anchor_dark),
        "ar-depth-occlusion" to PreviewPair(R.drawable.preview_ar_depth_occlusion_light, R.drawable.preview_ar_depth_occlusion_dark),
        "ar-depth-of-field" to PreviewPair(R.drawable.preview_ar_depth_of_field_light, R.drawable.preview_ar_depth_of_field_dark),
        "ar-depth-visualization" to PreviewPair(R.drawable.preview_ar_depth_visualization_light, R.drawable.preview_ar_depth_visualization_dark),
        "ar-face" to PreviewPair(R.drawable.preview_ar_face_light, R.drawable.preview_ar_face_dark),
        "ar-geospatial-anchors" to PreviewPair(R.drawable.preview_ar_geospatial_anchors_light, R.drawable.preview_ar_geospatial_anchors_dark),
        // The Hands mode is the card's first mode, so its capture stands for the card.
        "ar-xr" to PreviewPair(R.drawable.preview_ar_hand_tracking_light, R.drawable.preview_ar_hand_tracking_dark),
        "ar-image" to PreviewPair(R.drawable.preview_ar_image_light, R.drawable.preview_ar_image_dark),
        "ar-image-stabilization" to PreviewPair(R.drawable.preview_ar_image_stabilization_light, R.drawable.preview_ar_image_stabilization_dark),
        "ar-measure" to PreviewPair(R.drawable.preview_ar_measure_light, R.drawable.preview_ar_measure_dark),
        // Real Pixel 4a captures (30/11): the butterflies of the 4.77 garden, not the old helmet ring.
        "ar-orbital" to PreviewPair(R.drawable.preview_ar_orbital_light, R.drawable.preview_ar_orbital_dark),
        // A real answer: a 2 m sofa placed and dimensioned by hand in the room.
        "ask-ar" to PreviewPair(R.drawable.preview_ask_ar_light, R.drawable.preview_ask_ar_dark),
        "ar-people-occlusion" to PreviewPair(R.drawable.preview_ar_people_occlusion_light, R.drawable.preview_ar_people_occlusion_dark),
        "ar-placement" to PreviewPair(R.drawable.preview_ar_placement_light, R.drawable.preview_ar_placement_dark),
        "ar-plane-node" to PreviewPair(R.drawable.preview_ar_plane_node_light, R.drawable.preview_ar_plane_node_dark),
        "ar-surfaces" to PreviewPair(R.drawable.preview_ar_surfaces_light, R.drawable.preview_ar_surfaces_dark),
        "ar-point-cloud" to PreviewPair(R.drawable.preview_ar_point_cloud_light, R.drawable.preview_ar_point_cloud_dark),
        // The placed pool of the `pool_preview` QA state: the AR session cannot run on the emulator (#2754).
        "ar-pool" to PreviewPair(R.drawable.preview_ar_pool_light, R.drawable.preview_ar_pool_dark),
        "ar-raw-depth-point-cloud" to PreviewPair(R.drawable.preview_ar_raw_depth_point_cloud_light, R.drawable.preview_ar_raw_depth_point_cloud_dark),
        "ar-rerun" to PreviewPair(R.drawable.preview_ar_rerun_light, R.drawable.preview_ar_rerun_dark),
        "ar-scene-semantics" to PreviewPair(R.drawable.preview_ar_scene_semantics_light, R.drawable.preview_ar_scene_semantics_dark),
        "ar-splat-room" to PreviewPair(R.drawable.preview_ar_splat_room_light, R.drawable.preview_ar_splat_room_dark),
        "camera-gestures" to PreviewPair(R.drawable.preview_camera_gestures_light, R.drawable.preview_camera_gestures_dark),
        "contact-shadow-preview" to PreviewPair(R.drawable.preview_contact_shadow_preview_light, R.drawable.preview_contact_shadow_preview_dark),
        "custom-geometry" to PreviewPair(R.drawable.preview_custom_geometry_light, R.drawable.preview_custom_geometry_dark),
        "debug-overlay" to PreviewPair(R.drawable.preview_debug_overlay_light, R.drawable.preview_debug_overlay_dark),
        "finger-drawing" to PreviewPair(
            R.drawable.preview_finger_drawing_light,
            R.drawable.preview_finger_drawing_dark,
        ),
        "geometry" to PreviewPair(R.drawable.preview_geometry_light, R.drawable.preview_geometry_dark),
        "lighting" to PreviewPair(R.drawable.preview_lighting_light, R.drawable.preview_lighting_dark),
        "lines-paths" to PreviewPair(R.drawable.preview_lines_paths_light, R.drawable.preview_lines_paths_dark),
        "materials" to PreviewPair(R.drawable.preview_materials_light, R.drawable.preview_materials_dark),
        "model-viewer" to PreviewPair(R.drawable.preview_model_viewer_light, R.drawable.preview_model_viewer_dark),
        "picking-collision" to PreviewPair(R.drawable.preview_picking_collision_light, R.drawable.preview_picking_collision_dark),
        "point-and-ask" to PreviewPair(R.drawable.preview_point_and_ask_light, R.drawable.preview_point_and_ask_dark),
        "spatial-audio" to PreviewPair(R.drawable.preview_spatial_audio_light, R.drawable.preview_spatial_audio_dark),
        "splat-preview" to PreviewPair(R.drawable.preview_splat_preview_light, R.drawable.preview_splat_preview_dark),
        "two-d-in-three-d" to PreviewPair(R.drawable.preview_two_d_in_three_d_light, R.drawable.preview_two_d_in_three_d_dark),
        "wall-placement" to PreviewPair(R.drawable.preview_wall_placement_light, R.drawable.preview_wall_placement_dark),
    )

    /** The preview drawable for [id] in the requested scheme, or `null` if none was captured. */
    @DrawableRes
    fun resourceFor(id: String, dark: Boolean = false): Int? =
        previews[id]?.let { if (dark) it.dark else it.light }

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
 * The captured preview for this demo in the current colour scheme, or `null` when no
 * capture exists. An uncached picture fades in over a neutral placeholder after loading.
 * Cached pictures are available in the first composition, including on Back.
 *
 * [dark] picks the capture explicitly. A surface that is dark in both themes — the
 * home hero band over the live stage — passes `true`, so its white copy never sits
 * on a light-theme still (#4622).
 */
@Composable
fun DemoEntry.previewPainter(dark: Boolean = isSystemInDarkTheme()): Painter? =
    DemoPreviews.resourceFor(id, dark = dark)?.let { res ->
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
