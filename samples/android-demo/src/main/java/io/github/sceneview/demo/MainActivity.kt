package io.github.sceneview.demo

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Choreographer
import androidx.activity.ComponentActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.navigation.NavBackStackEntry
import io.github.sceneview.ar.replay.ARReplayProbe
import java.io.File
import io.github.sceneview.ExperimentalSceneViewApi
import io.github.sceneview.LocalAdaptiveSavings
import io.github.sceneview.LocalRenderQuality
import io.github.sceneview.ar.replay.LocalARSessionProbe
import io.github.sceneview.demo.ui.ContainerRole
import io.github.sceneview.demo.ui.DemoContainerTransform
import io.github.sceneview.demo.ui.LocalNavAnimatedScope
import io.github.sceneview.demo.ui.LocalSharedTransitionScope
import io.github.sceneview.demo.ui.demoContainerTransform
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavType
import androidx.navigation.NavHostController
import androidx.navigation.NavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import io.github.sceneview.demo.common.ArDemoPermissionGate
import io.github.sceneview.demo.common.ProvideStatusBarIcons
import io.github.sceneview.demo.fragments.GeneratedDemos
import io.github.sceneview.demo.support.LocalSupportPreview
import io.github.sceneview.demo.support.PlayDonationState
import io.github.sceneview.demo.support.SupportPrompt
import io.github.sceneview.demo.support.liveBilling
import io.github.sceneview.demo.support.supportPreview
import io.github.sceneview.demo.theme.SceneViewDemoTheme
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.theme.rememberMotionEnabled
import io.github.sceneview.demo.telemetry.AnalyticsEvent
import io.github.sceneview.demo.telemetry.OpenSource
import io.github.sceneview.demo.teamcard.TeamCard
import io.github.sceneview.demo.telemetry.DemoPushNotifier
import io.github.sceneview.demo.telemetry.PushIntent
import io.github.sceneview.demo.telemetry.PushPromptHost
import io.github.sceneview.demo.telemetry.SampleTelemetry
import io.github.sceneview.demo.telemetry.Telemetry
import io.github.sceneview.demo.ui.RootScreen
import io.github.sceneview.demo.ui.home.HomeRenderer
import io.github.sceneview.demo.ui.home.LocalHomePosterDrawn
import io.github.sceneview.demo.sponsors.SponsorsScreen
import io.github.sceneview.demo.sponsors.rememberSponsorsFeed
import io.github.sceneview.demo.demos.HomeModelViewerState
import io.github.sceneview.demo.demos.RerunInbox
import io.github.sceneview.sample.common.update.InAppUpdateManager
import io.github.sceneview.sample.common.update.QaAppUpdateManager
import io.github.sceneview.sample.common.update.SharedPreferencesUpdatePromptStore
import io.github.sceneview.sample.common.update.UpdatePromptController
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import io.github.sceneview.demo.feedback.ArTrackingHistory
import io.github.sceneview.demo.feedback.BugReportSheet
import io.github.sceneview.demo.feedback.CurrentRootScreen
import io.github.sceneview.demo.feedback.FeedbackOpenRequest
import io.github.sceneview.demo.feedback.PendingBugReport
import io.github.sceneview.demo.feedback.ReportScreen
import io.github.sceneview.demo.feedback.captureBugReportInfo
import io.github.sceneview.demo.feedback.captureBugReportScreenshot
import io.github.sceneview.demo.feedback.sweepStaleFeedbackMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope

private const val KEY_DEMO_LINK_CONSUMED = "demo_link_consumed"

@OptIn(ExperimentalSceneViewApi::class)
class MainActivity : ComponentActivity() {

    // Play in-app update: the manager talks to Play, the controller decides which
    // snackbar the tab host shows ("Update available" / "Update ready"). Exposed
    // (internal) so SceneViewDemoApp can hand the controller to RootScreen.
    private lateinit var updateManager: InAppUpdateManager
    internal lateinit var updatePrompt: UpdatePromptController

    /**
     * Latest demo id parsed from a deep-link intent (`sceneview://demo/<id>`
     * or the verified App-Link `https://sceneview.dev/open?demo=<id>`). Updated from both `onCreate` (cold start) and
     * [onNewIntent] (warm start with the activity already in the
     * background). The Compose UI observes this and navigates when it
     * sees a non-null value, then resets it via [consumePendingDemo] so
     * a configuration change doesn't replay the same navigation.
     */
    private val pendingDemoId = MutableStateFlow<String?>(null)
    val pendingDemoIdFlow: StateFlow<String?> get() = pendingDemoId.asStateFlow()

    // Only a queued demo link awaits navigation. Pushes and file deliveries have their own paths.
    private var demoLinkConsumed = true

    /** A retired AR-tab link opens the unified catalogue without opening a camera. */
    private val pendingArCatalogue = MutableStateFlow(false)
    val pendingArCatalogueFlow: StateFlow<Boolean> get() = pendingArCatalogue.asStateFlow()
    fun consumePendingArCatalogue() { pendingArCatalogue.value = false }


    /**
     * A model file another app asked this one to open through `ACTION_VIEW`, or an `ACTION_SEND`
     * from a share sheet (#3482).
     *
     * Staging copies the bytes into the cache off the main thread, so this arrives *after* the
     * first composition; the UI observes it and navigates to the Model Viewer when it lands.
     * Nulled by [consumePendingOpenedModel] once navigated, so a configuration change does not
     * re-open the same file.
     */
    private val pendingOpenedModel = MutableStateFlow<OpenedModel?>(null)
    val pendingOpenedModelFlow: StateFlow<OpenedModel?> get() = pendingOpenedModel.asStateFlow()

    /** Whether the file this activity's intent carries has reached the UI already ([OpenedFileDelivery]). */
    private var openedDelivery = OpenedFileDelivery()

    /** The [OpenedFileDelivery.ticket] of the staging that published [pendingOpenedModel]. */
    private var pendingOpenedTicket = 0

