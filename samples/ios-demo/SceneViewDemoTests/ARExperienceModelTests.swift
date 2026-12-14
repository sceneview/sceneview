import ARKit
import AVFoundation
import RealityKit
import SceneViewSwift
import XCTest
import UIKit
@testable import SceneViewDemo

/// Routing of the AR container model: which card each entry lands on, and
/// which session events move the "Starting camera…" state on.
@MainActor
final class ARExperienceModelTests: XCTestCase {

    private func model(
        requirement: ARExperienceRequirement = .worldTracking,
        isSupported: Bool = true,
        status: AVAuthorizationStatus = .authorized,
        grant: Bool = true
    ) -> ARExperienceModel {
        ARExperienceModel(
            requirement: requirement,
            isSupported: isSupported,
            authorizationStatus: { status },
            requestAccess: { completion in completion(grant) }
        )
    }

    // MARK: - Replay first

    /// The Rerun replay opens on a recorded room on every device, the Simulator included, and
    /// asks for no camera on entry — its Live AR tab starts the camera when the user asks.
    func testRerunReplayOpensWithoutACameraGate() {
        XCTAssertEqual(ARExperienceRequirement.forScene(id: "ar-rerun"), .replay)
        #if os(iOS)
        XCTAssertTrue(ARExperienceRequirement.replay.isSupported)
        #endif
        var asked = false
        let model = ARExperienceModel(
            requirement: .replay,
            isSupported: true,
            authorizationStatus: { .notDetermined },
            requestAccess: { _ in asked = true }
        )
        model.resolve()
        XCTAssertEqual(model.phase, .live)
        XCTAssertFalse(asked)
    }

    // MARK: - Session events

    func testInterruptionEndedWhileStartingKeepsStartingUntilTheNextFirstFrame() {
        let model = model()
        model.resolve()
        XCTAssertEqual(model.phase, .starting)

        model.arSession(didEmit: .interruptionEnded, in: ARView(frame: .zero))
        XCTAssertEqual(model.phase, .starting, "ARKit resumed, but no frame is on screen yet")

        model.arSession(didEmit: .firstFrame, in: ARView(frame: .zero))
        XCTAssertEqual(model.phase, .live)
    }

    func testOnlyTheFirstFrameFlipsStartingToLive() {
        let arView = ARView(frame: .zero)
        let model = model()
        model.resolve()
        for event: ARSessionEvent in [
            .started(ARSessionConfiguration()),
            .trackingStateChanged(.limited(.initializing)),
            .interrupted,
            .interruptionEnded,
        ] {
            model.arSession(didEmit: event, in: arView)
            XCTAssertEqual(model.phase, .starting, "\(event) is not a frame")
        }
        model.arSession(didEmit: .firstFrame, in: arView)
        XCTAssertEqual(model.phase, .live)
    }

    func testFailedShowsTheErrorCard() {
        struct Boom: Error {}
        let model = model()
        model.resolve()
        model.arSession(didEmit: .failed(Boom()), in: ARView(frame: .zero))
        XCTAssertEqual(model.phase, .error("Camera couldn't start."))
    }

    func testAnUnsupportedFailureUsesTheUnsupportedCopy() {
        let model = model()
        model.resolve()
        model.arSession(didEmit: .failed(ARSceneViewError.unsupported(.lidar)), in: ARView(frame: .zero))
        XCTAssertEqual(model.phase, .error("This feature isn't available on this device."))
    }

    /// #3912 — a session that ran and never delivered a frame is a camera
    /// that did not start, not an unsupported device: the transient card,
    /// whose "Try again" reruns the camera.
    func testNoCameraFramesUsesTheTransientErrorCopy() {
        let model = model()
        model.resolve()
        model.arSession(didEmit: .failed(ARSceneViewError.noCameraFrames), in: ARView(frame: .zero))
        XCTAssertEqual(model.phase, .error("Camera couldn't start."))
    }

    // MARK: - Routing

