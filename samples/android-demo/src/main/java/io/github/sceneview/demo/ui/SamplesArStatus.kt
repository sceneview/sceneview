@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.ui

import android.app.Activity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import com.google.ar.core.ArCoreApk
import io.github.sceneview.ar.ARCameraPermissionRecovery
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.rememberArCameraPermission
import io.github.sceneview.demo.theme.SceneViewTokens
import kotlinx.coroutines.delay

/** Browsing never requests the camera; only demo routes invoke their permission gate. */
@Composable
internal fun SamplesArStatus() {
    if (LocalInspectionMode.current) return
    val context = LocalContext.current
    val camera = rememberArCameraPermission()
    // Starts from the last verdict this process saw (#4461). The launcher is disposed while a
    // demo is open and composed again on Back, on the first frame of the transition back to
    // it: starting from `null` there drew "Checking…" during the transition, ran the ARCore
    // lookup on the main thread in its first frames, and recomposed the whole header when
    // the answer came.
    var arCoreAvailability by remember {
        mutableStateOf(ArCoreAvailabilityMemory.lastVerdict)
    }
    val activity = remember(context) { context as? Activity }
    // Bumped by "Check again" when the lookup failed or timed out: runs the check once more.
    var availabilityCheck by remember { mutableIntStateOf(0) }

    LaunchedEffect(activity, availabilityCheck) {
        if (activity == null) {
            arCoreAvailability = ArCoreApk.Availability.UNKNOWN_ERROR
            return@LaunchedEffect
        }
        // A verdict is already on screen: check again (ARCore can have been installed or
        // updated meanwhile), but after the screen's enter transition, not inside it.
        if (ArCoreAvailabilityMemory.isSettled(arCoreAvailability)) {
            delay(ArCoreAvailabilityMemory.RECHECK_DELAY_MILLIS)
        }
        // ArCoreApk.checkAvailability is async on first call — it returns
        // UNKNOWN_CHECKING until the Play Services lookup resolves. Poll until
        // we get a real answer or give up after ~3s.
        //
        // The whole flow is wrapped in runCatching: on some OEMs (Huawei
        // without Play Services, sideloaded Pixel builds) the lookup throws
        // an unchecked exception instead of returning a status. Without the
        // catch the coroutine would silently die and `arCoreAvailability`
        // would stay `null` forever, leaving the availability hint on "Checking…".
        runCatching {
            var availability = ArCoreApk.getInstance().checkAvailability(activity)
            var attempts = 0
            while (availability == ArCoreApk.Availability.UNKNOWN_CHECKING &&
                attempts < 15
            ) {
                delay(200)
                availability = ArCoreApk.getInstance().checkAvailability(activity)
                attempts++
            }
            arCoreAvailability = availability
            ArCoreAvailabilityMemory.keep(availability)
        }.onFailure {
            arCoreAvailability = ArCoreApk.Availability.UNKNOWN_ERROR
        }
    }

    ArCatalogueHint(
        availability = arCoreAvailability,
        cameraGranted = camera.granted,
        cameraRecovery = camera.recovery,
        onOpenSettings = camera.openSettings,
        onCheckAgain = {
            arCoreAvailability = ArCoreApk.Availability.UNKNOWN_CHECKING
            availabilityCheck++
        },
    )
}

/** The former AR tab's muted permission/availability line, now above the AR results. */
@Composable
internal fun ArCatalogueHint(
    availability: ArCoreApk.Availability?,
    cameraGranted: Boolean,
    cameraRecovery: ARCameraPermissionRecovery,
    onOpenSettings: () -> Unit,
    onCheckAgain: () -> Unit = {},
) {
    val statusMessage = when (availability) {
        ArCoreApk.Availability.SUPPORTED_INSTALLED ->
            if (!cameraGranted) stringResource(R.string.ar_tab_camera_hint) else null
        ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED ->
            stringResource(R.string.ar_status_not_installed)
        ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD ->
            stringResource(R.string.ar_status_apk_old)
        ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE ->
            stringResource(R.string.ar_status_unsupported)
        ArCoreApk.Availability.UNKNOWN_TIMED_OUT,
        ArCoreApk.Availability.UNKNOWN_ERROR ->
            stringResource(R.string.ar_status_unknown_error)
        ArCoreApk.Availability.UNKNOWN_CHECKING, null ->
            stringResource(R.string.ar_status_checking)
    }
    val checkFailed = availability == ArCoreApk.Availability.UNKNOWN_ERROR ||
        availability == ArCoreApk.Availability.UNKNOWN_TIMED_OUT
    if (statusMessage != null) {
        val linkLabel = when {
            !cameraGranted && cameraRecovery == ARCameraPermissionRecovery.Settings ->
                stringResource(R.string.ar_permission_open_settings)
            checkFailed -> stringResource(R.string.ar_check_again)
            else -> null
        }
        Text(
            text = buildAnnotatedString {
                append(statusMessage)
                if (linkLabel != null) {
                    append(" · ")
                    withLink(LinkAnnotation.Clickable(
                        tag = "ar-status-action",
                        styles = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary)),
                        linkInteractionListener = {
                            if (!cameraGranted && cameraRecovery == ARCameraPermissionRecovery.Settings) {
                                onOpenSettings()
                            } else onCheckAgain()
                        },
                    )) { append(linkLabel) }
                }
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().testTag(AR_CATALOGUE_HINT_TAG),
        )
    }
}

internal const val AR_CATALOGUE_HINT_TAG = "samples-ar-hint"

/**
 * The ARCore availability verdict, kept for the life of the process (#4461) so the AR launcher
 * is drawn in its final state when the user comes back to it from a demo.
 */
internal object ArCoreAvailabilityMemory {
    /**
     * How long a re-check waits when a verdict is already shown: the length of the navigation
     * transition (`duration-medium`), so the lookup never runs inside it.
     */
    const val RECHECK_DELAY_MILLIS: Long = SceneViewTokens.Duration.mediumMillis.toLong()

    @Volatile
    var lastVerdict: ArCoreApk.Availability? = null
        private set

    /** A verdict worth drawing again: an answer, not "still checking". */
    fun isSettled(availability: ArCoreApk.Availability?): Boolean =
        availability != null && availability != ArCoreApk.Availability.UNKNOWN_CHECKING

    /** Keeps [availability] if it is an answer; "still checking" never replaces one. */
    fun keep(availability: ArCoreApk.Availability) {
        if (isSettled(availability)) lastVerdict = availability
    }

    /** Test hook: forget the verdict, as a new process would. */
    internal fun reset() {
        lastVerdict = null
    }
}
