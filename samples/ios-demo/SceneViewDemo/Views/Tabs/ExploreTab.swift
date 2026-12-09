import SwiftUI
import RealityKit
import SceneViewSwift
#if os(iOS)
import QuickLook
#endif

/// Model data for the gallery.
struct ModelItem: Identifiable, Hashable {
    let id: String
    let name: String
    let icon: String
    let asset: String
    let scale: Float
    let category: ModelCategory

    func hash(into hasher: inout Hasher) { hasher.combine(id) }
    static func == (lhs: ModelItem, rhs: ModelItem) -> Bool { lhs.id == rhs.id }

    static let all: [ModelItem] = [
        // Vehicles (the Lamborghini, Shelby Cobra, BMW M3 E30, Mercedes AMG and
        // Audi TT were dropped: their licences were non-commercial or unknown.)
        ModelItem(id: "red_car",              name: "Red Car",       icon: "car.fill",         asset: "red_car",              scale: 1.0, category: .vehicles),
        ModelItem(id: "ferrari_f40",          name: "Ferrari F40",   icon: "car.side.fill",    asset: "ferrari_f40",          scale: 0.6, category: .vehicles),
        ModelItem(id: "porsche_911",          name: "Porsche 911",   icon: "car.rear.fill",    asset: "porsche_911",          scale: 0.6, category: .vehicles),
        ModelItem(id: "fiat_punto",           name: "Fiat Punto",    icon: "car.side.fill",    asset: "fiat_punto",           scale: 0.7, category: .vehicles),
        ModelItem(id: "tesla_cybertruck",     name: "Cybertruck",    icon: "truck.box.fill",   asset: "tesla_cybertruck",     scale: 0.6, category: .vehicles),
        ModelItem(id: "cyberpunk_car",        name: "Cyberpunk Car", icon: "bolt.car.fill",    asset: "cyberpunk_car",        scale: 0.8, category: .vehicles),
        ModelItem(id: "cyberpunk_hovercar",   name: "Hovercar",      icon: "airplane",         asset: "cyberpunk_hovercar",   scale: 0.6, category: .vehicles),

        // Creatures (`animated_dragon` left in #1152's IPA slim-down; its
        // stand-in, a CC-BY-NC dragon, was dropped for its licence.)
        ModelItem(id: "phoenix_bird",        name: "Phoenix",           icon: "bird.fill",         asset: "phoenix_bird",        scale: 0.8, category: .creatures),
        ModelItem(id: "animated_butterfly",  name: "Butterfly",         icon: "sparkles",          asset: "animated_butterfly",  scale: 0.8, category: .creatures),
        ModelItem(id: "mosquito_amber",      name: "Mosquito in Amber", icon: "ant.fill",          asset: "mosquito_amber",      scale: 1.0, category: .creatures),
        ModelItem(id: "cyberpunk_character", name: "Cyber Guy",         icon: "figure.run",        asset: "cyberpunk_character", scale: 0.7, category: .creatures),

        // Objects
        ModelItem(id: "game_boy_classic", name: "Game Boy",       icon: "gamecontroller.fill",    asset: "game_boy_classic", scale: 0.8, category: .objects),
        ModelItem(id: "ps5_dualsense",    name: "PS5 Controller", icon: "gamecontroller",         asset: "ps5_dualsense",    scale: 0.8, category: .objects),
        ModelItem(id: "nike_air_jordan",  name: "Air Jordan",     icon: "shoe.fill",              asset: "nike_air_jordan",  scale: 0.8, category: .objects),
        ModelItem(id: "fantasy_book",     name: "Fantasy Book",   icon: "book.fill",              asset: "fantasy_book",     scale: 0.7, category: .objects),
        ModelItem(id: "khronos_lantern",  name: "Lantern",        icon: "lightbulb.fill",         asset: "khronos_lantern",  scale: 1.0, category: .objects),

        // Scenes
        ModelItem(id: "tree_scene",           name: "Tree Scene",  icon: "tree.fill",      asset: "tree_scene",           scale: 0.6, category: .scenes),
        ModelItem(id: "ship_in_clouds",       name: "Ship in Sky", icon: "cloud.fill",     asset: "ship_in_clouds",       scale: 0.5, category: .scenes),
        ModelItem(id: "earthquake_california", name: "Earthquake", icon: "waveform.path",  asset: "earthquake_california", scale: 0.4, category: .scenes),
    ]
}

enum ModelCategory: String, CaseIterable {
    case vehicles = "Vehicles"
    case creatures = "Creatures"
    case objects = "Objects"
    case scenes = "Scenes"
    case favorites = "Favorites"

    var gradientColors: [Color] {
        switch self {
        case .vehicles:  return [Color.blue.opacity(0.3), Color.cyan.opacity(0.15)]
        case .creatures: return [Color.orange.opacity(0.3), Color.yellow.opacity(0.15)]
        case .objects:   return [Color.purple.opacity(0.3), Color.pink.opacity(0.15)]
        case .scenes:    return [Color.green.opacity(0.3), Color.teal.opacity(0.15)]
        case .favorites: return [Color.red.opacity(0.3), Color.pink.opacity(0.15)]
        }
    }

    var iconColor: Color {
        switch self {
        case .vehicles:  return .blue
        case .creatures: return .orange
        case .objects:   return .purple
        case .scenes:    return .green
        case .favorites: return .red
        }
    }
}

/// What one feed load was asked for: the catalog and the Animated filter.
struct ExploreFeedRequestKey: Equatable {
    let source: ModelSourceId
    let animatedOnly: Bool
}

/// The browse feeds and their loading flags, with the rule that keeps an old
/// request from changing what a newer one shows.
///
/// Two loads can overlap: `.task(id:)` restarts on a source switch or an
/// Animated toggle while the previous run is still unwinding, and Retry starts
/// an unstructured `Task` that nothing cancels. Each effective load therefore
/// takes a generation and remembers the key it was asked for. Only the newest
/// generation, still matching the selection on screen, may publish its feeds
/// or switch the loading indicator off.
@MainActor
@Observable
final class ExploreFeedsModel {
    private(set) var feedsByKind: [FeedKind: [GalleryModel]] = [:]
    private(set) var isLoading = false
    private(set) var keyRejected = false
    private(set) var feedsUnreachable = false
    private(set) var failedFeeds: Set<FeedKind> = []

    /// How long one feed may take before the tab stops waiting for it. It
    /// bounds each feed request, not the whole load.
    static let feedTimeout: Duration = .seconds(15)

    @ObservationIgnored private var generation = 0
    private let timeout: Duration

    init(feedTimeout: Duration = ExploreFeedsModel.feedTimeout) {
        timeout = feedTimeout
    }

    /// Drops the feeds on screen ahead of a reload with another filter.
    func clearFeeds() {
        feedsByKind = [:]
    }

    /// Drops everything the previous catalog left behind.
    func resetForSourceSwitch() {
        feedsByKind = [:]
        failedFeeds = []
        keyRejected = false
    }

    /// A 401/403 met outside the feeds (search) shows the same banner.
    func latchKeyRejected() {
        keyRejected = true
    }

    /// Whether the load of `generation`, asked for `key`, may still write:
    /// no newer load has started and the selection has not moved on.
    static func isCurrent(
        generation: Int, latest: Int,
        key: ExploreFeedRequestKey, selection: ExploreFeedRequestKey
    ) -> Bool {
        generation == latest && key == selection
    }

    /// (Re)load the feed the rail shows. Explore shows one feed, so it fetches
    /// one: the source's feeds in order (Trending first), stopping at the first
    /// that comes back with models. A degraded feed (network blip, rate limit,
    /// decode error) only moves on to the next one.
    ///
    /// A Sketchfab 401/403 flips `keyRejected` so the banner shows instead of the
    /// feed silently self-hiding. Pass `force: true` from pull-to-refresh and
    /// Retry. `selection` answers with what is selected at the time it is called.
    func load(
        source: any ModelSource,
        animatedOnly: Bool,
        force: Bool = false,
        selection: () -> ExploreFeedRequestKey
    ) async {
        guard !Task.isCancelled else { return }
        // The `.task(id:)` re-runs on source/animated change; skip a redundant
        // reload when we already have feeds and this isn't a manual refresh.
        if !force && !feedsByKind.isEmpty { return }
        generation += 1
        let loadGeneration = generation
        let key = ExploreFeedRequestKey(source: source.id, animatedOnly: animatedOnly)
        isLoading = true
        keyRejected = false
        feedsUnreachable = false
        // A stale load leaves the indicator to the load that replaced it: the
        // key only changes together with a restart of the feeds `.task(id:)`.
        defer {
            if Self.isCurrent(generation: loadGeneration, latest: generation,
                              key: key, selection: selection()) {
                isLoading = false
            }
        }

        let animated = animatedOnly && source.supportsAnimatedFilter
        var byKind: [FeedKind: [GalleryModel]] = [:]
        var failedKinds: Set<FeedKind> = []
        var rejected = false
        var failures = 0
        for kind in source.feedKinds {
            do {
                // A source that never answers (simulator with no route,
                // captive portal, stalled TLS) used to keep the heading
                // spinner alive forever — `URLSession.shared` only
                // gives up after 60 s of *silence*, not of waiting.
                let models = try await ExploreFeedLoad.withTimeout(timeout) {
                    try await source.feed(kind: kind, animatedOnly: animated, limit: 10)
                }
                byKind[kind] = models
                if !models.isEmpty { break }
            } catch let SketchfabError.requestFailed(statusCode)
                where statusCode == 401 || statusCode == 403 {
                // A rejected key fails every Sketchfab feed the same way.
                byKind[kind] = []
                failedKinds.insert(kind)
                rejected = true
                break
            } catch {
                byKind[kind] = []
                failedKinds.insert(kind)
                failures += 1
            }
        }

        // Ignore a stale result: a cancelled load (the `.task(id:)` restarted on
        // an Animated toggle), a load a newer one replaced (a Retry still in
        // flight), or a source or filter switched mid-flight.
        guard !Task.isCancelled,
              Self.isCurrent(generation: loadGeneration, latest: generation,
                             key: key, selection: selection())
        else { return }
        feedsByKind = byKind
        failedFeeds = failedKinds
        keyRejected = rejected
        feedsUnreachable = ExploreFeedLoad.isUnreachable(
            feedCount: byKind.count, failures: failures, rejected: rejected)
    }
}

