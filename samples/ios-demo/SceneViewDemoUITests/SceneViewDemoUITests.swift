// SceneViewDemoUITests.swift
//
// UI-testing smoke suite for the SceneView iOS demo (#2803, part of the
// iOS-parity tracker #2798). This target is what makes `render-tests.yml`'s
// "iOS screenshot tests" job REAL: before it, that job ran the logic-only
// `SceneViewDemoTests` unit target, which emits ZERO `XCTAttachment` images —
// so the job captured nothing despite its name.
//
// The suite launches the app in a simulator and captures a screenshot of:
//   1. the launch screen (Showcase tab) and every tab in the tab bar, and
//   2. a representative subset of WORKING 3D demos, each reached headlessly via
//      the app's `-demo <id>` launch argument — the same deep-link path the App
//      Store screenshot pipeline uses (see
//      `.claude/scripts/capture-appstore-screenshots.sh`) — with `-qa_mode 1`
//      to freeze auto-rotation for a deterministic frame.
//
// Every attachment sets `lifetime = .keepAlways` so the PNGs survive a GREEN
// run and land in the `.xcresult`, from which `render-tests.yml` exports them
// as real PNG artifacts.
//
// Scope is a deliberately honest smoke, not the full ~42-demo catalog (#2803):
//   * AR demos are NOT screenshotted — the simulator has no camera, so ARKit
//     demos never reach a rendered frame.
//   * The tab-bar pass is anchored on the tab bar itself (not a demo id), so it
//     always yields ≥4 PNGs even if every demo id were later renamed.
//   * The demo-id pass asserts only that the app stays alive.

import Foundation
import XCTest
import UIKit

final class SceneViewDemoUITests: XCTestCase {

    override func setUpWithError() throws {
        // A single unreachable demo must never abort the remaining captures.
        continueAfterFailure = true
    }

    /// Attach the app's current screen as a keep-always PNG named `name`.
    /// `.keepAlways` is required — a passing test discards its attachments by
    /// default, which would leave the screenshot job with an empty artifact.
    /// Every launch turns the push pre-prompt off: a sheet that may appear after the
    /// second sample closed must not cover the screen a test is about to tap. The
    /// usage-statistics consent is pre-answered for the same reason: in the EEA, UK and
    /// Switzerland its sheet comes up over Home on first launch.
    /// The build version the home's freshness window counts from, pinned so the
    /// hero pager and the What's new row exist whatever `MARKETING_VERSION` the
    /// app was built with. A declaration ahead of it counts as recent, so a demo
    /// only ever enters the window under this pin: tests read the chips, never
    /// a named demo (#4272).
    private static let freshnessBuild = ["-demo_freshness_build", "4.52.0"]
    private static let tabTitles = ["Showcase", "AR View", "About"]

