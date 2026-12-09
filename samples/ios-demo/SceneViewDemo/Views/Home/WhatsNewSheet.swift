import SwiftUI
import SceneViewSwift

/// The "What's new" sheet — Android's `WhatsNewSheet` (WhatsNewUi.kt): the
/// latest releases' highlights from the bundled `CHANGELOG.md`, newest first,
/// under a "New in this build — try them" list of the demos that carry a "New"
/// or "Updated" chip (and any still in review). Everything on it is derived.
///
/// A demo row closes the sheet and opens the demo; the Home brings the sheet
/// back when the demo closes (``WhatsNewSheetPhase``).
struct WhatsNewSheet: View {
    let releases: [WhatsNewRelease]
    let tryDemos: [DemoItem]
    let onDemo: (DemoItem) -> Void

    var body: some View {
        SheetNavigation(title: "What's new") {
            ScrollView {
                VStack(alignment: .leading, spacing: SceneViewTokens.Space.md) {
                    Text("Recently shipped and fixed, straight from the release notes")
                        .font(SceneViewTokens.TypeScale.captionRegular)
                        .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)

                    if !tryDemos.isEmpty {
                        Text("New in this build — try them")
                            .font(SceneViewTokens.TypeScale.bodySemibold)
                            .foregroundStyle(SceneViewTokens.HomeColor.onSurface)
                            .accessibilityAddTraits(.isHeader)
                        ForEach(tryDemos, id: \.sceneId) { demo in
                            TryDemoRow(demo: demo) { onDemo(demo) }
                                .accessibilityIdentifier("whats-new-demo-\(demo.sceneId)")
                        }
                    }

                    ForEach(releases) { release in
                        ReleaseSection(release: release)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, SceneViewTokens.Space.lg - SceneViewTokens.Space.xs)
                .padding(.top, SceneViewTokens.Space.xs)
                // Clear of the home indicator at the bottom of the last release.
                .padding(.bottom, SceneViewTokens.Space.xl)
            }
            .scrollIndicators(.hidden)
            .accessibilityIdentifier("whats-new-sheet")
        }
    }
}

/// The navigation chrome of the What's new sheets: a large title that folds
/// into the inline bar as the list scrolls, over the system's scroll-edge
/// backdrop — the title used to be a plain `Text` that scrolled away with
/// the list. The stack's own ground is cleared so the sheet keeps its
/// material (or its Liquid Glass on iOS 26) behind the bar and the list.
private struct SheetNavigation<Content: View>: View {
    @Environment(\.dismiss) private var dismiss

    let title: String
    @ViewBuilder let content: () -> Content

    var body: some View {
        NavigationStack {
            content()
                .navigationTitle(title)
                .navigationBarTitleLarge()
                .navigationContainerBackgroundClear()
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button {
                            dismiss()
                        } label: {
                            Label("Close", systemImage: "xmark")
                        }
                        .accessibilityLabel("Close What's new")
                        .accessibilityIdentifier("whats-new-close")
                    }
                }
        }
    }
}

/// Which way the What's new sheet is — Android's `ReturningSheetState`. A demo
/// opened from the sheet closes it for the trip and brings it back on return,
/// so back from a demo lands on the list the user was working through, not on
/// a bare Home.
enum WhatsNewSheetPhase: Equatable {
    case closed
    case open
    /// A demo in the sheet was opened: the sheet is hidden now, shown again
    /// once the demo closes.
    case reopenOnReturn

    mutating func open() { self = .open }
    /// A plain dismissal: close button, swipe down or the scrim.
    mutating func dismiss() { if self == .open { self = .closed } }
    mutating func leaveForSample() { self = .reopenOnReturn }
    /// The demo opened from the sheet has closed.
    mutating func hostReturned() { if self == .reopenOnReturn { self = .open } }
}

