package io.github.sceneview.demo.common.placement

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/** The incoming model and appearance, captured once for the lifetime of the AR demo. */
internal data class PlacementHandoff(
    val location: String,
    val displayName: String?,
    val materialVariant: String? = null,
    val openedDisplayName: String? = null,
    val openedSizeMeters: Float? = null,
    val usesStandIn: Boolean = false,
    val fitSizeMeters: Float? = null,
) {
    companion object {
        val Saver: Saver<PlacementHandoff?, Any> = listSaver(
            save = { handoff ->
                if (handoff == null) emptyList() else listOf(
                    handoff.location,
                    handoff.displayName,
                    handoff.materialVariant,
                    handoff.openedDisplayName,
                    handoff.openedSizeMeters,
                    handoff.usesStandIn,
                    handoff.fitSizeMeters,
                )
            },
            // No handoff saves an empty list: restore it as "no handoff", never index into it.
            restore = {
                if (it.isEmpty()) null else PlacementHandoff(
                    location = it[0] as String,
                    displayName = it[1] as String?,
                    materialVariant = it[2] as String?,
                    openedDisplayName = it[3] as String?,
                    openedSizeMeters = it[4] as Float?,
                    usesStandIn = it.getOrNull(5) == true,
                    fitSizeMeters = it.getOrNull(6) as Float?,
                )
            },
        )
    }
}

/**
 * The decision layer of the **one** AR placement flow
 * ([#3405](https://github.com/sceneview/sceneview/issues/3405)).
 *
 * ## The shape of the flow, and why it has two phases
 *
 * Before this file, every placement surface in the app dropped the user straight into a
 * live camera and *then* asked what to place — a bottom sheet floated over a viewfinder
 * that was still converging its first plane. `ar-instant-placement` did not even ask: it
 * cycled a different model on every tap.
 *
 * AR Model Viewer ("Will It Fit") settled the same question the other way and wrote the
 * rule down: **AR is never the entry point; it is always reached with a subject already
 * chosen.** Its four doors — viewer, discover, search, stand-ins — are all pre-AR screens,
 * and its camera has no model picker at all. The reason is not aesthetic. A picker over a
 * live camera competes with plane discovery for the user's attention at exactly the moment
 * both need it, and a "size this thing" keyboard over a black viewfinder was measured
 * there as the worst screen in the product.
 *
 * So the demo flow is two phases, and the phase is the state:
 *
 *  - [PlacementFlowPhase.CHOOSING] — a **themed, still** screen (no camera, no ARCore, no
 *    Filament): pick the model, read what the demo teaches. This
 *    is also the only half of the flow that renders on the emulator, where ARCore has no
 *    camera HAL ([#2754](https://github.com/sceneview/sceneview/issues/2754)) — which is
 *    why the picker is a screen and not a sheet: a sheet over a black viewport is not a
 *    screenshot of anything.
 *  - [PlacementFlowPhase.PLACING] — the camera, already knowing its subject, placing it on
 *    the first usable surface by itself ([AutoPlacementController]).
 *
 * Everything in this file is a **pure function or a plain state holder**: no Compose UI, no
 * ARCore types, no Android types. That is deliberate and load-bearing — the emulator cannot
 * run an ARCore session, so the only way these decisions get tested at all is on the JVM.
 * See `PlacementFlowTest`.
 */

/** The two phases of the one AR placement flow. See the file KDoc. */
enum class PlacementFlowPhase {
    /** Pick the model. No camera, no ARCore session. */
    CHOOSING,

    /** The live camera, with a model already armed and placed automatically. */
    PLACING,
}

/** What the system back gesture means at a given [PlacementFlowPhase]. */
enum class PlacementBackAction {
    /**
     * Leave the camera, keep the demo. Back out of AR lands on the chooser with the same
     * model still armed — the AR Model Viewer rule ("Back from AR returns to *the same*
     * viewer instance"), and the fix for the device note there: *"j'ai fait Back pour
     * dismiss et ça a quitté l'AR."*
     */
    RETURN_TO_CHOOSER,

    /** Already on the chooser — Back leaves the demo, as it does on every other screen. */
    LEAVE_DEMO,
}

/**
 * Pure back-ladder rung. See [PlacementBackAction].
 *
 * [handoff] is true when the camera was opened by another screen's "View in AR" (or "Open
 * with SceneView") with the model already chosen. The user never saw the chooser on that
 * path, so Back returns to the screen they came from — the viewer — rather than to a
 * chooser they never opened (#5572).
 */
fun placementBackAction(
    phase: PlacementFlowPhase,
    handoff: Boolean = false,
): PlacementBackAction = when (phase) {
    PlacementFlowPhase.PLACING ->
        if (handoff) PlacementBackAction.LEAVE_DEMO else PlacementBackAction.RETURN_TO_CHOOSER
    PlacementFlowPhase.CHOOSING -> PlacementBackAction.LEAVE_DEMO
}

/** What the chooser's "Place in AR" call to action can be doing. */
enum class PlacementCtaState {
    /** `ArCoreApk.checkAvailability` has not answered yet — the CTA is disabled and says so. */
    CHECKING,

