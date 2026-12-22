package io.github.sceneview.demo.demos


import io.github.sceneview.demo.common.demoStrings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.sceneview.demo.LocalDemoBottomChromeCover
import io.github.sceneview.demo.LocalDemoChromeBottomInset
import io.github.sceneview.demo.LocalDemoFullScreen
import io.github.sceneview.demo.R
import io.github.sceneview.demo.SETTINGS_FAB_RESERVED_SPACE
import io.github.sceneview.demo.demos.internal.ScanCopy
import io.github.sceneview.demo.theme.LocalStageChrome
import io.github.sceneview.demo.theme.SceneViewTokens
import io.github.sceneview.demo.theme.SceneViewTokens.ArOverlay
import io.github.sceneview.demo.theme.SceneViewTokens.Glass
import io.github.sceneview.demo.theme.SceneViewTokens.Radius
import io.github.sceneview.demo.theme.SceneViewTokens.Space
import io.github.sceneview.demo.theme.SceneViewTokens.Type
import io.github.sceneview.demo.theme.StageChrome

/*
 * The Rerun demo's landing, laid out as the iOS demo's (#4068) and the capture apps it answers to
 * (Polycam, Scaniverse, Reality Composer): what the demo does in one line, one primary action —
 * record your own room — the sample and "Open file" one tap away, and the sessions kept on this
 * phone as cards, each opening its replay, with Place, Share and Delete behind its menu.
 */

/** What the landing shows around the sessions list: an error to read, or a file being opened. */
internal class RerunLandingState(
    /** `null` while the list is read. */
    val sessions: List<LandingSession>?,
    val notice: String?,
    val openingFile: Boolean,
    /** A scan still being saved after its capture screen was left (#4500): it is listed when done. */
    val savingScan: Boolean = false,
    val openingExample: Boolean = false,
)

/** What the landing's controls do. */
internal class RerunLandingActions(
    val onRecord: () -> Unit,
    val onWatchSample: () -> Unit,
    val onOpenFile: () -> Unit,
    val onOpen: (LandingSession) -> Unit,
    /** Stands the session on a table in AR, as a dollhouse (#4075). */
    val onViewInAr: (LandingSession) -> Unit,
    val onDelete: (LandingSession) -> Unit,
    val onDismissNotice: () -> Unit,
)

/**
 * The landing's scrolling page, clear of the demo's header above and its settings button below.
 * It is a themed stage (#4080): ground, cards and text come from [LocalStageChrome], so the page,
 * its menu and its dialog all follow the app theme.
 *
 * The cards fade into the stage's ground before they reach the settings button (#5188): the
 * button's glass sat straight on a card mid-scroll, and its title read through the glass around
 * the glyph ("Room · … :44 AM"). The list's bottom padding ends the last card above the fade.
 */
@Composable
internal fun RerunLanding(state: RerunLandingState, actions: RerunLandingActions) {
    val listState = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        SessionsSection(state, actions, listState)
        // Full screen hides the settings button: nothing to keep clear, so no band either.
        if (!LocalDemoFullScreen.current) {
            BottomChromeFade(listState, Modifier.align(Alignment.BottomCenter))
        }
    }
}

/**
 * The stage's ground under the scaffold's bottom chrome, from the system bar up to the list's
 * bottom padding: solid up to the top of the dock band — measured, so a dock grown by the font
 * scale or a pill stacked on it stays covered — then a gradient to transparent above it.
 *
 * The gradient only draws: what shows through it still takes taps and drags. The solid band
 * hides the cards under it, so it takes a tap itself rather than opening a card the user cannot
 * see, and hands a drag to the list, which still scrolls from anywhere across its width.
 */