/// "Try them" row — Android's `InReviewDemoRow`: the demo's symbol in its
/// section accent, title, a two-line subtitle, and in debug builds the internal
/// "In review" label.
private struct TryDemoRow: View {
    let demo: DemoItem
    let onTap: () -> Void

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: SceneViewTokens.Radius.md, style: .continuous)
        Button(action: onTap) {
            HStack(spacing: SceneViewTokens.Space.sm + SceneViewTokens.Space.xs) {
                Image(systemName: demo.icon)
                    .font(.system(size: 20, weight: .semibold))
                    .foregroundStyle(demo.section.accent)
                    .frame(width: 24)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(demo.title)
                        .font(SceneViewTokens.TypeScale.bodySemibold)
                        .foregroundStyle(SceneViewTokens.HomeColor.onSurface)
                        .lineLimit(1)
                    Text(demo.subtitle)
                        .font(SceneViewTokens.TypeScale.captionRegular)
                        .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                #if DEBUG
                if demo.status == .inReview {
                    Text("In review")
                        .font(SceneViewTokens.TypeScale.caption)
                        .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)
                }
                #endif
            }
            .padding(.horizontal, SceneViewTokens.Space.md - 2)
            .padding(.vertical, SceneViewTokens.Space.sm + 2)
            .frame(minHeight: SceneViewTokens.Layout.touchTarget)
            .background(SceneViewTokens.HomeColor.surfaceContainerHigh, in: shape)
            .contentShape(shape)
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityHint("Opens the demo")
    }
}

/// One release — Android's `ReleaseSection`: "v4.51.0" and its date, the
/// title when there is one, then a group per category in Added → Removed order.
private struct ReleaseSection: View {
    let release: WhatsNewRelease

    var body: some View {
        VStack(alignment: .leading, spacing: SceneViewTokens.Space.sm) {
            HStack(alignment: .firstTextBaseline) {
                Text("v\(release.version)")
                    .font(.system(size: SceneViewTokens.TypeScale.cardSize, weight: .bold))
                    .foregroundStyle(SceneViewTokens.HomeColor.onSurface)
                    .accessibilityAddTraits(.isHeader)
                Spacer()
                if let date = release.date {
                    Text(date)
                        .font(SceneViewTokens.TypeScale.caption)
                        .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)
                }
            }
            if let title = release.title {
                Text(title)
                    .font(SceneViewTokens.TypeScale.body)
                    .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)
            }
            ForEach(WhatsNewCategory.allCases, id: \.self) { category in
                let group = release.highlights.filter { $0.category == category }
                if !group.isEmpty {
                    CategoryGroup(category: category, highlights: group)
                }
            }
        }
        .accessibilityIdentifier("whats-new-release-\(release.version)")
    }
}

/// "Show N more" / "Show less" under a folded list — Android's `ShowMoreToggle`
/// (`motion-expand`): the rows below unfold in place (height and opacity on
/// `Spring`) and the chevron turns half a turn with them, with a selection
/// haptic and a spoken label that says what unfolds. Under Reduce Motion
/// nothing moves: the rows and the chevron change at once.
///
/// The 48pt touch target overhangs the line instead of padding it, so the gap
/// under the toggle is the gap between two categories.
private struct ShowMoreToggle: View {
    @Binding var expanded: Bool
    let hiddenCount: Int
    let moreLabel: String
    let lessLabel: String
    var leadingInset: CGFloat = 0
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    /// Grows the caption line to the 48pt touch target without taking space.
    private static let touchOverhang: CGFloat = SceneViewTokens.Space.md

    private var visibleText: String { expanded ? "Show less" : "Show \(hiddenCount) more" }

    var body: some View {
        Button {
            #if os(iOS)
            SceneViewHaptic.shared.selection()
            #endif
            if reduceMotion {
                expanded.toggle()
            } else {
                withAnimation(SceneViewTokens.Spring.animation) {
                    expanded.toggle()
                }
            }
        } label: {
            HStack(spacing: SceneViewTokens.Space.xs) {
                Text(visibleText)
                Image(systemName: "chevron.down")
                    .font(SceneViewTokens.TypeScale.caption)
                    .rotationEffect(.degrees(expanded ? 180 : 0))
                    .accessibilityHidden(true)
            }
            .font(SceneViewTokens.TypeScale.captionSemibold)
            .foregroundStyle(SceneViewTokens.HomeColor.primary)
            .padding(.leading, leadingInset)
            .padding(.vertical, Self.touchOverhang)
            .contentShape(Rectangle())
            .padding(.vertical, -Self.touchOverhang)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(expanded ? lessLabel : moreLabel)
        // Voice Control: "Tap Show 4 more" works as well as the spoken label.
        .accessibilityInputLabels([visibleText, expanded ? lessLabel : moreLabel])
        // Android's TalkBack state (#4886).
        .accessibilityValue(expanded ? "Expanded" : "Collapsed")
    }
}

/// One category of a release or a since section. Past `collapsedCount` entries
/// it folds behind "Show N more" — Android's `WHATS_NEW_COLLAPSED_HIGHLIGHTS` /
/// `SINCE_COLLAPSED_ENTRIES`: a release can list a dozen fixes, and the first
/// few say what kind of release it was.
private struct CategoryGroup: View {
    let category: WhatsNewCategory
    let highlights: [WhatsNewHighlight]
    /// The demos an entry names, as "Open …" chips — the since sheet only.
    var demosFor: (WhatsNewHighlight) -> [DemoItem] = { _ in [] }
    var onDemo: (DemoItem) -> Void = { _ in }
    @State private var expanded = false

