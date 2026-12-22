package io.github.sceneview.demo.demos.internal

import androidx.annotation.StringRes
import io.github.sceneview.demo.FirstFrameState
import io.github.sceneview.demo.R

/**
 * What the Cosmos 2D layer says and offers, as pure functions of the demo's state — so the
 * rules behind the chrome are covered by JVM tests, apart from the Compose that draws them.
 *
 * The layer is three things, bottom up:
 *
 * - the **dock**: Autoplay (the voyage through the four scenes, play / pause, labelled) and
 *   Settings. No scene lives in the dock any more: a scene one slot away from Settings opened
 *   the settings sheet on a near miss, and the sheet faded the whole bar out (#4601).
 * - the **scene switch**: one opaque segmented pill, Galaxy | Star | Spacetime | Burst | Flow,
 *   with immediate feedback on selection. The voyage moves it as it travels. Spacetime
 *   is the Star scene's second view; it used to be a pill of its own over the switch, the fourth
 *   layer of chrome under the star (QA 29/11: "un problème d'UI/UX").
 * - a **status line** over it: the shot or the scene, in a sentence.
 */
internal object CosmosChrome {

    /** The scene switch's segments, left to right: the four scenes, Spacetime after Star. */
    val switchOrder: List<CosmosStop> = listOf(
        CosmosStop(CosmosScene.Galaxy),
        CosmosStop(CosmosScene.Star),
        CosmosStop(CosmosScene.Star, spacetime = true),
        CosmosStop(CosmosScene.Burst),
        CosmosStop(CosmosScene.Flow),
    )

    /** The segment checked immediately on selection, even while the scene is loading. */
    fun stopPicked(scene: CosmosScene, spacetime: Boolean): CosmosStop =
        CosmosStop(scene, spacetime = spacetime && scene == CosmosScene.Star)

    /**
     * Whether picking [target] in the scene switch changes the scene. Star and Spacetime share
     * the Star scene: moving between them only changes the view, the voyage and the camera stay.
     */
    fun pickChangesScene(target: CosmosScene, current: CosmosScene): Boolean = target != current

    /**
     * Whether Cosmos can advance time or run the voyage. Both Android's reduced-motion setting
     * and QA mode freeze the scene on a static frame, so time controls follow the same gate.
     */
    fun motionAvailable(motionEnabled: Boolean, qaMode: Boolean = false): Boolean =
        motionEnabled && !qaMode

    /** Keep Pause available during the idle delay before autoplay resumes. */
    fun showAutoplayPause(autoplayEnabled: Boolean, animating: Boolean, motionEnabled: Boolean): Boolean =
        autoplayEnabled && animating && motionEnabled

    /** Accessible description for the dock's Autoplay item. */
    @StringRes
    fun autoplayLabel(autoplayEnabled: Boolean, animating: Boolean, motionAvailable: Boolean): Int = when {
        !motionAvailable -> R.string.demo_cosmos_autoplay_unavailable
        showAutoplayPause(autoplayEnabled, animating, motionAvailable) -> R.string.demo_cosmos_autoplay_pause
        else -> R.string.demo_cosmos_autoplay_play
    }

    /**
     * Whether the Animate switch in Settings reads as checked: it never shows as active while
     * motion is unavailable and the scene is frozen.
     */
    fun animateChecked(animating: Boolean, motionAvailable: Boolean): Boolean =
        animating && motionAvailable

    @StringRes
    fun label(stop: CosmosStop): Int = when (stop.scene) {
        CosmosScene.Galaxy -> R.string.demo_cosmos_galaxy
        CosmosScene.Star -> if (stop.spacetime) R.string.demo_cosmos_spacetime else R.string.demo_cosmos_star
        CosmosScene.Burst -> R.string.demo_cosmos_burst
        CosmosScene.Flow -> R.string.demo_cosmos_flow
    }

