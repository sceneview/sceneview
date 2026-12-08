// RerunTraceTests.swift
//
// The Rerun showcase's model (`RerunTrace.swift`, `RerunExportAdapter.swift`): the bundled
// session Android ships loads on iOS, the replay's figures only ever grow, the playback
// clock loops, the chrome's wording, and the export scene built from the showcase.

#if DEBUG

import XCTest
import simd
@testable import SceneViewDemo

final class RerunTraceTests: XCTestCase {

    // MARK: Showcase pack

    private static let pack: RerunPack? = try? RerunPack.loadShowcase()

    private func showcase() throws -> RerunPack {
        try XCTUnwrap(Self.pack, "The shared rerun/showcase pack must ship in the app bundle")
    }

    func testShowcaseLoadsTheSessionAndroidShips() throws {
        let pack = try showcase()
        XCTAssertTrue(pack.isShowcase)
        XCTAssertEqual(pack.title, "Recorded room")
        XCTAssertEqual(pack.trace.duration, 18.3, accuracy: 0.5)
        XCTAssertEqual(pack.trace.imageCount, 184)
        XCTAssertGreaterThan(pack.trace.poseCount, 100)
        XCTAssertGreaterThan(pack.trace.mapPointCount, 1_000)
        XCTAssertNotNil(pack.manifest.intrinsics)
        // Every camera frame the filmstrip and the frustums show is in the media blob.
        for path in pack.trace.imagePaths {
            XCTAssertNotNil(pack.bytes(for: path), path)
        }
    }

    func testShowcaseFiguresOnlyGrowAsItPlays() throws {
        let trace = try showcase().trace
        var last = RerunStats()
        for step in 0...20 {
            let stats = RerunStats(frame: trace.frameAt(trace.duration * Float(step) / 20))
            XCTAssertGreaterThanOrEqual(stats.pathMetres, last.pathMetres - 1e-4)
            XCTAssertGreaterThanOrEqual(stats.mapPoints, last.mapPoints)
            XCTAssertGreaterThanOrEqual(stats.anchors, last.anchors)
            last = stats
        }
        XCTAssertTrue(last.tracking)
        XCTAssertGreaterThan(last.pathMetres, 1)
        XCTAssertGreaterThan(last.planes, 0)
        XCTAssertEqual(last.anchors, 2, "The showcase places two shibas")
    }

    func testShowcaseKeyframesCarryTheirPhotos() throws {
        let frame = try showcase().trace.frameAt(try showcase().trace.duration)
        XCTAssertFalse(frame.keyframes.isEmpty)
        XCTAssertEqual(frame.keyframes.count, frame.keyframeImages.count)
        XCTAssertTrue(frame.keyframeImages.contains { $0 != nil })
    }

    // MARK: Export scene

    func testExportSceneHoldsTheWholeSession() throws {
        let pack = try showcase()
        let scene = RerunExportAdapter.scene(for: pack)
        let whole = pack.trace.frameAt(pack.trace.duration)
        XCTAssertEqual(scene.points.count, whole.mapPointCount)
        XCTAssertEqual(scene.pointColors.count, scene.points.count)
        XCTAssertEqual(scene.cameraPath.count, pack.trace.poseCount)
        XCTAssertEqual(scene.anchors.count, 2)
        XCTAssertTrue(scene.anchors.allSatisfy { $0.modelName == RerunExportAdapter.anchorModel })
        XCTAssertEqual(scene.planes.count, whole.planes.count)
        XCTAssertFalse(scene.keyframes.isEmpty)
        for keyframe in scene.keyframes {
            XCTAssertNotNil(scene.images[keyframe.imagePath], keyframe.imagePath)
        }
        XCTAssertNotNil(scene.lens)
    }

    func testExportFileStem() {
        XCTAssertEqual(RerunExportAdapter.fileStem("Recorded room"), "recorded-room")
        XCTAssertEqual(RerunExportAdapter.fileStem("My AR session"), "my-ar-session")
        XCTAssertEqual(RerunExportAdapter.fileStem("  "), "space")
    }

    func testEveryFormatWritesFromTheShowcase() throws {
        let scene = RerunExportAdapter.scene(for: try showcase())
        let directory = RerunExportAdapter.freshDirectory()
        defer { try? FileManager.default.removeItem(at: directory) }
        for format in RerunExportFormat.allCases {
            let url = try RerunExportAdapter.write(format, scene: scene, directory: directory)
            XCTAssertEqual(url.pathExtension, format.fileExtension)
            let size = try XCTUnwrap(try FileManager.default.attributesOfItem(atPath: url.path)[.size] as? Int)
            XCTAssertGreaterThan(size, 1_000, format.rawValue)
        }
    }