/// The main Explore tab — Liquid Glass discovery hub for 3D models.
///
/// Layout follows the SceneView design system (iOS Liquid Glass — see DESIGN.md):
/// - Search, then Android's `ExploreBody` order: the "Trending in 3D" rail,
///   "Browse by source" with the Animated filter, and "Try a demo".
/// - A search replaces those three with its results.
struct ExploreTab: View {
    @State private var searchText = ""
    @State private var selectedModel: ModelItem?
    /// The source-agnostic model the user tapped — pushes `GalleryModelViewerScreen`.
    @State private var viewingModel: GalleryModel?

    // Multi-source resilience (#2645 / #2700): the tab browses whichever catalog
    // the user picks (Sketchfab | Poly Haven on iOS, #3789), remembering the
    // last choice. A single degraded source never blanks the tab — the picker +
    // the samples row + the other sources stay usable.
    @State private var sources = GallerySourcesRegistry()
    /// Feeds keyed by the selected source's advertised `FeedKind`s (each source
    /// exposes its own subset — Poly Haven has no "staff picks", for instance).
    /// The feeds and their flags live in `ExploreFeedsModel`, which keeps a
    /// superseded load from writing over the current one.
    @State private var feeds = ExploreFeedsModel()
    private var feedsByKind: [FeedKind: [GalleryModel]] { feeds.feedsByKind }
    private var isLoadingFeeds: Bool { feeds.isLoading }
    /// `true` once a Sketchfab feed/search fails with HTTP 401/403 — the key is
    /// present but rejected. Drives the disabled banner so the user sees an
    /// explanation instead of a silently empty feed. Reset on every (re)load and
    /// on source switch. A missing key simply drops Sketchfab from the picker
    /// (no banner), matching the Android behaviour (#2095 / #2645).
    private var keyRejected: Bool { feeds.keyRejected }
    /// `true` when every feed of the selected source failed to load — timed out,
    /// offline, 5xx. Distinct from "loaded and empty": the browse area then says
    /// so in one card with a Retry, above the bundled carousel, instead of the
    /// heading spinner spinning until the process dies (#3766 P2 §2).
    private var feedsUnreachable: Bool { feeds.feedsUnreachable }
    /// The feeds whose last load failed (timed out, offline, 5xx, key refused).
    /// Each one keeps its heading and says so, instead of vanishing (#3789).
    private var failedFeeds: Set<FeedKind> { feeds.failedFeeds }
    @State private var showSketchfabDisabledInfo = false
    /// When `true`, the Sketchfab feeds filter to `animated=true` (skeletal rigs).
    /// Ignored by the CC sources, which don't expose the flag.
    @State private var animatedOnly = false
    /// The demo opened from that row, shown in the home's `DemoCover`.
    @State private var trialDemo: DemoItem?

    // Search query + state machine (#3586). The four states the results area can
    // be in — browse feeds, loading, no results, unreachable catalog — live in
    // `ExploreSearchModel` so they are one enum instead of a combination of
    // `@State` flags, and so they are unit-testable without a view or a network
    // (`SceneViewDemoTests/ExploreSearchModelTests.swift`). `searchText` stays
    // here: it is the field's binding and nothing else.
    @State private var search = ExploreSearchModel()

    /// Focus for the inline field used in `embedded` mode (see `inlineSearchField`).
    @FocusState private var inlineSearchFocused: Bool

    /// Shared namespace for the iOS 18 zoom transition: the "Try a demo"
    /// card grows into its demo cover. The model viewers push plainly.
    @Namespace private var heroNamespace
    private let favoritesManager = FavoritesManager.shared

    /// The currently selected source (Sketchfab | Poly Haven).
    private var selectedSource: any ModelSource { sources.selected }
    private var isSearching: Bool { search.isSearching }
    private var allFeedsEmpty: Bool {
        selectedSource.feedKinds.allSatisfy { (feedsByKind[$0] ?? []).isEmpty }
    }

    /// The one feed Explore shows as its rail — Android's `TrendingRail` input:
    /// the first feed, in the source's order (Trending first), that came back
    /// with models; else the source's first feed, so a failure still has a
    /// heading. `loadFeeds` stops at that feed.
    private var trendingRailKind: FeedKind? {
        let kinds = selectedSource.feedKinds
        return kinds.first { !(feedsByKind[$0] ?? []).isEmpty } ?? kinds.first
    }

    /// Curated featured set — first 6 bundled models, picked for visual variety.
    /// Used as fallback when no Sketchfab API key is configured.
    /// The creature slot is the CC-BY Phoenix: `animated_dragon` left the
    /// bundle in #1152 and its stand-in, a CC-BY-NC dragon, was dropped.
    private var featuredModels: [ModelItem] {
        let ids = ["ferrari_f40", "phoenix_bird", "cyberpunk_character",
                   "game_boy_classic", "fantasy_book", "tree_scene"]
        return ids.compactMap { id in ModelItem.all.first { $0.id == id } }
    }

    /// `true` when pushed onto another `NavigationStack` (the Showcase tab's
    /// "Browse online models" card): the gallery then reuses that stack
    /// instead of nesting its own. `false` (default) for the standalone tab /
    /// sheet form, which owns a stack.
    var embedded: Bool = false

    var body: some View {
        if embedded {
            content
        } else {
            NavigationStack { content }
        }
    }