@Composable
private fun BottomChromeFade(listState: LazyListState, modifier: Modifier = Modifier) {
    val ground = stage.ground
    // The same edge the list's bottom padding ends its last card on.
    val band = rerunBottomClearance()
    val solid = maxOf(LocalDemoChromeBottomInset.current, SceneViewTokens.Layout.dockHeight + Space.md)
    val gradient = (band - solid).coerceAtLeast(Space.md)
    Column(modifier.fillMaxWidth().testTag(LANDING_BOTTOM_FADE_TAG)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(gradient)
                .background(Brush.verticalGradient(listOf(ground.copy(alpha = 0f), ground))),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .background(ground)
                .scrollable(listState, Orientation.Vertical, reverseDirection = true)
                .pointerInput(Unit) { detectTapGestures { } }
                .testTag(LANDING_BOTTOM_SOLID_TAG),
        ) {
            Box(Modifier.fillMaxWidth().height(solid))
            Box(Modifier.fillMaxWidth().windowInsetsBottomHeight(WindowInsets.safeDrawing))
        }
    }
}

/** The themed stage the landing is drawn on. */
private val stage: StageChrome @Composable get() = LocalStageChrome.current

@Composable
private fun LandingPage(state: RerunLandingState, actions: RerunLandingActions) {
    val scanCopy = ScanCopy(demoStrings())
    Column(verticalArrangement = Arrangement.spacedBy(Space.md)) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.xs)) {
            Text(
                text = scanCopy.LANDING_TITLE,
                style = Type.display.copy(color = stage.onGlass),
                modifier = Modifier.semantics { heading() },
            )
            Text(text = scanCopy.LANDING_BODY, style = Type.body.copy(color = stage.onGlassMuted))
        }
        RecordRoomCard(enabled = !state.openingFile, onClick = actions.onRecord)
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            GlassAction(
                icon = Icons.Rounded.PlayArrow,
                label = scanCopy.WATCH_SAMPLE,
                onClick = actions.onWatchSample,
                modifier = Modifier.weight(1f).testTag(WATCH_SAMPLE_TAG),
            )
            GlassAction(
                icon = Icons.Outlined.FileOpen,
                label = scanCopy.OPEN_FILE,
                onClick = actions.onOpenFile,
                modifier = Modifier.testTag(OPEN_FILE_TAG),
            )
        }
        // What happened to the file just opened: under the button that opened it, not
        // inside the list of sessions.
        state.notice?.let { NoticeCard(it, onDismiss = actions.onDismissNotice) }
        if (state.openingFile || state.openingExample) OpeningCard(scanCopy.OPENING_FILE)
    }
}

/**
 * The landing's primary action: the camera in its well, "Start scanning" and the privacy
 * promise under it, on the accent fill.
 */
@Composable
internal fun RecordRoomCard(enabled: Boolean = true, onClick: () -> Unit) {
    val scanCopy = ScanCopy(demoStrings())
    val shape = RoundedCornerShape(Radius.lg)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = RecordCardHeight)
            .alpha(if (enabled) 1f else MUTED_ALPHA)
            .clip(shape)
            .background(stage.accent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.md)
            .testTag(RECORD_ROOM_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        Box(
            modifier = Modifier
                .size(RecordWellSize)
                .background(stage.onAccent.copy(alpha = WELL_ALPHA), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Videocam, contentDescription = null, tint = stage.onAccent)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(text = scanCopy.RECORD, style = Type.card.copy(color = stage.onAccent))
            Text(
                text = scanCopy.PRIVACY,
                style = Type.caption.copy(color = stage.onAccent.copy(alpha = MUTED_ALPHA)),
            )
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = stage.onAccent,
        )
    }
}

/** A secondary action on glass: an icon and a label. */
@Composable
private fun GlassAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(Radius.md)
    Row(
        modifier = modifier
            .heightIn(min = GlassActionHeight)
            .clip(shape)
            .background(stage.glass)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Space.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.sm, Alignment.CenterHorizontally),
    ) {
        Icon(icon, contentDescription = null, tint = stage.onGlass)
        Text(text = label, style = Type.label.copy(color = stage.onGlass), maxLines = 1)
    }
}

