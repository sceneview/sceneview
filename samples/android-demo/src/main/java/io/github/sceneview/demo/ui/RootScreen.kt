@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.sceneview.demo.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.PredictiveBackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled._3dRotation
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.filled.ViewInAr
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.rememberListedDemos
import io.github.sceneview.demo.BuildConfig
import io.github.sceneview.demo.DemoSettings
import io.github.sceneview.demo.cleanHomeFrameOverlay
import io.github.sceneview.demo.resolveQaCleanHomeFrame
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.R
import io.github.sceneview.demo.hdpack.HdPackSettingsRow
import io.github.sceneview.demo.hdpack.rememberHdPackStore
import io.github.sceneview.demo.feedback.CurrentRootScreen
import io.github.sceneview.demo.sponsors.SponsorsFeed
import io.github.sceneview.demo.sponsors.shouldShowSponsorsEntry
import io.github.sceneview.demo.support.AutomaticSupportPrompt
import io.github.sceneview.demo.support.SupportPrompt
import io.github.sceneview.demo.support.SupportSheet
import io.github.sceneview.demo.support.SupportSheetMode
import kotlinx.coroutines.flow.StateFlow
import io.github.sceneview.demo.telemetry.AnalyticsEvent
import io.github.sceneview.demo.telemetry.NotificationsSettingsRow
import io.github.sceneview.demo.telemetry.OpenSource
import io.github.sceneview.demo.telemetry.SCREEN_CLASS_TAB
import io.github.sceneview.demo.telemetry.SCREEN_CLASS_SAMPLE
import io.github.sceneview.demo.telemetry.SearchSurface
import io.github.sceneview.demo.telemetry.SessionAsks
import io.github.sceneview.demo.telemetry.TeamCardSurface
import io.github.sceneview.demo.teamcard.AboutTeamRow
import io.github.sceneview.demo.teamcard.TeamCard
import io.github.sceneview.demo.telemetry.Telemetry
import io.github.sceneview.demo.telemetry.UsageStatisticsSettingsRow
import io.github.sceneview.demo.telemetry.logOutboundLink
import io.github.sceneview.demo.feedback.FeedbackOpenRequest
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.LocalMotionEnabled
import io.github.sceneview.demo.ui.explore.ExploreTabScreen
import io.github.sceneview.demo.whatsnew.rememberReturningSheetState
import io.github.sceneview.demo.isArDemo
import io.github.sceneview.demo.ui.home.HomeScreen
import io.github.sceneview.demo.ui.home.HomeScene
import io.github.sceneview.demo.ui.home.HomeChromeState
import io.github.sceneview.demo.ui.home.HomeDemoRail
import io.github.sceneview.demo.ui.home.homeBottomChromeVisible
import io.github.sceneview.demo.ui.home.homeDemoCatalogue
import io.github.sceneview.demo.demos.HomeModelViewerState
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sceneview.demo.whatsnew.WhatsNewSinceSheet
import io.github.sceneview.demo.whatsnew.rememberWhatsNewSince
import io.github.sceneview.demo.whatsnew.WhatsNewRelease
import io.github.sceneview.demo.whatsnew.WhatsNewSheet
import io.github.sceneview.demo.whatsnew.loadWhatsNew
import io.github.sceneview.demo.whatsnew.baseVersionOf
import io.github.sceneview.demo.whatsnew.whatsNewSheetSections
import io.github.sceneview.demo.update.UpdatePromptHost
import io.github.sceneview.sample.common.update.UpdatePromptController

/**
 * The three-tab host. 3D opens the Model Viewer directly; Samples and its online gallery
 * are pages above it, with seekable Back transitions and retained catalogue scroll/search.
 * Demo routes remain owned by the NavHost, including deep links and notifications.
 */