    // MARK: Playback

    func testScrubPausesAndClamps() {
        var playback = RerunPlayback(duration: 10)
        playback.playFromStart()
        playback.scrub(to: 42)
        XCTAssertFalse(playback.playing)
        XCTAssertEqual(playback.cursor, 10)
        playback.scrub(to: -1)
        XCTAssertEqual(playback.cursor, 0)
    }

    func testPlaybackHoldsThenLoops() {
        var playback = RerunPlayback(duration: 1)
        playback.playFromStart()
        for _ in 0..<4 { playback.tick(0.25) }
        XCTAssertEqual(playback.cursor, 1)
        playback.tick(0.25)
        XCTAssertEqual(playback.cursor, 1, "The last frame holds before the loop")
        for _ in 1..<Int(RerunPlayback.loopHold / 0.25) { playback.tick(0.25) }
        XCTAssertEqual(playback.cursor, 0)
        XCTAssertTrue(playback.playing)
    }

    func testTogglePlayAtTheEndRestarts() {
        var playback = RerunPlayback(duration: 2)
        playback.scrub(to: 2)
        playback.togglePlay()
        XCTAssertTrue(playback.playing)
        XCTAssertEqual(playback.cursor, 0)
    }

    // MARK: Replay framing

    private func framingFrame(points: [SIMD3<Float>] = []) -> RerunFrame {
        RerunFrame(time: 0, trail: [SIMD3(-1, 0, -1), SIMD3(1, 1, 1)], camera: nil,
                   mapPoints: points[...], mapPointColors: nil, livePoints: [], liveKey: -1,
                   planes: [], anchors: [], keyframes: [], keyframeImages: [], image: nil)
    }

    func testReplayFramesPointsBeyondTheOtherGeometryWithoutFramingOutliers() throws {
        // A compact plane mesh lies inside the trail; the cloud body extends well beyond both.
        var frame = framingFrame(points: (0..<100).map { SIMD3(Float($0 % 2 == 0 ? -4 : 4), 2, -3) }
                                + [SIMD3(-10_000, -10_000, -10_000), SIMD3(10_000, 10_000, 10_000)])
        frame.planes = [RerunPlane(id: 1, kind: .floor,
                                  polygon: [SIMD3(-1, 0, -1), SIMD3(1, 0, -1), SIMD3(1, 0, 1)])]
        let base = try XCTUnwrap(RerunGeometry.contentBounds(frame))
        let bounds = try XCTUnwrap(RerunGeometry.subjectBounds(frame))
        XCTAssertEqual(bounds.0, SIMD3(-4, 0, -3))
        XCTAssertEqual(bounds.1, SIMD3(4, 2, 1))
        let home = RerunFraming.home(bounds: bounds, azimuth: 35, aspect: 1)
        XCTAssertGreaterThan(home.distance, RerunFraming.home(bounds: base, azimuth: 35, aspect: 1).distance)
        XCTAssertEqual(home.target, (bounds.0 + bounds.1) / 2)
        let hidden = try XCTUnwrap(RerunGeometry.subjectBounds(frame, hidden: [.points]))
        XCTAssertEqual(hidden.0, base.0)
        XCTAssertEqual(hidden.1, base.1)
    }

    func testDenseFramingKeepsThinWallsAndRejectsStrays() throws {
        // A wall is 1% of the cloud: map-point trimming loses it, dense trimming retains it.
        let points = Array(repeating: SIMD3<Float>(0, 0, 0), count: 988)
            + Array(repeating: SIMD3<Float>(6, 3, -4), count: 10)
            + [SIMD3(-10_000, -10_000, -10_000), SIMD3(10_000, 10_000, 10_000)]
        let frame = framingFrame()
        let dense = RerunDenseCloud(positions: points, colors: [])
        let bounds = try XCTUnwrap(RerunGeometry.subjectBounds(frame, dense: dense))
        XCTAssertEqual(bounds.0, SIMD3(-1, 0, -4))
        XCTAssertEqual(bounds.1, SIMD3(6, 3, 1))
        let mapBounds = try XCTUnwrap(RerunGeometry.robustBounds(points[...]))
        XCTAssertEqual(mapBounds.1, .zero)
        let hidden = try XCTUnwrap(RerunGeometry.subjectBounds(frame, dense: dense, hidden: [.points]))
        XCTAssertEqual(hidden.1, SIMD3(1, 1, 1))
    }

