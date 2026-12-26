package io.github.sceneview.demo

import android.content.res.Resources
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.MaterialTheme
import io.github.sceneview.demo.theme.demoDarkTheme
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import io.github.sceneview.demo.theme.SceneViewTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One truthful image per registered demo, shared by every discovery surface, with theme variants of the same subject.
 * See DEMO_IMAGES.md for the model/capture provenance and the outstanding capture list.
 * A missing capture is an explicit entry, never an illustration or an icon fallback.
 */
object DemoPreviews {
    sealed interface Preview {
        data class Image(
            @DrawableRes val resource: Int,
            @DrawableRes val darkResource: Int = resource,
            val cutout: Boolean = false,
        ) : Preview
        data class Missing(val capture: String) : Preview
    }

    internal val previews: Map<String, Preview> = mapOf(
        "animation-physics" to Preview.Image(R.drawable.preview_animation_physics_light, R.drawable.preview_animation_physics_dark),
        "ar-body-tracker" to Preview.Image(R.drawable.preview_ar_body_tracker_light, R.drawable.preview_ar_body_tracker_dark),
        "ar-cloud-anchor" to Preview.Image(R.drawable.preview_ar_cloud_anchor_light, R.drawable.preview_ar_cloud_anchor_dark),
        "ar-depth-occlusion" to Preview.Image(R.drawable.preview_ar_depth_occlusion_light, R.drawable.preview_ar_depth_occlusion_dark),
        "ar-depth-of-field" to Preview.Image(R.drawable.preview_ar_depth_of_field_light, R.drawable.preview_ar_depth_of_field_dark),
        "ar-depth-visualization" to Preview.Image(R.drawable.preview_ar_depth_visualization_light, R.drawable.preview_ar_depth_visualization_dark),
        "ar-face" to Preview.Image(R.drawable.preview_ar_face_light, R.drawable.preview_ar_face_dark),
        "ar-geospatial-anchors" to Preview.Image(R.drawable.preview_ar_geospatial_anchors_light, R.drawable.preview_ar_geospatial_anchors_dark),
        "ar-image" to Preview.Image(R.drawable.preview_ar_image_light, R.drawable.preview_ar_image_dark),
        "ar-image-stabilization" to Preview.Image(R.drawable.preview_ar_image_stabilization_light, R.drawable.preview_ar_image_stabilization_dark),
        "ar-measure" to Preview.Image(R.drawable.preview_ar_measure_light, R.drawable.preview_ar_measure_dark),
        "ar-ml-object-label" to Preview.Image(R.drawable.preview_ar_ml_object_label_light, R.drawable.preview_ar_ml_object_label_dark),
        "ar-orbital" to Preview.Image(R.drawable.preview_ar_orbital_light, R.drawable.preview_ar_orbital_dark),
        "ar-people-occlusion" to Preview.Image(R.drawable.preview_ar_people_occlusion_light, R.drawable.preview_ar_people_occlusion_dark),
        "ar-placement" to Preview.Image(R.drawable.preview_ar_placement_light, R.drawable.preview_ar_placement_dark),
        "ar-plane-node" to Preview.Image(R.drawable.preview_ar_plane_node),
        "ar-point-cloud" to Preview.Image(R.drawable.preview_ar_point_cloud),
        "ar-pool" to Preview.Image(R.drawable.preview_ar_pool_light, R.drawable.preview_ar_pool_dark),
        "ar-raw-depth-point-cloud" to Preview.Image(R.drawable.preview_ar_raw_depth_point_cloud),
        "ar-rerun" to Preview.Image(R.drawable.preview_ar_rerun_light, R.drawable.preview_ar_rerun_dark),
        "ar-scene-semantics" to Preview.Image(R.drawable.preview_ar_scene_semantics_light, R.drawable.preview_ar_scene_semantics_dark),
        "ar-splat-room" to Preview.Image(R.drawable.preview_ar_splat_room_light, R.drawable.preview_ar_splat_room_dark),
        "ar-surfaces" to Preview.Image(R.drawable.preview_ar_surfaces_light, R.drawable.preview_ar_surfaces_dark),
        "ar-xr" to Preview.Image(R.drawable.preview_ar_hand_tracking_light, R.drawable.preview_ar_hand_tracking_dark),
        "ask-ar" to Preview.Image(R.drawable.preview_ask_ar_light, R.drawable.preview_ask_ar_dark),
        "camera-gestures" to Preview.Image(R.drawable.preview_camera_gestures_light, R.drawable.preview_camera_gestures_dark),
        "camera-path" to Preview.Image(R.drawable.preview_camera_path_light, R.drawable.preview_camera_path_dark),
        "contact-shadow-preview" to Preview.Image(R.drawable.preview_contact_shadow_preview_light, R.drawable.preview_contact_shadow_preview_dark),
        "meshy-voyage" to Preview.Image(R.drawable.preview_meshy_voyage),
        "cosmos" to Preview.Image(R.drawable.preview_cosmos_light, R.drawable.preview_cosmos_dark),
        "custom-geometry" to Preview.Image(R.drawable.preview_custom_geometry_light, R.drawable.preview_custom_geometry_dark),
        "debug-overlay" to Preview.Image(R.drawable.preview_debug_overlay_light, R.drawable.preview_debug_overlay_dark),
        "finger-drawing" to Preview.Image(R.drawable.preview_finger_drawing_light, R.drawable.preview_finger_drawing_dark),
        "geometry" to Preview.Image(R.drawable.preview_geometry_light, R.drawable.preview_geometry_dark),
        "lighting" to Preview.Image(R.drawable.preview_lighting_light, R.drawable.preview_lighting_dark),
        "lines-paths" to Preview.Image(R.drawable.preview_lines_paths_light, R.drawable.preview_lines_paths_dark),
        "matter" to Preview.Image(R.drawable.preview_matter_light, R.drawable.preview_matter_dark),
        "model-thumbnails" to Preview.Image(R.drawable.preview_model_thumbnails_light, R.drawable.preview_model_thumbnails_dark),
        "model-viewer" to Preview.Image(R.drawable.preview_model_viewer_light, R.drawable.preview_model_viewer_dark),
        "picking-collision" to Preview.Image(R.drawable.preview_picking_collision_light, R.drawable.preview_picking_collision_dark),
        "point-and-ask" to Preview.Image(R.drawable.preview_point_and_ask_light, R.drawable.preview_point_and_ask_dark),
        "product-configurator" to Preview.Image(R.drawable.preview_product_configurator_light, R.drawable.preview_product_configurator_dark),
        "product-page" to Preview.Image(R.drawable.preview_product_page_light, R.drawable.preview_product_page_dark),
        "rolling-balls" to Preview.Image(R.drawable.preview_rolling_balls_light, R.drawable.preview_rolling_balls_dark),
        "spatial-answer" to Preview.Image(R.drawable.preview_spatial_answer_light, R.drawable.preview_spatial_answer_dark),
        "spatial-audio" to Preview.Image(R.drawable.preview_spatial_audio_light, R.drawable.preview_spatial_audio_dark),
        "splat-preview" to Preview.Image(R.drawable.preview_splat_preview_light, R.drawable.preview_splat_preview_dark),
        "two-d-in-three-d" to Preview.Image(R.drawable.preview_two_d_in_three_d_light, R.drawable.preview_two_d_in_three_d_dark),
    )