    private var content: some View {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 28) {
                    // "Sketchfab unavailable" banner — only when the selected
                    // source is Sketchfab and its key was rejected at runtime
                    // (401/403). A missing key drops Sketchfab from the picker, so
                    // this never fires in that case. Outlined (not error-colored):
                    // the tab is degraded but functional (other sources work).
                    if selectedSource.id == .sketchfab && keyRejected {
                        sketchfabDisabledBanner
                    }

                    // Android's `ExploreBody` order: the trending rail, then
                    // "Browse by source" with the Animated filter, then "Try a
                    // demo". A search replaces all three with its results. No
                    // Categories or Recent searches section: Android removed both
                    // (#2237) and iOS follows.
                    if isSearching {
                        searchResultsSection
                    } else {
                        // One rail: Trending, or the first feed of the source that
                        // came back non-empty — Android's `TrendingRail`. A feed
                        // that failed or came back empty says so under its heading
                        // (#3789); if every feed is empty and we're not still
                        // loading, the bundled curated carousel follows so the tab
                        // is never blank (#2645 / #2700).
                        //
                        // Above the rail, Android's `ExploreStage`: the first
                        // trending model as a full-width hero, which the rail
                        // then leaves out.
                        exploreStage
                        if let kind = trendingRailKind {
                            let models = (feedsByKind[kind] ?? []).filter { $0.cardKey != heroModel?.cardKey }
                            // The hero took the feed's only model: nothing left to
                            // rail, and "empty" would be wrong — Android hides it.
                            if !(models.isEmpty && heroModel != nil) {
                                galleryFeedSection(kind: kind, models: models)
                            }
                        }
                        if feedsUnreachable && !isLoadingFeeds {
                            let failure = ExploreSearchFailure.unreachable(selectedSource.id.displayName)
                            searchStateCard(
                                icon: failure.icon,
                                title: failure.title,
                                message: failure.message,
                                action: "Try again"
                            ) {
                                Task { await loadFeeds(force: true) }
                            }
                            .accessibilityIdentifier("explore-feeds-error")
                        }
                        if allFeedsEmpty && !isLoadingFeeds {
                            bundledFeaturedSection
                        }

                        // Source picker (#2645 / #2700). Switching catalogs resets
                        // browse + search state back to the new source's feeds (see
                        // selectSource — parity with Android's onSelectSource).
                        browseBySourceSection

                        trySampleSection
                    }
                }
                .padding(.horizontal, SceneViewTokens.Home.contentPadding)
                .padding(.top, SceneViewTokens.Home.heroTopGap)
                .padding(.bottom, SceneViewTokens.Home.gridBottomInset)
            }
            // `.searchable` renders into the navigation bar. Embedded, this
            // view is pushed by ShowcaseTab onto a screen that calls
            // `.hideNavigationBar()`, so there is no bar to render into and the
            // search field silently did not exist — the whole of #3586.
            // Standalone (the Model Viewer's "Browse online models" sheet) keeps
            // the native bar field; embedded gets this twin, floating over the
            // page as Android's `FloatingSearchPill`: the feeds scroll under it,
            // and it stays in reach however far down the page is.
            // On iOS 26 the pill is a `safeAreaBar`, so the bar's scroll edge
            // effect runs on under it instead of stopping at the title.
            .modifier(TopPinnedBar {
                if embedded {
                    inlineSearchField
                        .padding(.horizontal, SceneViewTokens.Home.contentPadding)
                        .padding(.vertical, SceneViewTokens.Space.sm)
                }
            })
            // Explore never set a page ground, so dark mode fell back to the
            // system black (#000) while every other screen sits on the DESIGN.md
            // `surface` (#0D1117) — the flat, inky feel of #3582. Light is
            // unchanged: `surface` is #FFFFFF there, which is what the system
            // background already was.
            .background(SceneViewTokens.HomeColor.surface)
            // A large title that folds into the inline bar as the feeds scroll,
            // over the system's scroll-edge backdrop (see `ExploreNavigationBar`
            // for the iPad exception of #4015).
            .modifier(ExploreNavigationBar(embedded: embedded))
            .navigationTitle("Browse online models")
            // Placeholder names the catalog being searched so the field reflects
            // the picked source (Sketchfab / Poly Haven), #2645.
            // The selected source is always usable (Sketchfab is dropped from the
            // picker when it has no key), so the field is always live.
            // Standalone only: pushed from Showcase the page already carries
            // `inlineSearchField`, and the bar the push brings back revealed a
            // second, native field on the first pull-down.
            .modifier(NativeSearchField(
                enabled: !embedded,
                text: $searchText,
                prompt: "Search 3D models on \(selectedSource.id.displayName)"
            ))
            .onSubmit(of: .search) { submitSearch() }
            // Clearing the field cancels the active search at once and restores
            // the default carousels — it must not wait out the debounce below.
            .onChange(of: searchText) { _, newValue in search.fieldChanged(newValue) }
            // Debounced live search (#2228 parity): each keystroke re-keys this
            // task, which cancels the previous one mid-sleep, so the query only
            // fires 350 ms after the user stops typing. Below two characters
            // nothing fires at all.
            .task(id: searchText) { await search.debouncedActivate(text: searchText) }
            // Reload the selected source's feeds on first appearance, source
            // switch, or Animated toggle. `.task(id:)` cancels the previous run
            // when the key changes — the single cancel-then-restart pipeline that
            // mirrors the Android LaunchedEffect.
            .task(id: feedsTaskKey) { await loadFeeds() }
            // Execute the search when the active query, the source, or the retry
            // token changes.
            .task(id: searchTaskKey) {
                await search.run(source: selectedSource)
                // A 401/403 met during search latches the same banner the feeds
                // use, so one rejected key is explained once, in one place.
                if search.keyRejected { feeds.latchKeyRejected() }
                // `search`: counted once its results have stayed on screen for
                // `SearchTerm.settleDelay` (or a result is opened), so the fragments
                // a live search fires mid-typing never count — Android parity.
                guard search.isSearching else {
                    DemoAnalytics.shared.searchCleared(.models)
                    return
                }
                do { try await Task.sleep(for: SearchTerm.settleDelay) } catch { return }
                logModelSearch()
            }
            // Pull-to-refresh — every available source has live feeds to refresh
            // (Poly Haven needs no key), so it's always wired.
            .refreshable { await loadFeeds(force: true) }
            .navigationDestination(item: $selectedModel) { model in
                // A plain push, not a zoom, like the gallery viewer below.
                ModelViewerScreen(model: model)
            }
            #if os(iOS)
            .fullScreenCover(item: $trialDemo) { demo in
                DemoCover(scene: demo, source: .other) { trialDemo = nil }
                    // The "Try a demo" card expands into the demo, as a Home
                    // row does (#3599), and the system's pinch / drag-down
                    // dismissal stays off so it never steals the 3D stage's
                    // pinch (#4008).
                    .zoomTransition(from: Self.trySourceId(demo), in: heroNamespace)
                    .interactiveDismissDisabled()
            }
            #else
            .sheet(item: $trialDemo) { demo in
                DemoCover(scene: demo, source: .other) { trialDemo = nil }
            }
            #endif
            .navigationDestination(item: $viewingModel) { model in
                // A plain push, not a zoom: a pushed zoom destination takes
                // the system's pinch and swipe-down dismissal, which closed
                // the viewer when the stage was pinched to zoom out.
                GalleryModelViewerScreen(model: model, source: source(for: model))
            }
            // `.alert(...)` is the SwiftUI counterpart of the Android `AlertDialog`
            // in ExploreTabScreen.kt — surfaced when the Sketchfab key is rejected.
            .alert(
                "Sketchfab unavailable",
                isPresented: $showSketchfabDisabledInfo
            ) {
                Button("Got it", role: .cancel) { showSketchfabDisabledInfo = false }
            } message: {
                Text("The Sketchfab API key was rejected (revoked, wrong scope, or a rate-limit burst), so its Trending, Staff Picks and Recently Added carousels are unavailable right now.\n\nSwitch to Poly Haven from the source picker — its CC0 catalog is always available and needs no key.")
            }
    }

    // MARK: - Task keys

    /// Re-keys the feeds `.task` on source switch or Animated toggle.
    private var feedsTaskKey: String { "\(selectedSource.id.slug)|\(animatedOnly)" }
    /// Re-keys the search `.task` on query change, source switch, or Retry.
    /// The retry token is part of the key because re-assigning the *same* query
    /// inside one run loop does not change the key — so the old "clear it and
    /// set it back" retry never restarted anything (#3586).
    private var searchTaskKey: String {
        "\(search.activeQuery)|\(selectedSource.id.slug)|\(search.retryToken)"
    }

    /// The `search` event for the query on screen; a failure logs as `error`.
    /// `DemoAnalytics` drops the repeat when a tap follows the settle.
    private func logModelSearch() {
        let count: Int?
        switch search.state {
        case .results(let models): count = models.count
        case .noResults: count = 0
        case .failed: count = nil
        case .idle, .loading: return
        }
        DemoAnalytics.shared.searchSettled(search.activeQuery, surface: .models, resultCount: count)
    }

    /// Resolve the concrete source that produced `model` (robust against a source
    /// switch while the viewer is on screen).
    private func source(for model: GalleryModel) -> any ModelSource {
        sources.sources.first { $0.id == model.sourceId } ?? selectedSource
    }

    // MARK: - Hero stage

    /// Android's `hero`: the first Trending model, else the first model of any
    /// of the source's feeds.
    private var heroModel: GalleryModel? {
        feedsByKind[.trending]?.first
            ?? selectedSource.feedKinds.lazy.compactMap { feedsByKind[$0]?.first }.first
    }

    /// Android's `ExploreStage`: the hero once a feed has a model, a
    /// hero-sized loading ground while the first feed is on its way. A failed
    /// or empty feed says so under the rail heading instead (#3789).
    @ViewBuilder
    private var exploreStage: some View {
        if let hero = heroModel {
            SpatialHeroCard(model: hero,
                            isTrending: feedsByKind[.trending]?.first?.cardKey == hero.cardKey) {
                viewingModel = hero
                #if os(iOS)
                SceneViewHaptic.shared.light()
                #endif
            }
        } else if isLoadingFeeds {
            RoundedRectangle(cornerRadius: SceneViewTokens.Radius.xl, style: .continuous)
                .fill(SceneViewTokens.HomeColor.surfaceContainerHigh)
                .frame(maxWidth: .infinity)
                .frame(height: SceneViewTokens.Layout.heroStageHeight)
                .overlay { ProgressView() }
                .accessibilityIdentifier("explore-stage-loading")
        }
    }

    // MARK: - Source picker

    /// "Browse by source" — Android's `CompactBrowseRail`: the heading with the
    /// Animated filter at its trailing end (only for a source that supports
    /// it), then the source picker. The heading row keeps the filter's height
    /// whichever source is picked, so switching never shifts the chips.
    private var browseBySourceSection: some View {
        VStack(alignment: .leading, spacing: SceneViewTokens.Space.sm) {
            HStack {
                Text("Browse by source")
                    .font(.headline.weight(.bold))
                    .foregroundStyle(SceneViewTokens.HomeColor.onSurface)
                Spacer(minLength: SceneViewTokens.Space.sm)
                if selectedSource.supportsAnimatedFilter {
                    filtersBar.fixedSize()
                }
            }
            .frame(minHeight: SceneViewTokens.Layout.touchTarget)
            sourcePickerRow
        }
        .accessibilityIdentifier("explore-browse-by-source")
    }

    /// Source picker (#2645 / #2700): one segment per available `ModelSource`
    /// (Sketchfab | Icosa Gallery | Poly Haven). Android draws a connected
    /// button group (`ConnectedChoiceRow`); its native iOS counterpart is the
    /// segmented control.
    private var sourcePickerRow: some View {
        Picker("Source", selection: Binding(
            get: { selectedSource.id },
            set: { id in
                if let source = sources.sources.first(where: { $0.id == id }) { selectSource(source) }
            }
        )) {
            ForEach(sources.sources, id: \.id) { source in
                Text(source.id.displayName).tag(source.id)
            }
        }
        .pickerStyle(.segmented)
        .controlSize(.large)
        .accessibilityIdentifier("explore-source-picker")
    }

    /// Switch the active source, resetting browse + search state so the previous
    /// catalog's cards never flash under the new source's headers.
    private func selectSource(_ source: any ModelSource) {
        guard source.id != selectedSource.id else { return }
        searchText = ""
        search.reset()
        feeds.resetForSourceSwitch()
        sources.select(source)
        #if os(iOS)
        SceneViewHaptic.shared.selection()
        #endif
    }

    /// Outlined banner shown when the selected Sketchfab source was rejected at
    /// runtime (401/403). Mirrors the Android `SketchfabDisabledBanner` (#2095).
    /// Neutral styling — the app is degraded but functional (other sources work).
    private var sketchfabDisabledBanner: some View {
        Button {
            showSketchfabDisabledInfo = true
        } label: {
            HStack(alignment: .center, spacing: 12) {
                Image(systemName: "info.circle")
                    .font(.title3)
                    .foregroundStyle(.secondary)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Sketchfab unavailable")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                    Text("The API key was rejected — try Poly Haven.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
                Spacer()
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .fill(SceneViewTokens.HomeColor.chipBackground)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .strokeBorder(Color.secondary.opacity(0.25), lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .accessibilityHint("Shows why Sketchfab is unavailable and how to switch source.")
    }

    // MARK: - Multi-source data loading

    /// (Re)load the feed the rail shows; see `ExploreFeedsModel.load`. Pass
    /// `force: true` from pull-to-refresh and Retry.
    private func loadFeeds(force: Bool = false) async {
        await feeds.load(source: selectedSource, animatedOnly: animatedOnly, force: force) {
            ExploreFeedRequestKey(source: selectedSource.id, animatedOnly: animatedOnly)
        }
    }

    /// Always-visible search field for `embedded` mode. Styled after the
    /// Showcase header's own field so the two searches in the app look alike.
    private var inlineSearchField: some View {
        HStack(spacing: SceneViewTokens.Space.sm) {
            Image(systemName: "magnifyingglass")
                .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)
            TextField("Search", text: $searchText,
                      prompt: Text("Search 3D models on \(selectedSource.id.displayName)")
                          .foregroundStyle(SceneViewTokens.HomeColor.placeholder))
                .font(SceneViewTokens.TypeScale.body)
                .focused($inlineSearchFocused)
                .submitLabel(.search)
                .autocorrectionDisabled()
                // `.textInputAutocapitalization` is iOS-only; macOS has no
                // software keyboard to auto-capitalise, so the modifier is
                // simply absent there (same as the Showcase header field).
                #if os(iOS)
                .textInputAutocapitalization(.never)
                #endif
                .onSubmit { submitSearch() }
                .accessibilityIdentifier("explore-search-field")
            if !searchText.isEmpty {
                Button {
                    searchText = ""
                    search.cancel()
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Clear search")
            }
        }
        .padding(.horizontal, SceneViewTokens.Space.md)
        .frame(height: SceneViewTokens.Home.searchFieldHeight)
        // Floating chrome over the scrolled feeds: the glass, so what passes
        // under it reads through, as Android's floating pill.
        .glassBackground(in: Capsule(), interactive: true)
        // `outline`, not `outline-subtle`: at rest the fill is one step off the
        // ground and, with no shadow to lean on in dark, the contour is the only
        // thing that says "input" rather than "smudge". Focus goes to `primary`.
        // `controlOutline` is that token at its DESIGN.md value (1.47:1 → 6:1
        // on the dark page).
        .overlay(Capsule().strokeBorder(
            inlineSearchFocused ? SceneViewTokens.HomeColor.primary
                                : SceneViewTokens.HomeColor.controlOutline,
            lineWidth: SceneViewTokens.Home.cardOutlineWidth))
    }

    /// Explicit Enter press: fire the search now, without the debounce.
    private func submitSearch() {
        guard search.submit(text: searchText) != nil else { return }
        #if os(iOS)
        SceneViewHaptic.shared.light()
        #endif
    }

    // MARK: - "Try a demo" section (home-feed mix — demos + models)

    /// Explore's "Try a demo" row — Android's `curatedSamplesForExplore()`, in the
    /// same order: the home's own `DemoMediaCard` (its captured preview under
    /// the frosted caption, #3993 / #4144), `sampleCardWidth` wide, ending level
    /// with the row's tallest caption. `animation` is the iOS half of Android's
    /// `animation-physics`. A demo the home keeps off its grid
    /// (`HomeCatalogue.hiddenFromHome`) is skipped here too. A tap opens the
    /// demo in the same full-screen host as the home (`DemoCover`).
    private var trySampleSection: some View {
        VStack(alignment: .leading, spacing: SceneViewTokens.Space.sm) {
            Text("Try a demo")
                .font(.title2.weight(.bold))
                .foregroundStyle(SceneViewTokens.HomeColor.onSurface)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: SceneViewTokens.Space.sm) {
                    ForEach(Self.tryDemos, id: \.sceneId) { demo in
                        DemoMediaCard(demo: demo) {
                            #if os(iOS)
                            SceneViewHaptic.shared.light()
                            #endif
                            trialDemo = demo
                        }
                        .frame(width: SceneViewTokens.Home.sampleCardWidth)
                        .zoomTransitionSource(id: Self.trySourceId(demo), in: heroNamespace)
                        .accessibilityIdentifier("explore-try-\(demo.sceneId)")
                    }
                }
                .levelledRow()
                .padding(.horizontal, SceneViewTokens.Space.xs)
                .scrollTargetLayout()
            }
            .scrollTargetBehavior(.viewAligned)
            .scrollClipDisabled()
        }
    }

    /// Zoom source id of a "Try a demo" card.
    private static func trySourceId(_ demo: DemoItem) -> String { "try-\(demo.sceneId)" }

    /// The demos of the "Try a demo" row, in Android's order — built once, on
    /// first use.
    private static let tryDemos: [DemoItem] = {
        let ids = ["model-viewer", "geometry", "lighting", "ar-placement", "materials", "animation-physics"]
        let byId = Dictionary(GeneratedScenes.all().map { ($0.sceneId, $0) },
                              uniquingKeysWith: { first, _ in first })
        return ids.compactMap { byId[$0] }
            .filter { HomeCatalogue.isOnHome($0.sceneId) && $0.status.isAvailable }
    }()

    /// Horizontal row of filter chips above the feed carousels.
    private var filtersBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                FilterChip(label: "Animated", systemImage: "wand.and.stars", isOn: animatedOnly) {
                    // The feeds `.task(id:)` re-keys on `animatedOnly` and reloads.
                    feeds.clearFeeds()
                    animatedOnly.toggle()
                    #if os(iOS)
                    SceneViewHaptic.shared.selection()
                    #endif
                }
                // Future chips (V1.1): License, Min poly count, Author.
            }
        }
        .scrollClipDisabled()
    }

    // MARK: - Feed section helpers (source-agnostic carousels)

    /// Localised carousel title for a `FeedKind`.
    private func feedTitle(_ kind: FeedKind) -> String {
        switch kind {
        case .trending: return "Trending in 3D"
        case .staffPicks: return "Staff Picks"
        case .recentlyAdded: return "Recently Added"
        }
    }

    /// One horizontal carousel of source-agnostic `GalleryModel`s. A feed that
    /// failed or came back empty keeps its heading and says which, with Retry
    /// when a retry can help (#3789) — it used to vanish, so a failed Trending
    /// looked like no Trending at all. It hides only when a message elsewhere
    /// already covers it (`ExploreFeedLoad.sectionState`).
    @ViewBuilder
    private func galleryFeedSection(kind: FeedKind, models: [GalleryModel]) -> some View {
        let state = ExploreFeedLoad.sectionState(
            hasModels: !models.isEmpty,
            isLoading: isLoadingFeeds,
            failed: failedFeeds.contains(kind),
            unreachable: feedsUnreachable,
            keyRejected: keyRejected
        )
        switch state {
        case .hidden:
            EmptyView()
        case .failed:
            VStack(alignment: .leading, spacing: 12) {
                Text(feedTitle(kind))
                    .font(.title2.weight(.bold))
                searchStateCard(
                    icon: "wifi.exclamationmark",
                    title: "Couldn't load \(feedTitle(kind))",
                    message: "\(selectedSource.id.displayName) didn't answer. Check your connection, then try again.",
                    action: "Try again"
                ) {
                    Task { await loadFeeds(force: true) }
                }
            }
            .accessibilityIdentifier("explore-feed-failed-\(kind)")
        case .empty:
            VStack(alignment: .leading, spacing: 12) {
                Text(feedTitle(kind))
                    .font(.title2.weight(.bold))
                searchStateCard(
                    icon: "tray",
                    title: "Nothing in \(feedTitle(kind)) right now",
                    message: animatedOnly && selectedSource.supportsAnimatedFilter
                        ? "No animated models in this feed. Turn off Animated to see them all."
                        : "\(selectedSource.id.displayName) sent back an empty list. Pull down to refresh.",
                    action: nil
                )
            }
            .accessibilityIdentifier("explore-feed-empty-\(kind)")
        case .models, .loading:
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text(feedTitle(kind))
                        .font(.title2.weight(.bold))
                    if state == .loading {
                        Spacer()
                        ProgressView().controlSize(.small)
                    }
                }
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 14) {
                        ForEach(models, id: \.cardKey) { model in
                            FeaturedGalleryCard(model: model) {
                                viewingModel = model
                                #if os(iOS)
                                SceneViewHaptic.shared.light()
                                #endif
                            }
                        }
                    }
                    .padding(.bottom, 4)
                }
                .scrollClipDisabled()
            }
        }
    }

    /// The results area, one branch per `ExploreSearchState` (#3586). The browse
    /// feeds are the fourth state and are rendered by `content` instead — this
    /// section only exists while a query is active.
    @ViewBuilder
    private var searchResultsSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Search results")
                    .font(.title2.weight(.bold))
                if search.state == .loading {
                    Spacer()
                    ProgressView().controlSize(.small)
                }
            }
            switch search.state {
            case .idle:
                EmptyView()
            case .loading:
                // Say what is happening rather than spin in silence — the
                // heading's spinner alone reads as "stuck" on a slow network.
                Text("Searching \(selectedSource.id.displayName) for \u{201C}\(search.activeQuery)\u{201D}…")
                    .font(SceneViewTokens.TypeScale.body)
                    .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)
                    .accessibilityIdentifier("explore-search-loading")
            case .noResults(let query):
                // The catalog answered, it just has nothing for this word.
                searchStateCard(
                    icon: "magnifyingglass",
                    title: "No results for \u{201C}\(query)\u{201D}",
                    message: "\(selectedSource.id.displayName) has nothing under that word. Try a shorter or more general one, or pick a category below.",
                    action: nil
                )
                .accessibilityIdentifier("explore-search-no-results")
            case .failed(let failure):
                // We never got an answer. Say which, and offer the way out.
                searchStateCard(
                    icon: failure.icon,
                    title: failure.title,
                    message: failure.message,
                    action: failure.canRetry ? "Try again" : nil
                ) {
                    search.retry()
                }
                .accessibilityIdentifier("explore-search-error")
            case .results(let models):
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 14) {
                        ForEach(models, id: \.cardKey) { model in
                            FeaturedGalleryCard(model: model) {
                                logModelSearch()
                                viewingModel = model
                                #if os(iOS)
                                SceneViewHaptic.shared.light()
                                #endif
                            }
                        }
                    }
                    .padding(.bottom, 4)
                }
                .scrollClipDisabled()
            }
        }
    }

    /// One card for a search state that has no models to show — "no results" and
    /// every flavour of failure. The two need the same shape, because the user's
    /// question is the same ("why is the screen empty?"); only the sentence and
    /// the presence of an action differ.
    ///
    /// DESIGN.md: `surface-container` ground one step off the page, `outline`
    /// hairline, `radius-md`, `space-md` padding, `type-card` title over
    /// `type-body` guidance — the same slab the rest of the demo chrome uses, so
    /// it reads as part of the app in both themes.
    @ViewBuilder
    private func searchStateCard(
        icon: String,
        title: String,
        message: String,
        action: String?,
        onAction: @escaping () -> Void = {}
    ) -> some View {
        VStack(alignment: .leading, spacing: SceneViewTokens.Space.sm) {
            Label {
                Text(title)
                    .font(SceneViewTokens.TypeScale.card)
                    .foregroundStyle(SceneViewTokens.HomeColor.onSurface)
            } icon: {
                Image(systemName: icon)
                    .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)
            }
            Text(message)
                .font(SceneViewTokens.TypeScale.body)
                .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)
                .fixedSize(horizontal: false, vertical: true)
            if let action {
                Button(action: onAction) {
                    Text(action)
                        .font(SceneViewTokens.TypeScale.bodySemibold)
                        .padding(.horizontal, SceneViewTokens.Space.md)
                        .frame(height: 36)
                }
                .buttonStyle(.borderedProminent)
                .tint(SceneViewTokens.HomeColor.primary)
                .clipShape(Capsule())
                .accessibilityIdentifier("explore-search-retry")
            }
        }
        .padding(SceneViewTokens.Space.md)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: SceneViewTokens.Radius.md, style: .continuous)
                .fill(SceneViewTokens.HomeColor.surfaceContainer)
        )
        .overlay(
            RoundedRectangle(cornerRadius: SceneViewTokens.Radius.md, style: .continuous)
                .strokeBorder(SceneViewTokens.HomeColor.outline,
                              lineWidth: SceneViewTokens.Home.cardOutlineWidth)
        )
    }

    /// Fallback single-row carousel of bundled local models, shown only when every
    /// live source feed is empty (all sources unreachable) so the tab is never blank.
    private var bundledFeaturedSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("Featured")
                    .font(.title2.weight(.bold))
                Spacer()
                if isLoadingFeeds {
                    ProgressView()
                        .controlSize(.small)
                }
            }
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 14) {
                    ForEach(featuredModels) { model in
                        FeaturedCard(model: model) {
                            selectedModel = model
                            #if os(iOS)
                            SceneViewHaptic.shared.light()
                            #endif
                        }
                    }
                }
                .padding(.bottom, 4)
            }
            .scrollClipDisabled()
        }
    }
}

