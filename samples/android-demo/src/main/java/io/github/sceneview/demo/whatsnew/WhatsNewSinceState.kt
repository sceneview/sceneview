package io.github.sceneview.demo.whatsnew

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import io.github.sceneview.demo.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** UI state for the "since you last tested" surface. */
@Stable
class WhatsNewSinceState internal constructor(
    /** Cumulative unseen sections, newest first. Empty when nothing is pending. */
    val unseen: List<WhatsNewSection>,
    /** Base version of the last acknowledged build, for the subtitle. */
    val seenVersion: String?,
    private val onMarkSeen: () -> Unit,
    /**
     * Whether the changelog and the marker have been read. Until then [unseen] is empty
     * because nothing is known yet, not because nothing is pending — a sheet shown now
     * would open blank and fill a frame later.
     */
    val isLoaded: Boolean = true,
    /** Loaded source for restoring the opened sheet after its unseen entries are acknowledged. */
    val sections: List<WhatsNewSection> = unseen,
) {
    /** Drives the About tab badge. */
    val hasUnseen: Boolean get() = unseen.isNotEmpty()

    /** Writes the marker. The only thing that does. */
    fun markSeen() = onMarkSeen()
}

/**
 * Loads the bundled changelog, establishes the fresh-install baseline, and
 * derives what this install has not been shown yet.
 *
 * Asset I/O and preference writes both run off the main thread. Inspection mode
 * (previews, Robolectric tests) short-circuits to empty for the same reason
 * the What's new card does: a preview must not churn on every release, and a
 * test environment should not depend on asset I/O.
 */
@Composable
fun rememberWhatsNewSince(): WhatsNewSinceState {
    val context = LocalContext.current
    val inspectionMode = LocalInspectionMode.current
    var sections by remember { mutableStateOf(emptyList<WhatsNewSection>()) }
    var seen by remember { mutableStateOf<WhatsNewSeen?>(null) }

    LaunchedEffect(inspectionMode) {
        if (inspectionMode) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) { loadWhatsNewSections(context.assets) }
        val marker = withContext(Dispatchers.IO) {
            // First launch after an install: silently adopt the running build,
            // pending entries included, so the surface arms from the NEXT build
            // rather than dumping the whole project history on day one.
            WhatsNewSeenStore.initialise(
                context = context,
                versionCode = BuildConfig.VERSION_CODE,
                versionName = BuildConfig.VERSION_NAME,
                entryIds = unreleasedEntryIds(loaded),
            )
        }
        sections = loaded
        seen = marker
    }

    val unseen = remember(sections, seen) { unseenSections(sections, seen) }
    return remember(unseen, seen, sections) {
        WhatsNewSinceState(
            unseen = unseen,
            seenVersion = seen?.baseVersion,
            onMarkSeen = {
                val acknowledged = WhatsNewSeen(
                    versionCode = BuildConfig.VERSION_CODE,
                    versionName = BuildConfig.VERSION_NAME,
                    entryIds = unreleasedEntryIds(sections),
                )
                WhatsNewSeenStore.markSeen(
                    context = context,
                    versionCode = acknowledged.versionCode,
                    versionName = acknowledged.versionName,
                    entryIds = acknowledged.entryIds,
                )
                seen = acknowledged
            },
            // The marker is written with the sections, so a marker means both are in.
            isLoaded = seen != null,
            sections = sections,
        )
    }
}

/** Restores an opened sheet by id after acknowledgement, retaining newest-first deduplication. */
internal fun whatsNewSheetSections(
    sections: List<WhatsNewSection>,
    entryIds: Set<String>,
): List<WhatsNewSection> {
    val emitted = mutableSetOf<String>()
    return sections.mapNotNull { section ->
        val entries = section.entries.filter { it.id in entryIds && emitted.add(it.id) }
        if (entries.isEmpty()) null else section.copy(entries = entries)
    }
}
