@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    io.github.sceneview.ExperimentalSceneViewApi::class,
)

package io.github.sceneview.demo.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.ar.core.ArCoreApk
import io.github.sceneview.ar.ARCameraPermissionRecovery
import io.github.sceneview.demo.common.placement.BUNDLED_PLACEMENT_MODELS
import io.github.sceneview.demo.common.rememberArCameraPermission
import io.github.sceneview.demo.common.placement.TapToPlaceExperience
import io.github.sceneview.demo.common.placement.rememberPlacementPickerState
import io.github.sceneview.demo.common.placement.rememberTapToPlaceState
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DemoPreviews
import io.github.sceneview.demo.rememberListedDemos
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.home.DemoMediaCard
import io.github.sceneview.demo.ui.home.FEATURED_MEDIA_ALIGNMENT
import io.github.sceneview.demo.DemoScaffold
import io.github.sceneview.demo.DockItem
import io.github.sceneview.demo.isArDemo
import io.github.sceneview.demo.DEMO_CATEGORIES
import io.github.sceneview.demo.categoryDisplayNameRes
import io.github.sceneview.demo.R
import io.github.sceneview.demo.ui.LIST_BOTTOM_GUTTER
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberModelLoader
import kotlinx.coroutines.delay
import java.util.UUID

/**
 * AR View tab — opt-in live ARSceneView with a launcher screen that gates the
 * heavy ARCore + Filament initialization behind an explicit user tap. Pattern
 * mirrors Polycam / Reality Composer launchers: showing a giant CTA + a row of
 * AR demo cards rather than auto-starting the camera the moment the tab opens.
 *
 * Why a launcher and not auto-start (as iOS does):
 *  - Auto-starting ARSceneView on tab tap crashed the v4.1.0 Play Store build
 *    on devices without ARCore Services installed (Filament panic when the
 *    ARCore session failed to construct). The launcher lets us run an
 *    [ArCoreApk.checkAvailability] gate first.
 *  - Heavy resource use (camera, GPU, ARCore) shouldn't kick in until the user
 *    asks for it. Saves battery and avoids spurious permission dialogs when
 *    the user is just browsing.
 *
 * Once the user taps "Start AR Camera" we fall through to
 * [io.github.sceneview.demo.common.placement.TapToPlaceExperience] — the ONE
 * placement screen, shared verbatim with the `ar-placement` demo (#2482).
 * It brings the whole thing with it: the session engine (centre reticle #1882,
 * texture-settle gating #1435, per-asset rotation correction #1477,
 * PAUSED-surviving anchors, camera-init scrim #2484, unified status vocabulary
 * #2234), the top-start back arrow, the "Model · <name>" bar and the picker
 * sheet — so this file owns **no** placement UI of its own and cannot drift
 * away from the demo a second time.
 *
 * What is still this tab's own job is the *launcher*: the ARCore availability
 * gate, the camera permission dance, the immersive-mode wiring and the AR demo
 * grid. That is the "quick launcher vs feature demo" role split #2482 asked for
 * — a difference in role, not a second implementation of the same screen.
 *
 * Reset is implemented by bumping a `key(arSceneId)` wrapper around the
 * experience — there is no `removeAllAnchors` on the wrapper, so we recompose
 * the whole subtree (and its `TapToPlaceState` holder) to clear ARCore state
 * and start a fresh session. The picker's selection is deliberately hoisted
 * *outside* that key: Reset clears the room, not the user's choice.
 */
