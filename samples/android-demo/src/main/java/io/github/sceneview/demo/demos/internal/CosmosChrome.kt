package io.github.sceneview.demo.demos.internal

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
 *   its checked segment always what is on screen — the voyage moves it as it travels. Spacetime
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
     * Whether the Autoplay item shows as playing (checked, pause glyph): the voyage is on and
     * holds the camera. A voyage that is on but waiting for an idle user to let go shows as
     * paused, and a tap on it plays at once.
     */
    fun autoplayPlaying(voyageOn: Boolean, voyageCaption: String?): Boolean =
        voyageOn && voyageCaption != null

    /**
     * Whether picking [target] in the scene switch changes the scene. Star and Spacetime share
     * the Star scene: moving between them only changes the view, the voyage and the camera stay.
     */
    fun pickChangesScene(target: CosmosScene, current: CosmosScene): Boolean = target != current

    /**
     * The status line over the scene switch: the voyage's shot while it plays, Spacetime's
     * legend, the Star scene's tap hint or close-up, otherwise the scene's own caption.
     */
    fun status(
        scene: CosmosScene,
        voyageCaption: String?,
        spacetime: Boolean,
        focus: CosmosFocus,
        spacetimeLegend: String,
    ): String = when {
        voyageCaption != null -> voyageCaption
        scene == CosmosScene.Star && spacetime -> spacetimeLegend
        scene == CosmosScene.Star -> focus.caption
        else -> scene.caption
    }

    /**
     * The scene switch's test tag for [stop]: `cosmos_scene_galaxy` … `cosmos_scene_flow`, and
     * `cosmos_spacetime` for the Star scene's second view.
     */
    fun switchTestTag(stop: CosmosStop): String =
        if (stop.spacetime) "cosmos_spacetime" else "cosmos_scene_" + stop.scene.name.lowercase()
}

/** One segment of the scene switch: a scene, and for the Star scene which of its two views. */
internal data class CosmosStop(val scene: CosmosScene, val spacetime: Boolean = false)
