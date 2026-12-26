package io.github.sceneview.demo

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.sceneview.demo.fragments.GeneratedDemos

/**
 * Runtime status of a demo as observed on the audited device matrix
 * (Pixel emulators + Pixel 9 hardware in `.claude/scripts/qa-android-demos.sh`).
 * Drives the badge rendered on the demo card on the home grid so users
 * see honest expectations rather than a uniformly green list that lies.
 */
enum class DemoStatus {
    /** Verified working on the audit device matrix. */
    Working,

    /** Known visual or interaction regression — surfaced with a yellow badge. */
    KnownIssue,

    /** Compiles but not yet wired up to a real implementation. */
    ComingSoon,

    /**
     * Newly shipped feature awaiting on-device review sign-off — surfaced with an
     * "In review" chip so testers know exactly which demos to exercise on the
     * store build. Flip to [Working] once the review pass validates it.
     */
    InReview,
}

/**
 * Whether the "In review" chip may be drawn.
 *
 * [DemoStatus.InReview] is a *process* state, addressed to whoever runs the
 * on-device review pass: it says "exercise this one before sign-off". Its KDoc
 * says as much — "so testers know exactly which demos to exercise". The chip was
 * nevertheless rendered unconditionally, so it shipped to the Play Store, where
 * "In review" reads to a user as *this demo may be broken* — the opposite of the
 * honest-expectations job the badge set was built for.
 *
 * The status itself stays: it is what drives the "New in this build — try them"
 * section, which is written for users. Only the internal vocabulary is gated.
 * #3237
 */
val IN_REVIEW_BADGE_VISIBLE: Boolean
    get() = BuildConfig.DEBUG

/**
 * One entry in the curated demo list shown on the Showcase (home) tab.
 *
 * String content is referenced through Android resources to keep literals
 * out of code and defined in a single place. The sample app is English-only
 * by design — see #1294. Closes #1099 / #955.
 *
 * @param id          Stable identifier used by the deep-link router
 *                    (`sceneview://demo/<id>`) and as a Compose key.
 * @param sourcePath  Kotlin implementation path relative to the Android demo module.
 * @param recipe      The copyable sample behind "Get the code": the name, without `.md`, of the
 *                    `samples/recipes/` file whose `**Demo:**` line names this demo, or `null` when
 *                    no recipe shows it. `tools/test-recipe-pages.mjs` checks both directions.
 * @param titleRes    Short headline shown on the card — resolved with
 *                    [androidx.compose.ui.res.stringResource] at the call site.
 * @param subtitleRes One-line description rendered under [titleRes].
 * @param category    Stable category key. Used as a map key when grouping
 *                    demos and to look up the per-category accent colour —
 *                    see [categoryDisplayNameRes] for the display header label.
 * @param icon        Legacy registry metadata. Demo artwork comes exclusively from
 *                    [DemoPreviews], including an explicit missing-image state.
 * @param order       Editorial position on the home grid — unique, lower
 *                    renders first. Since #2239 it also carries the section
 *                    layout: sections run in [DEMO_CATEGORIES] order and a
 *                    category's demos are contiguous inside it, so the grid
 *                    can draw one header per section by watching for the
 *                    boundary. Within a section, the flagship and most recently
 *                    reworked demos lead, older demos follow, and coming-soon /
 *                    known-issue demos close it.
 *                    `collate-demos.sh` sorts on it and
 *                    [io.github.sceneview.demo.DemoRegistryIntegrityTest]
 *                    asserts uniqueness *and* contiguity.
 * @param tags        Capability keywords ("gltf", "hdr", "depth", …) matched
 *                    by the home search field alongside title, subtitle and
 *                    category. Never shown; never empty.
 * @param status      See [DemoStatus]. Defaults to [DemoStatus.Working].
 * @param addedIn     Release this demo **first shipped in**, e.g. `"4.35.0"`.
 *                    Required on every demo and drives the "New" marker — see
 *                    [DemoFreshness]. Back-filled from git history (the first
 *                    release tag containing the demo's first commit). Work
 *                    merged between two releases declares the next version,
 *                    which may be one minor ahead of `VERSION_NAME` until the
 *                    release bump. See [DemoFreshness].
 * @param updatedIn   Release in which this demo's **user-visible behaviour**
 *                    last changed — a rebuild, a new control, a fixed render.
 *                    Drives the "Updated" marker. Not "any commit that touched
 *                    the file": a refactor, a lint fix or a dependency bump
 *                    does not move it, or the marker would be on half the grid
 *                    permanently and would mean nothing. `null` when the demo
 *                    has not changed visibly since [addedIn].
 */