    func testPlacementFeatureRoutesRejectUnsupportedDevicesBeforeCameraPermission() {
        let routes: [(String, ARExperienceRequirement)] = [
            ("ar-depth-occlusion", .lidar),
            ("ar-people-occlusion", .peopleOcclusion)
        ]
        for (id, requirement) in routes {
            XCTAssertEqual(ARExperienceRequirement.forScene(id: id), requirement)
            let model = model(requirement: requirement, isSupported: false, status: .notDetermined)
            model.resolve()
            XCTAssertEqual(model.phase, .unsupported(requirement))
        }
    }

    func testOcclusionTogglesRetainTheSameAnchorAndSubjectTransform() {
        let view = ARView(frame: .zero, cameraMode: .nonAR, automaticallyConfigureSession: false)
        let anchor = AnchorEntity(world: SIMD3<Float>(0.1, 0.2, -1))
        let subject = ModelEntity(mesh: .generateBox(size: 0.3))
        subject.scale = SIMD3<Float>(repeating: 1.7)
        subject.orientation = simd_quatf(angle: .pi / 4, axis: [0, 1, 0])
        anchor.addChild(subject)
        view.scene.addAnchor(anchor)
        let pose = anchor.transformMatrix(relativeTo: nil)
        let subjectTransform = subject.transform

        for effect: ARPlacementExperience.Occlusion in [.depth, .people] {
            let configuration = effect.configuration
            for enabled in [false, true, false, true] {
                effect.apply(enabled: enabled, to: view)
                XCTAssertTrue(view.scene.anchors.first === anchor)
                XCTAssertEqual(anchor.transformMatrix(relativeTo: nil), pose)
                XCTAssertEqual(subject.transform, subjectTransform)
                XCTAssertEqual(effect.configuration, configuration)
                switch effect {
                case .depth:
                    // RealityKit refuses to hold `.occlusion` on a renderer without scene
                    // reconstruction — the simulator — so the "on" direction is only asserted
                    // where the option can exist at all. The "off" direction always holds.
                    if ARWorldTrackingConfiguration.supportsSceneReconstruction(.mesh) || !enabled {
                        XCTAssertEqual(
                            view.environment.sceneUnderstanding.options.contains(.occlusion), enabled
                        )
                    }
                case .people:
                    XCTAssertEqual(view.renderOptions.contains(.disablePersonOcclusion), !enabled)
                }
            }
        }
    }

    func testUnsupportedWinsOverPermission() {
        let model = model(requirement: .lidar, isSupported: false, status: .notDetermined)
        model.resolve()
        XCTAssertEqual(model.phase, .unsupported(.lidar))
    }

    func testDeniedAndRestrictedLandOnTheDeniedCard() {
        for status: AVAuthorizationStatus in [.denied, .restricted] {
            let model = model(status: status)
            model.resolve()
            XCTAssertEqual(model.phase, .denied)
        }
    }

    func testNotDeterminedAsksFirstThenStartsTheCameraWhenGranted() {
        let model = model(status: .notDetermined, grant: true)
        model.resolve()
        XCTAssertEqual(model.phase, .permissionPrompt)

        model.requestPermission()
        let settled = expectation(description: "hop back to the main actor")
        Task { @MainActor in settled.fulfill() }
        wait(for: [settled], timeout: 1)
        XCTAssertEqual(model.phase, .starting)
    }

    func testARefusedPromptLandsOnTheDeniedCard() {
        let model = model(status: .notDetermined, grant: false)
        model.resolve()
        model.requestPermission()
        let settled = expectation(description: "hop back to the main actor")
        Task { @MainActor in settled.fulfill() }
        wait(for: [settled], timeout: 1)
        XCTAssertEqual(model.phase, .denied)
    }

    func testAuthorizedGoesStraightToStarting() {
        let model = model()
        model.resolve()
        XCTAssertEqual(model.phase, .starting)
    }

    func testBodyTrackingReportsNoSessionSoItIsLiveAtOnce() {
        let model = model(requirement: .bodyTracking)
        model.resolve()
        XCTAssertEqual(model.phase, .live)
    }

