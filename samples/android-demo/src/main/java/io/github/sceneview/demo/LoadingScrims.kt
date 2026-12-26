@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.sceneview.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.sceneview.ar.ARCoreAvailability
import io.github.sceneview.demo.common.QA_BACKDROP_TIMEOUT_MS
import io.github.sceneview.demo.common.qaCameraBackdropEnabled
import io.github.sceneview.demo.ui.NarrationText
import kotlinx.coroutines.delay

/**
 * Dims the 3D viewport while [loading] and says what is coming. Put it last in the [Box] around
 * the SceneView, or in its content block: it is translucent, so the first frame shows through.
 */
@Composable
fun LoadingScrim(loading: Boolean, label: String) {
    if (!loading) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f)),
        contentAlignment = Alignment.Center,
    ) {
        LoadingCard(label, surfaceAlpha = 0.90f, PaddingValues(horizontal = 24.dp, vertical = 20.dp))
    }
}

/**
 * Covers an AR viewport while the camera starts: black until ARCore delivers a first frame, which
 * takes seconds on a cold start and would otherwise read as a crash.
 *
 * Place it as the last child of the [Box] around the `ARSceneView`, under any other status
 * overlay:
 *
 * ```kotlin
 * ARSceneView(
 *     onSessionUpdated = { _, _ -> cameraReady = true },
 *     onARCoreAvailability = { arCoreAvailability = it },
 * )
 * ARCameraInitScrim(initializing = !cameraReady, arCoreAvailability = arCoreAvailability)
 * ```
 *
 * @param initializing `true` until the first `onSessionUpdated`.
 * @param arCoreAvailability The verdict of `ARSceneView.onARCoreAvailability`. Required: a
 *   non-null verdict means no frame will ever come, and the SDK's own explanation card
 *   ([io.github.sceneview.ar.ARCoreAvailabilityOverlay]) draws inside the `ARSceneView`, so under
 *   this scrim.
 * @param timeoutMillis After this long without a frame the spinner card leaves, so it cannot hide
 *   the demo's own error message; the black backdrop stays. See [arCameraInitScrimVisibility].
 * @param onNarratingChange Whether the spinner card is on screen, for a demo whose own status pill
 *   must stay silent meanwhile.
 */
@Composable
fun ARCameraInitScrim(
    initializing: Boolean,
    arCoreAvailability: ARCoreAvailability?,
    label: String = stringResource(R.string.ar_starting_camera),
    timeoutMillis: Long = AR_CAMERA_INIT_SCRIM_TIMEOUT_MS,
    onNarratingChange: ((Boolean) -> Unit)? = null,
) {
    var timedOut by remember(initializing) { mutableStateOf(false) }
    // An emulator never delivers a frame: uncover the QA backdrop as soon as it takes over.
    val qaBackdrop = qaCameraBackdropEnabled()
    val effectiveTimeout = if (qaBackdrop) minOf(timeoutMillis, QA_BACKDROP_TIMEOUT_MS) else timeoutMillis
    if (initializing) {
        LaunchedEffect(Unit) {
            delay(effectiveTimeout)
            timedOut = true
        }
    }
    val visibility = arCameraInitScrimVisibility(
        initializing = initializing,
        timedOut = timedOut,
        qaBackdropEnabled = qaBackdrop,
        arCoreUnavailable = arCoreAvailability != null,
    )
    if (onNarratingChange != null) {
        val narrating = visibility == ArCameraInitScrimVisibility.BackdropAndSpinner
        LaunchedEffect(narrating) { onNarratingChange(narrating) }
    }
    if (visibility == ArCameraInitScrimVisibility.Hidden) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        if (visibility == ArCameraInitScrimVisibility.BackdropAndSpinner) {
            LoadingCard(label, surfaceAlpha = 0.92f, PaddingValues(horizontal = 28.dp, vertical = 22.dp))
        }
    }
}

/** The card both scrims centre over the viewport: the spinner, and why there is nothing yet. */
@Composable
private fun LoadingCard(label: String, surfaceAlpha: Float, padding: PaddingValues) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface.copy(alpha = surfaceAlpha))
            .padding(padding),
    ) {
        // M3 Expressive morphing-shape indicator: it reads as "a scene is coming",
        // where a bare ring reads as "the network is slow".
        LoadingIndicator(color = MaterialTheme.colorScheme.primary)
        NarrationText(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
    }
}

/** What [ARCameraInitScrim] draws for a given session state. */
internal enum class ArCameraInitScrimVisibility {
    /** Nothing: the camera feed is live, or the QA backdrop owns the viewport. */
    Hidden,

    /** The opaque black backdrop only: the session is stuck, but the viewport must stay covered. */
    BackdropOnly,

    /** The black backdrop plus the spinner card: a normal, still-progressing camera start. */
    BackdropAndSpinner,
}

/**
 * Decides what [ARCameraInitScrim] draws. Pure so it can be unit-tested JVM-side.
 *
 * An ARCore verdict comes first and uncovers everything, spinner phase included: the session will
 * never start, and the SDK's explanation card is under the scrim (#3341). After the timeout only the
 * spinner leaves: the viewport of a session that never started is not black, and uncovering it
 * paints a stray band across the demo's error screen (#3373). The QA camera backdrop is the exception, it
 * is meant to be seen.
 */
internal fun arCameraInitScrimVisibility(
    initializing: Boolean,
    timedOut: Boolean,
    qaBackdropEnabled: Boolean,
    arCoreUnavailable: Boolean,
): ArCameraInitScrimVisibility = when {
    arCoreUnavailable -> ArCameraInitScrimVisibility.Hidden
    !initializing -> ArCameraInitScrimVisibility.Hidden
    !timedOut -> ArCameraInitScrimVisibility.BackdropAndSpinner
    qaBackdropEnabled -> ArCameraInitScrimVisibility.Hidden
    else -> ArCameraInitScrimVisibility.BackdropOnly
}

/**
 * How long [ARCameraInitScrim] shows its spinner before giving up, milliseconds: a first frame
 * normally takes 1 to 3 s. The screens that say "AR did not start" count from the same value
 * (`PLACEMENT_STARTUP_STALL_MS`).
 */
internal const val AR_CAMERA_INIT_SCRIM_TIMEOUT_MS = 8_000L