/** "Your scans": the notice, the file being opened, then the cards — or the empty state. */
@Composable
private fun SessionsSection(state: RerunLandingState, actions: RerunLandingActions, listState: LazyListState) {
    val scanCopy = ScanCopy(demoStrings())
    var confirming by remember { mutableStateOf<LandingSession?>(null) }
    var sharing by remember { mutableStateOf<LandingSession?>(null) }
    val context = LocalContext.current
    // A scan copy handed to Android earlier stays in the cache for the app that reads it; the
    // next visit to 3D Scan removes it, so no photo of a room outlives its share.
    LaunchedEffect(Unit) { discardSharedScan(context) }
    val sessions = state.sessions
    // The full-width viewport receives scroll gestures, including beside the centred cards.
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(stage.ground)
            .testTag(SESSIONS_LIST_TAG)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(top = RerunHeaderClearance),
        contentPadding = PaddingValues(
            start = Space.md, end = Space.md,
            bottom = rerunBottomClearance(),
        ),
        verticalArrangement = Arrangement.spacedBy(Space.sm),
    ) {
        item(key = "intro", contentType = "intro") { LandingListItem { LandingPage(state, actions) } }
        item(key = "sessions-heading", contentType = "heading") {
            LandingListItem {
                Row {
                    Text(
                        text = scanCopy.SESSIONS_TITLE,
                        style = Type.card.copy(color = stage.onGlass),
                        modifier = Modifier.weight(1f).alignByBaseline().semantics { heading() },
                    )
                    if (!sessions.isNullOrEmpty()) {
                        Text(
                            text = scanCopy.ON_THIS_PHONE,
                            style = Type.caption.copy(color = stage.onGlassMuted),
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                }
            }
        }
        if (state.savingScan) item(key = "saving") {
            LandingListItem { OpeningCard(scanCopy.SAVING, testTag = SAVING_SCAN_TAG) }
        }
        if (sessions?.isEmpty() == true && !state.savingScan) item(key = "empty") { LandingListItem { EmptySessions() } }
        items(sessions.orEmpty(), key = { it.id }, contentType = { "session" }) { session ->
            LandingListItem {
                SessionCard(
                    session = session,
                    onOpen = { actions.onOpen(session) },
                    onShare = { sharing = session },
                    onViewInAr = { actions.onViewInAr(session) },
                    onDelete = { confirming = session },
                )
            }
        }
        item(key = "bottom-inset") {
            Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)))
        }
    }
    sharing?.let { session ->
        RerunShareSheet(session.info, onDismiss = { sharing = null })
    }
    confirming?.let { session ->
        val destructive = MaterialTheme.colorScheme.error
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text(scanCopy.deleteTitle(session.info.title)) },
            text = { Text(scanCopy.DELETE_DETAIL) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirming = null
                        // A copy shared earlier goes with the scan it was made from.
                        discardSharedScan(context)
                        actions.onDelete(session)
                    },
                ) { Text(scanCopy.DELETE, color = destructive) }
            },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text(stringResource(R.string.hd_pack_dialog_cancel)) } },
        )
    }
}

/** Constrain card content without narrowing the list's scrollable viewport. */
@Composable
private fun LandingListItem(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = RerunPageMaxWidth).fillMaxWidth()) { content() }
    }
}

@Composable
private fun NoticeCard(text: String, onDismiss: () -> Unit) {
    LandingCard(background = ArOverlay.accentRecord.copy(alpha = NOTICE_ALPHA), testTag = NOTICE_TAG) {
        Text(text = text, style = Type.body.copy(color = stage.onGlass), modifier = Modifier.weight(1f))
        IconButton(onClick = onDismiss) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = stringResource(R.string.scan_close),
                tint = stage.onGlassMuted,
            )
        }
    }
}

@Composable
private fun OpeningCard(text: String, testTag: String = OPENING_TAG) {
    LandingCard(background = stage.glass, testTag = testTag) {
        CircularProgressIndicator(
            modifier = Modifier.size(ProgressSize),
            color = stage.accent,
            strokeWidth = ProgressStroke,
        )
        Text(text = text, style = Type.body.copy(color = stage.onGlass))
    }
}

/** A row of the sessions section: glass, rounded, its content spaced like a card. */
@Composable
private fun LandingCard(
    background: Color,
    testTag: String,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = GlassActionHeight)
            .clip(RoundedCornerShape(Radius.md))
            .background(background)
            .padding(horizontal = Space.md, vertical = Space.xs)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
        content = content,
    )
}