// MARK: - Featured card (large image-tile in the horizontal carousel)

private struct FeaturedCard: View {
    let model: ModelItem
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            VStack(alignment: .leading, spacing: 0) {
                ZStack {
                    LinearGradient(
                        colors: model.category.gradientColors,
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                    Image(systemName: model.icon)
                        .font(.system(size: 56, weight: .semibold))
                        .foregroundStyle(model.category.iconColor)
                        .shadow(color: model.category.iconColor.opacity(0.3), radius: 12)
                }
                .frame(width: 200, height: 160)
                .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))

                VStack(alignment: .leading, spacing: 2) {
                    Text(model.name)
                        .font(.headline)
                        .foregroundStyle(.primary)
                        .lineLimit(1)
                    Text(model.category.rawValue)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .frame(maxWidth: 200, alignment: .leading)
                .padding(.top, 8)
                .padding(.horizontal, 4)
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(model.name), \(model.category.rawValue), featured")
    }
}

// MARK: - Featured gallery card (source-agnostic — live image from the source CDN)

/// One carousel card for a source-agnostic `GalleryModel` (Sketchfab | Icosa |
/// Poly Haven). Replaces the former Sketchfab-only card so adding a source never
/// touches the UI (#2645 / #2700).
private struct FeaturedGalleryCard: View {
    let model: GalleryModel
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            VStack(alignment: .leading, spacing: 0) {
                ZStack(alignment: .topLeading) {
                    AsyncImage(url: model.preferredThumbnailURL()) { phase in
                        switch phase {
                        case .empty:
                            ZStack {
                                Color.tertiarySystemBackground
                                ProgressView()
                                    .controlSize(.small)
                            }
                        case .success(let image):
                            image
                                .resizable()
                                .aspectRatio(contentMode: .fill)
                        case .failure:
                            ZStack {
                                Color.tertiarySystemBackground
                                Image(systemName: "photo")
                                    .font(.title2)
                                    .foregroundStyle(.secondary)
                            }
                        @unknown default:
                            Color.tertiarySystemBackground
                        }
                    }
                    .frame(width: 200, height: 160)
                    .clipped()
                    .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))