@Composable
fun ArViewTabContent(
    onDemoClick: (String) -> Unit,
    /**
     * Invoked whenever the live AR camera session is entered or exited. The
     * caller (typically [RootScreen]) uses this to hide the bottom
     * NavigationBar + system bars while the camera is active so the AR
     * viewport gets the full screen (#2238). Default no-op keeps the
     * composable usable in tests / previews that don't host a Scaffold.
     */
    onSessionActiveChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current

    // ---------- Permission gate ----------
    // The same holder as the AR demos' gate (#4139): re-read on every resume, and it knows
    // when Android has stopped showing its dialog, so the launcher's button can lead to
    // system settings instead of doing nothing.
    val camera = rememberArCameraPermission()
    val cameraGranted = camera.granted

    // ---------- ARCore availability + launcher gate ----------
    //
    // `sessionStarted` is `rememberSaveable` so process death (common on AR —
    // high GPU/camera memory pressure) doesn't dump the user back on the
    // launcher screen and re-prompt for everything. Anchors themselves are
    // not Parcelable so we accept the loss of placed models across a kill.
    var sessionStarted by rememberSaveable { mutableStateOf(false) }

    // Immersive-mode wiring (#2238) — when the live AR session is active:
    //   1. Tell [RootScreen] to hide its bottom NavigationBar (reclaims ~90 px
    //      of viewport for the camera);
    //   2. Hide the system status + nav bars via WindowInsetsControllerCompat
    //      so the AR view goes truly fullscreen.
    // Both reverse on exit / back / dispose so the user lands on the launcher
    // screen with all chrome restored.
    val view = LocalView.current
    DisposableEffect(sessionStarted) {
        onSessionActiveChange(sessionStarted)
        val window = (view.context as? android.app.Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (sessionStarted && controller != null) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            // On composable dispose (tab swap, process tear-down) always
            // restore chrome so the next screen renders normally.
            controller?.show(WindowInsetsCompat.Type.systemBars())
            onSessionActiveChange(false)
        }
    }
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
        // would stay `null` forever — locking the CTA on "Checking…".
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

    // Show launcher screen until the user explicitly starts an AR session.
    // The launcher is also our graceful fallback when ARCore isn't installed:
    // the "Start AR Camera" CTA disables itself and the row of AR demo cards
    // still works because each demo handles its own ARCore install prompt.
    if (!sessionStarted) {
        ArLauncherScreen(
            availability = arCoreAvailability,
            cameraGranted = cameraGranted,
            cameraRecovery = camera.recovery,
            onRequestCamera = camera.request,
            onOpenSettings = camera.openSettings,
            onStartArSession = { sessionStarted = true },
            onArDemoClick = onDemoClick,
            onCheckAgain = {
                arCoreAvailability = ArCoreApk.Availability.UNKNOWN_CHECKING
                availabilityCheck++
            },
        )
        return
    }

    // From this point the user has tapped "Start AR Camera". If the camera is gone by now
    // (revoked in system settings while the app was in the background, or a session restored
    // after process death), drop back to the launcher: its button asks again, or leads to
    // settings, instead of a dead screen.
    if (!cameraGranted) {
        SideEffect { sessionStarted = false }
        return
    }

    // ---------- State ----------
    // Selection for the canonical picker, hoisted OUTSIDE `key(arSceneId)`: a Reset
    // wipes the placements, not the user's choice of what to place next.
    val picker = rememberPlacementPickerState(BUNDLED_PLACEMENT_MODELS.first().id)

    // Force-rebuild key for the ARSceneView. Bumping this UUID recomposes the
    // whole AR subtree, which is the only way to discard ARCore state without
    // a wrapper-level resetSession() API (iOS does the same via arViewID).
    var arSceneId by remember { mutableStateOf(UUID.randomUUID()) }

    // The shared placement session holder (#2482, PR 3/4). Hoisted here so
    // `exitArSession` (defined below at an outer scope) can call
    // `state.clearAll()`, while still wrapped in `key(arSceneId)` so a Reset —
    // which bumps `arSceneId` — recreates a fresh holder and drops every placed
    // anchor along with the recomposed ARCore session.
    val state = key(arSceneId) { rememberTapToPlaceState() }

    // ---------- Engine / loaders ----------
    val engine = rememberEngine()
    val modelLoader = rememberModelLoader(engine)
    val materialLoader = rememberMaterialLoader(engine)

    // Shared exit path used by both the system back gesture (BackHandler) and
    // the top-start back arrow. Detaches every ARCore anchor first so the
    // underlying session releases its native refs before the wrapper
    // recomposes away.
    val exitArSession: () -> Unit = {
        state.clearAll()
        // A fresh holder for the next *Start AR Camera*: the state is keyed on
        // `arSceneId`, not on `sessionStarted`, so without this bump the next
        // session would inherit the dismissed controller.
        arSceneId = UUID.randomUUID()
        sessionStarted = false
    }

    // System back gesture exits the live AR session instead of dropping the
    // user out of the tab. Combined with `android:enableOnBackInvokedCallback="true"`
    // in AndroidManifest.xml, Android 13+ routes back via the new
    // OnBackInvokedDispatcher (a prerequisite for any future
    // PredictiveBackHandler upgrade); today the user still sees the system's
    // default home-peek animation during the swipe rather than an in-app
    // preview of the launcher screen — see #1206 follow-up.
    BackHandler {
        exitArSession()
    }

    // The one canonical placement experience (#2482) — the same composable the
    // `ar-placement` demo renders, inside the same chrome. [TapToPlaceExperience] used to
    // float its own back disc and model bar over the camera; both are gone, so this tab
    // and the demo now share one back arrow, one dock (Models · Reset · Settings) and one
    // picker sheet, and this tab holds no placement UI of its own.
    //
    // The scaffold sits *outside* `key(arSceneId)`: a Reset must recreate the ARCore
    // session, not the chrome around it. `RootScreen` has already hidden the tab bar and
    // the system bars for the live session (#2238), so the dock has the bottom band to
    // itself here exactly as it does in the demo.
    DemoScaffold(
        title = stringResource(R.string.tab_ar_view),
        onBack = exitArSession,
        // Hard reset, from the Settings sheet: bumping the UUID recomposes the whole AR
        // subtree, which is the only way to discard ARCore state without a wrapper-level
        // resetSession() API (iOS does the same via arViewID).
        onReset = {
            state.clearAll()
            arSceneId = UUID.randomUUID()
        },
        // Same two items, same order, same words as the `ar-placement` demo — the
        // scaffold appends Settings itself.
        dock = listOf(
            DockItem(
                icon = Icons.Filled.Category,
                label = stringResource(R.string.ar_dock_models_label),
                caption = stringResource(R.string.ar_dock_models_caption),
                onClick = picker::openSheet,
            ),
            // §2.2 *Restarting placement*: removes the anchor, keeps the chosen asset,
            // scans again.
            DockItem(
                icon = Icons.Filled.Refresh,
                label = stringResource(R.string.ar_dock_reset_label),
                caption = stringResource(R.string.ar_dock_reset_caption),
                onClick = { state.resetPlacement() },
                enabled = state.placedCount > 0,
            ),
        ),
    ) {
        key(arSceneId) {
            TapToPlaceExperience(
                models = BUNDLED_PLACEMENT_MODELS,
                picker = picker,
                state = state,
                engine = engine,
                modelLoader = modelLoader,
                materialLoader = materialLoader,
                // "View in 3D" on the no-surface card: leave the camera for the launcher,
                // whose featured tiles open the 3D demos.
                onViewIn3D = exitArSession,
                // "Try again" on the camera-error card: the same hard reset as Settings.
                onRestartSession = {
                    state.clearAll()
                    arSceneId = UUID.randomUUID()
                },
            )
        }
    }
}