/** No session yet: a dashed outline where the cards will be, and what goes there. */
@Composable
private fun EmptySessions() {
    val scanCopy = ScanCopy(demoStrings())
    val dash = stage.onGlassMuted.copy(alpha = DASH_ALPHA)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val stroke = Glass.borderWidth.toPx()
                drawRoundRect(
                    color = dash,
                    cornerRadius = CornerRadius(Radius.md.toPx()),
                    style = Stroke(
                        width = stroke,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(DASH.toPx(), DASH.toPx())),
                    ),
                )
            }
            .padding(Space.md)
            .testTag(SESSIONS_EMPTY_TAG),
        verticalArrangement = Arrangement.spacedBy(Space.xs),
    ) {
        Text(text = scanCopy.SESSIONS_EMPTY_TITLE, style = Type.card.copy(color = stage.onGlass))
        Text(text = scanCopy.SESSIONS_EMPTY, style = Type.body.copy(color = stage.onGlassMuted))
    }
}

/**
 * A kept session: its first photo, its title, when and where it came from, and its figures —
 * opening its replay on a tap, with Place (#4075), Share and Delete behind the menu.
 */
@Composable
private fun SessionCard(
    session: LandingSession,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onViewInAr: () -> Unit,
    onDelete: () -> Unit,
) {
    val scanCopy = ScanCopy(demoStrings())
    val info = session.info
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .background(stage.glass)
            .clickable(role = Role.Button, onClickLabel = "Open", onClick = onOpen)
            .padding(start = Space.sm, top = Space.sm, bottom = Space.sm)
            .testTag(SESSION_ROW_TAG),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.md),
    ) {
        SessionThumbnail(session)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.xs / 2)) {
            Text(
                text = info.title,
                style = Type.card.copy(color = stage.onGlass),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = session.origin,
                style = Type.caption.copy(color = stage.onGlassMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = session.figures,
                style = Type.caption.copy(color = stage.onGlassMuted),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.testTag(SESSION_MENU_TAG)) {
                Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.ui_more_for_1_s , info.title), tint = stage.onGlass)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.scan_place)) },
                    leadingIcon = { Icon(Icons.Outlined.ViewInAr, contentDescription = null) },
                    onClick = {
                        menu = false
                        onViewInAr()
                    },
                    modifier = Modifier.testTag(SESSION_VIEW_IN_AR_TAG),
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.scan_share)) },
                    leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                    onClick = {
                        menu = false
                        onShare()
                    },
                )
                val destructive = MaterialTheme.colorScheme.error
                DropdownMenuItem(
                    text = { Text(scanCopy.DELETE, color = destructive) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = destructive) },
                    onClick = {
                        menu = false
                        onDelete()
                    },
                )
            }
        }
    }
}

/**
 * A kept session's thumbnail: its first photo; for a scan kept without photos, its points seen
 * from above on the accent's tonal well, the path walked over them (#4680); the 3D Scan glyph on
 * that same well when there is nothing to draw. Never an empty square.
 */
@Composable
private fun SessionThumbnail(session: LandingSession) {
    val photo = session.thumbnail
    val footprint = session.footprint
    val chrome = stage
    Box(
        modifier = Modifier
            .size(ThumbnailSize)
            .clip(RoundedCornerShape(Radius.sm))
            .background(if (photo != null) chrome.ground else chrome.accent.copy(alpha = WELL_ALPHA)),
        contentAlignment = Alignment.Center,
    ) {
        when {
            photo != null -> Image(
                bitmap = photo,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(ThumbnailSize),
            )
            footprint != null -> Canvas(modifier = Modifier.size(ThumbnailSize)) {
                val side = size.minDimension
                val dot = FootprintDot.toPx()
                val points = footprint.points
                var i = 0
                while (i < points.size) {
                    drawRect(
                        color = chrome.accent.copy(alpha = FOOTPRINT_POINT_ALPHA),
                        topLeft = Offset(points[i] * side - dot / 2, points[i + 1] * side - dot / 2),
                        size = Size(dot, dot),
                    )
                    i += 2
                }
                val path = footprint.path
                if (path.size >= 4) {
                    val line = Path().apply {
                        moveTo(path[0] * side, path[1] * side)
                        var j = 2
                        while (j < path.size) {
                            lineTo(path[j] * side, path[j + 1] * side)
                            j += 2
                        }
                    }
                    drawPath(line, color = chrome.onGlass, style = Stroke(width = FootprintPath.toPx()))
                }
            }
            else -> Icon(
                Icons.Outlined.ViewInAr,
                contentDescription = null,
                tint = chrome.accent,
                modifier = Modifier.size(Space.lg),
            )
        }
    }
}