                    // Top-left "Animated" pill (when applicable)
                    if model.isAnimated {
                        Label("Animated", systemImage: "wand.and.stars")
                            .font(.caption2.weight(.semibold))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .glassBackground(in: Capsule())
                            .padding(8)
                    }
                }

                VStack(alignment: .leading, spacing: 2) {
                    Text(model.name)
                        .font(.headline)
                        .foregroundStyle(.primary)
                        .lineLimit(1)
                    HStack(spacing: 6) {
                        Text(model.primaryTagDisplay)
                            .lineLimit(1)
                        if model.faceCount > 0 {
                            Text("•")
                            Text(model.formattedFaceCount + " polys")
                        }
                    }
                    .font(.caption)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                }
                .frame(maxWidth: 200, alignment: .leading)
                .padding(.top, 8)
                .padding(.horizontal, 4)
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(model.name), \(model.sourceId.displayName) model")
    }
}

// Gallery models render through `GalleryModelViewerScreen` (SceneView SDK), not
// via any catalog's web iframe viewer. The whole point of this demo app is to
// showcase SceneView's renderer. Single tap → viewer that shows the preview
// state first — matches the Android UX in `GalleryModelViewerScreen.kt` (#1203,
// renamed from `SketchfabModelViewerScreen.kt` in #2645 / #2685).

// MARK: - Filter chip (toggleable Animated / etc.)

private struct FilterChip: View {
    let label: String
    let systemImage: String
    let isOn: Bool
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            HStack(spacing: 6) {
                Image(systemName: systemImage)
                    .font(.caption.weight(.semibold))
                Text(label)
                    .font(.subheadline.weight(.medium))
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .background(
                isOn ? AnyShapeStyle(.tint) : AnyShapeStyle(.tint.opacity(0.12)),
                in: Capsule()
            )
            .foregroundStyle(isOn ? AnyShapeStyle(.white) : AnyShapeStyle(.tint))
            .overlay(
                Capsule().strokeBorder(Color.clear)
            )
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(label) filter, \(isOn ? "on" : "off")")
    }
}

// MARK: - Spatial hero (Android's `SpatialHero`)

/// The Explore hero: the first trending model's image (or, when the source
/// has no trending feed, its first model), full width, under a bottom scrim
/// that carries its source, its name and "View in 3D". A still image on
/// purpose, like Android — the 3D starts when the viewer opens.
private struct SpatialHeroCard: View {
    let model: GalleryModel
    /// False when the hero comes from a fallback feed, so VoiceOver does not
    /// call it trending.
    let isTrending: Bool
    let onViewIn3D: () -> Void