    func testFramingPreservesEmptyAndSmallCloudFallbacks() throws {
        let frame = framingFrame(points: Array(repeating: SIMD3(100, 100, 100), count: 31))
        let bounds = try XCTUnwrap(RerunGeometry.subjectBounds(frame))
        XCTAssertEqual(bounds.0, SIMD3(-1, 0, -1))
        XCTAssertEqual(bounds.1, SIMD3(1, 1, 1))
        XCTAssertNil(RerunGeometry.robustBounds([]))
        XCTAssertNil(RerunGeometry.subjectBounds(framingFrame(), hidden: [.trail]))
        XCTAssertNil(RerunGeometry.subjectBounds(frame, hidden: Set(RerunGroup.allCases)))
    }

    func testRobustBoundsMatchesAndroidSamplingAndSliceIndices() throws {
        let points = (0..<8192).map { SIMD3(Float($0), Float(-$0), 0) }
        // A nonzero slice start must not change the evenly spaced sampling rule.
        let padded = [SIMD3<Float>(repeating: 1_000_000)] + points
        let bounds = try XCTUnwrap(RerunGeometry.robustBounds(padded.dropFirst()))
        // 4096 samples, every second point, floor(4096 * 0.04) = 163 trimmed per end.
        XCTAssertEqual(bounds.0, SIMD3(326, -7864, 0))
        XCTAssertEqual(bounds.1, SIMD3(7864, -326, 0))
        XCTAssertNotNil(RerunGeometry.robustBounds(Array(repeating: .zero, count: 32)[...]))
    }

    // MARK: Camera while paused

    func testCameraPauseRuleForButtonScrubEndAndBackground() {
        var playback = RerunPlayback(duration: 1)
        XCTAssertFalse(playback.cameraAdvances)
        playback.playFromStart()
        XCTAssertTrue(playback.cameraAdvances)
        playback.togglePlay() // Button
        XCTAssertFalse(playback.cameraAdvances)
        playback.togglePlay()
        playback.scrub(to: 0.5)
        XCTAssertFalse(playback.cameraAdvances)
        playback.playFromStart()
        playback.pause() // App inactive/background
        XCTAssertFalse(playback.cameraAdvances)
        playback.playFromStart()
        for _ in 0..<4 { playback.tick(0.25) }
        XCTAssertEqual(playback.cursor, playback.duration)
        XCTAssertTrue(playback.cameraAdvances, "The looping end hold is not a pause")
        var held: Float = 0
        while playback.cursor == playback.duration {
            XCTAssertTrue(playback.cameraAdvances, "The camera keeps moving through the whole hold")
            playback.tick(0.25)
            held += 0.25
        }
        XCTAssertEqual(held, RerunPlayback.loopHold)
        XCTAssertEqual(playback.cursor, 0)
        XCTAssertTrue(playback.cameraAdvances)
        for _ in 0..<4 { playback.tick(0.25) }
        playback.loops = false
        playback.tick(0.1)
        XCTAssertFalse(playback.playing)
        XCTAssertFalse(playback.cameraAdvances)
    }

    func testPausedOrbitHoldsForFiveSecondsButAllowsGesturesAndResumesContinuously() {
        var orbit = RerunOrbitController()
        orbit.playIntro(from: RerunIntro.start(for: orbit.home))
        orbit.update(delta: 0.05)
        let paused = orbit.pose
        for _ in 0..<100 { orbit.update(delta: 0.05, advancing: false) }
        XCTAssertEqual(orbit.pose, paused)
        orbit.update(delta: 0.05)
        XCTAssertEqual(orbit.pose, RerunIntro.pose(from: RerunIntro.start(for: orbit.home),
                                                to: orbit.home, progress: 0.1 / RerunIntro.duration))
        orbit.dragBegan()
        orbit.dragged(dx: 10, dy: 0)
        orbit.dragEnded()
        let dragged = orbit.pose
        XCTAssertNotEqual(dragged, paused)
        for _ in 0..<100 { orbit.update(delta: 0.05, advancing: false) }
        XCTAssertEqual(orbit.pose, dragged)
        orbit.update(delta: 0.05)
        XCTAssertEqual(orbit.pose, dragged, "Resuming must not resurrect gesture inertia")
        orbit.pinched(magnification: 2)
        XCTAssertLessThan(orbit.pose.distance, dragged.distance)
    }

