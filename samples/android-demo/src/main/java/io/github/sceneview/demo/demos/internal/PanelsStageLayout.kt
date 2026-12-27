package io.github.sceneview.demo.demos.internal

import io.github.sceneview.math.Position
import io.github.sceneview.math.Rotation
import io.github.sceneview.math.Size
import kotlin.math.cos
import kotlin.math.sin

/** Three selectable material regions on the studio stand mixer. */
internal enum class MixerPart {
    Body,
    Bowl,
    Controls;

    companion object {
        /** Maps a glTF renderable node name from [PanelsStageLayout.SUBJECT_ASSET] to a [MixerPart]. */
        fun fromGltfName(name: String?): MixerPart = when {
            name == null -> Body
            name.contains("shiny", ignoreCase = true) -> Bowl
            name.contains("black", ignoreCase = true) ||
                name.contains("typeMesh", ignoreCase = true) ||
                name.contains("cable", ignoreCase = true) -> Controls
            else -> Body
        }
    }
}

/** One panel on the architectural display stand: center, orientation, and media surface size. */
internal data class GalleryExhibit(
    val position: Position,
    val yawDegrees: Float,
    val size: Size,
)

/** One floor-grounded upright post supporting an exhibit frame (`y = 0` to frame height). */
internal data class GalleryStandPost(
    val basePosition: Position,
    val height: Float,
)

/** Grounded support geometry for the portrait or landscape media gallery. */
internal data class GalleryStandSpec(
    val posts: List<GalleryStandPost>,
    val railCenter: Position?,
    val railSize: Size,
)

/**
 * Spatial geometry for the Panels & Media showcase:
 * - light two-tier turntable platter grounded at `y = 0` supporting the stand mixer hero;
 * - paired exhibition frames ([io.github.sceneview.node.ImageNode] and
 *   [io.github.sceneview.node.VideoNode]) mounted at matching elevation in portrait and flanked
 *   in landscape, always resting on grounded rear stanchions so nothing floats in either orientation;
 * - legible interactive Compose card ([io.github.sceneview.node.ViewNode]) proportioned so touch
 *   targets stay >= 44 dp even on 360 dp phones while remaining clear of the bowl on side orbits.
 */
internal object PanelsStageLayout {
    const val SUBJECT_ASSET = "models/kitchenaid_stand_mixer.glb"

    // SceneStage.Studio places the home camera at +28 deg azimuth.
    const val STAGE_AZIMUTH_DEGREES = 28f
    const val FRAMING_PADDING = 0.01f

    const val VIEW_PIXELS_PER_UNIT = 250f
    const val PULSE_SCALE = 1.07f
    const val HERO_SCALE_TO_UNITS = 0.67f

    // In kitchenaid_stand_mixer.glb the bowl faces -Z; +196 deg aims it three-quarter toward +28 deg.
    const val HERO_HOME_YAW_DEGREES = 196f

    // Light architectural plinth + collar + turntable sitting flush at y = 0 for StageGround shadow.
    const val PEDESTAL_RADIUS = 0.195f
    const val PEDESTAL_HEIGHT = 0.020f
    const val RING_RADIUS = 0.172f
    const val RING_HEIGHT = 0.005f
    const val TURNTABLE_RADIUS = 0.168f
    const val TURNTABLE_HEIGHT = 0.011f
    const val HERO_BASE_Y = PEDESTAL_HEIGHT + TURNTABLE_HEIGHT

    // Brushed rear stanchions grounded at y = 0 and a rear tie bar tucked behind the lower frames.
    const val PANEL_CENTER_Y = 0.99f
    const val STAND_BEAM_Y = 0.91f
    const val STAND_FOOT_RADIUS = 0.026f
    const val STAND_FOOT_HEIGHT = 0.010f
    const val STAND_POST_RADIUS = 0.006f
    private const val PORTRAIT_STAND_DEPTH = -0.11f
    private const val STAND_POST_CLEARANCE = 0.014f
    val STAND_RAIL_SIZE = Size(0.325f, 0.012f, 0.012f)

    // Compose UI panel scaled consistently in 3D space across densities (~50 dp swatches on 360 dp).
    const val CARD_WIDTH_DP = 140f
    val VIEW_CARD_METERS = Size(0.390f, 0.551f, 0f)
    const val CARD_RESTING_PITCH_DEGREES = -10f
    const val CARD_RESTING_YAW_DEGREES = STAGE_AZIMUTH_DEGREES - 6f

    val PICTURE_SIZE = Size(0.245f, 0.196f, 0f) // 5:4 matching studio preview photography
    val SCREEN_SIZE = Size(0.330f, 0.186f, 0f)  // 16:9 matching streamed video clip
    const val FRAME_BORDER = 0.008f
    const val FRAME_DEPTH = 0.012f
    val CONTENT_OFFSET = Position(z = FRAME_DEPTH / 2f + 0.002f)

    /** Focus center used to compute screen-parallel card orientation without keystoning. */
    val ARC_FOCUS = Position(y = 0.50f)