    var body: some View {
        ZStack(alignment: .bottomLeading) {
            // The picture fills the ground as an overlay, so its own aspect ratio can
            // never widen the card past the screen.
            SceneViewTokens.HomeColor.surfaceContainerHigh
                .overlay {
                    // Full width, so ask for a large thumbnail, not the card-sized default.
                    AsyncImage(url: model.preferredThumbnailURL(minWidth: 1024, maxWidth: 2048)) { phase in
                        switch phase {
                        case .success(let image):
                            image.resizable().aspectRatio(contentMode: .fill)
                        case .empty:
                            ProgressView()
                        default:
                            Image(systemName: "photo")
                                .font(.largeTitle)
                                .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)
                        }
                    }
                }
                .clipped()
                .accessibilityHidden(true)
            LinearGradient(colors: [SceneViewTokens.SpatialGalleryColor.stageScrimStart,
                                    SceneViewTokens.SpatialGalleryColor.stageScrimEnd],
                           startPoint: .top, endPoint: .bottom)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: SceneViewTokens.Space.sm) {
                Text(model.sourceId.displayName)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(.white)
                    .padding(.horizontal, SceneViewTokens.Space.sm)
                    .padding(.vertical, SceneViewTokens.Space.xs)
                    .background(SceneViewTokens.SpatialGalleryColor.glassSurfaceDark, in: Capsule())
                Text(model.name)
                    .font(.title.weight(.bold))
                    .foregroundStyle(.white)
                    .lineLimit(2)
                Button(action: onViewIn3D) {
                    Label("View in 3D", systemImage: "cube")
                        .font(.subheadline.weight(.semibold))
                        .padding(.horizontal, SceneViewTokens.Space.xs)
                }
                .buttonStyle(.borderedProminent)
                .buttonBorderShape(.capsule)
                .tint(SceneViewTokens.HomeColor.primary)
                .foregroundStyle(SceneViewTokens.HomeColor.onPrimary)
                .frame(minHeight: SceneViewTokens.Layout.touchTarget)
                .accessibilityIdentifier("explore-hero-view-in-3d")
            }
            .padding(SceneViewTokens.Space.lg)
        }
        .frame(maxWidth: .infinity)
        .frame(height: SceneViewTokens.Layout.heroStageHeight)
        .clipShape(RoundedRectangle(cornerRadius: SceneViewTokens.Radius.xl, style: .continuous))
        .accessibilityElement(children: .contain)
        .accessibilityLabel(isTrending
            ? "\(model.name), trending on \(model.sourceId.displayName)"
            : "\(model.name), from \(model.sourceId.displayName)")
        .accessibilityIdentifier("explore-hero")
    }
}

// MARK: - Native search field (standalone only)

/// Explore's navigation bar: a large title over the system's scroll-edge
/// behaviour — clear while the page is at its top, the bar's material (the
/// soft scroll edge effect on iOS 26) once the feeds scroll under it.
///
/// One exception: embedded on iPad, the floating tab bar takes a row of its
/// own above the navigation bar, and scrolled content showed through beside
/// the tab bar and over the status bar (#4015). There the bar keeps an
/// opaque page-surface ground, which reaches the screen's top edge and
/// matches the page, so it is invisible until content scrolls under it.
/// `.navigationBar` exists only on iOS, so the Mac build keeps its own
/// window chrome.
private struct ExploreNavigationBar: ViewModifier {
    let embedded: Bool
    @Environment(\.colorScheme) private var colorScheme

    func body(content: Content) -> some View {
        #if os(iOS)
        // The bar keeps the app's appearance: left alone, it takes the style of the
        // dark picture scrolled under it and paints a black bar in light mode.
        Group {
            if embedded && UIDevice.current.userInterfaceIdiom == .pad {
                content
                    .toolbarBackground(SceneViewTokens.HomeColor.surface, for: .navigationBar)
                    .toolbarBackground(.visible, for: .navigationBar)
            } else {
                content
            }
        }
        .toolbarColorScheme(colorScheme, for: .navigationBar)
        .navigationBarTitleLarge()
        #else
        content
        #endif
    }
}

/// Pins `bar` to the top of a scroll view: `safeAreaBar` on iOS / macOS 26,
/// where the bar's scroll edge effect extends under it, `safeAreaInset`
/// before. Either way the content scrolls under the bar and stays reachable.
private struct TopPinnedBar<Bar: View>: ViewModifier {
    @ViewBuilder let bar: () -> Bar

    func body(content: Content) -> some View {
        if #available(iOS 26.0, macOS 26.0, *) {
            content.safeAreaBar(edge: .top, spacing: 0, content: bar)
        } else {
            content.safeAreaInset(edge: .top, spacing: 0, content: bar)
        }
    }
}

private struct NativeSearchField: ViewModifier {
    let enabled: Bool
    @Binding var text: String
    let prompt: String

    func body(content: Content) -> some View {
        if enabled {
            content.searchable(text: $text, prompt: prompt)
        } else {
            content
        }
    }
}

// MARK: - Model card

private struct ModelCard: View {
    let model: ModelItem
    let isFavorite: Bool
    let onTap: () -> Void
    let onToggleFavorite: () -> Void

    var body: some View {
        Button(action: onTap) {
            VStack(spacing: 8) {
                ZStack(alignment: .topTrailing) {
                    // Model icon preview area
                    RoundedRectangle(cornerRadius: 12)
                        .fill(
                            LinearGradient(
                                colors: model.category.gradientColors,
                                startPoint: .topLeading,
                                endPoint: .bottomTrailing
                            )
                        )
                        .frame(height: 120)
                        .overlay {
                            Image(systemName: model.icon)
                                .font(.system(size: 36))
                                .foregroundStyle(model.category.iconColor)
                        }

                    // Favorite button
                    Button(action: onToggleFavorite) {
                        Image(systemName: isFavorite ? "heart.fill" : "heart")
                            .font(.body)
                            .foregroundStyle(isFavorite ? .red : .secondary)
                            .padding(8)
                            .glassBackground(in: Circle())
                    }
                    .padding(6)
                }

                VStack(spacing: 2) {
                    Text(model.name)
                        .font(.subheadline.weight(.medium))
                        .lineLimit(1)
                    Text(model.category.rawValue)
                        .font(.caption2)
                        .foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 4)
            }
            .padding(8)
            .background(Color.secondarySystemBackground)
            .clipShape(RoundedRectangle(cornerRadius: 16))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(model.name), \(model.category.rawValue)")
        .accessibilityAddTraits(.isButton)
    }
}

// MARK: - Full-screen model viewer

struct ModelViewerScreen: View {
    let model: ModelItem
    /// Frozen to `false` when `qa_mode` is active (set by `?qa_mode=1`
    /// deep-link or `-qa_mode 1` launch argument) so QA screenshots are
    /// deterministic — mirrors Android's `qa_mode` intent extra.
    @AppStorage(DeepLinkRouter.qaModeDefaultsKey) private var qaMode: Bool = false
    @State private var autoRotate = true
    @State private var loadedModel: ModelNode?
    @State private var isLoading = false
    @State private var errorMessage: String?
    @State private var selectedEnvironment: SceneEnvironment = .studio
    @State private var showShareSheet = false
    /// URL to a USDZ file bundled with the app. When set, iOS Quick Look opens
    /// over the scene with its built-in AR button (top-right in the QL viewer).
    @State private var arPreviewURL: URL?
    private let favoritesManager = FavoritesManager.shared

    init(model: ModelItem) {
        self.model = model
    }