data class DemoEntry(
    val id: String,
    @StringRes val titleRes: Int,
    @StringRes val subtitleRes: Int,
    val category: String,
    val icon: ImageVector,
    val order: Int,
    val tags: Set<String>,
    val addedIn: String,
    val status: DemoStatus = DemoStatus.Working,
    val updatedIn: String? = null,
    // Last and optional so a test fixture can omit it; every registered demo declares one
    // (DemoRegistryIntegrityTest).
    val sourcePath: String? = null,
    val recipe: String? = null,
    // The modes of a card with a `DemoModeHost`. The recipe of each is its own (DemoModeCodeTest).
    val modes: List<DemoMode> = emptyList(),
) {
    /** The recipe's page on the site: the dependency, a prompt and one Kotlin file to paste. */
    val recipeUrl: String?
        get() = recipe?.let { "https://sceneview.dev/docs/recipes/$it/" }

    val sourceUrl: String?
        get() = sourcePath?.let { "https://github.com/sceneview/sceneview/blob/main/samples/android-demo/$it" }
}

/**
 * Stable category keys — they are map keys and registry filters, never
 * shown to the user. Use [categoryDisplayNameRes] to obtain the display
 * header label.
 *
 * A category is also a **section** on the home grid: the grid draws one header
 * per category in [DEMO_CATEGORIES] order, so a category boundary is something
 * the user sees rather than only a filter chip. Two rules follow, and
 * [io.github.sceneview.demo.DemoRegistryIntegrityTest] enforces them: every
 * category holds at least one demo (a header with nothing under it is a lie),
 * and [DemoEntry.order] keeps a category's demos contiguous (a section that
 * restarts further down the grid is not a section).
 *
 * Six sections follow the discovery tree. Existing keys and analytics slugs stay
 * stable; display names come from resources. Play & feel adds its own key.
 */
object DemoCategory {
    /** Models & cameras — view, navigate, select and animate. */
    const val VIEW_3D = "View 3D"

    /** Scenes covering geometry, lighting, panels, and sound. */
    const val CREATE = "Create & Record"

    /** Play & feel — interactive worlds, physical play and drawing. */
    const val PLAY = "Play & Feel"

    /** Put virtual content in the real room and keep it there — planes, poses, anchors. */
    const val PLACE_AR = "Place in AR"

    /** Read the room and the people in it — tracking, depth, point clouds, meshes, semantics. */
    const val UNDERSTAND = "Understand the World"

    /** Developer tools — renderer diagnostics, depth inspection and integrations. */
    const val DEV_TOOLS = "Developer Tools"

    /** Stable `sample_open.category` value, independent of the user-facing section label. */
    fun slug(category: String): String = when (category) {
        CREATE -> "create"
        PLAY -> "play"
        DEV_TOOLS -> "dev_tools"
        PLACE_AR -> "place_ar"
        VIEW_3D -> "view_3d"
        UNDERSTAND -> "understand"
        else -> "unknown"
    }
}

/** Ordered category keys for discovery chips and permanent catalogue sections. */
val DEMO_CATEGORIES = listOf(
    DemoCategory.VIEW_3D,
    DemoCategory.CREATE,
    DemoCategory.PLAY,
    DemoCategory.PLACE_AR,
    DemoCategory.UNDERSTAND,
    DemoCategory.DEV_TOOLS,
)

/**
 * The sections whose demos are AR demos.
 *
 * Every "is this an AR demo?" question goes through [isArDemo] rather than
 * re-listing these keys at each call site.
 */