/**
 * Launcher screen shown when the AR tab opens. Gates the heavy ARCore +
 * Filament init behind an explicit "Start AR Camera" tap and surfaces a row
 * of the six headline AR demos so users have something to interact with even
 * when ARCore isn't installed on their device (each demo handles its own
 * install prompt independently of the live tab).
 *
 * Visual reference: Polycam launcher + Reality Composer entry screen.
 */
@Composable
internal fun ArLauncherScreen(
    availability: ArCoreApk.Availability?,
    cameraGranted: Boolean,
    cameraRecovery: ARCameraPermissionRecovery,
    onRequestCamera: () -> Unit,
    onOpenSettings: () -> Unit,
    onStartArSession: () -> Unit,
    onArDemoClick: (String) -> Unit,
    onCheckAgain: () -> Unit = {},
) {
    val isChecking = availability == null ||
        availability == ArCoreApk.Availability.UNKNOWN_CHECKING
    val arSupported = availability == ArCoreApk.Availability.SUPPORTED_INSTALLED ||
        availability == ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED ||
        availability == ArCoreApk.Availability.SUPPORTED_APK_TOO_OLD

    val statusMessage = when (availability) {
        ArCoreApk.Availability.SUPPORTED_INSTALLED -> stringResource(R.string.ar_status_ready)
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

    val ctaLabel = when {
        isChecking -> stringResource(R.string.ar_cta_checking)
        !cameraGranted && cameraRecovery != ARCameraPermissionRecovery.Request -> stringResource(R.string.ar_permission_open_settings)
        !cameraGranted -> stringResource(R.string.ar_cta_grant_camera)
        else -> stringResource(R.string.ar_cta_start_camera)
    }

    // CTA enabled only when ARCore is positively supported. UNKNOWN_* and
    // UNSUPPORTED_DEVICE_NOT_CAPABLE leave the CTA disabled so we never
    // re-enter the libfilament panic path that motivated the launcher in
    // the first place ("try anyway" sounded helpful but landed users back
    // in the SIGABRT). UNSUPPORTED also hides the button entirely below.
    val ctaEnabled = !isChecking && arSupported
    // A failed or timed-out lookup is not an answer: instead of a greyed camera button that
    // leads nowhere (QA video, 01/12/2026), the launcher offers to check again.
    val checkFailed = availability == ArCoreApk.Availability.UNKNOWN_ERROR ||
        availability == ArCoreApk.Availability.UNKNOWN_TIMED_OUT
    val showCta = availability != ArCoreApk.Availability.UNSUPPORTED_DEVICE_NOT_CAPABLE && !checkFailed

    // Featured grid — the curator's pick (FEATURED_AR_IDS). Each card is the Home's own
    // `DemoMediaCard`: the demo's preview picture with its caption on frosted glass, not a
    // category icon on a gradient band, so the AR tab reads as the same app as the Showcase
    // and Explore (#3993). The featured tiles keep their curated title and subtitle over the
    // registry entry's picture and status.
    val featured = remember { FEATURED_AR_IDS.mapNotNull { id -> ALL_DEMOS.firstOrNull { it.id == id } } }
    // All AR demos — every AR entry in ALL_DEMOS, minus the ones already shown in Featured.
    // Pre-#2231 these were reachable only via the Samples tab → half the AR feature surface
    // was hidden on this screen. Since #2239 split AR across four catalogue sections the test
    // is [isArDemo], not one category equality.
    val listedDemos = rememberListedDemos()
    val remainingArDemos = remember(featured, listedDemos) {
        val featuredIds = featured.map { it.id }.toSet()
        listedDemos
            .filter { it.isArDemo }
            .filterNot { it.id in featuredIds }
    }
    // The rest, filed under the catalogue's own sections (Place in AR, Understand the World,
    // Developer Tools) rather than one "All AR demos" heap: the same headers as the 3D tab.
    val remainingSections = remember(remainingArDemos) {
        DEMO_CATEGORIES.mapNotNull { category ->
            remainingArDemos.filter { it.category == category }
                .takeIf { it.isNotEmpty() }
                ?.let { category to it.chunked(AR_GRID_COLUMNS) }
        }
    }

    // A lazy list, one item per catalogue row (#4461): the tab lists every AR demo, and coming back
    // from one rebuilds this screen from nothing on the very frame that starts the exit
    // transition. Composing, measuring and drawing two dozen picture cards in that frame — each
    // one decoding its preview and laying out its row's captions — held the main thread for
    // most of a second, so the transition was never drawn. Only the rows on screen exist now;
    // the scroll position is saved with the list state, as it was with the scroll state.
    //
    // Keep Featured on one first page. Other sections stay lazy and start after that page.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val firstPageHeight = maxHeight - 12.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = rememberLazyListState(),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 12.dp,
                bottom = LIST_BOTTOM_GUTTER,
            ),
        ) {
            // Compact hero — icon + title on one line, tagline below. Cards
            // get the screen real estate, not chrome.
            item(key = "featured-page", contentType = "featured-page") {
                Column(Modifier.fillMaxWidth().heightIn(min = firstPageHeight)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(
                                    brush = Brush.linearGradient(
                                        colors = listOf(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.70f),
                                        ),
                                    ),
                                    shape = RoundedCornerShape(16.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Filled.ViewInAr,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.ar_experiences_title),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.ar_experiences_tagline),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    // Status line + CTA
                    Surface(
                        modifier = Modifier
                            .padding(top = AR_LAUNCHER_SECTION_GAP)
                            .fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = if (arSupported || isChecking) {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        } else {
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                        },
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (isChecking) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (arSupported) {
                                            Icons.Filled.CheckCircle
                                        } else {
                                            Icons.Filled.Close
                                        },
                                        contentDescription = null,
                                        tint = if (arSupported) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.error
                                        },
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Text(
                                    text = statusMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }

                            if (checkFailed) {
                                OutlinedButton(
                                    onClick = onCheckAgain,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp),
                                    shape = RoundedCornerShape(percent = 50),
                                ) {
                                    Text(stringResource(R.string.ar_check_again), style = MaterialTheme.typography.titleMedium)
                                }
                            }
                            if (showCta) {
                                if (!cameraGranted && cameraRecovery != ARCameraPermissionRecovery.Request && !isChecking) {
                                    Text(
                                        text = stringResource(
                                            if (cameraRecovery == ARCameraPermissionRecovery.Settings) R.string.ar_permission_required_subtitle
                                            else R.string.ar_permission_fallback_subtitle,
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Button(
                                    onClick = {
                                        when {
                                            cameraGranted -> onStartArSession()
                                            cameraRecovery != ARCameraPermissionRecovery.Request -> onOpenSettings()
                                            else -> onRequestCamera()
                                        }
                                    },
                                    enabled = ctaEnabled,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 52.dp),
                                    shape = RoundedCornerShape(percent = 50),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                ) {
                                    Icon(
                                        Icons.Filled.ViewInAr,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(ctaLabel)
                                }
                                if (!cameraGranted && cameraRecovery == ARCameraPermissionRecovery.SettingsWithRequest && !isChecking) {
                                    TextButton(onClick = onRequestCamera, modifier = Modifier.fillMaxWidth()) {
                                        Text(stringResource(R.string.ar_permission_allow))
                                    }
                                }
                            }
                        }
                    }

                    // Featured section title — kept under the existing `ar_try_an_ar_demo`
                    // string (translated as "Featured" in en, "Mises en avant" in fr, …)
                    // because the legacy callers / a11y bots key off it.
                    ArSectionTitle(
                        text = stringResource(R.string.ar_featured_section),
                        gapAbove = AR_LAUNCHER_SECTION_GAP,
                    )
                    // One horizontal shelf keeps every visible caption above the bottom navigation.
                    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = AR_LAUNCHER_SECTION_GAP)) {
                        val cardWidth = (maxWidth - SceneViewTokens.Home.gridGutter) / AR_GRID_COLUMNS
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Home.gridGutter)) {
                            items(featured, key = { it.id }) { demo ->
                                DemoMediaCard(
                                    demo = demo,
                                    onClick = { onArDemoClick(demo.id) },
                                    modifier = Modifier.width(cardWidth),
                                    mediaAlignment = FEATURED_MEDIA_ALIGNMENT[demo.id] ?: Alignment.Center,
                                    rowPeers = { featured },
                                )
                            }
                        }
                    }
                }
            }

            // The remaining sections begin below the first viewport, never as half a row.
            remainingSections.forEachIndexed { index, (category, rows) ->
                item(key = "section-$category", contentType = "section-title") {
                    ArSectionTitle(
                        text = stringResource(categoryDisplayNameRes(category)),
                        // The first section keeps the 8 dp break after the featured grid.
                        gapAbove = AR_LAUNCHER_SECTION_GAP +
                            (if (index == 0) 8.dp else 0.dp) + AR_LAUNCHER_SECTION_GAP,
                    )
                }
                arDemoRows(section = category, rows = rows, onArDemoClick = onArDemoClick)
            }

            item(key = "end", contentType = "end") {
                Spacer(Modifier.height(AR_LAUNCHER_SECTION_GAP + 12.dp))
            }
        }
    }
}