    var body: some View {
        ZStack {
            LinearGradient(
                gradient: Gradient(colors: [
                    Color(red: 0.08, green: 0.08, blue: 0.12),
                    Color(red: 0.15, green: 0.15, blue: 0.22),
                    Color(red: 0.10, green: 0.10, blue: 0.18)
                ]),
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()

            sceneView
                .ignoresSafeArea()

            if isLoading {
                ProgressView()
                    .progressViewStyle(.circular)
                    .tint(.white)
                    .scaleEffect(1.5)
            }

            if let errorMessage {
                VStack(spacing: 8) {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .font(.title)
                        .foregroundStyle(.yellow)
                    Text("Failed to load model")
                        .font(.headline)
                        .foregroundStyle(.white)
                    Text(errorMessage)
                        .font(.caption)
                        .foregroundStyle(.white.opacity(0.7))
                        .multilineTextAlignment(.center)
                        .padding(.horizontal)
                }
                .padding()
                .glassBackground()
                .clipShape(RoundedRectangle(cornerRadius: 12))
                .viewerChrome()
                .padding()
            }

            VStack {
                Spacer()
                controlsOverlay
            }
        }
        .navigationTitle(model.name)
        .navigationBarTitleInline()
        .toolbar {
            ToolbarItemGroup(placement: .primaryAction) {
                Button {
                    favoritesManager.toggle(model.id)
                    #if os(iOS)
                    SceneViewHaptic.shared.light()
                    #endif
                } label: {
                    Image(systemName: favoritesManager.isFavorite(model.id) ? "heart.fill" : "heart")
                        .foregroundStyle(favoritesManager.isFavorite(model.id) ? .red : .white)
                }
                .accessibilityLabel(favoritesManager.isFavorite(model.id) ? "Remove from favorites" : "Add to favorites")

                Button {
                    autoRotate.toggle()
                    #if os(iOS)
                    SceneViewHaptic.shared.selection()
                    #endif
                } label: {
                    Image(systemName: autoRotate ? "rotate.3d.fill" : "rotate.3d")
                        .foregroundStyle(.white)
                }
                .accessibilityLabel(autoRotate ? "Stop rotation" : "Start rotation")

                #if os(iOS)
                Button {
                    shareScreenshot()
                } label: {
                    Image(systemName: "square.and.arrow.up")
                        .foregroundStyle(.white)
                }
                .accessibilityLabel("Share screenshot")
                #endif
            }
        }
        .task {
            await loadModel()
        }
        #if os(iOS)
        .quickLookPreview($arPreviewURL)
        #endif
    }

    // MARK: - Model Loading

    private func loadModel() async {
        isLoading = true
        errorMessage = nil
        do {
            let node = try await ModelNode.load(model.asset)
            _ = node.scaleToUnits(model.scale)
            // centerOrigin recenters the model's bounding box on world origin
            // so the orbit camera (looking at 0,0,0) frames the body, not the
            // asset's authored pivot point (often the floor of the bounding box).
            // Mirrors the Android fix (commit 36156142, QA 2026-05-11).
            _ = node.centerOrigin()
            loadedModel = node
        } catch {
            errorMessage = error.localizedDescription
        }
        isLoading = false
    }

    // MARK: - Scene

    private var sceneView: some View {
        // One `SceneView` for the viewer's lifetime. The model is swapped in
        // with `.contentID(_:)` once it lands, the environment and the
        // auto-rotation are reactive modifiers — `SceneView` diffs them in
        // place. The previous `if autoRotate { ... } else { ... }` plus
        // `.id(_:)` keys re-created the `RealityView` on every change, which
        // intermittently leaves it black on iOS 26 Simulator (#3008).
        // qa_mode freezes auto-rotation for deterministic QA screenshots
        // (speed 0 starts no rotation loop at all).
        SceneView { root in
            guard let loadedModel else { return }
            loadedModel.entity.position = .zero
            root.addChild(loadedModel.entity)
        }
        .environment(selectedEnvironment)
        .cameraControls(.orbit)
        .autoRotate(speed: autoRotate && !qaMode ? 0.4 : 0)
        .contentID(loadedModel == nil ? nil : "loaded")
    }

    // MARK: - Controls

    private var controlsOverlay: some View {
        VStack(spacing: 12) {
            #if os(iOS)
            // Prominent AR entry point — opens Apple Quick Look AR over the scene with the
            // bundled USDZ asset. Quick Look's built-in AR button (top-right of the QL
            // viewer) then drops the model into the user's real environment.
            if Bundle.main.url(forResource: model.asset, withExtension: "usdz") != nil {
                Button {
                    arPreviewURL = Bundle.main.url(forResource: model.asset, withExtension: "usdz")
                    SceneViewHaptic.shared.light()
                } label: {
                    Label("View in AR", systemImage: "arkit")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .background(SceneViewTokens.HomeColor.primary, in: Capsule())
                        .foregroundStyle(SceneViewTokens.HomeColor.onPrimary)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("View this model in AR")
            }
            #endif

            EnvironmentChipRow(selection: $selectedEnvironment)

            Text("Pinch to zoom \u{00B7} Drag to orbit")
                .font(.caption)
                .foregroundStyle(SceneViewTokens.Glass.onGlassMuted)
        }
        .padding()
        .glassBackground()
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .viewerChrome()
        .padding()
    }

    // MARK: - Share

    #if os(iOS)
    @MainActor
    private func shareScreenshot() {
        guard let windowScene = UIApplication.shared.connectedScenes.first as? UIWindowScene,
              let window = windowScene.windows.first else { return }

        let renderer = UIGraphicsImageRenderer(bounds: window.bounds)
        let image = renderer.image { ctx in
            window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
        }

        let activityVC = UIActivityViewController(
            activityItems: [image, "Check out this 3D model in SceneView!"],
            applicationActivities: nil
        )

        if let presenter = window.rootViewController {
            if let popover = activityVC.popoverPresentationController {
                popover.sourceView = presenter.view
                popover.sourceRect = CGRect(x: presenter.view.bounds.midX, y: 40, width: 0, height: 0)
            }
            presenter.present(activityVC, animated: true)
        }
    }
    #endif
}

// MARK: - Gallery model viewer (source-agnostic — renders USD sources in SceneView)

/// Full-screen viewer for a source-agnostic `GalleryModel` (Sketchfab | Poly
/// Haven). iOS port of Android's `GalleryModelViewerScreen.kt` (renamed from
/// `SketchfabModelViewerScreen.kt` in #2645 / #2685). See #2700.
///
/// **Render path:** downloads the model through the source's
/// `download(model:progress:)` — a USDZ from Sketchfab, a `.usdc` and its
/// textures from Poly Haven (#3789) — caches it, then loads it into `SceneView`
/// via `ModelNode.load(contentsOf:)`. Every model the user renders flows through
/// SceneView's renderer (RealityKit on iOS) — never a web iframe viewer.
///
/// A source whose models cannot render on iOS (Icosa, glTF-only) is hidden
/// from the picker rather than listed here with a disabled button (#3789).
///
/// Wow-factor polish (carried from the Sketchfab viewer):
/// - Premium studio HDR environment by default (PBR-flattering reflections).
/// - Cross-fade from the source thumbnail (Ken-Burns zoom) to the live SceneView.
/// - Subtle radial vignette overlay for cinematic / Apple-Store framing.
/// - Auto-rotate on by default.
struct GalleryModelViewerScreen: View {
    let model: GalleryModel
    let source: any ModelSource
    @State private var loadedNode: ModelNode?
    @State private var isLoading = false
    @State private var downloadProgress: Double = 0
    @State private var errorMessage: String?
    @State private var selectedEnvironment: SceneEnvironment = .studio
    /// Frozen to `false` when `qa_mode` is active — see `DeepLinkRouter.qaModeDefaultsKey`.
    @AppStorage(DeepLinkRouter.qaModeDefaultsKey) private var qaMode: Bool = false
    @State private var autoRotate = true
    /// Drives the thumbnail Ken-Burns zoom during download, and the post-reveal
    /// cross-fade once the SceneView is ready.
    @State private var thumbnailZoom: CGFloat = 1.0
    @State private var sceneRevealed = false
    /// Mirrors Android's `Stage.Preview` initial state — gates the network
    /// download behind an explicit "Open in SceneView" CTA so the user sees the
    /// attribution / tags / not-renderable state before committing.
    @State private var hasUserOpened = false
    @Environment(\.dismiss) private var dismiss

    /// `true` when this model can be rendered in-app through SceneView
    /// (RealityKit). Every listed source renders; a Sketchfab model the free
    /// tier does not let us download is the one exception. See #2700 / #3789.
    private var canRenderInApp: Bool { source.rendersInApp && model.downloadable }

    /// Largest source thumbnail (for the during-download Ken-Burns hero).
    private var heroThumbnailURL: URL? {
        model.preferredThumbnailURL(minWidth: 640, maxWidth: 1280)
    }

    private var ctaTitle: String {
        canRenderInApp ? "Open in SceneView" : "Not downloadable"
    }

    var body: some View {
        ZStack {
            LinearGradient(
                gradient: Gradient(colors: [
                    Color(red: 0.08, green: 0.08, blue: 0.12),
                    Color(red: 0.15, green: 0.15, blue: 0.22),
                    Color(red: 0.10, green: 0.10, blue: 0.18),
                ]),
                startPoint: .top, endPoint: .bottom
            )
            .ignoresSafeArea()

            if hasUserOpened {
                // Downloading / Rendering stages — mirrors Android's
                // `Stage.Downloading` + `Stage.Rendering`.
                sceneView
                    .ignoresSafeArea()
                    .opacity(sceneRevealed ? 1 : 0)

                // Thumbnail cross-fade overlay — shows the source image with a
                // slow Ken-Burns zoom during download. Fades out (over 0.6 s)
                // once the SceneView has had time to mount the loaded ModelNode,
                // producing the "come to life" transition.
                if !sceneRevealed {
                    thumbnailHero
                        .ignoresSafeArea()
                        .transition(.opacity)
                }

                // Cinematic vignette — radial dark gradient at the corners,
                // invisible in the centre.
                vignette
                    .ignoresSafeArea()
                    .allowsHitTesting(false)

                if isLoading {
                    VStack(spacing: 14) {
                        ProgressView(value: max(0.05, downloadProgress))
                            .progressViewStyle(.linear)
                            .tint(SceneViewTokens.Glass.onGlass)
                            .frame(width: 220)
                        Text("Loading \(model.name)\u{2026}")
                            .font(.subheadline)
                            .foregroundStyle(SceneViewTokens.Glass.onGlass)
                        Text("Streaming from \(model.sourceId.displayName) \u{00B7} rendering in SceneView")
                            .font(.caption)
                            .foregroundStyle(SceneViewTokens.Glass.onGlassMuted)
                    }
                    .padding(20)
                    .glassBackground(in: RoundedRectangle(cornerRadius: 16))
                    .viewerChrome()
                }

                if let errorMessage {
                    errorOverlay(message: errorMessage)
                }

                VStack {
                    Spacer()
                    controlsOverlay
                }
            } else {
                // `Stage.Preview` — thumbnail + attribution / tags + CTA before
                // committing to the download. Matches Android's `PreviewContent`.
                // The not-renderable state is surfaced here so the user is never
                // pushed into a viewer that can't render the model.
                previewContent
            }
        }
        .navigationTitle(model.name)
        .navigationBarTitleInline()
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Button {
                    autoRotate.toggle()
                    #if os(iOS)
                    SceneViewHaptic.shared.selection()
                    #endif
                } label: {
                    Image(systemName: autoRotate ? "rotate.3d.fill" : "rotate.3d")
                }
                .accessibilityLabel(autoRotate ? "Stop rotation" : "Start rotation")
                .disabled(!hasUserOpened || loadedNode == nil)
            }
        }
        // The download is gated behind the user's CTA tap (`hasUserOpened`) so
        // the .task only fires once they've consented from the preview state.
        .task(id: hasUserOpened) {
            guard hasUserOpened else { return }
            await loadFromSource()
        }
        .onAppear {
            // Start the Ken-Burns slow zoom on the thumbnail the moment the screen
            // appears, so it's already animating when the user reads the title.
            withAnimation(.easeInOut(duration: 8).repeatForever(autoreverses: true)) {
                thumbnailZoom = 1.18
            }
        }
        .onChange(of: loadedNode != nil) { _, ready in
            guard ready else { return }
            // Give the SceneView one frame to mount its content before fading
            // the thumbnail out — avoids a brief black flash mid-transition.
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(220))
                withAnimation(.easeOut(duration: 0.6)) { sceneRevealed = true }
                #if os(iOS)
                SceneViewHaptic.shared.light()
                #endif
            }
        }
    }

    /// `Stage.Preview` parallel to Android's `PreviewContent`. Thumbnail +
    /// attribution + tag chips + CTA. When the source can't render in-app
    /// (glTF-only CC catalogs, or a non-downloadable Sketchfab model) the CTA is
    /// disabled and an honest explanation replaces the "come to life" promise.
    @ViewBuilder
    private var previewContent: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                AsyncImage(url: heroThumbnailURL) { phase in
                    switch phase {
                    case .success(let image):
                        image.resizable().aspectRatio(contentMode: .fit)
                    default:
                        Rectangle().fill(.tint.opacity(0.08))
                            .aspectRatio(16/9, contentMode: .fit)
                            .overlay { ProgressView() }
                    }
                }
                .frame(maxHeight: 280)
                .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))

                // Attribution line — author · license · via <source>. For CC-BY
                // assets crediting the author is a licence requirement, so it is
                // surfaced regardless of which catalog the model came from.
                Text(model.attributionLine)
                    .font(.subheadline)
                    .foregroundStyle(.white.opacity(0.85))

                if !model.tags.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(model.tags.prefix(10), id: \.self) { tag in
                                Text(tag)
                                    .font(.caption)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 4)
                                    .background(.white.opacity(0.15), in: Capsule())
                                    .foregroundStyle(.white)
                            }
                        }
                    }
                }

                Divider().overlay(.white.opacity(0.2))

                Button {
                    guard canRenderInApp else { return }
                    hasUserOpened = true
                    #if os(iOS)
                    SceneViewHaptic.shared.selection()
                    #endif
                } label: {
                    Label(ctaTitle,
                          systemImage: canRenderInApp ? "cube.transparent.fill" : "cube.transparent")
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 14)
                        .background(.tint, in: Capsule())
                        .foregroundStyle(.white)
                }
                .disabled(!canRenderInApp)
                .opacity(canRenderInApp ? 1.0 : 0.5)

                if !canRenderInApp {
                    Text(notRenderableExplanation)
                        .font(.caption)
                        .foregroundStyle(.white.opacity(0.6))
                        .frame(maxWidth: .infinity, alignment: .center)
                }
            }
            .padding(20)
        }
    }

    /// Honest explanation for the non-render state.
    private var notRenderableExplanation: String {
        if !source.rendersInApp {
            // Not reachable from the picker, which hides such a source (#3789).
            return "\(model.sourceId.displayName) models can't open in 3D on iOS."
        }
        return "This model is not downloadable on the Sketchfab free tier and can't "
            + "be rendered in SceneView yet."
    }

    /// Error overlay extracted for re-use from Downloading/Rendering + Retry.
    @ViewBuilder
    private func errorOverlay(message: String) -> some View {
        VStack(spacing: 8) {
            Image(systemName: "exclamationmark.triangle.fill")
                .font(.title)
                .foregroundStyle(.yellow)
            Text("Failed to load model").font(.headline).foregroundStyle(.white)
            Text(message)
                .font(.caption)
                .foregroundStyle(.white.opacity(0.7))
                .multilineTextAlignment(.center)
                .padding(.horizontal)
            Button("Retry") {
                errorMessage = nil
                hasUserOpened = false
                #if os(iOS)
                SceneViewHaptic.shared.light()
                #endif
            }
            .buttonStyle(.borderedProminent)
            .tint(SceneViewTokens.HomeColor.primary)
            .foregroundStyle(SceneViewTokens.HomeColor.onPrimary)
            .padding(.top, 4)
        }
        .padding()
        .glassBackground()
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .viewerChrome()
        .padding()
    }

    private func loadFromSource() async {
        guard loadedNode == nil else { return }
        isLoading = true
        errorMessage = nil
        downloadProgress = 0
        do {
            let localURL = try await source.download(
                model: model,
                progress: { p in
                    Task { @MainActor in
                        self.downloadProgress = p
                    }
                }
            )
            let node = try await ModelNode.load(contentsOf: localURL)
            _ = node.scaleToUnits(1.0)
            // centerOrigin recenters the bounding box on world origin so the orbit
            // camera frames the model body, not the asset's authored pivot.
            _ = node.centerOrigin()
            loadedNode = node
        } catch {
            errorMessage = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
        }
        isLoading = false
    }

    private var sceneView: some View {
        // Same shape as the bundled viewer above: one `SceneView`, the model
        // swapped in via `.contentID(_:)`, environment and auto-rotation
        // applied reactively instead of re-keying the view (#3008).
        SceneView { root in
            guard let loadedNode else { return }
            loadedNode.entity.position = .zero
            root.addChild(loadedNode.entity)
        }
        .environment(selectedEnvironment)
        .cameraControls(.orbit)
        .autoRotate(speed: autoRotate && !qaMode ? 0.4 : 0)
        .contentID(loadedNode == nil ? nil : "loaded")
    }

    /// Cinematic vignette — costs ~0 GPU and lifts the model in the centre.
    private var vignette: some View {
        RadialGradient(
            colors: [.black.opacity(0.0), .black.opacity(0.35)],
            center: .center,
            startRadius: 200,
            endRadius: 800
        )
        .blendMode(.multiply)
    }

    /// Hero thumbnail shown during download with a slow Ken-Burns zoom; cross-fades
    /// out once the SceneView has mounted the loaded ModelNode.
    @ViewBuilder
    private var thumbnailHero: some View {
        ZStack {
            AsyncImage(url: heroThumbnailURL) { phase in
                switch phase {
                case .success(let image):
                    image.resizable().aspectRatio(contentMode: .fill)
                default:
                    Color.clear
                }
            }
            .scaleEffect(thumbnailZoom)
            .blur(radius: 6)
            Color.black.opacity(0.30)
        }
    }

    private var controlsOverlay: some View {
        VStack(spacing: 12) {
            EnvironmentChipRow(selection: $selectedEnvironment)

            HStack(spacing: 10) {
                if model.faceCount > 0 {
                    Label(model.formattedFaceCount + " polys", systemImage: "square.grid.3x3")
                }
                if model.isAnimated {
                    Label("Animated", systemImage: "wand.and.stars")
                }
            }
            .font(.caption.weight(.medium))
            .foregroundStyle(SceneViewTokens.Glass.onGlassMuted)
        }
        .padding()
        .glassBackground()
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .viewerChrome()
        .padding()
    }
}

// MARK: - Viewer chrome (shared by both viewers above)

/// The environment picker of the two Explore viewers: one chip per
/// `SceneEnvironment` preset, on the viewer's glass panel.
///
/// Labels are `on-glass`; the selected chip is `primary` under `on-primary`,
/// the one pairing `DESIGN.md` documents for text on the brand fill. Both only
/// hold on dark glass, so the panel around the row takes ``viewerChrome()``.
private struct EnvironmentChipRow: View {
    @Binding var selection: SceneEnvironment

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                ForEach(SceneEnvironment.allPresets, id: \.name) { env in
                    let selected = selection.name == env.name
                    Button {
                        selection = env
                        #if os(iOS)
                        SceneViewHaptic.shared.light()
                        #endif
                    } label: {
                        Text(env.name)
                            .font(.caption2.weight(.medium))
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .foregroundStyle(selected ? SceneViewTokens.HomeColor.onPrimary
                                                      : SceneViewTokens.Glass.onGlass)
                            .background(selected ? SceneViewTokens.HomeColor.primary
                                                 : SceneViewTokens.Glass.surface,
                                        in: Capsule())
                    }
                    .accessibilityAddTraits(selected ? .isSelected : [])
                }
            }
        }
    }
}