val AR_CATEGORIES: Set<String> = setOf(
    DemoCategory.PLACE_AR,
    DemoCategory.UNDERSTAND,
)

/**
 * AR diagnostics, integrations and mixed 3D/AR voyages retain their AR routing outside AR sections.
 * Editorial categories must not make their camera-permission gate disappear.
 */
private val AR_DEMOS_OUTSIDE_AR_SECTIONS: Set<String> = setOf(
    "meshy-voyage",
    "ar-plane-node",
    "ar-surfaces",
    "ar-depth-visualization",
    "ar-point-cloud",
    "ar-raw-depth-point-cloud",
    "ar-image-stabilization",
    "ar-cloud-anchor",
    "ar-geospatial-anchors",
    "ar-ml-object-label",
    "ar-xr",
)

/** Whether this demo runs on ARCore — see [AR_CATEGORIES]. */
val DemoEntry.isArDemo: Boolean
    get() = category in AR_CATEGORIES || id in AR_DEMOS_OUTSIDE_AR_SECTIONS

/**
 * AR demos whose first screen needs no camera, so the route must not ask for it.
 *
 *  - `ar-rerun` opens on a landing page, and its sample replay, saved sessions and shared
 *    `.svscan` / `.rrd` files play without a camera. It gates its two camera screens
 *    (live capture, room dollhouse) itself.
 *  - `ar-placement` opens on a model chooser with a "View in 3D" way out. It gates its
 *    camera phase itself.
 *  - `ar-splat-room` is the Rerun demo opened on its room dollhouse, which has a 3D view,
 *    a list of recordings and an empty state that need no camera. Its AR view is gated by
 *    the dollhouse screen itself (#4460).
 *  - `ar-xr` renders reference poses on a phone and never opens the camera.
 *  - `ar-cloud-anchor` can open directly in Collaborative. Only Cloud Anchors needs a camera.
 *  - `meshy-voyage` opens in a 3D studio and gates its live AR stage during the warp.
 *
 * Someone who refused the camera must still reach those screens (#4139 review).
 */
internal val AR_DEMOS_WITHOUT_CAMERA_ON_ENTRY: Set<String> = setOf(
    // Opens in orbit; its AR stage owns the permission gate at the cut.
    "meshy-voyage",
    "ar-placement",
    "ar-rerun",
    "ar-splat-room",
    "ar-xr",
    "ar-cloud-anchor",
)

/**
 * Whether opening this demo opens the camera straight away — the demos `DemoRouter` puts
 * behind the camera-permission gate before they can mount an AR session.
 */
val DemoEntry.opensCameraOnEntry: Boolean
    get() = isArDemo && id !in AR_DEMOS_WITHOUT_CAMERA_ON_ENTRY

/**
 * Maps a stable category key to its display-name resource ID.
 * Unknown keys fall back to [R.string.category_view_3d] (safe default — never
 * surfaces a raw key like "Understand the World" to the user).
 */
@StringRes
fun categoryDisplayNameRes(category: String): Int = when (category) {
    DemoCategory.VIEW_3D -> R.string.category_view_3d
    DemoCategory.CREATE -> R.string.category_create
    DemoCategory.PLAY -> R.string.category_play
    DemoCategory.PLACE_AR -> R.string.category_place_ar
    DemoCategory.UNDERSTAND -> R.string.category_understand
    DemoCategory.DEV_TOOLS -> R.string.category_dev_tools
    else -> R.string.category_view_3d
}

/**
 * Every demo surfaced on the Samples tab and routable through the deep-link
 * router. Sourced from the append-only per-demo fragments under
 * `io.github.sceneview.demo.fragments` — see
 * [io.github.sceneview.demo.fragments.DemoFragment] for the registration
 * pattern and [io.github.sceneview.demo.fragments.GeneratedDemos] for the
 * collator output. Adding a demo means dropping one new fragment file in that
 * package and running `samples/android-demo/scripts/collate-demos.sh`; no edit
 * to this file or to [io.github.sceneview.demo.MainActivity] is needed (#1797).
 */
val ALL_DEMOS: List<DemoEntry> = GeneratedDemos.all