@Composable
internal fun RootScreen(
    onDemoClick: (String) -> Unit,
    onSponsorsClick: () -> Unit,
    sponsorsFeed: StateFlow<SponsorsFeed>,
    updatePrompt: UpdatePromptController? = null,
    homeSceneState: HomeModelViewerState = remember { HomeModelViewerState() },
    sceneActive: Boolean = true,
) {
    var selectedTab by rememberSaveable { mutableStateOf(RootTab.Showcase) }
    // Tracks whether the AR View tab is in a live camera session. When `true`
    // the bottom NavigationBar is hidden so the AR camera goes truly
    // fullscreen — pre-#2238 the nav bar always stayed visible and ate ~90 px
    // of the live camera viewport. ArViewTabContent invokes the setter
    // whenever its internal `sessionStarted` flag flips (start / exit / back
    // gesture). The flag is intentionally NOT rememberSaveable: a config
    // change or process death should land the user back on the launcher
    // screen with the nav bar visible, not on an orphaned immersive shell.
    var arSessionActive by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableStateOf(HomePage.Scene) }
    val homeVisible = selectedTab == RootTab.Showcase && page == HomePage.Scene
    val homeChrome = remember { HomeChromeState() }
    val listedDemos = rememberListedDemos()
    val homeCatalogue = remember(listedDemos) { homeDemoCatalogue(listedDemos) }
    val galleryOpen = page == HomePage.Gallery
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    // Keep the one scene while Samples covers it; a new root visit starting on Samples waits
    // for the scene to be revealed before allocating an engine.
    var sceneVisited by remember { mutableStateOf(page == HomePage.Scene) }
    LaunchedEffect(selectedTab, page, sceneActive) {
        if (selectedTab != RootTab.Showcase || page == HomePage.Gallery || !sceneActive) sceneVisited = false
        else if (page == HomePage.Scene) sceneVisited = true
    }
    var supportEntry by rememberSaveable { mutableStateOf<SupportSheetMode?>(null) }
    supportEntry?.let { mode ->
        LaunchedEffect(mode) {
            SupportPrompt.clearValueMoment()
            SessionAsks.onSupportShown()
        }
        SupportSheet(mode = mode, onDismiss = { supportEntry = null })
    }

    // Publish the visible screen for the bug reporter (#3390). The tab
    // selection lives here as local state, while the NavController the reporter
    // can see has a single "list" destination covering all three tabs — so
    // without this every report filed from the tab host was screen-less.
    // The two sub-states matter as much as the tab: "Explore gallery" and a
    // live AR session are the screens a bug is actually filed against.
    val reportScreenLabel = when {
        selectedTab == RootTab.Showcase && galleryOpen -> "Explore gallery"
        selectedTab == RootTab.Showcase && page == HomePage.Samples -> "Samples"
        selectedTab == RootTab.ArView && arSessionActive -> "AR tab · session active"
        else -> selectedTab.reportLabel
    }
    // Manual screen_view for the tab host: one Activity hosts every screen, so the automatic
    // report would only ever say MainActivity. Re-logged when Home comes back from a sample.
    val analyticsScreen = when {
        selectedTab == RootTab.Showcase && galleryOpen -> "explore"
        selectedTab == RootTab.Showcase && page == HomePage.Samples -> "samples"
        selectedTab == RootTab.Showcase -> "model-viewer"
        else -> selectedTab.analyticsName
    }
    LaunchedEffect(analyticsScreen) {
        Telemetry.analytics.log(AnalyticsEvent.ScreenView(
            analyticsScreen,
            if (selectedTab == RootTab.Showcase && page == HomePage.Scene) SCREEN_CLASS_SAMPLE else SCREEN_CLASS_TAB,
        ))
    }
    DisposableEffect(reportScreenLabel) {
        CurrentRootScreen.label = reportScreenLabel
        // A demo on top removes the tab host from composition; it names itself.
        onDispose { CurrentRootScreen.label = null }
    }

    // About owns the update entry and its badge; opening acknowledges the pending build.
    val whatsNewSince = rememberWhatsNewSince()
    // Back from a sample opened in the sheet lands on the sheet again, not on a bare Home.
    val whatsNewSinceSheet = rememberReturningSheetState(contentReady = whatsNewSince.isLoaded)
    // Keep the opened list after acknowledgement, including a trip into a demo and back.
    var openedEntryIds by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var openedSeenVersion by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val inspectionMode = LocalInspectionMode.current
    val releases by produceState<List<WhatsNewRelease>?>(initialValue = null) {
        value = if (inspectionMode) emptyList() else withContext(Dispatchers.IO) {
            loadWhatsNew(context.assets)
        }
    }
    val releaseSheet = rememberReturningSheetState(contentReady = releases != null)
    var whatsNewRequested by rememberSaveable { mutableStateOf(false) }
    val openWhatsNew: () -> Unit = { whatsNewRequested = true }
    // A very early tap waits for the assets instead of opening an empty sheet.
    LaunchedEffect(whatsNewRequested, whatsNewSince.isLoaded, releases != null) {
        if (whatsNewRequested && whatsNewSince.isLoaded && releases != null) {
            whatsNewRequested = false
            if (whatsNewSince.hasUnseen) {
                openedEntryIds = ArrayList(whatsNewSince.unseen.flatMap { it.entries }.map { it.id })
                openedSeenVersion = whatsNewSince.seenVersion
                whatsNewSinceSheet.open()
                whatsNewSince.markSeen()
            } else {
                releaseSheet.open()
            }
        }
    }
    if (releaseSheet.isShown) {
        val demos = rememberListedDemos()
        WhatsNewSheet(
            releases = releases.orEmpty(),
            inReviewDemos = remember(demos) {
                val fresh = io.github.sceneview.demo.freshDemos(demos, BuildConfig.VERSION_NAME)
                fresh + demos.filter { it.status == io.github.sceneview.demo.DemoStatus.InReview && it !in fresh }
            },
            onDemoClick = { id ->
                releaseSheet.leaveForSample()
                Telemetry.nextOpenSource = OpenSource.Other
                onDemoClick(id)
            },
            onDismiss = { releaseSheet.dismiss() },
        )
    }
    if (whatsNewSinceSheet.isShown) {
        WhatsNewSinceSheet(
            sections = whatsNewSheetSections(whatsNewSince.sections, openedEntryIds.toSet()),
            seenVersion = openedSeenVersion,
            onDemoClick = { id ->
                whatsNewSinceSheet.leaveForSample()
                Telemetry.nextOpenSource = OpenSource.Other
                onDemoClick(id)
            },
            onMarkSeen = {
                whatsNewSince.markSeen()
                whatsNewSinceSheet.dismiss()
            },
            onDismiss = { whatsNewSinceSheet.dismiss() },
        )
    }

    // Only while Samples or the gallery is on screen. The page is saved and
    // survives a tab switch, so an unconditional handler let Back close the *hidden* gallery
    // from AR View or About — the visible screen's own back behaviour never ran.
    //
    // Predictive: Scene ↔ Samples ↔ gallery runs on a seekable transition, and the back
    // gesture seeks it under the finger, so the gallery thins out over the Home it returns
    // to while the finger travels. Released, the rest plays and the gallery closes;
    // cancelled, it settles back. Tab switches drive the same state with `animateTo`.
    val rootState = remember { SeekableTransitionState(selectedTab to page) }
    LaunchedEffect(selectedTab, page) { rootState.animateTo(selectedTab to page) }
    val settleScope = rememberCoroutineScope()
    PredictiveBackHandler(enabled = selectedTab == RootTab.Showcase && page != HomePage.Scene) { events ->
        val previous = page
        val destination = previous.back()
        try {
            events.collect { event ->
                rootState.seekTo(fraction = event.progress, targetState = RootTab.Showcase to destination)
            }
            page = destination
        } catch (cancelled: CancellationException) {
            settleScope.launch { rootState.animateTo(RootTab.Showcase to previous) }
            throw cancelled
        }
    }
    val rootTransition = rememberTransition(rootState, label = "root-tab")

    // Support SceneView, the moderated interstitial (support/SupportPrompt.kt): it may follow a
    // moment of value once the user is back here — never on the AR View tab, never over a
    // live AR session or another sheet. The short wait lets the screen settle first, so the
    // sheet does not ride in on the back transition from the sample.
    // Nor in a session where the team card or the notification pre-prompt already asked: one ask
    // per session (telemetry/SessionAsks.kt).
    val canAskForSupport = selectedTab != RootTab.ArView && !arSessionActive &&
        !whatsNewSinceSheet.isShown && supportEntry == null && !SessionAsks.teamCardShown &&
        !SessionAsks.pushPromptShown
    AutomaticSupportPrompt(canShow = canAskForSupport)

    // Fade-through specs, hoisted: `transitionSpec` is not a composable scope, so it
    // cannot ask `LocalMotionEnabled` itself.
    val motionEnabled = LocalMotionEnabled.current
    val tabExitSpec = remember(motionEnabled) {
        if (motionEnabled) {
            tween<Float>(
                durationMillis = TAB_FADE_OUT_MILLIS,
                easing = SceneViewTokens.Ease.expressive,
            )
        } else {
            snap()
        }
    }
    val tabEnterSpec = remember(motionEnabled) {
        if (motionEnabled) {
            tween<Float>(
                durationMillis = SceneViewTokens.Duration.mediumMillis - TAB_ENTER_DELAY_MILLIS,
                delayMillis = TAB_ENTER_DELAY_MILLIS,
                easing = SceneViewTokens.Ease.expressive,
            )
        } else {
            snap()
        }
    }
    // Home and the gallery cross-fade instead (#4622). The gallery is a page of the
    // Showcase tab, not a peer tab, and the fade-through left a beat where neither
    // page was drawn: the frame that tears the home's 3D hero down landed in it and
    // held an empty surface on screen. Cross-fading, the gallery is already opaque
    // when the home leaves.
    val galleryFadeSpec = remember(motionEnabled) {
        if (motionEnabled) {
            tween<Float>(
                durationMillis = SceneViewTokens.Duration.mediumMillis,
                easing = SceneViewTokens.Ease.expressive,
            )
        } else {
            snap()
        }
    }

    // Play in-app update: one snackbar that goes "Update available" · Update → "Waiting for
    // Google Play…" → "Downloading update… 42 %" → "Update ready" · Restart (#3947). It sits
    // in the Scaffold's snackbar slot, which Scaffold places above the bottom navigation;
    // it is withdrawn during a live AR session, where the bottom of the screen holds the AR
    // controls, and comes back when the session ends.
    Scaffold(
        // A live AR session is immersive: the status bar is hidden, but the display cutout
        // stays in the default content insets, so the scaffold padded the session down by
        // 136 px and the window background showed through as a band across the top — white
        // in light theme (#3991). The session's own DemoScaffold applies `safeDrawing` to its
        // chrome, so the camera can run edge to edge.
        contentWindowInsets = if (arSessionActive) {
            WindowInsets(0, 0, 0, 0)
        } else {
            ScaffoldDefaults.contentWindowInsets
        },
        snackbarHost = {
            if (updatePrompt != null) {
                UpdatePromptHost(
                    controller = updatePrompt,
                    enabled = !arSessionActive,
                    modifier = Modifier.padding(horizontal = SceneViewTokens.Space.md),
                )
            }
        },
        bottomBar = {
            // Fade both home discovery surfaces together, then release their layout space.
            // The rail is outside SceneView's bounds, so horizontal drags cannot orbit it.
            if (!arSessionActive) {
                AnimatedVisibility(
                    visible = homeBottomChromeVisible(
                        homeVisible, homeChrome.viewerSheetOpen, homeChrome.settingsSheetOpen,
                    ),
                    enter = fadeIn(if (motionEnabled) tween(150) else snap()),
                    exit = fadeOut(if (motionEnabled) tween(150) else snap()),
                ) {
                    Column {
                        if (homeVisible) {
                            HomeDemoRail(
                                catalogue = homeCatalogue,
                                onDemoClick = { id ->
                                    Telemetry.nextOpenSource = OpenSource.HomeRail
                                    onDemoClick(id)
                                },
                                onSamples = { page = HomePage.Samples },
                                modifier = Modifier.cleanHomeFrameOverlay(resolveQaCleanHomeFrame(DemoSettings.qaCleanHomeFrame)),
                            )
                        }
                        NavigationBar(modifier = Modifier.testTag("root-tabs")) {
                            RootTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = selectedTab == tab,
                                    onClick = { selectedTab = tab },
                                    // The existing unseen rule now points to About's update entry.
                                    icon = {
                                        if (tab == RootTab.About && whatsNewSince.hasUnseen) {
                                            BadgedBox(badge = {
                                                Badge(
                                                    containerColor = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.testTag("about-updates-badge"),
                                                )
                                            }) {
                                                Icon(tab.icon, contentDescription = null)
                                            }
                                        } else {
                                            Icon(tab.icon, contentDescription = null)
                                        }
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                )
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        // Edge to edge at the top: the status-bar band is the tab's own. About draws its
        // top bar under it (transparent at rest, `surface-container` once content scrolls
        // beneath); Home and AR View keep it as padding, as they always had. The bottom
        // stays the Scaffold's — the navigation bar's height, which already includes the
        // system navigation bar, so nothing below pads for it a second time.
        val layoutDirection = LocalLayoutDirection.current
        val statusBand = padding.calculateTopPadding()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = padding.calculateStartPadding(layoutDirection),
                    end = padding.calculateEndPadding(layoutDirection),
                    bottom = padding.calculateBottomPadding(),
                ),
        ) {
            // Samples is an opaque page above the same parked scene: closing it never reloads
            // the model, camera or surface. Other tabs and demo destinations release the engine.
            val sceneInTransition = listOf(rootState.currentState, rootState.targetState).any {
                it.first == RootTab.Showcase && it.second != HomePage.Gallery
            }
            if (sceneInTransition) {
                HomeScene(
                    state = homeSceneState,
                    active = sceneVisited && sceneActive && selectedTab == RootTab.Showcase &&
                        page != HomePage.Gallery && lifecycleState == Lifecycle.State.RESUMED && !inspectionMode,
                    visible = selectedTab == RootTab.Showcase && page == HomePage.Scene,
                    onSamples = { page = HomePage.Samples },
                    chromeState = homeChrome,
                )
            }
            // AnimatedContent disposes the screen it leaves, and every `rememberSaveable`
            // in it — the home list's scroll position among them: back from "Browse
            // online models" or from another tab, the Home always reopened on its hero.
            // Each tab (and the gallery) keeps its saved state here instead, for as long
            // as the tab host lives, process death included.
            val screenStates = rememberSaveableStateHolder()
            rootTransition.AnimatedContent(
                transitionSpec = {
                    if (initialState.first == targetState.first ||
                        initialState == (RootTab.Showcase to HomePage.Scene) ||
                        targetState == (RootTab.Showcase to HomePage.Scene)) {
                        // Home ↔ gallery, inside the Showcase tab: cross-fade.
                        fadeIn(galleryFadeSpec) togetherWith
                            fadeOut(galleryFadeSpec) using SizeTransform(clip = false)
                    } else {
                        // Material fade-through: the outgoing surface leaves before the
                        // incoming one arrives, both shrinking a touch towards the page.
                        // Not a shared axis — these are peers, and a sideways slide would
                        // claim a direction the bottom bar does not have. Nothing overlaps
                        // at full opacity, so the AR tab is never seen through the
                        // catalogue on its way in.
                        (
                            fadeIn(tabEnterSpec) +
                                scaleIn(tabEnterSpec, initialScale = TAB_FADE_THROUGH_SCALE)
                            ) togetherWith (
                            fadeOut(tabExitSpec) +
                                scaleOut(tabExitSpec, targetScale = TAB_FADE_THROUGH_SCALE)
                            ) using SizeTransform(clip = false)
                    }
                },
            ) { (tab, homePage) ->
            screenStates.SaveableStateProvider("${tab.name}-$homePage") {
            Box(
                Modifier.fillMaxSize()
                    .then(if (tab == RootTab.Showcase && homePage == HomePage.Scene) Modifier
                        else Modifier.background(MaterialTheme.colorScheme.surface))
                    .padding(top = if (tab == RootTab.About || (tab == RootTab.Showcase && homePage == HomePage.Scene)) 0.dp else statusBand),
            ) {
            when (tab) {
                RootTab.Showcase -> if (homePage == HomePage.Scene) {
                    // The scene is below this page transition, so Samples cannot dispose it.
                } else if (homePage == HomePage.Gallery) {
                    ExploreTabScreen(
                        onBack = { page = HomePage.Samples },
                        enterSettled = transition.currentState == EnterExitState.Visible,
                        curatedSamples = curatedSamplesForExplore(),
                        onSampleClick = { sample ->
                            Telemetry.nextOpenSource = OpenSource.Other
                            onDemoClick(sample.id)
                        },
                    )
                } else {
                    // "Your team ships SceneView?" (teamcard/TeamCard.kt): decided each time
                    // Home comes back, so the 3rd sample closed can bring it in.
                    LaunchedEffect(Unit) {
                        TeamCard.onHome()
                    }
                    val teamCardContext = LocalContext.current
                    // The 3D tab files the 3D demos, the AR tab the AR ones: a demo lives in
                    // one tab, never two. The search field still finds every demo.
                    val threeDIds = remember(listedDemos) {
                        listedDemos.filterNot { it.isArDemo }.map { it.id }.toSet()
                    }
                    HomeScreen(
                        demos = listedDemos,
                        catalogueIds = threeDIds,
                        query = query,
                        onQueryChange = {
                            if (it.isBlank()) Telemetry.search.cleared(SearchSurface.Samples)
                            query = it
                        },
                        onSearchSettled = { q, count -> Telemetry.search.settled(SearchSurface.Samples, q, count) },
                        onDemoClick = { id ->
                            // `sample_open.source`: a tap in filtered results is a search.
                            Telemetry.nextOpenSource = if (query.isBlank()) OpenSource.Home else OpenSource.Search
                            onDemoClick(id)
                        },
                        onBrowseOnlineClick = { page = HomePage.Gallery },
                        onBack = { page = HomePage.Scene },
                        onSupportClick = { supportEntry = SupportSheetMode.Home },
                        onMenuSupportClick = { supportEntry = SupportSheetMode.Menu },
                        showTeamCard = TeamCard.homeVisible,
                        onTeamCardMail = { TeamCard.mail(teamCardContext, TeamCardSurface.Home) },
                        onTeamCardDismiss = TeamCard::dismiss,
                    )
                }
                RootTab.ArView -> ArViewTabContent(
                    onDemoClick = { id ->
                        Telemetry.nextOpenSource = OpenSource.Other
                        onDemoClick(id)
                    },
                    onSessionActiveChange = { arSessionActive = it },
                )
                RootTab.About -> AboutTabContent(
                    sponsorsFeed = sponsorsFeed.collectAsStateWithLifecycle().value,
                    statusBand = statusBand,
                    onSupportClick = { supportEntry = SupportSheetMode.About },
                    onSponsorsClick = onSponsorsClick,
                    onWhatsNewClick = openWhatsNew,
                )
            }
            }
            }
            }
        }
    }
}

/**
 * @param labelRes localized label shown in the bottom navigation bar.
 * @param reportLabel English name of the tab as it appears in a bug report
 *   (#3390). Deliberately not [labelRes]: issues are read in English whatever
 *   the reporter's device locale, so a localized label would land untranslated
 *   in the tracker.
 */
/**
 * How much of the fade-through the outgoing tab owns: `motion-fade-through`'s out half,
 * shared with the container transform so the two never drift apart.
 */
private const val TAB_FADE_OUT_MILLIS = SceneViewTokens.Motion.fadeThroughOutMillis

/**
 * When the incoming tab starts fading in: halfway through the outgoing fade, not after it.
 * Back to back, both halves sat near zero alpha for ~85 ms (measured frame by frame) and the
 * light window ground flashed between a light tab and the Showcase's dark hero. Overlapping
 * the low-alpha tails keeps a drawn frame on screen; neither tab is ever seen at full opacity
 * through the other.
 */
private const val TAB_ENTER_DELAY_MILLIS = TAB_FADE_OUT_MILLIS / 2

/** Scale a fading tab starts from / ends at — a hint of depth, never a zoom. */
private const val TAB_FADE_THROUGH_SCALE = 0.96f

internal enum class HomePage {
    Scene, Samples, Gallery;

    fun back(): HomePage = when (this) {
        Gallery -> Samples
        Samples, Scene -> Scene
    }
}

enum class RootTab(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val reportLabel: String,
    /** `screen_view.screen_name` — shared with the iOS demo. */
    val analyticsName: String,
) {
    Showcase(R.string.tab_showcase, Icons.Filled._3dRotation, "3D tab", "home"),
    ArView(R.string.tab_ar_view, Icons.Filled.ViewInAr, "AR tab", "ar_view"),
    About(R.string.tab_about, Icons.Filled.Info, "About tab", "about"),
}

/**
 * Curated subset of [ALL_DEMOS] surfaced in the gallery's "Try a sample" carousel.
 * Hand-picked across categories so the carousel feels diverse on first
 * launch — same intent as the iOS `featuredModels` list.
 */
private fun curatedSamplesForExplore(): List<DemoEntry> {
    val ids = listOf(
        "model-viewer",
        "geometry",
        "lighting",
        "ar-placement",
        // #2239 Batch 5 — `multi-model` consolidated into `model-viewer` (already
        // first in this list). Repointed to the live `materials` umbrella so the
        // carousel keeps its 6-card diversity rather than silently shrinking when
        // a retired id is dropped by `mapNotNull` (the Batch 3 footgun).
        "materials",
        // #2239 Batch 3 — `animation` consolidated into `animation-physics`.
        "animation-physics",
    )
    return ids.mapNotNull { id -> ALL_DEMOS.firstOrNull { it.id == id } }
}

internal fun Context.openAboutLink(url: String) {
    logOutboundLink(url)
    runCatching {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url).normalizeScheme()))
    }.onFailure {
        android.widget.Toast.makeText(
            this, getString(R.string.about_no_browser, url), android.widget.Toast.LENGTH_LONG,
        ).show()
    }
}