    func testReturningFromSettingsWithTheSwitchOnStartsTheCamera() {
        var status: AVAuthorizationStatus = .denied
        let model = ARExperienceModel(
            requirement: .worldTracking,
            isSupported: true,
            authorizationStatus: { status },
            requestAccess: { $0(false) }
        )
        model.resolve()
        XCTAssertEqual(model.phase, .denied)
        status = .authorized
        model.sceneBecameActive()
        XCTAssertEqual(model.phase, .starting)
    }

    func testRetryRekeysTheCameraViewAndStartsAgain() {
        let model = model()
        model.resolve()
        model.arSession(didEmit: .failed(URLError(.unknown)), in: ARView(frame: .zero))
        XCTAssertEqual(model.generation, 0)

        model.retry()

        XCTAssertEqual(model.generation, 1, "a new generation mounts a fresh camera view")
        XCTAssertEqual(model.phase, .starting)
    }

    func testAForcedPhaseIsNeverOverridden() {
        let model = ARExperienceModel(
            requirement: .worldTracking, isSupported: true,
            authorizationStatus: { .authorized }, requestAccess: { $0(true) },
            forcedPhase: .denied
        )
        model.resolve()
        model.sceneBecameActive()
        XCTAssertEqual(model.phase, .denied)
    }

    /// `-ar-state-preview live` on the Simulator: the AR view reports `unsupported` at once,
    /// and the forced phase must survive it so the screen's own controls stay reachable.
    func testAForcedPhaseSurvivesSessionEvents() {
        let model = ARExperienceModel(
            requirement: .worldTracking, isSupported: false,
            authorizationStatus: { .authorized }, requestAccess: { $0(true) },
            forcedPhase: .live
        )
        model.resolve()
        let arView = ARView(frame: .zero)
        model.arSession(didEmit: .failed(ARSceneViewError.unsupported(.lidar)), in: arView)
        XCTAssertEqual(model.phase, .live)

        let starting = ARExperienceModel(
            requirement: .worldTracking, isSupported: true,
            authorizationStatus: { .authorized }, requestAccess: { $0(true) },
            forcedPhase: .starting
        )
        starting.resolve()
        starting.arSession(didEmit: .firstFrame, in: arView)
        XCTAssertEqual(starting.phase, .starting, "a forced Starting card stays up after a first frame")
    }
}

/// Automatic placement raises `hasPlacement` and `selection` in the same update. One AR event
/// must produce one vibration: the placement haptic, never that one plus the selection one.
final class PlacementFeedbackTests: XCTestCase {

    func testAutomaticPlacementPlaysOnlyThePlacementHaptic() {
        let before = PlacementFeedback(placed: false, selected: false)
        let after = PlacementFeedback(placed: true, selected: true)
        XCTAssertEqual(PlacementFeedback.haptic(from: before, to: after), .placed)
    }

    func testExplicitTapOnAStandingObjectStillPlaysTheSelectionHaptic() {
        let deselected = PlacementFeedback(placed: true, selected: false)
        let tapped = PlacementFeedback(placed: true, selected: true)
        XCTAssertEqual(PlacementFeedback.haptic(from: deselected, to: tapped), .selected)
    }

    func testNoHapticWithoutATransition() {
        let placed = PlacementFeedback(placed: true, selected: true)
        XCTAssertEqual(PlacementFeedback.haptic(from: placed, to: placed), PlacementFeedback.Haptic.none)
        XCTAssertEqual(
            PlacementFeedback.haptic(from: placed, to: PlacementFeedback(placed: true, selected: false)),
            PlacementFeedback.Haptic.none
        )
    }

    // MARK: - Face accessories ring (#4014)

    /// The ring must sit in front of the face, not inside the head: ARKit's
    /// face anchor is at the centre of the head with +Z toward the camera, and
    /// the face surface is a few centimetres in front of it.
    func testFaceRingSitsInFrontOfTheFace() {
        let positions = ARAugmentedFacesDemo.ringPositions()
        XCTAssertEqual(positions.count, 8)
        for position in positions {
            XCTAssertGreaterThanOrEqual(position.z, 0.05, "a sphere is inside the head")
        }
    }

