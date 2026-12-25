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

// The AR placement flow, as plain state and pure functions so JVM tests can cover it: the emulator
// cannot run an ARCore session.
//
// AR is never the entry point. The user chooses a model first, on a screen that opens neither the
// camera nor ARCore: a picker over a live camera competes with plane discovery for their attention.
// The camera then opens with its subject known and places it by itself.

/** The two phases of the AR placement flow. */
enum class PlacementFlowPhase {
    /** Pick the model. No camera, no ARCore session. */
    CHOOSING,

    /** The live camera, with a model already armed and placed automatically. */
    PLACING,
}

/** What the system back gesture means at a given [PlacementFlowPhase]. */
enum class PlacementBackAction {
    /** Leave the camera, keep the demo: back to the chooser with the same model still armed. */
    RETURN_TO_CHOOSER,

    /** Already on the chooser — Back leaves the demo, as it does on every other screen. */
    LEAVE_DEMO,
}

/**
 * What Back does in [phase]. With [handoff] the camera was opened by another screen's "View in AR":
 * the user never saw the chooser, so Back returns to the screen they came from (#5572).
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

/** The flow's current phase, hoisted for the host. Saved, so a rotation keeps the camera open. */
@Stable
class PlacementFlowState internal constructor(
    phaseState: MutableState<PlacementFlowPhase>,
) {
    var phase: PlacementFlowPhase by phaseState
        private set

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