/**
 * About tab.
 *
 * Rebuilt from scratch for #3564. What it replaced: eight identical cards in a
 * column — a hero slab plus seven `AboutInfoCard` rows that gave a statement of
 * fact ("Open Source", not even tappable) exactly the weight of the one thing the
 * screen is for. Everything was emphasised, so nothing was.
 *
 * The shape now, taken from the About/Settings screens of Sketchfab, Polycam and
 * Reality Composer: a quiet identity block on the page background, then **one**
 * emphasised surface, then titled groups of plain rows. The emphasised surface is
 * the support card (#3565), placed directly under the identity so it is read
 * without scrolling. Home and its menu also offer a discreet entry to the same sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AboutTabContent(
    sponsorsFeed: SponsorsFeed,
    onSupportClick: () -> Unit,
    onSponsorsClick: () -> Unit,
    onWhatsNewClick: () -> Unit,
    statusBand: Dp = 0.dp,
) {
    val context = LocalContext.current
    val openLink = context::openAboutLink
    // The Play Store app first — it opens on the listing with no chooser — then the same
    // listing through `openLink`, which carries the no-browser fallback. Logged once either
    // way, as a `store` outbound link like every other one on this screen.
    val openStoreListing: (String) -> Unit = { packageName ->
        val marketUrl = "market://details?id=$packageName"
        val opened = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(marketUrl)))
        }.isSuccess
        if (opened) {
            logOutboundLink(marketUrl)
        } else {
            openLink("https://play.google.com/store/apps/details?id=$packageName")
        }
    }
    // #1152 Stage 3 — CC-BY attribution for every streamed Sketchfab model.
    var showCreditsSheet by rememberSaveable { mutableStateOf(false) }
    if (showCreditsSheet) {
        CreditsSheet(onDismiss = { showCreditsSheet = false })
    }

    val topBarScroll = TopAppBarDefaults.pinnedScrollBehavior()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(topBarScroll.nestedScrollConnection),
    ) {
    ScrollAwareTopBar(
        title = stringResource(R.string.tab_about),
        scrollBehavior = topBarScroll,
        windowInsets = WindowInsets(top = statusBand),
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = SceneViewTokens.Space.md,
                end = SceneViewTokens.Space.md,
                top = SceneViewTokens.Space.sm,
                bottom = LIST_BOTTOM_GUTTER,
            ),
        // `space-xl` between blocks, `space-sm` between a group label and its card:
        // the label has to belong to the card under it, not float between two of them.
        verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xl),
    ) {
        AboutIdentity()
        AboutActionRow(
            title = stringResource(
                R.string.about_whats_new_version,
                baseVersionOf(BuildConfig.VERSION_NAME).split('.').take(2).joinToString("."),
            ),
            subtitle = stringResource(R.string.whats_new_card_subtitle_fallback),
            external = false,
            outlined = true,
            onClick = onWhatsNewClick,
            modifier = Modifier.testTag("about-whats-new"),
        )
        AboutSupportCard(onSupportClick)
        // The Play build sells donations in-app. Show this entry only to credit existing sponsors.
        if (shouldShowSponsorsEntry(sponsorsFeed)) {
            AboutActionRow(
                icon = Icons.Outlined.Groups,
                title = stringResource(R.string.sponsors_title),
                external = false,
                onClick = onSponsorsClick,
            )
        }
        AboutGroup(title = stringResource(R.string.about_group_more_apps)) {
            MORE_APPS.forEachIndexed { index, app ->
                if (index > 0) AboutRowDivider(startInset = SceneViewTokens.About.appDividerInset)
                AboutAppRow(app = app, onClick = { openStoreListing(app.packageName) })
            }
        }
        AboutGroup(title = stringResource(R.string.about_group_learn)) {
            AboutActionRow(
                icon = Icons.Outlined.MenuBook,
                title = stringResource(R.string.about_card_docs_title),
                onClick = { openLink("https://sceneview.dev") },
            )
            AboutRowDivider()
            AboutActionRow(
                icon = Icons.Outlined.PlayCircleOutline,
                title = stringResource(R.string.about_card_playground_title),
                onClick = { openLink("https://sceneview.dev/playground.html") },
            )
            AboutRowDivider()
            AboutActionRow(
                icon = Icons.Outlined.Code,
                title = stringResource(R.string.about_source_title),
                onClick = { openLink("https://github.com/sceneview/sceneview") },
            )
        }
        AboutGroup(title = stringResource(R.string.about_group_app)) {
            if (rememberHdPackStore() != null) {
                HdPackSettingsRow()
                AboutRowDivider()
            }
            AboutActionRow(
                icon = Icons.Outlined.BugReport,
                title = stringResource(R.string.about_card_feedback_title),
                external = false,
                onClick = { FeedbackOpenRequest.request() },
            )
            AboutRowDivider()
            AboutActionRow(
                icon = Icons.Outlined.History,
                title = stringResource(R.string.about_release_notes),
                onClick = { openLink("https://github.com/sceneview/sceneview/releases") },
            )
        }
        // Only in a build that carries a Firebase config: without one there is nothing to
        // collect and no push can arrive, so a switch would promise something false.
        if (Telemetry.firebaseAvailable) {
            AboutGroup(title = stringResource(R.string.about_group_privacy)) {
                UsageStatisticsSettingsRow()
                AboutRowDivider()
                NotificationsSettingsRow()
                AboutRowDivider()
                AboutActionRow(
                    icon = Icons.Outlined.Description,
                    title = stringResource(R.string.consent_privacy_policy),
                    onClick = { openLink("https://sceneview.dev/privacy.html") },
                )
            }
        }
        // "Your team ships SceneView?": permanent, under Privacy & notifications, in every build.
        AboutGroup(title = stringResource(R.string.about_group_teams)) {
            AboutTeamRow(onClick = { TeamCard.mail(context, TeamCardSurface.About) })
        }
        AboutGroup(title = stringResource(R.string.about_group_legal)) {
            AboutActionRow(
                icon = Icons.Outlined.Description,
                title = stringResource(R.string.about_license_title),
                onClick = { openLink("https://github.com/sceneview/sceneview/blob/main/LICENSE") },
            )
            AboutRowDivider()
            AboutActionRow(
                icon = Icons.Outlined.Groups,
                title = stringResource(R.string.about_credits_attribution),
                external = false,
                onClick = { showCreditsSheet = true },
            )
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.xs),
        ) {
            Text(
                text = stringResource(R.string.about_footer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.about_author_positioning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.about_built_with),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
    }
}

/**
 * Identity block — the mark, the name, the installed version, one sentence.
 *
 * Deliberately **not** a card. A slab here would be a second emphasised surface
 * competing with the support card directly below it, which is the mistake the old
 * screen made; on the page background the block reads as a masthead instead.
 */