    /// And it must frame the face rather than cover it: every sphere clears a
    /// 9 cm by 11 cm face oval.
    func testFaceRingFramesTheFace() {
        for position in ARAugmentedFacesDemo.ringPositions() {
            let normalised = (position.x / 0.09) * (position.x / 0.09) + (position.y / 0.11) * (position.y / 0.11)
            XCTAssertGreaterThan(normalised, 1, "a sphere sits over the face at \(position)")
        }
        XCTAssertGreaterThanOrEqual(ARAugmentedFacesDemo.sphereRadius, 0.015)
    }
}

/// The placement size read-out: Android's `ar_scale_actual_size_height` /
/// `ar_scale_actual_size_percent` / `ar_scale_preview_size` strings, verbatim.
final class PlacementScaleLabelTests: XCTestCase {

    func testRealSizeModelShowsPercentAndHeight() {
        XCTAssertEqual(PlacementScaleLabel.text(actualSize: true, scale: 1, heightMeters: 1.8),
                       "Actual size · 100% · 1.80 m tall")
        XCTAssertEqual(PlacementScaleLabel.text(actualSize: true, scale: 1.5, heightMeters: 2.7),
                       "Actual size · 150% · 2.70 m tall")
    }

    func testPreviewNeverClaimsMetres() {
        XCTAssertEqual(PlacementScaleLabel.text(actualSize: false, scale: 0.25, heightMeters: 0.3),
                       "Preview size · 25%")
    }

    func testUnknownHeightFallsBackToThePercentage() {
        XCTAssertEqual(PlacementScaleLabel.text(actualSize: true, scale: 1, heightMeters: nil),
                       "Actual size · 100%")
        XCTAssertEqual(PlacementScaleLabel.text(actualSize: true, scale: 1, heightMeters: .nan),
                       "Actual size · 100%")
        XCTAssertEqual(PlacementScaleLabel.text(actualSize: true, scale: 1, heightMeters: 0),
                       "Actual size · 100%")
    }

    func testPercentRoundsInsteadOfTruncating() {
        XCTAssertEqual(PlacementScaleLabel.percent(0.99999), 100)
        XCTAssertEqual(PlacementScaleLabel.percent(4), 400)
        XCTAssertEqual(PlacementScaleLabel.percent(.infinity), 100)
    }

    func testDimensionsReadWidthDepthHeight() {
        XCTAssertEqual(PlacementScaleLabel.dimensions([0.5, 1.8, 0.3]), "0.50 × 0.30 × 1.80 m")
    }

    func testDimensionsAreSpokenInTheSameOrder() {
        XCTAssertEqual(PlacementScaleLabel.dimensionsAccessibility([0.5, 1.8, 0.3]),
                       "Width 0.50 metres, depth 0.30 metres, height 1.80 metres")
    }
}

/// Synthetic sensor pixels exercise the same rotation and single aspect-fill draw as the
/// live overlay. No AR session, model download, camera or LiDAR is required.
@MainActor
final class DepthOverlayLayoutTests: XCTestCase {
    private let red: [UInt8] = [255, 0, 0, 255]
    private let green: [UInt8] = [0, 255, 0, 255]
    private let blue: [UInt8] = [0, 0, 255, 255]
    private let yellow: [UInt8] = [255, 255, 0, 255]