    static let collapsedCount = 3

    private var hiddenCount: Int { max(0, highlights.count - Self.collapsedCount) }

    private var shown: ArraySlice<WhatsNewHighlight> {
        expanded ? highlights[...] : highlights.prefix(Self.collapsedCount)
    }

    var body: some View {
        let accent = category.accent
        VStack(alignment: .leading, spacing: 6) {
            Text(category.label)
                .font(SceneViewTokens.TypeScale.captionSemibold)
                .foregroundStyle(accent)
                .padding(.top, SceneViewTokens.Space.xs)
            ForEach(Array(shown.enumerated()), id: \.offset) { _, highlight in
                HStack(alignment: .firstTextBaseline, spacing: SceneViewTokens.Space.sm) {
                    Circle()
                        .fill(accent)
                        .frame(width: SceneViewTokens.Home.indicatorDot, height: SceneViewTokens.Home.indicatorDot)
                        // On the first line's x-height, not its baseline.
                        .alignmentGuide(.firstTextBaseline) { $0[.bottom] + 3 }
                        .accessibilityHidden(true)
                    Text(highlight.headline.replacingOccurrences(of: "`", with: ""))
                        .font(SceneViewTokens.TypeScale.captionRegular)
                        .foregroundStyle(SceneViewTokens.HomeColor.onSurface)
                        .lineSpacing(2)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                .accessibilityElement(children: .combine)
                let demos = demosFor(highlight)
                if !demos.isEmpty {
                    HStack(spacing: SceneViewTokens.Space.sm) {
                        ForEach(demos, id: \.sceneId) { demo in
                            OpenDemoChip(demo: demo) { onDemo(demo) }
                        }
                    }
                    .padding(.leading, SceneViewTokens.Home.indicatorDot + SceneViewTokens.Space.sm)
                }
            }
            .transition(.opacity)
            if hiddenCount > 0 {
                let label = category.label.lowercased()
                ShowMoreToggle(
                    expanded: $expanded,
                    hiddenCount: hiddenCount,
                    moreLabel: "Show \(hiddenCount) more \(label) entries",
                    lessLabel: "Show fewer \(label) entries",
                    leadingInset: SceneViewTokens.Home.indicatorDot + SceneViewTokens.Space.sm
                )
                .accessibilityIdentifier("whats-new-more-\(category.label)")
            }
        }
    }
}

/// "Open Fox animation" — Android's `DemoChip` under a since entry.
private struct OpenDemoChip: View {
    let demo: DemoItem
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            Text("Open \(demo.title)")
                .font(SceneViewTokens.TypeScale.caption)
                .foregroundStyle(SceneViewTokens.HomeColor.chipText)
                .lineLimit(1)
                .padding(.horizontal, SceneViewTokens.Glass.pillPaddingHorizontal)
                .frame(minHeight: SceneViewTokens.Glass.pillHeight)
                .background(SceneViewTokens.HomeColor.chipBackground, in: Capsule())
                .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityHint("Opens the demo")
        .accessibilityIdentifier("whats-new-since-open-\(demo.sceneId)")
    }
}

/// "What's new since you last tested" — Android's `WhatsNewSinceSheet`: every
/// entry shipped after the build this install last acknowledged, newest first,
/// grouped by release then category, each with chips for the demos it names.
/// Only "Got it" writes the marker; swiping the sheet away keeps the badge so
/// the user can come back to the list.
struct WhatsNewSinceSheet: View {
    let sections: [WhatsNewSection]
    /// The acknowledged build, `nil` when unknown.
    let seenVersion: String?
    let demos: [DemoItem]
    let onDemo: (DemoItem) -> Void
    let onGotIt: () -> Void

    private var count: Int { sections.reduce(0) { $0 + $1.entries.count } }