@Composable
private fun AboutIdentity() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
    ) {
        Image(
            // The launcher icon itself (#3563), not a Material glyph on a gradient —
            // and not `Icons.Filled.ViewInAr`, which is already the AR View tab's icon.
            painter = painterResource(R.drawable.ic_sceneview_hero),
            contentDescription = null,
            modifier = Modifier
                .size(SceneViewTokens.About.markSize)
                .clip(RoundedCornerShape(SceneViewTokens.Radius.xl)),
        )
        Text(
            text = stringResource(R.string.about_sceneview),
            style = SceneViewTokens.Type.title,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            // Version only. The licence has its own row in the Legal group; naming it
            // twice on one screen is the redundancy this redesign removes.
            text = stringResource(R.string.about_identity_version, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.about_identity_tagline),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AboutSupportCard(onSupportClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(SceneViewTokens.Radius.lg),
        // `secondaryContainer`, not `primaryContainer`: the primary container is
        // #00448D in the dark scheme — a saturated blue slab that reads as a banner
        // ad, which is the opposite of "non-intrusive" (#3565). The secondary
        // container is calm in both themes and still the only tinted surface here,
        // so the card stays the one thing the eye lands on after the mark.
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(SceneViewTokens.Space.md),
            verticalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.sm),
            ) {
                Icon(
                    imageVector = Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    modifier = Modifier.size(SceneViewTokens.About.rowIcon),
                )
                Text(
                    text = stringResource(R.string.about_support_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { heading() },
                )
            }
            Text(
                text = stringResource(R.string.about_support_description),
                style = MaterialTheme.typography.bodySmall,
            )
            Button(
                onClick = onSupportClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = SceneViewTokens.Layout.touchTarget),
                shape = RoundedCornerShape(SceneViewTokens.Radius.md),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
            ) {
                Text(
                    text = stringResource(R.string.support_sheet_title),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

/**
 * A titled group of rows, drawn as one `surfaceContainer` card with inset hairlines
 * between its children — so the rows read as a list with a shape, and the label
 * belongs to the card under it rather than floating between two of them.
 */
@Composable
private fun AboutGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            modifier = Modifier
                .padding(
                    start = SceneViewTokens.Space.md,
                    bottom = SceneViewTokens.Space.sm,
                )
                .semantics { heading() },
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(SceneViewTokens.Radius.md),
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(content = content)
        }
    }
}