    func testPausedOrbitNeverDriftsButStillReframes() {
        var orbit = RerunOrbitController()
        XCTAssertTrue(orbit.drift)
        for _ in 0..<40 { orbit.update(delta: 0.05) }
        XCTAssertNotEqual(orbit.pose.azimuth, RerunFraming.homeAzimuth, "The turntable drifts while playing")

        // Pause: still from the first frame, with no glide after the drift.
        let held = orbit.pose
        for _ in 0..<100 { orbit.update(delta: 0.05, advancing: false) }
        XCTAssertEqual(orbit.pose, held)

        // A rotation or a layer toggle moves home: the paused camera eases there.
        var wider = orbit.home
        wider.distance *= 2
        wider.target.x += 1
        orbit.home = wider
        orbit.update(delta: 0.05, advancing: false)
        XCTAssertGreaterThan(orbit.pose.distance, held.distance)
        XCTAssertLessThan(orbit.pose.distance, wider.distance)
        for _ in 0..<100 { orbit.update(delta: 0.05, advancing: false) }
        XCTAssertEqual(orbit.pose, orbit.home)
        XCTAssertEqual(orbit.pose.distance, wider.distance)
        XCTAssertEqual(orbit.pose.azimuth, held.azimuth, "Reframing while paused does not turn the room")

        // A drag, then the double tap: back on the framing, from the angle the finger left.
        orbit.dragBegan()
        orbit.dragged(dx: 40, dy: 60)
        orbit.dragEnded()
        orbit.update(delta: 0.05, advancing: false)
        let dragged = orbit.pose
        XCTAssertNotEqual(dragged.elevation, wider.elevation)
        orbit.recenter()
        for _ in 0..<100 { orbit.update(delta: 0.05, advancing: false) }
        XCTAssertEqual(orbit.pose.elevation, wider.elevation)
        XCTAssertEqual(orbit.pose.azimuth, dragged.azimuth)

        // The map view, asked for while paused.
        orbit.overhead = true
        orbit.home.elevation = orbit.homeElevation
        for _ in 0..<100 { orbit.update(delta: 0.05, advancing: false) }
        XCTAssertEqual(orbit.pose.elevation, RerunFraming.mapElevation)
        orbit.overhead = false
        orbit.home.elevation = orbit.homeElevation
        for _ in 0..<100 { orbit.update(delta: 0.05, advancing: false) }
        XCTAssertEqual(orbit.pose.elevation, RerunFraming.homeElevation)

        // Resuming ramps the drift back in instead of lurching.
        let resumed = orbit.pose
        orbit.update(delta: 0.05)
        let turned = abs(RerunOrbitPose.shortestDelta(resumed.azimuth, orbit.pose.azimuth))
        XCTAssertLessThan(turned, RerunOrbitController.driftDegreesPerSecond * 0.05)
        for _ in 0..<60 { orbit.update(delta: 0.05) }
        XCTAssertNotEqual(orbit.pose.azimuth, resumed.azimuth)
    }

    func testRecenterEndsTheEntranceEvenWhilePaused() {
        var orbit = RerunOrbitController()
        orbit.playIntro(from: RerunIntro.start(for: orbit.home))
        orbit.update(delta: 0.05)
        XCTAssertTrue(orbit.introPlaying)
        orbit.recenter()
        XCTAssertFalse(orbit.introPlaying)
        for _ in 0..<100 { orbit.update(delta: 0.05, advancing: false) }
        XCTAssertEqual(orbit.pose, orbit.home)
    }

    // MARK: Wording

    func testFormat() {
        XCTAssertEqual(RerunFormat.clock(72.4), "1:12")
        XCTAssertEqual(RerunFormat.clock(-3), "0:00")
        XCTAssertEqual(RerunFormat.distance(0.42), "42 cm")
        XCTAssertEqual(RerunFormat.distance(14.236), "14.2 m")
        XCTAssertEqual(RerunFormat.count(3_812), "3,812")
        XCTAssertEqual(RerunFormat.compactCount(812), "812")
        XCTAssertEqual(RerunFormat.compactCount(4_812), "4.8k")
        XCTAssertEqual(RerunFormat.compactCount(12_400), "12k")
    }

    /// The same indices Android's `filmstripFrames` picks.
    func testFilmstripFramesMatchAndroid() {
        XCTAssertEqual(rerunFilmstripFrames(count: 184, slots: 5), [0, 46, 92, 137, 183])
        XCTAssertEqual(rerunFilmstripFrames(count: 3, slots: 8), [0, 1, 2])
        XCTAssertEqual(rerunFilmstripFrames(count: 184, slots: 1), [0])
        XCTAssertTrue(rerunFilmstripFrames(count: 0, slots: 5).isEmpty)
        XCTAssertTrue(rerunFilmstripFrames(count: 10, slots: 0).isEmpty)
    }
}

#endif