    private static func makeApp() -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-push_preprompt", "off", "-support_prompt", "off", "-telemetry_consent", "denied"]
        return app
    }

    private func snapshot(_ app: XCUIApplication, _ name: String) {
        attach(app.screenshot(), name)
    }

    private func attach(_ screenshot: XCUIScreenshot, _ name: String) {
        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }

    /// Filesystem-safe token for an attachment name derived from a UI label.
    private func slug(_ raw: String) -> String {
        let lowered = raw.lowercased()
        let mapped = lowered.map { ch -> Character in
            (ch.isLetter || ch.isNumber) ? ch : "-"
        }
        return String(mapped)
    }

    @MainActor
    private func selectTab(_ title: String, in tabBar: XCUIElement, taps: Int) -> Bool {
        let button = tabBar.buttons[title]
        for _ in 0..<taps {
            guard button.waitForExistence(timeout: 30) else {
                XCTFail("the \(title) tab is missing")
                return false
            }
            guard waitUntilHittable(button, timeout: 30) else {
                XCTFail("the \(title) tab never became hittable")
                return false
            }
            button.tap()
            if wait(for: button, "selected == true", timeout: 30) { return true }
        }
        XCTFail("the \(title) tab did not become selected after \(taps) tap(s)")
        return false
    }

    /// Launch, then walk the tab bar. Anchored on the tab bar (not any demo
    /// id), so it always produces launch + one PNG per tab (≥4 total on iOS).
    @MainActor
    func testLaunchAndTabScreenshots() {
        let app = Self.makeApp()
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30),
                      "app never reached the foreground")
        let tabBar = app.tabBars.firstMatch
        guard tabBar.waitForExistence(timeout: 30) else {
            XCTFail("no tab bar found after launch")
            return
        }
        // An app screenshot queries the entire accessibility tree, which can
        // time out while the tab's main thread is busy (#5510).
        attach(XCUIScreen.main.screenshot(), "01-launch")
        // Avoid repeatedly enumerating the accessibility tree by index while
        // the 3D stage starts up.
        for (i, title) in Self.tabTitles.enumerated() {
            // Tap even the default Showcase tab. A launch overlay may consume that
            // first tap, so it gets a second one. No other tab does: needing two
            // means the app froze, which a second tap hid on AR View (#5328).
            guard selectTab(title, in: tabBar, taps: i == 0 ? 2 : 1) else { continue }
            if title == "About" {
                // The in-app tips must stay reachable under About's identity block.
                XCTAssertTrue(app.descendants(matching: .any)["about-support"].waitForExistence(timeout: 10),
                              "the About tab has no Support SceneView card")
            }
            // The AR cards open without their frosted band, which is drawn in the
            // background: up to 14 s for the visible ones on CI. Capture them done.
            Thread.sleep(forTimeInterval: title == "AR View" ? 20 : 1.5)
            let name = String(format: "%02d-tab-%@", i + 2, slug(title))
            capture(app, name, screenshot: XCUIScreen.main.screenshot())
        }
    }

    /// A representative subset of WORKING 3D demos, each launched headlessly
    /// via `-demo <id>`. Kept in sync (by intent) with the App Store screenshot
    /// pipeline's `DEMOS` array — pure-3D demos proven to render on a CI
    /// simulator without a camera.
    func testWorkingDemoScreenshots() {
        let demos = [
            "model-viewer",
            "materials",
            "animation-physics",
            "lighting",
        ]
        for (index, id) in demos.enumerated() {
            let app = Self.makeApp()
            // `-demo <id>` routes straight to the demo on the first frame;
            // `-qa_mode 1` freezes auto-rotation for a deterministic capture.
            app.launchArguments += ["-demo", id, "-qa_mode", "1"]
            app.launch()
            XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30),
                          "app never reached the foreground for -demo \(id)")
            // Let the scene load its model and settle its first frames, then wait
            // for the spinner of a demo that shows one. A fixed 5 s captured
            // Model Viewer without its model, every night, and passed (#5328).
            Thread.sleep(forTimeInterval: 5)
            XCTAssertTrue(waitForDisappearance(of: app.progressIndicators.firstMatch, timeout: 60),
                          "\(id) never finished loading")
            Thread.sleep(forTimeInterval: 2)
            snapshot(app, String(format: "%02d-demo-%@", index + 6, slug(id)))
            // A viewport that renders nothing is one flat colour (#3008). These
            // four demos span more than 200 of the 255 levels.
            if let pixels = try? stagePixels(of: app) {
                XCTAssertGreaterThan(contrast(pixels), 60, "\(id) drew an empty stage")
            } else {
                XCTFail("could not read the stage of \(id)")
            }
            app.terminate()
        }
    }

    /// The middle of the stage as 96 x 96 opaque RGBA pixels. The crop excludes
    /// all controls and the status bar.
    private func stagePixels(of app: XCUIApplication) throws -> [UInt8] {
        let image = try XCTUnwrap(app.screenshot().image.cgImage)
        let crop = try XCTUnwrap(image.cropping(to: CGRect(
            x: Double(image.width) * 0.1, y: Double(image.height) * 0.2,
            width: Double(image.width) * 0.8, height: Double(image.height) * 0.4
        )))
        var pixels = [UInt8](repeating: 0, count: 96 * 96 * 4)
        try pixels.withUnsafeMutableBytes { storage in
            let context = try XCTUnwrap(CGContext(data: storage.baseAddress, width: 96, height: 96,
                bitsPerComponent: 8, bytesPerRow: 96 * 4,
                space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
            context.draw(crop, in: CGRect(x: 0, y: 0, width: 96, height: 96))
        }
        return pixels
    }

    /// From 0, one flat colour, to 255: the lightest pixel minus the darkest.
    private func contrast(_ rgba: [UInt8]) -> Int {
        var darkest = 255
        var lightest = 0
        for pixel in stride(from: 0, to: rgba.count, by: 4) {
            let red = Int(rgba[pixel])
            let green = Int(rgba[pixel + 1])
            let blue = Int(rgba[pixel + 2])
            let level = (red + green + blue) / 3
            darkest = min(darkest, level)
            lightest = max(lightest, level)
        }
        return lightest - darkest
    }

    /// Exercise the real renderer: advancing animation must change the character pixels,
    /// while pausing must hold them. The crop excludes all controls and the status bar.
    func testFoxAnimationTransport() throws {
        let app = Self.makeApp()
        app.launchArguments += ["-demo", "animation-physics"]
        app.launch()
        let pause = app.buttons["Pause"]
        XCTAssertTrue(pause.waitForExistence(timeout: 30))
        XCTAssertTrue(wait(for: pause, "enabled == true", timeout: 30), "Pause never became active")
        Thread.sleep(forTimeInterval: 2)

        func stagePixels() throws -> [UInt8] { try self.stagePixels(of: app) }
        func difference(_ first: [UInt8], _ second: [UInt8]) -> Double {
            zip(first, second).reduce(0.0) { $0 + abs(Double($1.0) - Double($1.1)) }
                / Double(first.count)
        }

        // A clip loops, so two captures one or two loops apart show the same pose:
        // Run lasts 1.158 s, a capture takes about 2 s on CI, and a fox at full
        // gallop once differed by 0.05 (#5328). Compare the first capture with
        // several, unevenly spaced: they cannot all fall on a whole loop.
        func assertMoves(_ message: String) throws {
            let first = try stagePixels()
            var largest = 0.0
            for pause in [0.3, 0.7, 0.5, 0.9] where largest <= 1 {
                Thread.sleep(forTimeInterval: pause)
                largest = max(largest, difference(first, try stagePixels()))
            }
            XCTAssertGreaterThan(largest, 1, message)
        }

        try assertMoves("Survey must animate on first open")

        for clip in ["Walk", "Run"] {
            let button = app.buttons[clip]
            // A starved simulator can drop a tap (December 23: Walk never lit up, Run did).
            // Picking a clip twice is harmless, and a button that does not work still fails.
            var picked = false
            for _ in 0..<3 where !picked {
                button.tap()
                picked = wait(for: button, "selected == true")
            }
            XCTAssertTrue(picked, "\(clip) did not become selected")
            Thread.sleep(forTimeInterval: 0.5)
            try assertMoves("\(clip) must visibly animate")
        }
        pause.tap()
        XCTAssertTrue(app.buttons["Play"].exists)
        Thread.sleep(forTimeInterval: 1)
        let held = try stagePixels()
        Thread.sleep(forTimeInterval: 0.7)
        XCTAssertLessThan(difference(held, try stagePixels()), 0.1,
                          "Pause must hold the actual rendered pose")
        snapshot(app, "fox-paused")
        let orbitStart = app.coordinate(withNormalizedOffset: CGVector(dx: 0.45, dy: 0.42))
        let orbitEnd = app.coordinate(withNormalizedOffset: CGVector(dx: 0.72, dy: 0.47))
        orbitStart.press(forDuration: 0.1, thenDragTo: orbitEnd)
        Thread.sleep(forTimeInterval: 1)
        XCTAssertGreaterThan(difference(held, try stagePixels()), 1,
                             "Orbit must change the view of the paused character")
        snapshot(app, "fox-orbit")

        let speed = app.sliders["animation-speed"]
        XCTAssertTrue(speed.exists)
        // XCTest's slider adjustment is best effort. A stepped slider can
        // stop one tick short, and the SwiftUI label updates separately.
        for _ in 0..<2 where speed.normalizedSliderPosition < 1 {
            speed.adjust(toNormalizedSliderPosition: 1)
        }
        XCTAssertTrue(app.staticTexts["2×"].waitForExistence(timeout: 5),
                      "Playback speed did not reach 2× (slider: \(speed.normalizedSliderPosition))")
        app.buttons["Survey"].tap()
        XCTAssertTrue(pause.exists, "Selecting a clip from pause starts playback")
        app.buttons["Loop"].tap()
        let finished = app.buttons["Play"]
        XCTAssertTrue(finished.waitForExistence(timeout: 10), "Once must finish and show Play")
        finished.tap()
        XCTAssertTrue(pause.exists, "A completed clip can be replayed")
    }

    // MARK: - Black-viewport probe (#3008)

    /// Opt-in probe for the intermittent black viewport of #3008: a `SceneView`
    /// re-created by `.id()` sometimes renders nothing at all — no model, no
    /// skybox — permanently.
    ///
    /// **Opt-in on purpose.** It takes minutes and it is a measurement rig, not
    /// a smoke test, so it skips unless `SV_BLACK_PROBE=1` reaches the *runner*
    /// process. Neither exporting it in the shell nor passing
    /// `TEST_RUNNER_SV_BLACK_PROBE=1` to `xcodebuild test` does that — measured:
    /// the test then sees no `SV_*` key at all. Put it in the `.xctestrun`
    /// instead, which also makes repeated passes cheap (no rebuild between
    /// runs, which is what an interleaved baseline/fixed window needs):
    ///
    /// ```
    /// xcodebuild build-for-testing -scheme SceneViewDemoUITests \
    ///   -destination '…' -derivedDataPath DD
    /// # add SV_BLACK_PROBE / SV_PROBE_SWITCHES / SV_PROBE_LABEL to every
    /// # target's EnvironmentVariables in DD/Build/Products/*.xctestrun, then:
    /// xcodebuild test-without-building -xctestrun <patched> -destination '…' \
    ///   -only-testing:SceneViewDemoUITests/SceneViewDemoUITests/testBlackViewportProbe
    /// ```
    ///
    /// Read the counts off the exported attachments: a viewport is black when
    /// the brightest subpixel over the viewport crop is `0`.
    ///
    /// Two things here are load-bearing and must not be "tidied up":
    ///
    /// - **No `-qa_mode 1`.** Every other capture in this file freezes
    ///   auto-rotation for determinism, but `qa_mode` passes
    ///   `autoRotate(speed: 0)`, and a zero speed makes `SceneView`'s
    ///   auto-rotate task return immediately instead of driving `applyCamera()`
    ///   at 60 Hz (#2896). That is a different render path from the one the
    ///   defect was measured on, so the probe runs the shipping path.
    /// - **Two samples per switch.** A viewport is only counted black when it
    ///   is still black on the *second* sample — a frame that has not rendered
    ///   yet is not a black viewport, and conflating the two is how a "black
    ///   screen" verdict gets manufactured.
    ///
    /// The subject row alternates between the two *streamed* chips that stay
    /// fully on-screen. Slot 0 ("Soldier") is deliberately not in the rotation:
    /// it is bundled and renders on the process's first `RealityView`, which
    /// has never been observed to fail, so including it would dilute the rate
    /// with switches that cannot reproduce.
    func testBlackViewportProbe() throws {
        guard ProcessInfo.processInfo.environment["SV_BLACK_PROBE"] == "1" else {
            throw XCTSkip("Set SV_BLACK_PROBE=1 to run the #3008 measurement rig.")
        }
        let switches = Int(
            ProcessInfo.processInfo.environment["SV_PROBE_SWITCHES"] ?? "8"
        ) ?? 8
        let label = ProcessInfo.processInfo.environment["SV_PROBE_LABEL"] ?? "run"

        let app = Self.makeApp()
        app.launchArguments += ["-demo", "animation-physics"]
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30),
                      "app never reached the foreground")

        let fab = app.buttons["demo-settings-fab"]
        XCTAssertTrue(fab.waitForExistence(timeout: 20), "settings FAB never appeared")
        // Let slot 0 settle first: it is the control that proves the rig is
        // driving a live scene rather than a stalled app.
        Thread.sleep(forTimeInterval: 12)
        snapshot(app, "\(label)-00-control-soldier")
        fab.tap()

        let chips = ["Retro TV Robot", "Catfish Mech"]
        for i in 0..<switches {
            let name = chips[i % chips.count]
            let chip = app.buttons[name]
            guard chip.waitForExistence(timeout: 10) else {
                XCTFail("subject chip '\(name)' never appeared on switch \(i + 1)")
                return
            }
            chip.tap()
            Thread.sleep(forTimeInterval: 12)
            snapshot(app, String(format: "%@-%02d-a-%@", label, i + 1, slug(name)))
            Thread.sleep(forTimeInterval: 8)
            snapshot(app, String(format: "%@-%02d-b-%@", label, i + 1, slug(name)))
        }
    }

    /// A pinch on a demo's 3D stage drives the camera; it must never dismiss
    /// the demo (#4008). The catalogue opens demos with a zoom transition,
    /// whose system pinch-to-dismiss used to take the stage's zoom-out pinch
    /// and shrink the whole demo back into its card. Opened from the Showcase
    /// hero on purpose: the `-demo` launch path has no zoom transition, so it
    /// cannot reproduce this.
    func testPinchOnDemoStageDoesNotDismissTheDemo() {
        let app = Self.makeApp()
        app.launch()
        let hero = app.descendants(matching: .any)["home-hero"]
        XCTAssertTrue(hero.waitForExistence(timeout: 30), "Showcase hero never appeared")
        let close = app.descendants(matching: .any)["demo-close"]
        XCTAssertTrue(tap(hero, toShow: close, timeout: 20), "the demo never opened")
        // Let the model land and the framing settle.
        Thread.sleep(forTimeInterval: 6)
        snapshot(app, "4008-01-before-pinch")

        let stage = app.windows.firstMatch
        for _ in 0..<3 {
            stage.pinch(withScale: 0.4, velocity: -1.5)
            Thread.sleep(forTimeInterval: 1.5)
        }
        snapshot(app, "4008-02-after-pinch-out")
        XCTAssertTrue(close.exists && close.isHittable, "a pinch on the stage dismissed the demo")
    }

    /// A screen pushed with a zoom transition takes the system's swipe-down
    /// and pinch dismissal, and SwiftUI has no `interactiveDismissDisabled()`
    /// for a push: a pull-to-refresh at the top of Explore and a zoom-out
    /// pinch on the model viewer's stage both closed the screen. Explore and
    /// the viewers now push plainly; this keeps it that way. The viewer half
    /// needs a live gallery card, and is skipped when no feed loads.
    func testPullAndPinchDoNotCloseExploreOrTheModelViewer() throws {
        let app = Self.makeApp()
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30),
                      "app never reached the foreground")
        let browse = app.buttons["Browse online models"]
        for _ in 0..<12 where !(browse.exists && browse.isHittable) {
            app.swipeUp()
        }
        XCTAssertTrue(browse.waitForExistence(timeout: 10), "Browse online models card not found")
        // Same settle-and-retry as the #4015 test below.
        Thread.sleep(forTimeInterval: 1.5)
        let search = app.textFields["explore-search-field"]
        for _ in 0..<2 where !search.exists {
            browse.tap()
            _ = search.waitForExistence(timeout: 8)
        }
        XCTAssertTrue(search.waitForExistence(timeout: 7), "Explore never opened")
        Thread.sleep(forTimeInterval: 2)

        let window = app.windows.firstMatch
        func pullDown() {
            window.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.4))
                .press(forDuration: 0.05,
                       thenDragTo: window.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.9)))
            Thread.sleep(forTimeInterval: 2)
        }
        pullDown()
        window.pinch(withScale: 0.4, velocity: -1.5)
        Thread.sleep(forTimeInterval: 2)
        snapshot(app, "zoom-dismiss-01-explore-after-pull-and-pinch")
        XCTAssertTrue(search.exists, "a pull-down or a pinch closed Explore")

        // The first card of a horizontal rail: a live gallery card.
        Thread.sleep(forTimeInterval: 6)
        var card: XCUIElement?
        for i in 0..<app.scrollViews.count where card == nil {
            let rail = app.scrollViews.element(boundBy: i)
            guard rail.frame.width > rail.frame.height * 1.5 else { continue }
            let first = rail.buttons.firstMatch
            if first.exists && first.isHittable { card = first }
        }
        guard let card else {
            throw XCTSkip("no live gallery card loaded, so the viewer half cannot run")
        }
        card.tap()
        Thread.sleep(forTimeInterval: 6)
        XCTAssertFalse(search.isHittable, "the model viewer never opened")
        let title = app.navigationBars.firstMatch.identifier
        for _ in 0..<3 {
            window.pinch(withScale: 0.4, velocity: -1.5)
            Thread.sleep(forTimeInterval: 1.5)
        }
        pullDown()
        snapshot(app, "zoom-dismiss-02-viewer-after-pinch-and-pull")
        XCTAssertTrue(app.navigationBars[title].exists && !search.isHittable,
                      "a pinch or a swipe down on the stage closed the model viewer")
    }

    /// #4015: on iPad, Explore's scrolled content was drawn over the top bar,
    /// between the floating tab bar and the navigation bar. Opens Explore from
    /// the Showcase card, scrolls, and keeps a frame of the top edge.
    func testExploreScrolledContentStaysUnderTheTopBar() {
        // Portrait on purpose: #4015 was reported in landscape, but the bug is
        // the same in portrait, and forcing landscape from XCUITest on the
        // iPad simulator leaves the hit-test frames rotated (taps miss).
        let app = Self.makeApp()
        app.launch()
        XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30),
                      "app never reached the foreground")

        let browse = app.buttons["Browse online models"]
        for _ in 0..<12 where !(browse.exists && browse.isHittable) {
            app.swipeUp()
        }
        XCTAssertTrue(browse.waitForExistence(timeout: 10), "Browse online models card not found")
        // Let the last swipe's momentum settle, or the tap lands mid-scroll and
        // is swallowed; retry once for the same reason.
        Thread.sleep(forTimeInterval: 1.5)
        let search = app.textFields["explore-search-field"]
        for _ in 0..<2 where !search.exists {
            browse.tap()
            _ = search.waitForExistence(timeout: 8)
        }
        XCTAssertTrue(search.waitForExistence(timeout: 7), "Explore never opened")
        Thread.sleep(forTimeInterval: 2)
        snapshot(app, "4015-01-explore-top")

        app.swipeUp(velocity: .slow)
        app.swipeUp(velocity: .slow)
        Thread.sleep(forTimeInterval: 2)
        snapshot(app, "4015-02-explore-scrolled")

        let back = app.navigationBars.buttons.firstMatch
        XCTAssertTrue(back.exists && back.isHittable, "the top bar's back button is gone")
    }

    /// "The tab closes when you go into Featured" (02/10): scrolling from the
    /// hero into Featured folded the tab bar down to its selected item, and it
    /// stayed folded through a demo and back. Scrolls to each Featured card,
    /// opens it, closes it, and checks every tab is still there each time, and
    /// that the home came back where it was left.
    /// Frames are also written to `$SV_CAPTURE_DIR` when the runner sets it
    /// (`TEST_RUNNER_SV_CAPTURE_DIR=… xcodebuild test …`).
    func testFeaturedRoundTripKeepsTheHome() {
        let app = Self.makeApp()
        app.launchArguments += Self.freshnessBuild
        app.launch()
        let header = app.descendants(matching: .any)["home-section-featured"]
        XCTAssertTrue(header.waitForExistence(timeout: 30), "the Featured group never appeared")
        Thread.sleep(forTimeInterval: 2)
        capture(app, "featured-01-home")

        let tabs = Self.tabTitles.map { app.tabBars.buttons[$0] }
        func assertTabsOnScreen(_ moment: String) {
            for tab in tabs {
                XCTAssertTrue(tab.exists && tab.isHittable, "a tab is folded away \(moment)")
            }
        }
        assertTabsOnScreen("on launch")
        for (step, id) in ["cosmos", "materials"].enumerated() {
            let card = app.descendants(matching: .any)["home-featured-\(id)"]
            for _ in 0..<6 where !(card.exists && card.isHittable) {
                app.swipeUp(velocity: .slow)
            }
            Thread.sleep(forTimeInterval: 1.5)
            XCTAssertTrue(card.isHittable, "Featured \(id) never came on screen")
            let before = card.frame
            capture(app, "featured-\(step + 2)a-\(id)-before")
            assertTabsOnScreen("after scrolling to \(id)")
            let close = app.descendants(matching: .any)["demo-close"]
            // As in Explore, scroll momentum can consume the first tap.
            guard tap(card, toShow: close) else {
                XCTFail("\(id) never opened")
                return
            }
            Thread.sleep(forTimeInterval: 4)
            capture(app, "featured-\(step + 2)b-\(id)-open")
            close.tap()
            Thread.sleep(forTimeInterval: 2.5)
            capture(app, "featured-\(step + 2)c-\(id)-back")

            assertTabsOnScreen("after closing \(id)")
            XCTAssertTrue(card.exists && card.isHittable,
                          "the home did not come back where it was left after \(id)")
            XCTAssertEqual(card.frame.minY, before.minY, accuracy: 4,
                           "the home scrolled away while \(id) was open")
        }
    }

    /// Android's `motion-expand` (#4883): a category with more than three
    /// entries opens on its first three, "Show N more" unfolds the rest in
    /// place and "Show less" folds it back. The since sheet from 4.40.0 spans
    /// enough releases for one to fold.
    func testWhatsNewSinceSheetFoldsLongCategories() throws {
        let app = Self.makeApp()
        app.launchArguments += ["-whats_new_seen_version", "4.40.0"]
        app.launchArguments += Self.freshnessBuild
        app.launch()
        let sparkle = app.buttons["home-whats-new"]
        XCTAssertTrue(sparkle.waitForExistence(timeout: 30), "the header's What's new button never appeared")
        XCTAssertTrue(tap(sparkle, toShow: app.descendants(matching: .any)["whats-new-since-sheet"]),
                      "the since sheet never opened")
        let toggle = app.buttons
            .matching(NSPredicate(format: "identifier BEGINSWITH 'whats-new-more-'"))
            .firstMatch
        guard toggle.waitForExistence(timeout: 3) else {
            throw XCTSkip("no category has more than three entries since 4.40.0: nothing to fold")
        }
        let folded = toggle.label
        XCTAssertTrue(folded.hasPrefix("Show ") && folded.hasSuffix(" entries") && !folded.hasPrefix("Show fewer"),
                      "unexpected label: \(folded)")
        // Bring the toggle on screen first: a tap scrolls to it, which would
        // move it on its own.
        let sheet = app.descendants(matching: .any)["whats-new-since-sheet"]
        for _ in 0..<8 where !(toggle.isHittable && toggle.frame.maxY < app.frame.maxY * 0.8) {
            sheet.swipeUp(velocity: .slow)
        }
        let below = toggle.frame.minY
        toggle.tap()
        XCTAssertTrue(wait(for: toggle, "label BEGINSWITH 'Show fewer '"), "Show more did not unfold: \(toggle.label)")
        XCTAssertGreaterThan(toggle.frame.minY, below + 10, "the hidden entries did not appear above the toggle")
        toggle.tap()
        XCTAssertTrue(wait(for: toggle, "label == %@", folded), "Show less did not fold the category back: \(toggle.label)")
    }

    /// "I still struggle to see where the new things are" (02/10), then "the
    /// app only has these samples" (#4304, #4312): the What's new row under the
    /// hero opens the What's new sheet over a catalogue left whole — it never
    /// selects the chip. The chip is the opt-in filter: it cuts the list down,
    /// a second tap or "Show all N samples" at the end of the list brings the
    /// whole catalogue back.
    func testWhatsNewRowOpensTheSheetAndTheChipFiltersWithAWayOut() {
        let app = Self.makeApp()
        app.launchArguments += Self.freshnessBuild
        app.launch()
        let row = app.descendants(matching: .any)["home-whats-new-row"]
        XCTAssertTrue(row.waitForExistence(timeout: 30), "the What's new row never appeared")
        Thread.sleep(forTimeInterval: 2)
        capture(app, "whats-new-01-home")

        // The row sits between the hero and Featured, as on Android.
        let featuredHeader = app.descendants(matching: .any)["home-section-featured"]
        XCTAssertTrue(featuredHeader.exists, "the Featured group is missing")
        XCTAssertLessThan(row.frame.minY, featuredHeader.frame.minY,
                          "the What's new row is not above Featured")

        let sheet = app.descendants(matching: .any)
            .matching(NSPredicate(format: "identifier IN %@", ["whats-new-sheet", "whats-new-title"]))
            .firstMatch
        XCTAssertTrue(tap(row, toShow: sheet), "the What's new sheet never opened")
        Thread.sleep(forTimeInterval: 1.5)
        capture(app, "whats-new-02-sheet")

        let close = app.buttons["whats-new-close"]
        XCTAssertTrue(close.waitForExistence(timeout: 5), "the What's new close button is missing")
        XCTAssertTrue(close.isHittable, "the What's new close button is not reachable")
        close.tap()
        XCTAssertTrue(waitForDisappearance(of: sheet, timeout: 6), "the What's new sheet did not close")

        let chip = app.buttons["home-chip-whats-new"]
        let showAll = app.descendants(matching: .any)["home-show-all"]
        XCTAssertTrue(chip.waitForExistence(timeout: 5), "the What's new chip is missing")
        XCTAssertFalse(chip.isSelected, "the What's new row selected the chip")
        XCTAssertFalse(showAll.exists, "\"Show all\" is offered over the whole catalogue")

        // The chip is the filter, and its own off switch.
        scroll(app, to: chip)
        chip.tap()
        Thread.sleep(forTimeInterval: 1.5)
        capture(app, "whats-new-03-filtered")
        XCTAssertTrue(chip.isSelected, "the What's new chip did not select")
        // Exercise the off switch before scrolling the chip off screen. A
        // return swipe can still be decelerating when the chip is hittable.
        XCTAssertTrue(showAll.waitForExistence(timeout: 5), "a filtered list has no \"Show all\"")
        chip.tap()
        XCTAssertTrue(waitForDisappearance(of: showAll, timeout: 5), "\"Show all\" outlived the filter")
        XCTAssertFalse(chip.isSelected, "a second tap did not clear the What's new chip")

        chip.tap()
        XCTAssertTrue(showAll.waitForExistence(timeout: 5), "a filtered list has no \"Show all\"")
        XCTAssertTrue(chip.isSelected, "the What's new chip did not reselect")
        // Every demo row left carries a "New" or "Updated" chip. Read from the
        // rows themselves (their label leads with the chip), never from a demo
        // named here (#4272). The grid is lazy: check what is on screen, then
        // again a screen further down.
        let demoRows = app.descendants(matching: .any)
            .matching(NSPredicate(format: "identifier BEGINSWITH %@", "home-row-"))
        let staleRows = app.descendants(matching: .any).matching(NSPredicate(
            format: "identifier BEGINSWITH %@ AND NOT (label BEGINSWITH %@ OR label BEGINSWITH %@)",
            "home-row-", "New. ", "Updated. "))
        XCTAssertGreaterThan(demoRows.count, 0, "the What's new filter left no demo")
        XCTAssertEqual(staleRows.count, 0, "a demo with nothing new is still listed")
        app.swipeUp()
        Thread.sleep(forTimeInterval: 1)
        XCTAssertEqual(staleRows.count, 0, "a demo with nothing new is still listed further down")

        // "Show all N samples" ends the filtered list and clears it.
        scroll(app, to: showAll)
        capture(app, "whats-new-04-show-all")
        XCTAssertTrue(showAll.label.hasPrefix("Show all ") && showAll.label.hasSuffix(" samples"),
                      "unexpected \"Show all\" label: \(showAll.label)")
        showAll.tap()
        Thread.sleep(forTimeInterval: 2)
        capture(app, "whats-new-05-all-again")
        XCTAssertFalse(showAll.exists, "\"Show all\" is still there over the whole catalogue")
        XCTAssertTrue(chip.exists && !chip.isSelected, "\"Show all\" did not clear the What's new chip")
    }

    /// Android's "since you last tested" flow. Launched as an install that last
    /// acknowledged 4.40.0 (the argument domain stands in for the stored
    /// marker): the header's sparkle carries the badge and opens the since
    /// sheet; "Got it" clears the badge.
    func testWhatsNewSinceSheet() {
        let app = Self.makeApp()
        app.launchArguments += ["-whats_new_seen_version", "4.40.0"]
        app.launchArguments += Self.freshnessBuild
        app.launch()

        let sparkle = app.buttons["home-whats-new"]
        XCTAssertTrue(sparkle.waitForExistence(timeout: 30), "the header's What's new button never appeared")
        let badge = app.descendants(matching: .any)["home-whats-new-badge"]
        XCTAssertTrue(badge.waitForExistence(timeout: 10), "nothing is badged although 4.40.0 is long past")
        Thread.sleep(forTimeInterval: 2)
        capture(app, "since-01-home-badged")

        let title = app.descendants(matching: .any)["whats-new-since-title"]
        XCTAssertTrue(tap(sparkle, toShow: title), "the since sheet never opened")
        Thread.sleep(forTimeInterval: 1.5)
        capture(app, "since-02-sheet")

        let gotIt = app.buttons["whats-new-since-got-it"]
        for _ in 0..<15 where !(gotIt.exists && gotIt.isHittable) {
            app.descendants(matching: .any)["whats-new-since-sheet"].firstMatch.swipeUp(velocity: .fast)
        }
        XCTAssertTrue(gotIt.isHittable, "\"Got it\" is out of reach")
        gotIt.tap()
        XCTAssertTrue(waitForDisappearance(of: title, timeout: 6), "\"Got it\" did not close the sheet")
        XCTAssertTrue(waitForDisappearance(of: badge, timeout: 4), "\"Got it\" left the badge on")
    }

    /// Swipes the page up until `element` can take a tap.
    private func scroll(_ app: XCUIApplication, to element: XCUIElement) {
        for _ in 0..<10 where !(element.exists && element.isHittable) {
            app.swipeUp(velocity: .slow)
        }
        Thread.sleep(forTimeInterval: 1)
        XCTAssertTrue(element.isHittable, "\(element) never came on screen")
    }

    /// Waits until `element` matches `format`, instead of a fixed sleep.
    ///
    /// One query of the app can outlast the whole timeout on a busy runner (9 s and 20 s seen):
    /// the waiter then gives up without having read a single answer. So the last word goes to the
    /// screen as it is after the wait, as `waitForExistence` does.
    private func wait(for element: XCUIElement, _ format: String, _ args: CVarArg..., timeout: TimeInterval = 5) -> Bool {
        let predicate = NSPredicate(format: format, argumentArray: args)
        let met = XCTNSPredicateExpectation(predicate: predicate, object: element)
        return XCTWaiter().wait(for: [met], timeout: timeout) == .completed || predicate.evaluate(with: element)
    }

    private func waitForDisappearance(of element: XCUIElement, timeout: TimeInterval) -> Bool {
        wait(for: element, "exists == false", timeout: timeout)
    }

    private func capture(_ app: XCUIApplication, _ name: String, screenshot: XCUIScreenshot? = nil) {
        let frame = screenshot ?? app.screenshot()
        attach(frame, name)
        guard let dir = ProcessInfo.processInfo.environment["SV_CAPTURE_DIR"] else { return }
        let png = frame.pngRepresentation
        try? png.write(to: URL(fileURLWithPath: dir).appendingPathComponent("\(name).png"))
        let about = app.tabBars.buttons["About"]
        let line = "\(name)\tAbout tab hittable=\(about.exists && about.isHittable)\n"
        let log = URL(fileURLWithPath: dir).appendingPathComponent("log.txt")
        if let h = try? FileHandle(forWritingTo: log) {
            h.seekToEndOfFile(); h.write(Data(line.utf8)); try? h.close()
        } else {
            try? Data(line.utf8).write(to: log)
        }
    }

    /// Take photo and Record video in Model Viewer's settings sheet (`SceneRecorder`): each
    /// writes a file of the scene alone and offers it in a toast (Share / Play).
    @MainActor
    func testSceneCaptureFlow() {
        let app = Self.makeApp()
        app.launchArguments += ["-demo", "model-viewer", "-qa_mode", "1"]
        func openViewerSettings() -> Bool {
            app.launch()
            XCTAssertTrue(app.wait(for: .runningForeground, timeout: 30), "app never reached the foreground")
            let fab = app.buttons["demo-settings-fab"]
            XCTAssertTrue(fab.waitForExistence(timeout: 20), "settings FAB never appeared")
            XCTAssertTrue(waitForDisappearance(of: app.progressIndicators.firstMatch, timeout: 20),
                          "Model Viewer did not finish loading")
            guard waitUntilHittable(fab, timeout: 10) else {
                XCTFail("settings FAB is covered")
                return false
            }
            XCTAssertTrue(tap(fab, toShow: app.buttons["demo-photo"]), "Take photo row missing")
            return true
        }

        guard openViewerSettings() else { return }
        let photo = app.buttons["demo-photo"]
        XCTAssertTrue(app.buttons["demo-record"].exists, "Record video row missing")
        snapshot(app, "capture-01-sheet")
        guard waitUntilHittable(photo, timeout: 10) else { return XCTFail("Take photo is not tappable") }
        photo.tap()
        let photoSaved = app.staticTexts["Photo saved on this device"]
        XCTAssertTrue(photoSaved.waitForExistence(timeout: 10),
                      "no photo toast; failure shown: \(app.staticTexts["Could not take the photo on this device"].exists)")
        snapshot(app, "capture-02-photo-toast")

        let share = app.buttons["demo-capture-share"]
        if waitUntilHittable(share, timeout: 10) {
            share.tap()
            Thread.sleep(forTimeInterval: 3)
            snapshot(app, "capture-03-share-sheet")
        } else {
            XCTFail("Share action missing or covered after the photo screenshot")
        }

        // Start recording in a fresh viewer. The system share sheet can
        // outlive a dismissal gesture, and the viewer has its own Close button.
        guard openViewerSettings() else { return }
        let record = app.buttons["demo-record"]
        guard waitUntilHittable(record, timeout: 10) else { return XCTFail("Record video is not tappable") }
        record.tap()
        let stop = app.buttons["demo-record-stop"]
        guard stop.waitForExistence(timeout: 10) else { return XCTFail("Stop pill never appeared") }
        Thread.sleep(forTimeInterval: 3)
        // The recorder stops at 60 seconds. Avoid a full app tree query during recording.
        attach(XCUIScreen.main.screenshot(), "capture-04-recording")
        guard waitUntilHittable(stop, timeout: 10) else { return XCTFail("Stop pill is no longer tappable") }
        stop.tap()
        let videoSaved = app.staticTexts["Video saved on this device"]
        XCTAssertTrue(videoSaved.waitForExistence(timeout: 15),
                      "no video toast; failure shown: \(app.staticTexts["Could not record or open the video on this device"].exists)")
        let play = app.buttons["demo-capture-play"]
        XCTAssertTrue(waitUntilHittable(play, timeout: 10), "Play action missing or covered")
        snapshot(app, "capture-05-video-toast")
        let dismiss = app.buttons["demo-capture-dismiss"]
        guard waitUntilHittable(dismiss, timeout: 10) else { return XCTFail("Cannot dismiss the capture result") }
        dismiss.tap()
        XCTAssertTrue(waitForDisappearance(of: play, timeout: 5), "Play stayed on screen after dismissal")
    }

    /// AR Placement's size read-out on the Simulator: `-ar-state-preview live` keeps the screen
    /// out of the Unsupported card, so Demo settings shows the scale label and "Reset to 100%".
    /// A render of the controls, never an AR proof.
    /// Frames go to `$SV_CAPTURE_DIR` when set (`TEST_RUNNER_SV_CAPTURE_DIR=…`).
    func testARPlacementSizeControlsScreenshot() {
        let app = Self.makeApp()
        app.launchArguments += ["-demo", "ar-placement", "-ar-state-preview", "live"]
        app.launch()
        let settings = app.descendants(matching: .any)["demo-settings-fab"]
        XCTAssertTrue(settings.waitForExistence(timeout: 30), "Demo settings never appeared")
        XCTAssertTrue(waitUntilHittable(settings, timeout: 30), "Demo settings never became tappable")
        let label = app.descendants(matching: .any)["ar-scale-label"]
        XCTAssertTrue(tap(settings, toShow: label), "the scale label never appeared")
        let reset = app.descendants(matching: .any)["ar-scale-reset"]
        XCTAssertTrue(reset.waitForExistence(timeout: 5), "no Reset to 100% button")
        // Reset is intentionally disabled at 100%. Wait for the scale
        // readout instead of requiring a hit point on a disabled button.
        XCTAssertTrue(wait(for: label, "label == %@", "Preview size · 100%"),
                      "Unexpected scale label: \(label.label)")
        XCTAssertFalse(reset.isEnabled, "Reset to 100% is enabled at 100%")
        capture(app, "placement-controls")
    }

    /// Taps `element`, which opens something, until `target` is there: a second tap, never a third.
    ///
    /// XCTest plugs a virtual touchscreen in for each tap. On a busy simulator the lift can go to
    /// a second copy of it and be ignored: iOS then cancels the touch, and no button fires on a
    /// cancelled touch (December 24: 1 tap in 58, the device log says "digitizer did disappear …
    /// touching"). A control that does not work still fails, and the log names every second tap.
    /// Do not use it where a lost tap is the defect looked for, as in `selectTab` (#5328).
    private func tap(_ element: XCUIElement, toShow target: XCUIElement, timeout: TimeInterval = 10) -> Bool {
        element.tap()
        if target.waitForExistence(timeout: timeout) { return true }
        guard element.exists, element.isHittable else { return false }
        print("UI tests: the first tap on \(element) opened nothing, tapping once more")
        element.tap()
        return target.waitForExistence(timeout: timeout)
    }

    /// Waits until `element` can take a tap.
    ///
    /// On a busy simulator the app can be drawn before accessibility places its window: every
    /// frame is then `CGRect.null`, and asking `isHittable` fails the test on the spot instead of
    /// answering false. So the frame is read first. As in `wait`, the screen gets a last look
    /// after the timeout.
    private func waitUntilHittable(_ element: XCUIElement, timeout: TimeInterval) -> Bool {
        func isHittable() -> Bool { element.exists && !element.frame.isEmpty && element.isHittable }
        let deadline = Date(timeIntervalSinceNow: timeout)
        while Date() < deadline {
            if isHittable() { return true }
            Thread.sleep(forTimeInterval: 0.5)
        }
        return isHittable()
    }
}