    var body: some View {
        SheetNavigation(title: "What's new") {
            ScrollView {
                VStack(alignment: .leading, spacing: SceneViewTokens.Space.md) {
                    Text(subtitle)
                        .font(SceneViewTokens.TypeScale.captionRegular)
                        .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)
                        // The title is the bar's now; the sheet's first line keeps
                        // the identifier the UI tests wait on.
                        .accessibilityIdentifier("whats-new-since-title")

                    ForEach(sections, id: \.self) { section in
                        sinceSection(section)
                    }

                    Divider()
                        .overlay(SceneViewTokens.HomeColor.outlineSubtle)
                    Button(action: onGotIt) {
                        Text("Got it")
                            .font(SceneViewTokens.TypeScale.bodySemibold)
                            .foregroundStyle(SceneViewTokens.HomeColor.onPrimary)
                            .frame(maxWidth: .infinity, minHeight: SceneViewTokens.Layout.touchTarget)
                            .background(SceneViewTokens.HomeColor.primary, in: Capsule())
                            .contentShape(Capsule())
                    }
                    .buttonStyle(PressScaleButtonStyle())
                    .accessibilityIdentifier("whats-new-since-got-it")
                    Text("You can revisit these updates from the home screen.")
                        .font(SceneViewTokens.TypeScale.captionRegular)
                        .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)
                        .frame(maxWidth: .infinity)
                        .multilineTextAlignment(.center)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, SceneViewTokens.Space.lg - SceneViewTokens.Space.xs)
                .padding(.top, SceneViewTokens.Space.xs)
                .padding(.bottom, SceneViewTokens.Space.xl)
            }
            .scrollIndicators(.hidden)
            .accessibilityIdentifier("whats-new-since-sheet")
        }
    }

    private var subtitle: String {
        guard let seenVersion, !seenVersion.isEmpty else { return "Discover the latest improvements" }
        return "\(count) \(count == 1 ? "improvement" : "improvements") since version \(seenVersion)"
    }

    @ViewBuilder
    private func sinceSection(_ section: WhatsNewSection) -> some View {
        VStack(alignment: .leading, spacing: SceneViewTokens.Space.sm) {
            HStack(alignment: .firstTextBaseline) {
                Text(section.version.map { "v\($0)" } ?? "New in this update")
                    .font(.system(size: SceneViewTokens.TypeScale.cardSize, weight: .bold))
                    .foregroundStyle(SceneViewTokens.HomeColor.onSurface)
                    .accessibilityAddTraits(.isHeader)
                Spacer()
                if let date = section.date {
                    Text(date)
                        .font(SceneViewTokens.TypeScale.caption)
                        .foregroundStyle(SceneViewTokens.HomeColor.onSurfaceDim)
                }
            }
            ForEach(WhatsNewCategory.allCases, id: \.self) { category in
                let group = section.entries.filter { $0.category == category }
                if !group.isEmpty {
                    CategoryGroup(category: category, highlights: group,
                                  demosFor: { WhatsNewSinceSheet.demos(namedIn: $0.headline, from: demos) },
                                  onDemo: onDemo)
                }
            }
        }
    }

    /// Android's `demosMentionedIn`: demo titles of six letters or more found
    /// in the entry as whole words, case-insensitive, two at most — short
    /// titles ("Text", "Fog") would match half the changelog.
    static func demos(namedIn headline: String, from demos: [DemoItem]) -> [DemoItem] {
        let text = headline.lowercased()
        var found: [DemoItem] = []
        for demo in demos where demo.title.count >= 6 {
            let title = NSRegularExpression.escapedPattern(for: demo.title.lowercased())
            if text.range(of: "\\b\(title)\\b", options: .regularExpression) != nil,
               !found.contains(where: { $0.sceneId == demo.sceneId }) {
                found.append(demo)
                if found.count == 2 { break }
            }
        }
        return found
    }
}

extension WhatsNewCategory {
    /// Android's `categoryAccent`: Added `primary`, Fixed `tertiary`, Changed
    /// and Performance `secondary`, Removed `error`.
    var accent: Color {
        switch self {
        case .added: return SceneViewTokens.HomeColor.primary
        case .fixed: return SceneViewTokens.HomeColor.tertiary
        case .changed, .performance: return SceneViewTokens.HomeColor.secondary
        case .removed: return SceneViewTokens.HomeColor.error
        }
    }
}