/** Hairline between two rows of an [AboutGroup], inset past the leading glyph. */
@Composable
private fun AboutRowDivider(startInset: Dp = SceneViewTokens.About.dividerInset) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startInset),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

/**
 * One tappable row. [external] picks the affordance, which is the row's only
 * promise about what a tap does: open-in-new leaves the app for a browser, a
 * chevron stays inside it (the feedback flow, the credits sheet).
 */
@Composable
internal fun AboutActionRow(
    title: String,
    icon: ImageVector? = null,
    subtitle: String? = null,
    external: Boolean = true,
    outlined: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(SceneViewTokens.Radius.md)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (outlined) Modifier.clip(shape).border(
                    SceneViewTokens.Home.cardOutlineWidth,
                    MaterialTheme.colorScheme.outline,
                    shape,
                ) else Modifier,
            )
            .semantics(mergeDescendants = true) {}
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = SceneViewTokens.Layout.touchTarget)
            .padding(
                horizontal = SceneViewTokens.Space.md,
                vertical = SceneViewTokens.Space.sm,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.md),
    ) {
        if (icon != null) Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(SceneViewTokens.About.rowIcon),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = if (external) {
                Icons.AutoMirrored.Outlined.OpenInNew
            } else {
                Icons.AutoMirrored.Outlined.KeyboardArrowRight
            },
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            // The chevron is a thinner glyph than open-in-new, so it is drawn a step
            // larger: matched boxes would read as two different icon sets in one column.
            modifier = Modifier.size(
                if (external) SceneViewTokens.About.rowAffordance else SceneViewTokens.About.rowIcon,
            ),
        )
    }
}