    /** ARCore is usable and a model is armed. */
    READY,

    /** ARCore will never run here — the CTA is disabled and explains why. */
    AR_UNSUPPORTED,

    /**
     * No catalogue row to arm. Only reachable if a host passes an empty catalogue; the CTA
     * refuses rather than entering AR with nothing to place.
     */
    NO_MODEL,
}

/**
 * Pure CTA gate. ARCore availability outranks the catalogue: on a device that cannot run AR
 * at all, "pick a model first" would be the wrong sentence.
 *
 * @param arSupported `null` while `ArCoreApk.checkAvailability` is still resolving.
 */
fun placementCtaState(
    arSupported: Boolean?,
    hasArmedModel: Boolean,
): PlacementCtaState = when {
    arSupported == false -> PlacementCtaState.AR_UNSUPPORTED
    arSupported == null -> PlacementCtaState.CHECKING
    !hasArmedModel -> PlacementCtaState.NO_MODEL
    else -> PlacementCtaState.READY
}

/**
 * Phase for one run of the flow, hoisted so the demo's chooser and its AR chrome read the
 * same value. `rememberSaveable`-backed: a rotation in the middle of a placement session
 * must not dump the user back onto the chooser.
 *
 * There are no options any more. Snap-to-plane, the placement cursor and the instant mode
 * were the knobs of a tap-to-place flow; placement is automatic now
 * ([AutoPlacementController]) and the chooser only chooses.
 */
@Stable
class PlacementFlowState internal constructor(
    private val phaseState: MutableState<PlacementFlowPhase>,
) {
    var phase: PlacementFlowPhase
        get() = phaseState.value
        set(value) {
            phaseState.value = value
        }

    fun enterAr() {
        phase = PlacementFlowPhase.PLACING
    }

    fun backToChooser() {
        phase = PlacementFlowPhase.CHOOSING
    }
}

@Composable
fun rememberPlacementFlowState(
    initialPhase: PlacementFlowPhase = PlacementFlowPhase.CHOOSING,
): PlacementFlowState {
    val phase = rememberSaveable { mutableStateOf(initialPhase) }
    return remember { PlacementFlowState(phase) }
}

/**
 * What the Floor and Wall modes of the `ar-placement` card keep while the user is in another
 * of its modes — Quick place, or the other surface (#4531).
 *
 * `DemoModeHost` disposes a mode's demo when another one is selected, so before this the
 * Place demo came back as if opened for the first time: on the chooser, with the catalogue's
 * first row armed. Tapping "Place" in the mode selector read as "back to the model picker",
 * not as the mode switch the selector looks like. The card's host now holds this outside the
 * modes, and the Place demo reopens on its camera with the model and the surface it had.
 *
 * The chooser stays the first screen of a fresh visit ([PlacementFlowPhase.CHOOSING]) and is
 * still one tap away from the camera: Back, or the dock's Models action for the picker sheet.
 */
@Stable
class PlaceModeMemory(
    modelId: String? = null,
    wallMode: Boolean = false,
    visitedOtherMode: Boolean = false,
    surfacePhase: PlacementFlowPhase? = null,
) {
    /** Explicit choice only. A null id lets each surface show its own default. */
    var modelId: String? by mutableStateOf(modelId)

    /** The surface the Place demo was on: the floor, or the wall (`?tab=wall`). */
    var wallMode: Boolean by mutableStateOf(wallMode)

    /** Whether the user has been in another mode of the card since it opened. */
    var visitedOtherMode: Boolean by mutableStateOf(visitedOtherMode)

    /**
     * The phase Floor or Wall was last on, `null` until one has been shown. A switch between
     * the two surfaces keeps it — the chooser's Floor | Wall toggle is the card's mode pill, so
     * flipping it must not throw the user into the camera.
     */
    var surfacePhase: PlacementFlowPhase? by mutableStateOf(surfacePhase)

    /** The phase the Place demo opens on: the camera when the user is switching back to it. */
    fun openingPhase(): PlacementFlowPhase = surfacePhase ?: placeModeOpeningPhase(visitedOtherMode)

    companion object {
        val Saver: Saver<PlaceModeMemory, Any> = listSaver(
            save = { listOf(it.modelId, it.wallMode, it.visitedOtherMode, it.surfacePhase?.name) },
            restore = {
                PlaceModeMemory(
                    modelId = it[0] as String?,
                    wallMode = it[1] as Boolean,
                    visitedOtherMode = it[2] as Boolean,
                    surfacePhase = (it.getOrNull(3) as String?)?.let(PlacementFlowPhase::valueOf),
                )
            },
        )
    }
}

/**
 * Pure rule behind [PlaceModeMemory.openingPhase]: a first visit opens on the chooser, a
 * switch back from Free pose or One call opens on the camera with the model already armed.
 */
fun placeModeOpeningPhase(visitedOtherMode: Boolean): PlacementFlowPhase =
    if (visitedOtherMode) PlacementFlowPhase.PLACING else PlacementFlowPhase.CHOOSING

/** A viewer handoff takes precedence over a previous tile choice. */
internal fun placeModeChoiceId(handoffId: String?, rememberedId: String?): String? =
    handoffId ?: rememberedId