    private var donationPreview by mutableStateOf<PlayDonationState?>(null)
    private var qaSplatWalkHook by mutableStateOf<SplatWalkQaHook?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before super.onCreate: swaps the launch theme (Theme.SceneViewDemo.Starting) for
        // the app theme before the window is built (#3899).
        val splashScreen = installSplashScreen()
        // Take the splash away on the app's first frame instead of letting the system fade
        // it out over the first frames. While the system's starting window is on screen,
        // the status bar follows *its* appearance, so a demo opened from a link showed the
        // light splash's dark icons over its dark stage — for seconds on a slow start —
        // and nothing the app sets on its own window could shorten that.
        //
        // API 33+ only: on 31–32, core-splashscreen re-applies the theme's
        // `windowLightStatusBar` after `remove()`, which would overwrite the light icons
        // DemoScaffold has already set and leave them dark for the rest of the demo. Those
        // releases keep the system fade.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            splashScreen.setOnExitAnimationListener { it.remove() }
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // `--es telemetry_consent granted|denied|ask` (debug builds only): automation passes
        // `denied` so no capture or test run sends anything. Applied
        // before ensureInit, so Firebase never starts on a value about to change.
        // Not on a recreation (theme switch, rotation): the extra would undo the answer given since.
        if (BuildConfig.DEBUG && savedInstanceState == null) {
            Telemetry.applyDebugConsent(this, intent?.getStringExtra("telemetry_consent"))
        }
        // Support SceneView: count the cold start for the interstitial's "never before the
        // third session" rule, and consume any contribution Play confirmed while we were away.
        if (savedInstanceState == null) SupportPrompt.onSessionStart()
        // "Your team ships SceneView?": the Home card waits for the 5th cold start (TeamCardPolicy).
        // `--es team_card_qa reset` (debug builds only) forgets the count first, as on a new install.
        TeamCard.init(this)
        if (BuildConfig.DEBUG && savedInstanceState == null && intent?.getStringExtra("team_card_qa") == "reset") {
            TeamCard.resetForQa()
        }
        if (savedInstanceState == null) TeamCard.onSessionStart()
        configureDonations(intent, showQaPrompt = savedInstanceState == null)
        // Debug builds only: pinches and double taps played from `adb shell am broadcast` (QaGestures).
        QaGestures.install(this)
        // Usage statistics + push (demo app only). A no-op in a build without a Firebase config,
        // and Firebase itself only starts once the consent allows it (telemetry/Telemetry.kt).
        Telemetry.ensureInit(this)
        // After it, so that a crash report can say what the device renders with.
        HomeRenderer.warmUp()
        // `--es push_qa <sample-id>` (debug builds only): posts a "What's new" notification through
        // the same path as a received push (DemoPushNotifier), so the channel, the opt-out checks
        // and the tap into the sample can be seen without sending anything through FCM.
        if (BuildConfig.DEBUG && savedInstanceState == null) {
            intent?.getStringExtra("push_qa")?.let { DemoPushNotifier.postQa(this, sample = it) }
        }
        // Clean up any feedback recording stranded in the cache by a prior run.
        sweepStaleFeedbackMedia(this)
        // Keep the AR tracking lines for the bug report past the log buffer (#4529).
        ArTrackingHistory.start()
        // HD pack: queue the Wi-Fi-only download of the demo's full-resolution models. A no-op
        // once they are on the device or after the user removed them in About. Off the main
        // thread: it reads the bundled manifest and checks the files on disk.
        lifecycleScope.launch(Dispatchers.IO) {
            io.github.sceneview.demo.hdpack.HdPack.schedulePrefetch(this@MainActivity)
        }
        // `--es update_qa available|cancel|fail` (debug builds only) swaps Play for Google's
        // fake update manager, so the real prompt flow can be driven on an emulator — a
        // sideloaded build never sees a real Play update. The fake is process-scoped, like
        // Play: a recreated activity re-attaches to the download it left running.
        val qaUpdate = if (BuildConfig.DEBUG) {
            QaAppUpdateManager.Scenario.fromId(intent?.getStringExtra("update_qa"))
        } else {
            null
        }
        updateManager = if (qaUpdate != null) {
            InAppUpdateManager(this, QaAppUpdateManager.forProcess(this, qaUpdate))
        } else {
            InAppUpdateManager(this)
        }
        updatePrompt = UpdatePromptController(updateManager, SharedPreferencesUpdatePromptStore(this))
        // Register the activity-result launcher for Google's FLEXIBLE consent
        // modal BEFORE the activity reaches STARTED. Cancelling that modal is
        // delivered here (RESULT_CANCELED) — without it a cancel would strand
        // the Update action as a permanent no-op (#1942 review).
        updateManager.registerForResult(this)
        // NavHost restores the stack. Retry only a link interrupted before navigation.
        // Recents can also return the old intent after Back, even without saved state.
        val linkConsumed = savedInstanceState?.getBoolean(KEY_DEMO_LINK_CONSUMED, true) ?: false
        val fromHistory = launchedFromHistory(intent)
        if (!linkConsumed && !fromHistory) {
            routeLaunch(intent)
            applyLaunchExtras(intent)
        } else if (savedInstanceState == null && fromHistory) {
            // Relaunched from Recents after Back in the same process: clear any stale
            // one-shot launch extras instead of re-reading the old intent (#5810).
            applyLaunchExtras(null)
        }
        // "Open with SceneView": a supported model file handed over by another app (#3482).
        // A recreated activity gets the same intent back: a file already handed to the UI is not
        // copied, swept and navigated to a second time; one whose staging the recreation cut
        // short is staged again.
        openedDelivery = OpenedFileDelivery.restore(savedInstanceState)
        if (openedDelivery.consumed) redeliverUnreadScan(intent) else stageOpenedModel(intent)
        configureReplay(intent)
        if (savedInstanceState == null && pendingDemoId.value == null && !launchedFromHistory(intent)) {
            LaunchTiming.beginColdHome(this)
        }
        if (BuildConfig.DEBUG && intent?.getBooleanExtra("qa_splat_walk", false) == true) {
            qaSplatWalkHook = runCatching {
                Class.forName("io.github.sceneview.demo.SplatWalkQaFactory")
                    .getMethod("create", ComponentActivity::class.java)
                    .invoke(null, this) as? SplatWalkQaHook
            }.getOrNull()
        }
        setContent {
            SceneViewDemoTheme {
                // The only writer of the status-bar icon appearance: screens request light
                // icons, this applies the result (#3984).
                ProvideStatusBarIcons {
                    val quality = DemoSettings.qaQuality ?: DemoQuality.Default
                    // Debug AR QA: one replay/fault probe for every ARSceneView of every demo.
                    // Null, so no effect at all, for a normal launch.
                    CompositionLocalProvider(
                        LocalRenderQuality provides quality.renderQuality,
                        LocalAdaptiveSavings provides quality.savings,
                        LocalARSessionProbe provides DemoSettings.arSessionProbe,
                        LocalSupportPreview provides donationPreview,
                        LocalSplatWalkQa provides qaSplatWalkHook,
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            SceneViewDemoApp(activity = this@MainActivity)
                            qaSplatWalkHook?.Overlay()
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // A recreation reads this intent again (opened file, replay), and parseAnswer reads the
        // current URI when the UI handles a spatial-answer link.
        setIntent(intent)
        if (BuildConfig.DEBUG && (donationPreview != null || intent.hasExtra("support_qa"))) {
            configureDonations(intent, showQaPrompt = true)
        }
        // A new intent is a new delivery, the same file opened a second time included.
        openedDelivery.rearm()
        // `--es push_qa` reaches a debug activity already on top here (singleTop), not onCreate.
        if (BuildConfig.DEBUG) intent.getStringExtra("push_qa")?.let { DemoPushNotifier.postQa(this, sample = it) }
        // The demo on screen may take it in place (Ask in AR's next question): no navigation
        // and no reset below, so its AR session and any replay keep running.
        if (DemoSettings.inPlaceIntentHandler?.invoke(intent) == true) {
            demoLinkConsumed = true
            return
        }
        routeLaunch(intent)
        stageOpenedModel(intent)
        applyLaunchExtras(intent)
        configureReplay(intent)
        if (BuildConfig.DEBUG) Telemetry.applyDebugConsent(this, intent.getStringExtra("telemetry_consent"))
    }

    /**
     * Applies one-shot launch extras (`qa_*`, `ar_playback_file`, `camera_distance`) when a
     * launch link is routed or a fresh intent arrives, and clears them when passed `null`.
     * Skipping this on activity recreation prevents stale launch extras from re-applying to
     * whatever demo the user navigated to since (#5810).
     */
    internal fun applyLaunchExtras(intent: Intent?) {
        // QA mode ingress: `--ez qa_mode true` freezes auto-rotation / orbit / animations
        // so screenshot tests get a deterministic frame. Same setting reachable via the
        // long-press gesture on the demo title bar (see DemoScaffold). Off by default.
        // QA-mode tracks the latest intent, not "stickily true forever" — otherwise any
        // app on the device could flip it on once via `--ez qa_mode true` and leave the
        // showcase frozen until process death.
        DemoSettings.qaMode = intent?.getBooleanExtra("qa_mode", false) ?: false
        DemoSettings.qaMotion = BuildConfig.DEBUG && intent?.getBooleanExtra("qa_motion", false) == true
        DemoSettings.qaCleanHomeFrame = resolveQaCleanHomeFrame(
            intent?.getBooleanExtra("qa_clean_home_frame", false) == true,
        )
        DemoSettings.qaQuality =
            if (BuildConfig.DEBUG) DemoQuality.parse(intent?.getStringExtra("quality")) else null
        DemoSettings.qaBackdrop = resolveQaBackdrop(intent)
        // Optional id of a visual state a demo should pin itself to (#3421, #3455). One extra
        // for every demo's vocabulary (Cloud Anchors, Point & Ask). Only honoured by a debug
        // build in QA mode — a forced state makes a demo show something that never happened.
        DemoSettings.qaDemoState = resolveQaDemoState(intent)
        // Optional path to an ARCore playback fixture (.mp4). Confined to the app's own
        // external-files dir so a malicious deep link can't probe arbitrary device paths
        // (`/data/data/...`, photos, configs). The path is consumed once by
        // `ARRecordPlaybackDemo` then nulled.
        DemoSettings.arPendingPlaybackFile = intent?.getStringExtra("ar_playback_file")
            ?.takeIf { isWithinAppFilesDir(it) }
        // Optional camera-to-model distance (zoom level). Maestro has no pinch gesture, so
        // the device-QA flows drive 3D zoom by deep link instead (#1571). Same dual-ingress
        // policy: the `camera_distance` QA extra (any Bundle type — Float from `adb --ef`,
        // String from Maestro launchApp arguments, #2652) wins over the URL query parameter.
        // Both go through the DeepLinkRouter clamp, so a non-finite, unparseable, or
        // out-of-range value is dropped to null (default framing) rather than crashing.
        DemoSettings.cameraDistance = resolveCameraDistance(intent)
    }

    private fun routeLaunch(intent: Intent?) {
        pendingDemoId.value = resolveDemoId(intent)
        handleEntry(intent)
        applyLaunch(intent)
        demoLinkConsumed = pendingDemoId.value == null
    }

    /** A debug launch can show a fixed Play sheet on any install, including after recreation. */
    private fun configureDonations(intent: Intent?, showQaPrompt: Boolean) {
        val qa = if (BuildConfig.DEBUG) intent?.getStringExtra("support_qa") else null
        val preview = supportPreview(qa)
        if (donationPreview != null && preview == null) SupportPrompt.dismiss()
        donationPreview = preview
        (application as DemoApplication).donationMode.liveBilling(preview)?.connect(this)
        if (showQaPrompt && (qa == "prompt" || preview != null)) SupportPrompt.forceShow()
    }

    /**
     * `--ez qa_backdrop true|false` forces the QA camera backdrop on or off (#3308); absent,
     * it follows `qa_mode`. Tracks the latest intent like `qa_mode` does.
     */
    private fun resolveQaBackdrop(intent: Intent?): Boolean? =
        intent?.takeIf { it.hasExtra("qa_backdrop") }?.getBooleanExtra("qa_backdrop", false)

    /**
     * `--es qa_state <id>` pins a demo to one named visual state (#3421, #3455) — the one
     * seam the emulator smoke suite uses to capture states that need hardware or services
     * `emulator-5554` does not have (#2754): Cloud Anchor host / resolve states (a live
     * cloud project and a second device), Point & Ask cards (AICore). Each demo owns its
     * own ids; see [DemoSettings.qaDemoState].
     *
     * Gated on a debug build with `qa_mode` on by [DeepLinkRouter.resolveQaState],
     * deliberately: unlike the camera backdrop, which only changes what is *behind* the
     * scene, this changes what the demo *claims*, so it must never be reachable from an
     * ordinary launch — nor from the store build, where any app can send `qa_mode` (#4555).
     * Reads [DemoSettings.qaMode] rather than the extra again so the gate and the flag it
     * guards cannot disagree. Tracks the latest intent like the other QA extras.
     */
    private fun resolveQaDemoState(intent: Intent?): String? =
        DeepLinkRouter.resolveQaState(DemoSettings.qaMode, intent?.getStringExtra("qa_state"))

    /**
     * Resolves the optional initial tab a consolidated demo should pre-select from an
     * incoming intent (#2315), and settles it together with the pending demo. Mirrors the
     * `demo` / `camera_distance` dual-ingress policy: the `--es tab <v>` QA extra wins over the
     * `?tab=<v>` URL query, and both fall back to the alias that launched the demo
     * (`--es demo shape` → the Shape tab of `custom-geometry`). [DeepLinkRouter.resolveLaunch]
     * owns the precedence + parsing: a tab that left for a demo of its own opens that demo
     * (`animation-physics?tab=1` → `rolling-balls`, #4083), and a tab for a demo without tabs
     * is dropped so it cannot pre-select a tab of the next tabbed demo opened. An absent /
     * unparseable value resolves to `null` so the demo keeps its default first tab.
     */
    private fun applyLaunch(intent: Intent?) {
        if (PushIntent.from(intent) != null) {
            // A tapped push opens through [pendingPushDemo], resolved by [handleEntry]: only its
            // mode is left to settle, and only once (a recreation hands back the same intent).
            DemoSettings.initialTab = pushLaunch?.initialTab
            DemoSettings.openRecordAction = pushLaunch?.openRecord ?: false
            pushLaunch = null
            return
        }
        val rawId = intent?.getStringExtra("demo")
            ?: intent?.data?.let(DeepLinkRouter::extractCandidate)
        if (DeepLinkRouter.isArTabTarget(rawId)) {
            pendingDemoId.value = null
            pendingArCatalogue.value = true
            return
        }
        val tabParam = intent?.getStringExtra(DeepLinkRouter.QUERY_PARAM_TAB)
            ?: DeepLinkRouter.parseTabParam(intent?.data)
        val launch = DeepLinkRouter.resolveLaunch(pendingDemoId.value, rawId, tabParam)
        pendingDemoId.value = launch.demoId
        DemoSettings.initialTab = launch.initialTab
        DemoSettings.openRecordAction = launch.openRecord
        // A removed demo's link lands on the home screen, and says why rather than nothing.
        if (launch.demoId == null) {
            DeepLinkRouter.removedTitle(rawId)?.let { title ->
                android.widget.Toast.makeText(
                    this,
                    getString(R.string.deep_link_removed_demo, title),
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            }
        }
        Telemetry.nextEntryId = launch.demoId?.let { it to (rawId ?: it) }
    }

    /** A valid QA extra takes precedence over the URL. Both use the same allow-list (#958). */
    private fun resolveDemoId(intent: Intent?): String? =
        DeepLinkRouter.validate(intent?.getStringExtra("demo")) ?: DeepLinkRouter.parse(intent?.data)

    // Capture settings outlive the one-shot navigation, including after process death.
    private fun configureReplay(intent: Intent?) {
        // Recents can supply a stale capture URI even when there is no demo to restore.
        val capture = !launchedFromHistory(intent) && resolveMeshyCapture(intent)
        DemoSettings.meshyCapture = capture
        DemoSettings.meshyCaptureBand = if (capture) DeepLinkRouter.parseCaptureFrame(intent?.data) else null
        DemoSettings.arReplayProbe = resolveArReplayProbe(intent, capture)
        DemoSettings.arSessionProbe = QaARSessionProbe.resolve(intent, DemoSettings.arReplayProbe)
    }

    private fun resolveMeshyCapture(intent: Intent?): Boolean {
        if (intent == null || resolveDemoId(intent) != "meshy-voyage") return false
        @Suppress("DEPRECATION")
        val extra = intent.extras?.get(DeepLinkRouter.QUERY_PARAM_CAPTURE)
        return DeepLinkRouter.captureRequested(extra) || DeepLinkRouter.parseCapture(intent.data)
    }

    /**
     * Resolves the optional camera-to-model distance (zoom level) from an incoming intent.
     *
     * Two ingress channels, mirroring the `demo` extra's dual-channel policy:
     *  1. The `camera_distance` intent extra — used by the Maestro device-QA flows and
     *     `adb shell am`. Takes precedence. The extra's Bundle type depends on the
     *     sender — `adb --ef` delivers a `Float`, but Maestro's `launchApp` delivers
     *     env-interpolated values as `String` extras (and could deliver a bare YAML
     *     number as `Integer`/`Double`) — so the raw value is read type-agnostically and
     *     coerced by [DeepLinkRouter.coerceCameraDistanceExtra]. Reading only
     *     `getFloatExtra` here silently ignored Maestro's zoom parameter (#2652).
     *  2. `?cameraDistance=<f>` query parameter on a `sceneview://demo/<id>` URL deep link.
     *
     * Both are clamped by [DeepLinkRouter.coerceCameraDistanceExtra] /
     * [DeepLinkRouter.parseCameraDistance] to a finite, in-range value; anything absent,
     * unparseable, of an unsupported type, or out of range resolves to `null` so the
     * launched demo keeps its own auto-fit framing and never crashes.
     */
    private fun resolveCameraDistance(intent: Intent?): Float? {
        if (intent == null) return null
        // Bundle.get is deprecated in favour of the typed getters, but "which type did
        // the sender use?" is exactly the unknown being resolved here — the typed
        // getters would each silently drop the other senders' encodings.
        @Suppress("DEPRECATION")
        val fromExtra = DeepLinkRouter.coerceCameraDistanceExtra(
            intent.extras?.get("camera_distance"),
        )
        return fromExtra ?: DeepLinkRouter.parseCameraDistance(intent.data)
    }

    /**
     * Copies a model handed over by another app into the cache, then publishes it for the UI.
     *
     * Off the main thread, because the file is read and rewritten byte for byte and a shared print
     * can be tens of megabytes — doing it in `onCreate` would drop frames before the first one is
     * ever drawn. The intent is inspected synchronously (cheap, and the read grant is live now);
     * only the copy is deferred. An intent that carries no model, or a file that turns out not to
     * be one, leaves the app on its normal start destination.
     */
    private fun stageOpenedModel(intent: Intent?) {
        val uri = OpenedModelIntent.modelUri(intent) ?: return
        val mimeType = intent?.type
        // Consumed only once the file is with the UI, or known not to be one: an activity
        // recreated while the copy is still running stages it again instead of losing it.
        val ticket = openedDelivery.ticket
        lifecycleScope.launch {
            // A SceneView scan file (`.svscan`) or a Rerun recording (`.rrd`) is a session, not a
            // model: the Rerun demo opens it, keeps it under "Your sessions" and replays it.
            val isScan = withContext(Dispatchers.IO) {
                RerunInbox.accepts(this@MainActivity, uri)
            }
            if (isScan) {
                deliverScan(uri)
                openedDelivery.consume(ticket)
                return@launch
            }
            val staged = withContext(Dispatchers.IO) {
                OpenedModelIntent.stage(this@MainActivity, uri, mimeType)
            }
            // A newer intent overtook this copy: the file opened last is the one to show.
            if (!openedDelivery.isCurrent(ticket)) {
                withContext(Dispatchers.IO) { staged?.file()?.delete() }
                return@launch
            }
            val opened = withContext(Dispatchers.IO) {
                staged?.let { OpenedModelIntent.publish(this@MainActivity, it) }
            }
            if (opened == null) {
                // Silence would read as "the app is broken": the user tapped a file and landed on
                // the demo list with no explanation. Say what did not happen, once.
                android.widget.Toast.makeText(
                    this@MainActivity,
                    getString(R.string.open_model_failed),
                    android.widget.Toast.LENGTH_LONG
                ).show()
                openedDelivery.consume(ticket)
                return@launch
            }
            withContext(Dispatchers.IO) {
                OpenedModelIntent.sweep(this@MainActivity, opened.file())
            }
            DemoSettings.openedModelSizeMeters = null
            pendingOpenedTicket = ticket
            pendingOpenedModel.value = opened
        }
    }

    /**
     * A scan file posted to the 3D Scan of the activity this one replaces, and not read yet: the
     * inbox hands a file to one activity only, so it is posted again, to this one. Nothing is
     * read or copied here.
     */
    private fun redeliverUnreadScan(intent: Intent?) {
        val uri = OpenedModelIntent.modelUri(intent) ?: return
        if (DemoSettings.rerunInbox?.uri != uri) return
        deliverScan(uri)
    }

    private fun deliverScan(uri: Uri) {
        RerunInbox.post(this, uri) {
            pendingDemoId.value = DeepLinkRouter.validate(RerunInbox.DEMO_ID)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_DEMO_LINK_CONSUMED, demoLinkConsumed)
        openedDelivery.save(outState)
    }

    private fun launchedFromHistory(intent: Intent?): Boolean =
        intent != null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0

    /**
     * Where this launch came from, for `sample_open.source`, and a tapped push:
     * `push_opened` is logged, the pushed sample opens, and a sample id this build does not
     * know (an older install, a typo in a campaign) lands on Home instead of nowhere.
     */
    private fun handleEntry(intent: Intent?) {
        val tap = PushIntent.from(intent)
        if (tap == null) {
            if (pendingDemoId.value != null) Telemetry.nextOpenSource = OpenSource.DeepLink
            return
        }
        val sample = DeepLinkRouter.validate(tap.sample)
        Telemetry.analytics.log(
            AnalyticsEvent.PushOpened(campaign = tap.campaign ?: "none", sampleId = sample ?: tap.sample ?: "none"),
        )
        pendingDemoId.value = null
        if (sample != null) {
            // A retired id opens the mode that holds its content, exactly as its deep link does
            // (`double-pendulum` → Rolling Balls on Pendulum). [applyLaunch] hands the tab over.
            val launch = DeepLinkRouter.resolveLaunch(sample, tap.sample, tabParam = null)
            pushLaunch = launch
            Telemetry.nextOpenSource = OpenSource.Push
            Telemetry.nextEntryId = launch.demoId?.let { it to (tap.sample ?: it) }
            pendingPushDemo.value = launch.demoId
        } else {
            pendingHome.value = true
        }
    }

    /**
     * A sample opened from a push. Kept apart from [pendingDemoId], which on a cold start
     * becomes the NavHost's start destination (back would leave the app): a push opens the
     * sample on top of Home, so back lands on Home.
     */
    private val pendingPushDemo = MutableStateFlow<String?>(null)

    /** The launch [handleEntry] resolved for a tapped push, until [applyLaunch] settles it. */
    private var pushLaunch: DeepLinkRouter.Launch? = null
    val pendingPushDemoFlow: StateFlow<String?> get() = pendingPushDemo.asStateFlow()

    fun consumePendingPushDemo() {
        pendingPushDemo.value = null
    }

    /** Set by a push whose sample is unknown: the UI returns to Home, then clears it. */
    private val pendingHome = MutableStateFlow(false)
    val pendingHomeFlow: StateFlow<Boolean> get() = pendingHome.asStateFlow()

    fun consumePendingHome() {
        pendingHome.value = false
    }

    fun consumePendingOpenedModel() {
        pendingOpenedModel.value = null
        openedDelivery.consume(pendingOpenedTicket)
    }

    fun consumePendingDemo() {
        demoLinkConsumed = true
        pendingDemoId.value = null
    }

    /**
     * The debug replay probe for a recording in this app's external files, or a staged
     * private recording during a Meshy capture.
     * `--ez ar_qa_hide_models true` hides every model: the deliberate failure that proves the
     * harness's coverage check fails when nothing is drawn.
     */
    private fun resolveArReplayProbe(intent: Intent?, capture: Boolean): ARReplayProbe? {
        if (!BuildConfig.DEBUG || intent == null) return null
        val path = intent.getStringExtra("ar_playback_file") ?: return null
        val file = when {
            isWithinAppFilesDir(path) -> File(path).takeIf { it.isFile }
            capture -> resolveMeshyReplayRecording(File(path), filesDir)
            else -> null
        }
        if (file == null) {
            if (capture) Log.w("MeshyVoyage", "Replay recording unavailable, using the live camera")
            return null
        }
        return ARReplayProbe(file, hideModels = intent.getBooleanExtra("ar_qa_hide_models", false))
    }

    /** Confines files selected by an intent to this app's external-files directory. */
    private fun isWithinAppFilesDir(path: String): Boolean = runCatching {
        val base = getExternalFilesDir(null)?.canonicalPath ?: return false
        File(path).canonicalPath.startsWith(base + File.separator)
    }.getOrDefault(false)

    override fun onResume() {
        super.onResume()
        // A notification permission granted in system settings makes an opted-in push
        // possible now; a disable that failed offline is retried. Both idempotent.
        Telemetry.syncPush(this)
        Telemetry.refreshUserProperties(this)
        // ONE call: it picks up a download a previous foreground left running or
        // finished, and asks Play for a newer release. Called from onResume (not
        // onCreate) so a backgrounded-then-resumed app re-checks. It never pops the
        // Google consent modal; only the snackbar's Update action does (#1941).
        // A separate stalled-download check used to run first and hold the
        // manager's re-entrancy guard, so this call always returned early and no
        // user ever saw the prompt.
        //
        // Posted behind the next frame, not run inline (#3939): the Play round-trip
        // already runs off the main thread, and starting it only once that frame is
        // drawn keeps its binder traffic off the cold-start path as well. The prompt
        // is a snackbar that appears seconds later anyway.
        Choreographer.getInstance().postFrameCallback {
            window.decorView.post {
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    updateManager.checkForUpdate()
                }
            }
        }
    }

    override fun onDestroy() {
        LaunchTiming.onActivityDestroyed(this)
        super.onDestroy()
        updateManager.destroy()
    }
}

/** Debug Meshy captures also accept MP4 fixtures staged by run-as in private app storage. */
internal fun resolveMeshyReplayRecording(file: File, filesDir: File): File? = runCatching {
    val recordings = filesDir.canonicalFile.resolve("ar-recordings")
    file.canonicalFile.takeIf {
        it.parentFile == recordings && it.extension.equals("mp4", ignoreCase = true) && it.isFile
    }
}.getOrNull()

/**
 * Whether the file an activity's intent carries — "Open with SceneView", a model or a scan — has
 * been handed to the UI. A recreated activity is given the same intent again, and staging it a
 * second time copied the file again, swept the cache, forgot the size measured for AR and
 * navigated back to the viewer over whatever was on screen.
 *
 * [consumed] travels in the activity's saved state. It is set when the hand-over is complete,
 * not when it starts, so a staging cut short by the recreation runs again; and [rearm] makes a
 * real `onNewIntent` a new delivery, the same file opened a second time included.
 */
internal class OpenedFileDelivery(consumed: Boolean = false) {
    var consumed: Boolean = consumed
        private set

    /** Names the delivery in force: a staging keeps the one it started under. */
    var ticket: Int = 0
        private set

    /** A new intent arrived: its file has not been handed over, whatever the last one's was. */
    fun rearm() {
        ticket++
        consumed = false
    }

    /** Whether the staging started under [ticket] is still the one to show: no newer intent came. */
    fun isCurrent(ticket: Int): Boolean = ticket == this.ticket

    /**
     * The staging started under [ticket] handed its file over (or found none to hand). A staging
     * a newer intent has overtaken changes nothing: that intent's file is still on its way.
     */
    fun consume(ticket: Int) {
        if (isCurrent(ticket)) consumed = true
    }

    fun save(outState: Bundle) {
        outState.putBoolean(KEY_CONSUMED, consumed)
    }

    companion object {
        private const val KEY_CONSUMED = "opened_file_delivery_consumed"

        /** The delivery as [savedInstanceState] left it; not consumed on a first creation. */
        fun restore(savedInstanceState: Bundle?): OpenedFileDelivery =
            OpenedFileDelivery(consumed = savedInstanceState?.getBoolean(KEY_CONSUMED, false) == true)
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SceneViewDemoApp(activity: MainActivity? = null) {
    val navController = rememberNavController()
    val sponsorsFeed = rememberSponsorsFeed()
    val homeSceneState = remember { HomeModelViewerState() }
    // One read, at the root, of "is this device/session allowed to animate" — the
    // system animator scale, QA mode and inspection mode all answer it. Everything
    // below reads `LocalMotionEnabled` instead of asking again.
    val motionEnabled = rememberMotionEnabled()
    val requestedRoute = DemoSettings.requestedRoute
    LaunchedEffect(requestedRoute) {
        requestedRoute?.let {
            DemoSettings.requestedRoute = null
            navController.navigate(it)
        }
    }

    // Watch for deep-link intents. On a non-null id we either navigate
    // directly (the demo list is the start destination, so navigate adds
    // the demo screen on top — back returns to the list) and immediately
    // consume the pending id so a config change doesn't replay it.
    val pendingId by (activity?.pendingDemoIdFlow?.collectAsState()
        ?: remember { MutableStateFlow<String?>(null) }.collectAsState())
    val pendingArCatalogue by (activity?.pendingArCatalogueFlow?.collectAsState()
        ?: remember { MutableStateFlow(false) }.collectAsState())
    LaunchedEffect(pendingArCatalogue) {
        if (pendingArCatalogue && !navController.popBackStack("list", inclusive = false)) {
            navController.navigate("list") { launchSingleTop = true }
        }
    }
    // Staging is async. Gaussian captures need the splat renderer, including INRIA PLYs
    // whose extension alone would have sent them to the mesh viewer.
    val openedModel by (activity?.pendingOpenedModelFlow?.collectAsState()
        ?: remember { MutableStateFlow<OpenedModel?>(null) }.collectAsState())
    LaunchedEffect(openedModel) {
        val opened = openedModel ?: return@LaunchedEffect
        DemoSettings.openedModel = opened
        val id = opened.demoId
        Telemetry.nextEntryId = id to id
        navController.navigateToOpenedModel(opened)
        activity?.consumePendingOpenedModel()
    }

    // A push naming a sample this build does not know lands on Home, from any screen.
    val pendingHome by (activity?.pendingHomeFlow?.collectAsState()
        ?: remember { MutableStateFlow(false) }.collectAsState())
    LaunchedEffect(pendingHome) {
        if (!pendingHome) return@LaunchedEffect
        if (!navController.popBackStack("list", inclusive = false)) {
            navController.navigate("list") { popUpTo(navController.graph.id) { inclusive = true } }
        }
        activity?.consumePendingHome()
    }

    // A tapped push: the sample opens over Home (whatever was on screen), so back shows Home.
    // When Home is not on the stack (the app was cold-started on a sample by a deep link),
    // it is put back first: popUpTo("list") alone would be a no-op and back would leave the app.
    val pushDemo by (activity?.pendingPushDemoFlow?.collectAsState()
        ?: remember { MutableStateFlow<String?>(null) }.collectAsState())
    LaunchedEffect(pushDemo) {
        val id = pushDemo ?: return@LaunchedEffect
        val hasHome = runCatching { navController.getBackStackEntry("list") }.isSuccess
        if (!hasHome) {
            navController.navigate("list") { popUpTo(navController.graph.id) { inclusive = true } }
        }
        navController.navigate("demo/$id")
        activity?.consumePendingPushDemo()
    }

    // Sample the launch once. A later link or a tap in Samples must keep its usual transition.
    var cosmosReturn by rememberSaveable { mutableStateOf(ColdCosmosReturn.start(pendingId)) }
    if (cosmosReturn != ColdCosmosReturn.Finished) {
        DisposableEffect(navController) {
            // Registration replays the current destination synchronously. A restored Cosmos
            // already owns the background, but a subsequent link to Cosmos replaces it.
            var registering = true
            val listener = NavController.OnDestinationChangedListener { _, destination, arguments ->
                if (!registering || cosmosReturn == ColdCosmosReturn.AwaitingLink) {
                    cosmosReturn = cosmosReturn.destinationChanged(destination.route == "list", arguments?.getString("id"))
                }
            }
            navController.addOnDestinationChangedListener(listener)
            registering = false
            onDispose { navController.removeOnDestinationChangedListener(listener) }
        }
    }
    PendingDemoNavigation(navController, pendingId, DeepLinkRouter.parseAnswer(activity?.intent?.data)) { activity?.consumePendingDemo() }

    // The NavHost and the bug-report sheet share one Box. The Play update
    // snackbar is RootScreen's own — its Scaffold places it above the bottom
    // navigation — so it never lands on a demo's dock or AR controls.
    CompositionLocalProvider(LocalMotionEnabled provides motionEnabled) {
    // Both destinations reach zero alpha at the fade-through boundary. Keep Cosmos's
    // ground outside both animated layers until Home is on screen.
    val backdrop = if (cosmosReturn.keepBackground) Modifier.background(SceneViewTokens.Stage.background) else Modifier
    Box(modifier = Modifier.fillMaxSize().then(backdrop).testTag("cosmos-return-$cosmosReturn")) {
        // The layout every shared element of a navigation is measured in: a Home card
        // growing into its demo's screen (container transform, `motion-container`), and
        // shrinking back into it on Back. Its scope reaches the destinations through
        // `LocalSharedTransitionScope`, each destination adding its own
        // `LocalNavAnimatedScope`.
        SharedTransitionLayout {
        CompositionLocalProvider(LocalSharedTransitionScope provides this) {
        NavHost(
            navController = navController,
            startDestination = "list",
            // Material shared-axis X (#3406): both screens move a short distance in the
            // same direction while they cross-fade, on `duration-medium` /
            // `ease-expressive` from DESIGN.md. The full-window slide this replaced was
            // an iOS-style push — the incoming screen travelled a whole viewport on
            // Compose's default spring, which on a demo that then has to load a model
            // read as two separate waits stacked on each other.
            //
            // A demo opened from its Home card is a container transform instead: Home
            // holds still under the card, the card's shared bounds do the moving, and the
            // pop transitions are the same pair reversed — those are what the predictive
            // back gesture seeks (`enableOnBackInvokedCallback`), so the preview under the
            // finger is the screen shrinking back into its card, not a slide.
            enterTransition = {
                if (isCosmosNavigation()) {
                    fadeIn(cosmosEnterMotion(motionEnabled))
                } else if (isContainerTransform()) {
                    EnterTransition.None
                } else {
                    slideInHorizontally(navMotion(motionEnabled)) { it / NAV_SLIDE_FRACTION } +
                        fadeIn(navMotion(motionEnabled)) +
                        scaleIn(navMotion(motionEnabled), initialScale = NAV_SCALE)
                }
            },
            exitTransition = {
                if (isCosmosNavigation()) {
                    fadeOut(cosmosExitMotion(motionEnabled))
                } else if (isContainerTransform()) {
                    ExitTransition.KeepUntilTransitionsFinished
                } else {
                    slideOutHorizontally(navMotion(motionEnabled)) { -it / NAV_SLIDE_FRACTION } +
                        fadeOut(navMotion(motionEnabled)) +
                        scaleOut(navMotion(motionEnabled), targetScale = NAV_SCALE)
                }
            },
            popEnterTransition = {
                if (isCosmosNavigation()) {
                    fadeIn(cosmosEnterMotion(motionEnabled))
                } else if (isContainerTransform()) {
                    EnterTransition.None
                } else {
                    slideInHorizontally(navMotion(motionEnabled)) { -it / NAV_SLIDE_FRACTION } +
                        fadeIn(navMotion(motionEnabled)) +
                        scaleIn(navMotion(motionEnabled), initialScale = NAV_SCALE)
                }
            },
            popExitTransition = {
                if (isCosmosNavigation()) {
                    fadeOut(cosmosExitMotion(motionEnabled))
                } else if (isContainerTransform()) {
                    ExitTransition.KeepUntilTransitionsFinished
                } else {
                    slideOutHorizontally(navMotion(motionEnabled)) { it / NAV_SLIDE_FRACTION } +
                        fadeOut(navMotion(motionEnabled)) +
                        scaleOut(navMotion(motionEnabled), targetScale = NAV_SCALE)
                }
            }
        ) {
            composable("list") {
                // Three-tab root (Home / Samples / About). Demo deep links
                // (`adb am start ... --es demo <id>`) never land here — they
                // navigate straight to "demo/<id>" (see the pending-demo
                // handling above). The Play update snackbar lives in RootScreen's
                // Scaffold, above the bottom navigation, on every tab.
                // Home settled again: the card that grew into a demo has shrunk back
                // into place, so the next demo — from wherever it is opened — starts
                // from the plain shared axis unless its own card arms the morph.
                val settled = transition.currentState == EnterExitState.Visible &&
                    transition.targetState == EnterExitState.Visible
                LaunchedEffect(settled) {
                    if (settled) DemoContainerTransform.armedId = null
                }
                CompositionLocalProvider(LocalNavAnimatedScope provides this) {
                    CosmosHomeTransition(
                        phase = cosmosReturn,
                        targetVisible = transition.targetState == EnterExitState.Visible,
                        settled = settled,
                        onHomeReady = { cosmosReturn = cosmosReturn.homeReady() },
                    ) { sceneActive ->
                        RootScreen(
                            arCatalogueRequested = pendingArCatalogue,
                            onArCatalogueConsumed = { activity?.consumePendingArCatalogue() },
                            sponsorsFeed = sponsorsFeed,
                            homeSceneState = homeSceneState,
                            sceneActive = sceneActive,
                            onDemoClick = { id ->
                                Telemetry.nextEntryId = id to id
                                navController.navigate("demo/$id")
                            },
                            onSponsorsClick = { navController.navigate("sponsors") { launchSingleTop = true } },
                            updatePrompt = activity?.updatePrompt,
                        )
                    }
                }
            }
            composable("sponsors") { entry ->
                SponsorsScreen(
                    feed = sponsorsFeed,
                    onBack = {
                        if (navController.currentBackStackEntry == entry) navController.popBackStack()
                    },
                )
            }
            composable(
                route = "demo/{id}?model={model}&answer={answer}",
                arguments = listOf(
                    navArgument("id") { type = NavType.StringType },
                    navArgument("model") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("answer") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) { backStackEntry ->
                val routeId = backStackEntry.arguments?.getString("id") ?: return@composable
                val id = DeepLinkRouter.MATERIALS_REDIRECTS[routeId] ?: routeId
                if (id == "cosmos" && cosmosReturn == ColdCosmosReturn.Opening &&
                    transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible
                ) {
                    SideEffect { cosmosReturn = cosmosReturn.cosmosSettled() }
                }
                DemoSettings.requestedModel = backStackEntry.arguments?.getString("model")
                DemoSettings.requestedAnswer = if (id == "spatial-answer") backStackEntry.arguments?.getString("answer") else null
                val onBack: () -> Unit = { navController.popBackStack() }
                CompositionLocalProvider(LocalNavAnimatedScope provides this) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .demoContainerTransform(demoId = id, role = ContainerRole.Screen)
                            .then(if (id == "cosmos") Modifier.background(SceneViewTokens.Stage.background) else Modifier),
                    ) {
                        SampleTelemetry(sampleId = id) {
                            DemoRouter(id = id, onBack = onBack)
                        }
                    }
                }
            }
            // Note: the legacy `composable("about") { AboutScreen(...) }` route was
            // removed (alongside `AboutScreen.kt`) because RootScreen's bottom-tab
            // `RootTab.About → AboutTabContent()` is the only About surface — no
            // caller ever navigated to "about". Deletion verified via grep:
            // 0 `navigate("about")` calls anywhere. The @Ignore'd ScreenshotTest
            // for AboutScreen stays disabled per its own comment.
        }
        }
        }

        // Bug-report entry points (#1930, rebuilt permission-free in #2188's
        // successor):
        //  - the tab host ("list" — RootScreen, every tab) gets the
        //    extended FAB rendered below;
        //  - every demo screen gets a top-app-bar feedback action in
        //    DemoScaffold, which raises FeedbackOpenRequest (observed here).
        // A demo screen places its own controls in every corner (movement
        // pads, AR action buttons, the Tune FAB), so a floating FAB there
        // would collide — the top-bar action is the right slot.
        val context = LocalContext.current
        val currentEntry by navController.currentBackStackEntryAsState()
        val onListScreen = currentEntry?.destination?.route == "list"

        PushPromptHost(
            navController = navController,
            onHome = onListScreen,
            isCatalogueRedirectPending = {
                activity?.pendingArCatalogueFlow?.value == true ||
                    activity?.pendingHomeFlow?.value == true
            },
        )

        // The pending report (metadata + logcat + screenshot), captured the
        // moment the user asks to report — BEFORE the sheet is composed, so
        // the sheet itself is never in the screenshot. Not rememberSaveable:
        // a Bitmap can't ride a config change; the sheet simply closes, and
        // re-opening re-captures in <100 ms.
        var bugReport by remember { mutableStateOf<PendingBugReport?>(null) }
        val reportScope = rememberCoroutineScope()

        fun openBugReport() {
            if (bugReport != null) return
            // Capture the current screen NOW (the sheet host is the only place
            // that can see the NavController), so the report names where the
            // bug is (#1934, #3390).
            //
            // The demo id is read straight off the arguments rather than by
            // comparing the route to a literal: the literal was "demo/{id}"
            // while the declared route had grown a "?model={model}" argument,
            // so the id silently came back null and every report shipped
            // without a screen (#3390). Only the demo destination declares an
            // `id`, so this is null on the tab host by construction.
            val entry = currentEntry
            val screen = ReportScreen(
                demoId = entry?.arguments?.getString("id"),
                rootScreen = CurrentRootScreen.label,
                route = entry?.destination?.route,
            )
            reportScope.launch {
                val screenshot = activity?.let { captureBugReportScreenshot(it) }
                // Two `logcat` runs, each waited for: not on the main thread.
                val info = withContext(Dispatchers.IO) { captureBugReportInfo(context, screen) }
                bugReport = PendingBugReport(info = info, screenshot = screenshot)
            }
        }

        // A demo screen's top-app-bar feedback action raises this flag — open
        // the shared sheet and consume the request (#1930).
        val feedbackRequested by FeedbackOpenRequest.requested.collectAsState()
        LaunchedEffect(feedbackRequested) {
            if (feedbackRequested) {
                FeedbackOpenRequest.consume()
                openBugReport()
            }
        }

        bugReport?.let { report ->
            BugReportSheet(
                report = report,
                // The screenshot PNG is deliberately NOT deleted here: a share
                // target (e.g. Gmail) may read the FileProvider URI lazily,
                // after the sheet is gone. The app-start sweep
                // (sweepStaleFeedbackMedia) reclaims the few-hundred-KB file
                // on the next launch instead.
                // No "sent" confirmation on return to the app (#3398): the
                // hand-off itself is the acknowledgement — the browser opens
                // on the pre-filled GitHub issue, or the system share sheet
                // takes over. The snackbar that used to greet the user back
                // (#3263, positioned in #3325) was redundant with it, and
                // could not be truthful anyway — with no GitHub API call on
                // device, "sent" only ever meant "intent launched".
                onDismiss = { bugReport = null },
            )
        }
    }
    }
}

@Composable
internal fun CosmosHomeTransition(
    phase: ColdCosmosReturn,
    targetVisible: Boolean,
    settled: Boolean,
    onHomeReady: () -> Unit,
    content: @Composable (sceneActive: Boolean) -> Unit,
) {
    val returning = phase == ColdCosmosReturn.Returning
    // Only a predictive preview enters Home while Cosmos is still on top. Preserve its
    // viewer across commit. Home reused from an interrupted opening needs the poster too.
    val preview = remember { phase == ColdCosmosReturn.OnCosmos }
    val waitForPoster = returning && !preview
    var posterDrawn by remember { mutableStateOf(false) }
    CompositionLocalProvider(
        LocalHomePosterDrawn provides if (waitForPoster) ({ posterDrawn = true }) else null,
    ) {
        content(targetVisible && !waitForPoster)
    }
    if (returning && settled) {
        if (preview || posterDrawn) {
            SideEffect(onHomeReady)
        } else {
            // A cached layer may never redraw the poster. Once Home has committed at
            // full opacity, its next frame can safely hand over to the live viewer.
            LaunchedEffect(Unit) {
                withFrameNanos { }
                onHomeReady()
            }
        }
    }
}

/** Publishing a new file removes the cached file used by both the old viewer and its AR screen. */
internal fun NavHostController.navigateToOpenedModel(opened: OpenedModel) {
    navigate("demo/${opened.demoId}") { popUpTo("list") }
}

/**
 * Opens a deep-linked demo directly above Home, so leaving it disposes all destination-scoped
 * work. A link that arrives while another demo is open replaces that demo (#4502): Back
 * returns to Home, exactly as after a cold start by the same link, never to the demo the link
 * interrupted. A link to the demo already open replaces it too, so its `?tab=` is read again.
 */
@Composable
internal fun PendingDemoNavigation(
    navController: NavHostController,
    pendingId: String?,
    answer: String? = null,
    onConsumed: () -> Unit,
) {
    LaunchedEffect(pendingId, answer) {
        val id = pendingId ?: return@LaunchedEffect
        val query = if (id == "spatial-answer" && answer != null) "?answer=${android.net.Uri.encode(answer)}" else ""
        navController.navigate("demo/$id$query") { popUpTo("list") }
        onConsumed()
    }
}

/**
 * Routes a demo [id] to the corresponding composable.
 *
 * Both ingress channels ([MainActivity.onCreate] deep-links and the `--es demo`
 * QA extra) validate against [ALL_DEMOS] via [DeepLinkRouter] before an id ever
 * reaches here — so a missing branch is unreachable in a correct build. The
 * fallback to [PlaceholderDemo] is kept as a registry/router drift guard: a
 * debug build crashes loudly if [ALL_DEMOS] ships an id that has no matching
 * fragment, while a release build degrades gracefully rather than crashing a
 * shipped app.
 *
 * The actual routing table is generated by the
 * `samples/android-demo/scripts/collate-demos.sh` collator from the per-demo
 * fragments under `io.github.sceneview.demo.fragments` (#1797). Adding a demo
 * does NOT require touching this file.
 */
@Composable
fun DemoRouter(id: String, onBack: () -> Unit) {
    val entry = ALL_DEMOS.find { it.id == id }
    if (entry?.opensCameraOnEntry == true) {
        ArDemoPermissionGate(
            title = stringResource(entry.titleRes),
            onBack = onBack,
        ) {
            RoutedDemo(id = id, onBack = onBack)
        }
        return
    }
    RoutedDemo(id = id, onBack = onBack)
}

@Composable
private fun RoutedDemo(id: String, onBack: () -> Unit) {
    val matched = GeneratedDemos.Screen(id = id, onBack = onBack)
    if (!matched) {
        check(!BuildConfig.DEBUG) {
            "DemoRouter has no fragment for demo id '$id'. Every ALL_DEMOS entry " +
                "must be backed by a *Fragment.kt under io.github.sceneview.demo.fragments — " +
                "add one and run samples/android-demo/scripts/collate-demos.sh."
        }
        PlaceholderDemo(id = id, onBack = onBack)
    }
}

/**
 * Fraction of the viewport a screen travels during a navigation transition — a
 * sixth, the short shared-axis distance, not the full-window push (#3406).
 */
/**
 * Scale the outgoing / incoming screen starts and ends at. A sixth of a viewport of
 * travel says "sideways"; two per cent of scale says "and towards you" — together
 * they are the depth cue a flat cross-fade lacks, small enough that nothing on
 * either screen is ever legibly the wrong size.
 */
private const val NAV_SCALE = 0.98f

/**
 * Whether this navigation is the Home card <-> demo container transform: Home and the demo
 * its armed card opens, in either direction ([DemoContainerTransform]). If the armed card
 * is no longer composed when Back lands on Home (the list was filtered in the meantime),
 * the shared bounds have no target: the demo fades out over a still Home, without the
 * slide.
 */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.isContainerTransform(): Boolean {
    val armed = DemoContainerTransform.armedId ?: return false
    val from = initialState.destination.route
    val to = targetState.destination.route
    val demo = when {
        from == "list" && to?.startsWith("demo/") == true -> targetState
        to == "list" && from?.startsWith("demo/") == true -> initialState
        else -> return false
    }
    return demo.arguments?.getString("id") == armed
}

/** Cosmos's surface cannot take part in the card overlay: leave Samples before showing it. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.isCosmosNavigation(): Boolean =
    (initialState.destination.route == "list" && targetState.arguments?.getString("id") == "cosmos") ||
        (targetState.destination.route == "list" && initialState.arguments?.getString("id") == "cosmos")

internal fun cosmosEnterMotion(enabled: Boolean): androidx.compose.animation.core.FiniteAnimationSpec<Float> =
    if (enabled) androidx.compose.animation.core.tween(
        durationMillis = SceneViewTokens.Duration.shortMillis,
        delayMillis = SceneViewTokens.Motion.fadeThroughOutMillis,
        easing = SceneViewTokens.Ease.expressive,
    ) else androidx.compose.animation.core.snap()

internal fun cosmosExitMotion(enabled: Boolean): androidx.compose.animation.core.FiniteAnimationSpec<Float> =
    if (enabled) androidx.compose.animation.core.tween(
        durationMillis = SceneViewTokens.Motion.fadeThroughOutMillis,
        easing = SceneViewTokens.Ease.expressive,
    ) else androidx.compose.animation.core.snap()

private const val NAV_SLIDE_FRACTION = 6

/** The one spec every navigation slide and fade shares: `duration-medium`, `ease-expressive`. */
private fun <T> navMotion(
    enabled: Boolean,
): androidx.compose.animation.core.FiniteAnimationSpec<T> = if (enabled) {
    androidx.compose.animation.core.tween(
        durationMillis = SceneViewTokens.Duration.mediumMillis,
        easing = SceneViewTokens.Ease.expressive,
    )
} else {
    // "Remove animations" / animator scale 0 / QA mode: the screen change still
    // happens, it just arrives on the first frame. See `theme/Motion.kt`.
    androidx.compose.animation.core.snap()
}

@Composable
fun PlaceholderDemo(id: String, onBack: () -> Unit) {
    val entry = ALL_DEMOS.find { it.id == id }
    DemoScaffold(
        title = entry?.titleRes?.let { stringResource(it) } ?: id,
        onBack = onBack
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.demo_coming_soon),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