/**
 * Another published app built with SceneView, as one row of the "More apps" group.
 *
 * [packageName] is the whole link: the row opens that package's Google Play listing.
 */
private data class MoreApp(
    val packageName: String,
    @DrawableRes val icon: Int,
    @StringRes val name: Int,
    @StringRes val description: Int,
)

/**
 * The maintainer's other apps on Google Play, both built on this SDK. Each [MoreApp.icon]
 * is that app's own launcher icon, taken from its listing — never a stand-in glyph.
 */
private val MORE_APPS = listOf(
    MoreApp(
        packageName = "com.gorisse.thomas.arcamera",
        icon = R.drawable.about_app_ar_model_viewer,
        name = R.string.about_app_ar_model_viewer_name,
        description = R.string.about_app_ar_model_viewer_description,
    ),
    MoreApp(
        packageName = "com.gorisse.thomas.willitfit",
        icon = R.drawable.about_app_will_it_fit,
        name = R.string.about_app_will_it_fit_name,
        description = R.string.about_app_will_it_fit_description,
    ),
)

/**
 * One app of the "More apps" group: its launcher icon, its name, one line on what it
 * does, and the same open-in-new affordance as every row that leaves the app.
 *
 * It lives in a plain [AboutGroup] on purpose. The support card is the one emphasised
 * surface of the screen (#3565); a second tinted card for these would compete with it,
 * so the only colour here is the icons themselves. No price, no badge, no "new".
 */