/** The gap the launcher keeps between two of its blocks (hero, status card, title, grid). */
private val AR_LAUNCHER_SECTION_GAP = 14.dp

/** The launcher's demo grid is two cards wide. */
private const val AR_GRID_COLUMNS = 2

/** "Featured" / "All AR demos (n)" above a grid of the launcher. */
@Composable
private fun ArSectionTitle(text: String, gapAbove: Dp) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = 4.dp, top = gapAbove + 4.dp),
    )
}

/**
 * One section of the launcher's grid, a lazy item per row of [AR_GRID_COLUMNS] cards: the
 * first row sits one section gap under its title, the others one
 * [SceneViewTokens.Home.gridGutter] under the row above.
 */
private fun LazyListScope.arDemoRows(
    section: String,
    rows: List<List<DemoEntry>>,
    onArDemoClick: (String) -> Unit,
) {
    itemsIndexed(
        items = rows,
        key = { _, row -> "$section-${row.first().id}" },
        contentType = { _, _ -> "demo-row" },
    ) { index, row ->
        ArDemoRow(
            row = row,
            onArDemoClick = onArDemoClick,
            modifier = Modifier.padding(
                top = if (index == 0) AR_LAUNCHER_SECTION_GAP else SceneViewTokens.Home.gridGutter,
            ),
        )
    }
}