/** The demo header's row — back button and title — which the page scrolls under. */
/** What the header's pills take at the top of a Room Scan page: the landing's and the plan's. */
internal val RerunHeaderClearance = SceneViewTokens.Layout.touchTarget + Space.md * 2

/**
 * A 3D Scan page's scroll (#4535): its viewport starts under the status bar and the header, so
 * what scrolls up is cut at the header's bottom edge instead of passing under the title and the
 * clock. The bottom stays inside the scroll: the last row scrolls clear of the settings button.
 */
@Composable
internal fun Modifier.rerunPageScroll(): Modifier = this
    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
    .padding(top = RerunHeaderClearance)
    .verticalScroll(rememberScrollState())
    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
    // The list ends a gutter above everything the scaffold floats at the bottom — the mode pill
    // and the settings button — so its last row scrolls clear.
    .padding(bottom = rerunBottomClearance())

/**
 * What a 3D Scan page keeps clear at the bottom, above the system bar: everything the scaffold
 * floats there and a gutter. In full screen the scaffold floats nothing, and the gutter is left.
 */
@Composable
internal fun rerunBottomClearance(): Dp = if (LocalDemoFullScreen.current) {
    Space.md
} else {
    maxOf(SETTINGS_FAB_RESERVED_SPACE, LocalDemoBottomChromeCover.current) + Space.md
}

/** The widest a Room Scan page of text is laid out: the landing's and the plan's. */
internal val RerunPageMaxWidth = 560.dp
private val RecordCardHeight = Space.x4l
private val RecordWellSize = 56.dp
private val GlassActionHeight = 56.dp
private val ThumbnailSize = Space.x3l


/** A point of a footprint thumbnail, and the path walked over them (#4680). */
private val FootprintDot = 1.5.dp
private val FootprintPath = 1.5.dp
private const val FOOTPRINT_POINT_ALPHA = 0.7f
private val ProgressSize = 20.dp
private val ProgressStroke = 2.dp
private val DASH = 6.dp
private const val WELL_ALPHA = 0.12f
private const val MUTED_ALPHA = 0.72f
private const val NOTICE_ALPHA = 0.24f
private const val DASH_ALPHA = 0.6f

internal const val WATCH_SAMPLE_TAG = "ar_rerun_watch_sample"
internal const val OPEN_FILE_TAG = "ar_rerun_open_file"
internal const val SESSIONS_EMPTY_TAG = "ar_rerun_sessions_empty"
internal const val SESSION_ROW_TAG = "ar_rerun_session_row"
internal const val SESSION_MENU_TAG = "ar_rerun_session_menu"
internal const val SESSION_VIEW_IN_AR_TAG = "ar_rerun_session_view_in_ar"
internal const val RECORD_ROOM_TAG = "ar_rerun_record_room"
internal const val NOTICE_TAG = "ar_rerun_notice"
internal const val OPENING_TAG = "ar_rerun_opening"
internal const val SAVING_SCAN_TAG = "ar_rerun_saving_scan"

internal const val SESSIONS_LIST_TAG = "ar_rerun_sessions_list"
internal const val LANDING_BOTTOM_FADE_TAG = "ar_rerun_landing_bottom_fade"
internal const val LANDING_BOTTOM_SOLID_TAG = "ar_rerun_landing_bottom_solid"