@Composable
private fun AboutAppRow(app: MoreApp, onClick: () -> Unit) {
    val iconShape = RoundedCornerShape(SceneViewTokens.Radius.xs)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.about_more_apps_open),
                onClick = onClick,
            )
            .heightIn(min = SceneViewTokens.Layout.touchTarget)
            // `space-md` on all four sides, where an action row takes `space-sm`
            // vertically: this row is three lines of text, and at 8 dp the name sits
            // against the card's rounded corner.
            .padding(SceneViewTokens.Space.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SceneViewTokens.Space.md),
    ) {
        Image(
            painter = painterResource(app.icon),
            // Decorative for the same reason as an action row's glyph: the name beside
            // it is already the row's accessible name.
            contentDescription = null,
            modifier = Modifier
                .size(SceneViewTokens.About.appIcon)
                // Both icons are dark tiles; on the dark `surface-container` their edge
                // is a tonal step too small to read, so a hairline draws it. Around the
                // icon, not over it: painted on top, the light-theme hairline is a pale
                // ring eating into a dark picture.
                .border(
                    width = SceneViewTokens.Layout.hairlineWidth,
                    color = MaterialTheme.colorScheme.outlineVariant,
                    shape = iconShape,
                )
                .padding(SceneViewTokens.Layout.hairlineWidth)
                .clip(iconShape),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(app.name),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(app.description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(SceneViewTokens.About.rowAffordance),
        )
    }
}