    func testFourOrientationsPreserveIdentifiableSensorCorners() throws {
        let sensor = try sensorImage()
        let cases: [(UIInterfaceOrientation, UIImage.Orientation, CGSize, [[UInt8]])] = [
            (.landscapeRight, .up, CGSize(width: 4, height: 2), [red, green, blue, yellow]),
            (.landscapeLeft, .down, CGSize(width: 4, height: 2), [yellow, blue, green, red]),
            (.portrait, .right, CGSize(width: 2, height: 4), [blue, red, yellow, green]),
            (.portraitUpsideDown, .left, CGSize(width: 2, height: 4), [green, yellow, red, blue])
        ]
        for (orientation, expectedRotation, viewport, expectedCorners) in cases {
            let layout = DepthOverlayLayout(sensorSize: CGSize(width: 4, height: 2),
                                            viewportSize: viewport, orientation: orientation)
            XCTAssertEqual(layout.imageOrientation, expectedRotation)
            XCTAssertEqual(layout.imageRect, CGRect(origin: .zero, size: viewport))
            let pixels = try render(sensor, layout: layout, viewport: viewport)
            XCTAssertEqual(corners(pixels, width: Int(viewport.width), height: Int(viewport.height)),
                           expectedCorners, "orientation: \(orientation.rawValue)")
        }
    }

    func testAspectFillCropsOnceAfterRotation() throws {
        let sensor = try sensorImage()
        let viewport = CGSize(width: 2, height: 2)
        let cases: [(UIInterfaceOrientation, CGRect, [[UInt8]])] = [
            (.landscapeRight, CGRect(x: -1, y: 0, width: 4, height: 2), [red, green, blue, yellow]),
            (.landscapeLeft, CGRect(x: -1, y: 0, width: 4, height: 2), [yellow, blue, green, red]),
            (.portrait, CGRect(x: 0, y: -1, width: 2, height: 4), [blue, red, yellow, green]),
            (.portraitUpsideDown, CGRect(x: 0, y: -1, width: 2, height: 4), [green, yellow, red, blue])
        ]
        for (orientation, expectedRect, expectedCorners) in cases {
            let layout = DepthOverlayLayout(sensorSize: CGSize(width: 4, height: 2),
                                            viewportSize: viewport, orientation: orientation)
            XCTAssertEqual(layout.imageRect, expectedRect)
            let pixels = try render(sensor, layout: layout, viewport: viewport)
            XCTAssertEqual(corners(pixels, width: 2, height: 2), expectedCorners)
        }
    }

    func testZeroViewportDoesNotProduceAnInvalidDrawingRectangle() {
        let layout = DepthOverlayLayout(sensorSize: CGSize(width: 4, height: 2),
                                        viewportSize: .zero, orientation: .landscapeRight)
        XCTAssertEqual(layout.imageRect, .zero)
    }

    private func sensorImage() throws -> CGImage {
        // Four distinguishable quadrants in a non-square sensor map.
        let pixels = red + red + green + green + blue + blue + yellow + yellow
        let provider = try XCTUnwrap(CGDataProvider(data: Data(pixels) as CFData))
        return try XCTUnwrap(CGImage(
            width: 4, height: 2, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: 16,
            space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
            provider: provider, decode: nil, shouldInterpolate: false, intent: .defaultIntent
        ))
    }

    private func render(_ sensor: CGImage, layout: DepthOverlayLayout, viewport: CGSize) throws -> [UInt8] {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = false
        let rendered = UIGraphicsImageRenderer(size: viewport, format: format).image { context in
            context.cgContext.interpolationQuality = .none
            layout.draw(sensor)
        }
        let image = try XCTUnwrap(rendered.cgImage)
        var pixels = [UInt8](repeating: 0, count: image.width * image.height * 4)
        let width = image.width, height = image.height
        // Read a defined RGBA layout rather than relying on the renderer's native byte order.
        try pixels.withUnsafeMutableBytes { bytes in
            let context = try XCTUnwrap(CGContext(
                data: bytes.baseAddress, width: width, height: height,
                bitsPerComponent: 8, bytesPerRow: width * 4,
                space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGBitmapInfo.byteOrder32Big.rawValue | CGImageAlphaInfo.premultipliedLast.rawValue
            ))
            context.interpolationQuality = .none
            context.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
        }
        return pixels
    }

    private func corners(_ pixels: [UInt8], width: Int, height: Int) -> [[UInt8]] {
        [0, width - 1, (height - 1) * width, height * width - 1].map {
            Array(pixels[($0 * 4)..<($0 * 4 + 4)])
        }
    }
}
