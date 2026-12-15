package io.github.sceneview.demo.demos.internal

import androidx.annotation.StringRes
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

    /** The segment checked for what is on screen. */
    fun stopOnScreen(scene: CosmosScene, spacetime: Boolean): CosmosStop =
        CosmosStop(scene, spacetime = spacetime && scene == CosmosScene.Star)

    /**
     * Whether picking [target] in the scene switch changes the scene. Star and Spacetime share
     * the Star scene: moving between them only changes the view, the voyage and the camera stay.
     */
    fun pickChangesScene(target: CosmosScene, current: CosmosScene): Boolean = target != current

    /** Keep Pause available during the idle delay before autoplay resumes. */
    fun showAutoplayPause(autoplayEnabled: Boolean, animating: Boolean, motionEnabled: Boolean): Boolean =
        autoplayEnabled && animating && motionEnabled

    @StringRes
    fun label(stop: CosmosStop): Int = when (stop.scene) {
        CosmosScene.Galaxy -> R.string.demo_cosmos_galaxy
        CosmosScene.Star -> if (stop.spacetime) R.string.demo_cosmos_spacetime else R.string.demo_cosmos_star
        CosmosScene.Burst -> R.string.demo_cosmos_burst
        CosmosScene.Flow -> R.string.demo_cosmos_flow
    }

    /** The current shot takes precedence over the free camera's scene or close-up. */
    @StringRes
    fun status(
        scene: CosmosScene,
        @StringRes voyageCaption: Int?,
        spacetime: Boolean,
        focus: CosmosFocus,
    ): Int = voyageCaption ?: when (scene) {
        CosmosScene.Galaxy -> R.string.ui_a_spiral_galaxy_of_60_000_stars
        CosmosScene.Star -> if (spacetime) {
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

    /** A frame counts toward this stop's caption only once its subject has started fading in. */
    fun captionFrameReady(
        current: CosmosScene,
        reveal: Float,
        galaxyReady: Boolean,
        meshesReady: Boolean,
        worldReady: Boolean,
        sequence: Float,
    ): Boolean = current == scene && reveal > 0f && when (scene) {
        CosmosScene.Galaxy -> galaxyReady
        CosmosScene.Burst, CosmosScene.Flow -> meshesReady
        CosmosScene.Star -> meshesReady && worldReady && if (spacetime) {
            sequence > CosmosSpacetime.SHEET_IN_START
        } else {
            // Tap-to-fly is disabled during the return from Gravity.
            sequence == 0f
        }
    }
}