    /**
     * Converts studio-aligned offsets (relative to [STAGE_AZIMUTH_DEGREES]) into world coordinates:
     * `+rightOffset` moves screen-right, `+towardCameraOffset` moves toward the home camera.
     */
    fun studioPoint(rightOffset: Float, heightY: Float, towardCameraOffset: Float): Position {
        val az = Math.toRadians(STAGE_AZIMUTH_DEGREES.toDouble())
        val cosAz = cos(az).toFloat()
        val sinAz = sin(az).toFloat()
        return Position(
            x = rightOffset * cosAz + towardCameraOffset * sinAz,
            y = heightY,
            z = -rightOffset * sinAz + towardCameraOffset * cosAz,
        )
    }

    /** World base position (`minY = 0`) for the pedestal and stand mixer hero. */
    fun pedestalOrigin(strip: Boolean): Position =
        if (strip) studioPoint(-0.04f, 0f, 0.02f) else studioPoint(-0.165f, 0f, 0.03f)

    /** World center of the Compose [io.github.sceneview.node.ViewNode], recessed behind the hero arc. */
    fun cardAnchor(strip: Boolean): Position =
        if (strip) studioPoint(0.42f, 0.355f, -0.05f) else studioPoint(0.200f, 0.365f, -0.05f)

    fun cardRestingRotation(): Rotation =
        Rotation(x = CARD_RESTING_PITCH_DEGREES, y = CARD_RESTING_YAW_DEGREES)

    /** Paired gallery panels (`[Image, Video]`), matching height in portrait and tiered in landscape. */
    fun showcase(strip: Boolean): List<GalleryExhibit> = if (strip) {
        listOf(
            GalleryExhibit(
                position = studioPoint(-0.44f, 0.34f, -0.10f),
                yawDegrees = STAGE_AZIMUTH_DEGREES + 6f,
                size = PICTURE_SIZE,
            ),
            GalleryExhibit(
                position = studioPoint(0.06f, 0.68f, -0.18f),
                yawDegrees = STAGE_AZIMUTH_DEGREES - 4f,
                size = SCREEN_SIZE,
            ),
        )
    } else {
        listOf(
            GalleryExhibit(
                position = studioPoint(-0.160f, PANEL_CENTER_Y, PORTRAIT_STAND_DEPTH),
                yawDegrees = STAGE_AZIMUTH_DEGREES + 4f,
                size = PICTURE_SIZE,
            ),
            GalleryExhibit(
                position = studioPoint(0.165f, PANEL_CENTER_Y, PORTRAIT_STAND_DEPTH),
                yawDegrees = STAGE_AZIMUTH_DEGREES - 4f,
                size = SCREEN_SIZE,
            ),
        )
    }

    /** Grounded rear floor stanchions for both portrait and landscape (no floating panels). */
    fun standSpec(strip: Boolean): GalleryStandSpec = if (strip) {
        GalleryStandSpec(
            posts = listOf(
                GalleryStandPost(studioPoint(-0.44f, 0f, -0.10f - STAND_POST_CLEARANCE), 0.34f),
                GalleryStandPost(studioPoint(0.06f, 0f, -0.18f - STAND_POST_CLEARANCE), 0.68f),
            ),
            railCenter = null,
            railSize = STAND_RAIL_SIZE,
        )
    } else {
        val rearDepth = PORTRAIT_STAND_DEPTH - STAND_POST_CLEARANCE
        GalleryStandSpec(
            posts = listOf(
                GalleryStandPost(studioPoint(-0.160f, 0f, rearDepth), STAND_BEAM_Y),
                GalleryStandPost(studioPoint(0.165f, 0f, rearDepth), STAND_BEAM_Y),
            ),
            railCenter = studioPoint(0.0025f, STAND_BEAM_Y, rearDepth),
            railSize = STAND_RAIL_SIZE,
        )
    }

    fun frameSize(size: Size): Size =
        Size(size.x + FRAME_BORDER * 2f, size.y + FRAME_BORDER * 2f, FRAME_DEPTH)

    /** World scale applied to [io.github.sceneview.node.ViewNode] for density-independent sizing. */
    fun cardScale(cardWidthMeters: Float, cardWidthDp: Float, density: Float): Float {
        if (cardWidthDp <= 0f || density <= 0f) return 1f
        val unscaledMeters = cardWidthDp * density / VIEW_PIXELS_PER_UNIT
        return cardWidthMeters / unscaledMeters
    }

    /**
     * Writes into [out] a virtual target offset identically from [cardWorld] as [cameraWorld] is
     * from [focus], keeping off-axis UI cards rectangular instead of keystoned.
     */
    fun writeScreenParallelTarget(
        cardWorld: Position,
        cameraWorld: Position,
        focus: Position,
        out: Position,
    ): Position {
        out.x = cardWorld.x + (cameraWorld.x - focus.x)
        out.y = cardWorld.y + (cameraWorld.y - focus.y)
        out.z = cardWorld.z + (cameraWorld.z - focus.z)
        return out
    }

    fun nextTurntableYaw(previous: Float, deltaNanos: Long): Float {
        if (deltaNanos <= 0L) return previous
        val wrapped = ((previous + 18f * deltaNanos / 1_000_000_000f + 180f) % 360f + 360f) % 360f - 180f
        return if (wrapped == -180f) 180f else if (wrapped == 0f) 0f else wrapped
    }
}