    /** One subject on every surface; theme variants are selected here only. */
    @DrawableRes
    fun resourceFor(id: String, dark: Boolean = false): Int? =
        (previews[id] as? Preview.Image)?.let { if (dark) it.darkResource else it.resource }

    fun isCutout(id: String): Boolean = (previews[id] as? Preview.Image)?.cutout == true

    /** White products need the theme's tinted surface on every discovery surface. */
    @Composable
    fun backgroundFor(id: String?): Color = when (id) {
        "animation-physics", "ar-depth-of-field" -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainer
    }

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
 * [dark] selects a real light/dark capture of the same subject when one exists.
 * Keep the current picture visible while its other theme variant decodes.
 * Cutouts are fitted whole with a margin and leave the card background visible.
 */
@Composable
fun DemoEntry.previewPainter(dark: Boolean = MaterialTheme.demoDarkTheme): Painter? =
    previewPainterFor(id, dark)

@Composable
fun previewPainterFor(id: String, dark: Boolean = MaterialTheme.demoDarkTheme): Painter? =
    DemoPreviews.resourceFor(id, dark)?.let { res ->
        key(id) { previewPainterForResource(res, cutout = DemoPreviews.isCutout(id)) }
    }

@Composable
internal fun previewPainterForResource(@DrawableRes res: Int, cutout: Boolean = false): Painter {
    val resources = LocalContext.current.resources
    // The caller keys the painter by demo ID. A theme change restarts only the producer,
    // keeping the previous bitmap and its opacity until the replacement is ready.
    val cached = remember(res, resources) { DemoPreviews.cachedBitmap(res) }
    val loaded by produceState(initialValue = cached, key1 = res, key2 = resources) {
        value = cached ?: DemoPreviews.bitmap(resources, res)
    }
    val bitmap = cached ?: loaded
    val alpha = animateFloatAsState(
        targetValue = if (bitmap == null) 0f else 1f,
        animationSpec = SceneViewTokens.Motion.fade(),
        label = "previewFade",
    )
    val placeholder = MaterialTheme.colorScheme.surfaceContainer
    return remember(bitmap, placeholder, cutout) {
        PreviewPainter(bitmap?.let { BitmapPainter(it) }, placeholder, alpha, cutout)
    }
}

/** The same loading treatment for grid, carousel and pager, without changing their layout. */
private class PreviewPainter(
    private val image: Painter?,
    private val placeholder: Color,
    private val alpha: State<Float>,
    private val cutout: Boolean,
) : Painter() {
    // An unspecified size lets the host allocate its own media rectangle without
    // cropping the cutout before this painter can fit it into that rectangle.
    override val intrinsicSize: Size = if (cutout) Size.Unspecified else image?.intrinsicSize ?: Size.Unspecified

    override fun DrawScope.onDraw() {
        val picture = image
        if (picture == null) {
            drawRect(placeholder)
        } else if (cutout) {
            val source = picture.intrinsicSize
            val scale = minOf(size.width / source.width, size.height / source.height) * 0.76f
            val fitted = Size(source.width * scale, source.height * scale)
            translate((size.width - fitted.width) / 2f, (size.height - fitted.height) / 2f) {
                with(picture) { draw(fitted, alpha = alpha.value) }
            }
        } else {
            drawRect(placeholder)
            with(picture) { draw(size, alpha = alpha.value) }
        }
    }
}
