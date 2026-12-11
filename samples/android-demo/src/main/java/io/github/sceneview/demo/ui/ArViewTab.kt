@file:OptIn(io.github.sceneview.ExperimentalSceneViewApi::class)

package io.github.sceneview.demo.ui

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.google.ar.core.ArCoreApk
import io.github.sceneview.ar.ARCameraPermissionRecovery
import io.github.sceneview.demo.ALL_DEMOS
import io.github.sceneview.demo.DEMO_CATEGORIES
import io.github.sceneview.demo.DemoEntry
import io.github.sceneview.demo.DemoPreviews
import io.github.sceneview.demo.DemoStatus
import io.github.sceneview.demo.R
import io.github.sceneview.demo.categoryDisplayNameRes
import io.github.sceneview.demo.common.rememberArCameraPermission
import io.github.sceneview.demo.isArDemo
import io.github.sceneview.demo.rememberListedDemos
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.ui.home.DemoListRow
import io.github.sceneview.demo.ui.home.HomeRowStyle
import kotlinx.coroutines.delay

/** Browsing never opens the camera. Each row opens the demo through DemoRouter's gate. */
@Composable
fun ArViewTabContent(
    onDemoClick: (String) -> Unit,
    onSessionActiveChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val camera = rememberArCameraPermission()
    // The placement row now opens its own demo; this tab always keeps navigation visible.
    SideEffect { onSessionActiveChange(false) }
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

    ArLauncherScreen(
        availability = arCoreAvailability,
        cameraGranted = camera.granted,
        cameraRecovery = camera.recovery,
        onOpenSettings = camera.openSettings,
        onArDemoClick = onDemoClick,
        onCheckAgain = {
            arCoreAvailability = ArCoreApk.Availability.UNKNOWN_CHECKING
            availabilityCheck++
        },
    )
}

/** A single catalogue format, with unverified demos collected at the end. */
internal data class ArLauncherSections(
    val featured: List<DemoEntry>,
    val categories: List<Pair<String, List<DemoEntry>>>,
    val labs: List<DemoEntry>,
)

internal fun arLauncherSections(demos: List<DemoEntry>): ArLauncherSections {
    val ar = demos.filter { it.isArDemo }
    val working = ar.filter { it.status == DemoStatus.Working }
    val featured = FEATURED_AR_IDS.mapNotNull { id -> working.firstOrNull { it.id == id } }
    val featuredIds = featured.map { it.id }.toSet()
    return ArLauncherSections(
        featured = featured,
        categories = DEMO_CATEGORIES.mapNotNull { category ->
            working.filter { it.category == category && it.id !in featuredIds }
                .takeIf { it.isNotEmpty() }?.let { category to it }
        },
        labs = ar.filter { it.status != DemoStatus.Working },
    )
}

/** The AR tab only lists demos; their own camera gates ask when a demo needs it. */
@Composable
internal fun ArLauncherScreen(
    availability: ArCoreApk.Availability?,
    cameraGranted: Boolean,
    cameraRecovery: ARCameraPermissionRecovery,
    onOpenSettings: () -> Unit,
    onArDemoClick: (String) -> Unit,
    onCheckAgain: () -> Unit = {},
) {
    val demos = rememberListedDemos()
    val sections = remember(demos) { arLauncherSections(demos) }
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
    val home = SceneViewTokens.Home
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag(AR_LAUNCHER_LIST_TAG),
        contentPadding = PaddingValues(
            start = home.contentPadding,
            end = home.contentPadding,
            top = 12.dp,
            bottom = LIST_BOTTOM_GUTTER,
        ),
        verticalArrangement = Arrangement.spacedBy(home.rowGap),
    ) {
        item(key = "title", contentType = "title") {
            Text(
                text = stringResource(R.string.ar_experiences_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        if (statusMessage != null) {
            item(key = "status", contentType = "status") {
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
                    modifier = Modifier.fillMaxWidth().testTag(AR_LAUNCHER_HINT_TAG),
                )
            }
        }
        if (sections.featured.isNotEmpty()) {
            item(key = "featured", contentType = "section-title") {
                ArSectionTitle(stringResource(R.string.ar_featured_section))
            }
            items(sections.featured, key = { it.id }, contentType = { "demo-row" }) { demo ->
                DemoListRow(demo, onClick = { onArDemoClick(demo.id) }, style = HomeRowStyle.Fused)
            }
        }
        sections.categories.forEach { (category, demosInCategory) ->
            item(key = "section-$category", contentType = "section-title") {
                ArSectionTitle(stringResource(categoryDisplayNameRes(category)))
            }
            items(demosInCategory, key = { it.id }, contentType = { "demo-row" }) { demo ->
                DemoListRow(demo, onClick = { onArDemoClick(demo.id) }, style = HomeRowStyle.Fused)
            }
        }
        if (sections.labs.isNotEmpty()) {
            item(key = "labs", contentType = "section-title") {
                ArSectionTitle(stringResource(R.string.ar_tab_labs), Modifier.testTag(AR_LAUNCHER_LABS_TAG))
            }
            items(sections.labs, key = { it.id }, contentType = { "demo-row" }) { demo ->
                DemoListRow(demo, onClick = { onArDemoClick(demo.id) }, style = HomeRowStyle.Fused)
            }
        }
    }
}

/** Matches the Samples section headers, including the spacing around each group. */
@Composable
private fun ArSectionTitle(text: String, modifier: Modifier = Modifier) {
    val home = SceneViewTokens.Home
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.fillMaxWidth().padding(
            top = (home.sectionHeaderTopGap - home.rowGap).coerceAtLeast(0.dp),
            bottom = (home.sectionHeaderBottomGap - home.rowGap).coerceAtLeast(0.dp),
        ),
    )
}

internal const val AR_LAUNCHER_LIST_TAG = "ar-launcher-list"
internal const val AR_LAUNCHER_HINT_TAG = "ar-launcher-hint"
internal const val AR_LAUNCHER_LABS_TAG = "ar-launcher-labs"

/** Placement leads the curated picks; any non-working pick moves to Labs. */
internal val FEATURED_AR_IDS = listOf("ar-placement") + listOf(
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