    /** Even a voyage shot must wait for the selected scene or view to reach the screen. */
    @StringRes
    fun caption(
        requested: CosmosStop,
        presented: CosmosStop?,
        @StringRes voyageCaption: Int?,
        focus: CosmosFocus,
    ): Int? {
        if (presented != requested) return null
        return voyageCaption ?: when (requested.scene) {
            CosmosScene.Galaxy -> R.string.ui_a_spiral_galaxy_of_60_000_stars
            CosmosScene.Star -> if (requested.spacetime) {
                R.string.demo_cosmos_spacetime_legend
            } else {
                when (focus) {
                    CosmosFocus.System -> R.string.demo_cosmos_tap_planet
                    CosmosFocus.Star -> R.string.ui_a_hot_blue_star_and_its_magnetic_loops
                    CosmosFocus.Planet -> R.string.ui_a_ringed_world_in_blue_starlight
                }
            }
            CosmosScene.Burst -> R.string.ui_a_particle_collision_traced
            CosmosScene.Flow -> R.string.ui_currents_swirling_into_whirlpools
        }
    }

    /** Only the voyage fades through black. A manual pick can show the new scene immediately. */
    @StringRes
    fun pillText(
        @StringRes caption: Int?,
        @StringRes lastCaption: Int?,
        voyagePlaying: Boolean,
    ): Int? = caption ?: lastCaption.takeIf { voyagePlaying }

    /**
     * The scene switch's test tag for [stop]: `cosmos_scene_galaxy` … `cosmos_scene_flow`, and
     * `cosmos_spacetime` for the Star scene's second view.
     */
    fun switchTestTag(stop: CosmosStop): String =
        if (stop.spacetime) "cosmos_spacetime" else "cosmos_scene_" + stop.scene.name.lowercase()
}

/** One segment of the scene switch: a scene, and for the Star scene which of its two views. */
internal data class CosmosStop(val scene: CosmosScene, val spacetime: Boolean = false) {
    /** Once the scene changes, the opening scene's resources and nodes may never appear. */
    fun openingReady(current: CosmosScene, starReady: Boolean, sheetReady: Boolean): Boolean =
        current != scene || scene != CosmosScene.Star || (starReady && (!spacetime || sheetReady))
}

/**
 * Star and Gravity need the sheet immediately. Elsewhere, let the first frame render and
 * finish building the galaxy before the horizon bake occupies the worker threads.
 */
internal fun shouldBuildSheet(scene: CosmosScene, openingRendered: Boolean, galaxyLayerCount: Int): Boolean =
    scene == CosmosScene.Star || (openingRendered && galaxyLayerCount == CosmosMeshes.GALAXY_LAYERS)

/** Count only frames where the subject is legible, halfway through the scene fade. */
private const val CAPTION_REVEAL_THRESHOLD = 0.5f

/** Each selection owns its counter, including a switch between Star and Gravity. */
internal class CosmosCaptionFrames(
    private val stop: CosmosStop,
    private val frames: FirstFrameState,
) {
    val presented: CosmosStop? get() = stop.takeIf { frames.rendered.value }

    fun onFrame(
        nanos: Long,
        current: CosmosScene,
        reveal: Float,
        galaxyReady: Boolean,
        meshesReady: Boolean,
        worldReady: Boolean,
        sequence: Float,
    ) {
        if (frames.rendered.value || current != stop.scene || reveal < CAPTION_REVEAL_THRESHOLD) return
        val ready = when (current) {
            CosmosScene.Galaxy -> galaxyReady
            CosmosScene.Burst, CosmosScene.Flow -> meshesReady
            CosmosScene.Star -> meshesReady && worldReady && if (stop.spacetime) {
                sequence > CosmosSpacetime.SHEET_IN_START
            } else {
                // Tap-to-fly is disabled during the return from Gravity.
                sequence == 0f
            }
        }
        // Uniforms written now land on the next frame. FirstFrameState waits for two
        // presentations and for the backend to finish drawing them.
        if (ready) frames.onFrame(nanos)
    }
}