/**
 * One row of the launcher's grid: [AR_GRID_COLUMNS] `DemoMediaCard`s — the Home's catalogue
 * card, preview picture fading into the shared theme surface — with the
 * [SceneViewTokens.Home.gridGutter] gutter between them. The row's captions share one floor
 * (`rowPeers`), so its cards end level whatever their subtitles' length.
 */
@Composable
private fun ArDemoRow(
    row: List<DemoEntry>,
    onArDemoClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Home.gridGutter),
    ) {
        row.forEach { demo ->
            DemoMediaCard(
                demo = demo,
                onClick = { onArDemoClick(demo.id) },
                modifier = Modifier.weight(1f),
                mediaAlignment = FEATURED_MEDIA_ALIGNMENT[demo.id] ?: Alignment.Center,
                rowPeers = { row },
            )
        }
        repeat(AR_GRID_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

/**
 * The curator's pick for the top of the AR tab, under the registry's own titles: the AR demos a
 * first visit should try. Place a model is not among them, it is the big button above. Featured
 * tiles require a registry entry and a real preview image. Missing captures regain their
 * curated position automatically when available; illustrated alternatives fill the four slots.
 */
internal val FEATURED_AR_IDS = listOf(
    "ar-measure", "ar-orbital", "ask-ar", "ar-rerun",
    "ar-surfaces", "ar-splat-room", "ar-pool",
).filter { id ->
    ALL_DEMOS.any { it.id == id } &&
        DemoPreviews.previews[id] is DemoPreviews.Preview.Image
}.take(4)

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
