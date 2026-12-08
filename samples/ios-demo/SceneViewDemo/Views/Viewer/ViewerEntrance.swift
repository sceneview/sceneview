import SwiftUI
import RealityKit
import SceneViewSwift

/// The model viewer's entrance, as numbers: Android's `CAMERA_ENTRANCE_MILLIS`
/// and `flyToOne` (`ModelViewerDemo.kt`) and `EntranceCameraManipulator`
/// (`DemoHelpers.kt`), value for value.
///
/// **What moves.** The camera, not the model, so lights and reflections land
/// where the resting frame shows them. At progress 0 the eye sits 1.55x
/// further from the target, swung 24° round world +Y and lifted by 22 % of the
/// orbit radius; it flies to the resting pose over 700 ms (`duration-long`) on
/// `ease-expressive`, cubic-bezier(0.2, 0, 0, 1). The model only settles: it
/// starts 2 % of the camera distance above its resting place and is set down
/// on the one spring (damping ratio 0.85, stiffness 450), started with the
/// flight; the overshoot is held at rest, as on Android's showroom floor.
///
/// **Recenter** flies from the eye on screen back to rest in a straight line
/// (Android #3622) instead of replaying the swing, and the model settles again.
///
/// **Time.** A step advances by at most 1/20 s, as on Android: the frames a
/// fresh model's upload drops pause the flight instead of eating it.
///
/// Pure values, so `ViewerEntranceTests` checks them without a scene.
struct ViewerEntranceFlight: Equatable {
    static let duration: Double = SceneViewTokens.Motion.long
    static let maxStep: Double = 1.0 / 20
    static let startDistanceScale: Float = 1.55
    static let startYawDegrees: Float = 24
    static let startLiftFraction: Float = 0.22
    static let settleLiftFraction: Float = 0.02
    /// `ease-expressive`.
    static let curve = UnitCurve.bezier(
        startControlPoint: UnitPoint(x: 0.2, y: 0),
        endControlPoint: UnitPoint(x: 0, y: 1)
    )
    /// `DESIGN.md`'s one spring in Android's terms: damping ratio 0.85,
    /// stiffness 450, unit mass (so damping = 2 × 0.85 × √450).
    static let settleSpring = Spring(mass: 1, stiffness: 450, damping: 2 * 0.85 * 450.0.squareRoot())

    /// Where the flight starts: the synthetic swing for a model that just
    /// arrived, or the eye the user left the camera at, for Recenter.
    enum Start: Equatable {
        case arrival
        case eye(SIMD3<Float>)
    }

    let rest: SceneCameraPose
    let start: Start
    private(set) var elapsed: Double = 0

    init(rest: SceneCameraPose, start: Start) {
        self.rest = rest
        self.start = start
    }

    /// The camera has landed and the model has settled.
    var isFinished: Bool { elapsed >= Self.duration && settleLift == 0 }

    /// Advances by one frame of `dt` seconds, capped at ``maxStep``.
    mutating func advance(by dt: Double) {
        elapsed += min(max(dt, 0), Self.maxStep)
    }

    /// Eased flight progress, 0 → 1.
    var progress: Float {
        Float(Self.curve.value(at: min(elapsed / Self.duration, 1)))
    }

    /// The camera pose for the current progress: ``rest`` once landed.
    var pose: SceneCameraPose {
        Self.pose(rest: rest, start: start, progress: progress)
    }

    /// How far above its resting place the model sits, in scene units: it is
    /// set down from just above, as on Android's showroom, never through the
    /// floor, so the spring's overshoot is held at rest. Zero once the spring
    /// is within 0.1 % of rest.
    var settleLift: Float {
        let remaining = 1 - Self.settleSpring.value(target: 1.0, time: elapsed)
        guard remaining > 0.001 else { return 0 }
        return rest.distance * Self.settleLiftFraction * Float(remaining)
    }

    static func pose(rest: SceneCameraPose, start: Start, progress: Float) -> SceneCameraPose {
        let p = min(max(progress, 0), 1)
        guard p < 1 else { return rest }
        let remaining = 1 - p
        let target = rest.target
        let restEye = rest.cameraPosition()
        let eye: SIMD3<Float>
        switch start {
        case .eye(let from):
            eye = restEye + (from - restEye) * remaining
        case .arrival:
            let d = restEye - target
            let radius = simd_length(d)
            // Degenerate framing: nothing to fly along, sit at rest.
            guard radius.isFinite, radius > 1e-6 else { return rest }
            // Swing the offset round world +Y, push it out along itself, lift it.
            let yaw = startYawDegrees * remaining * .pi / 180
            let c = cos(yaw), s = sin(yaw)
            let scale = 1 + (startDistanceScale - 1) * remaining
            let lift = radius * startLiftFraction * remaining
            eye = target + SIMD3(d.x * c + d.z * s, d.y + lift, d.z * c - d.x * s) * scale
        }
        return orbitPose(eye: eye, target: target) ?? rest
    }

    /// The orbit pose whose ``SceneCameraPose/cameraPosition()`` is `eye`.
    static func orbitPose(eye: SIMD3<Float>, target: SIMD3<Float>) -> SceneCameraPose? {
        let d = eye - target
        let distance = simd_length(d)
        guard distance.isFinite, distance > 1e-6 else { return nil }
        return SceneCameraPose(
            azimuth: atan2(d.x, d.z),
            elevation: asin(min(max(d.y / distance, -1), 1)),
            distance: distance,
            target: target
        )
    }
}

/// Runs ``ViewerEntranceFlight`` on the viewer's `SceneView`: it writes the
/// camera through `.cameraPose(_:)` and reads it back through
/// `.onCameraChanged(_:)`.
///
/// A model that arrives is hidden until the fit-to-bounds pass has framed it
/// and the flight's first pose is on screen, so the first frame shows the
/// start of the flight, not the resting pose it then jumps away from. A drag
/// or a pinch during the flight hands the camera to the user where it is, as
/// Android's first touch does.
@MainActor
@Observable
final class ViewerEntranceDriver {
    /// The pose `SceneView` is asked for. `nil` until the first flight.
    private(set) var pose: SceneCameraPose?

    @ObservationIgnored private var phase = Phase.idle
    @ObservationIgnored private var flight: ViewerEntranceFlight?
    @ObservationIgnored private weak var entity: Entity?
    @ObservationIgnored private var restY: Float = 0
    @ObservationIgnored private var loop: Task<Void, Never>?
    /// The last poses written, to tell our own writes from the user's drags.
    @ObservationIgnored private var written: [SceneCameraPose] = []
    /// The pose on screen, as `SceneView` last reported it.
    @ObservationIgnored private(set) var lastReported: SceneCameraPose?
    /// Where the last arrival landed: where Recenter flies back to.
    @ObservationIgnored private(set) var rest: SceneCameraPose?
    /// Until when a report counts as the re-fit that follows a Recenter.
    @ObservationIgnored private var refitDeadline: ContinuousClock.Instant?
    @ObservationIgnored private var onLanded: (() -> Void)?
    /// Whether ``lastReported`` frames the arriving model, not the one before.
    @ObservationIgnored private var fitIsOfArrival = false
    /// Counts the viewport moves; the last one's token is the one that settles.
    @ObservationIgnored private var viewportMove = 0
    /// Whether the rectangle the model is framed in is animating: a sheet
    /// rising or leaving. A fit read meanwhile is stale once it settles.
    @ObservationIgnored private var viewportMoving = false

    private enum Phase {
        case idle
        /// Hidden, waiting for the fit pass to report the resting pose.
        case awaitingRest(azimuth: Float, elevation: Float)
        /// The start pose is written; the model is revealed once it is drawn.
        case revealing
        case flying
    }

    /// Arms a flight for `entity`, which has just been handed to the scene.
    /// The resting pose is Android's: the fitted distance and target, seen
    /// from `azimuth` / `elevation`.
    func arrive(_ entity: Entity, azimuth: Float, elevation: Float) {
        stop(settle: true)
        self.entity = entity
        restY = entity.position.y
        entity.components.set(OpacityComponent(opacity: 0))
        fitIsOfArrival = false
        phase = .awaitingRest(azimuth: azimuth, elevation: elevation)
        // Never leave a model hidden: if no fit lands, or the start pose is
        // never reported, show it at rest.
        loop = Task { [weak self] in
            try? await Task.sleep(for: .seconds(1.5))
            guard let self, !Task.isCancelled else { return }
            switch self.phase {
            case .awaitingRest, .revealing:
                if let rest = self.rest, self.flight != nil { self.write(rest) }
                self.stop(settle: true)
            case .idle, .flying:
                return
            }
        }
    }

    /// Flies from the eye on screen back to the last arrival's resting pose,
    /// then calls `landed`, which re-fits through
    /// `SceneView.recenterCamera(_:)`: a no-op when the viewport has not
    /// changed since the arrival, the right framing when it has. Returns
    /// `false` when there is nothing to fly to, so the caller re-fits at once.
    func recenter(landed: @escaping () -> Void) -> Bool {
        guard let rest, let from = lastReported, let entity, entity.parent != nil else { return false }
        stop(settle: true)
        self.entity = entity
        restY = entity.position.y
        onLanded = landed
        start(ViewerEntranceFlight(rest: rest, start: .eye(from.cameraPosition())))
        phase = .flying
        runLoop()
        return true
    }

    /// The rectangle the model is framed in is about to animate — a sheet
    /// rising or leaving. Returns the token to hand ``viewportDidSettle(_:)``.
    ///
    /// A flight writes absolute distances through `.cameraPose(_:)`, which
    /// overwrite the rescale `SceneView.contentInsets(_:)` applies on every
    /// frame of the move. So a flight under way lands at once — its resting
    /// pose was fitted before the move, and `SceneView` carries it through —
    /// and a model still waiting for its fit keeps waiting until the
    /// rectangle is still.
    func viewportWillMove() -> Int {
        viewportMove += 1
        viewportMoving = true
        switch phase {
        case .revealing, .flying:
            let landed = onLanded
            if let rest = flight?.rest { write(rest) }
            stop(settle: true)
            if let landed {
                refitDeadline = ContinuousClock.now.advanced(by: .milliseconds(500))
                landed()
            }
        case .idle, .awaitingRest:
            break
        }
        return viewportMove
    }

    /// The move `token` came from has ended. A model that arrived meanwhile
    /// takes off from the fit `SceneView` reports now, in the rectangle it
    /// will stay in.
    func viewportDidSettle(_ token: Int) {
        guard token == viewportMove else { return }
        viewportMoving = false
        if case .awaitingRest = phase, let fit = lastReported, isEntityInScene, fitIsOfArrival {
            cameraChanged(fit, entityInScene: true)
        }
    }

    /// Ends any flight at once: the camera stays where it is and the model
    /// goes back to its resting place, visible.
    func stop(settle: Bool) {
        loop?.cancel()
        loop = nil
        if settle, let entity {
            entity.components.remove(OpacityComponent.self)
            entity.position.y = restY
        }
        phase = .idle
        flight = nil
        onLanded = nil
        written.removeAll()
    }

    /// Whether the arriving model is in the scene. Read-only, so it is safe to
    /// call from inside RealityKit's update pass; the caller snapshots it there
    /// and hands it to ``cameraChanged(_:entityInScene:)`` after the hop.
    var isEntityInScene: Bool { entity?.parent != nil }

    /// Feed of `SceneView.onCameraChanged(_:)`, delivered after a hop out of
    /// RealityKit's update pass, as `SceneView.cameraPose(_:)` prescribes.
    /// `entityInScene` is ``isEntityInScene`` as it was when the pose was
    /// reported.
    func cameraChanged(_ reported: SceneCameraPose, entityInScene: Bool) {
        lastReported = reported
        switch phase {
        case .idle:
            // The re-fit after a Recenter landed somewhere else: the viewport
            // changed since the arrival, and this is the new resting pose.
            if let deadline = refitDeadline, ContinuousClock.now < deadline {
                rest = reported
            }
        case let .awaitingRest(azimuth, elevation):
            // The first report once the new model is in the scene is the fit.
            // Reports before that frame the previous model.
            guard entityInScene else { return }
            fitIsOfArrival = true
            // Read while a sheet moves, the fit is for a rectangle that is
            // already gone: `viewportDidSettle(_:)` starts from the last one.
            guard !viewportMoving else { return }
            let rest = SceneCameraPose(azimuth: azimuth, elevation: elevation,
                                       distance: reported.distance, target: reported.target)
            self.rest = rest
            phase = .revealing
            start(ViewerEntranceFlight(rest: rest, start: .arrival))
        case .revealing:
            guard let flight, written.contains(where: { $0.approximatelyMatches(reported, tolerance: 1e-3) }) else { return }
            // The start pose is drawn: show the model, low, and fly.
            entity?.components.remove(OpacityComponent.self)
            entity?.position.y = restY + flight.settleLift
            phase = .flying
            runLoop()
        case .flying:
            // Anything we did not write is the user's hand on the camera.
            if !written.contains(where: { $0.approximatelyMatches(reported, tolerance: 1e-3) }) {
                stop(settle: true)
            }
        }
    }

    private func start(_ flight: ViewerEntranceFlight) {
        self.flight = flight
        write(flight.pose)
    }

    private func write(_ pose: SceneCameraPose) {
        written.append(pose)
        if written.count > 6 { written.removeFirst(written.count - 6) }
        self.pose = pose
    }

    private func runLoop() {
        loop?.cancel()
        loop = Task { [weak self] in
            var last = ContinuousClock.now
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(8))
                guard let self, !Task.isCancelled, var flight = self.flight else { return }
                let now = ContinuousClock.now
                let dt = last.duration(to: now)
                last = now
                flight.advance(by: Double(dt.components.seconds) + Double(dt.components.attoseconds) * 1e-18)
                self.flight = flight
                self.entity?.position.y = self.restY + flight.settleLift
                if flight.pose != self.pose { self.write(flight.pose) }
                if flight.isFinished {
                    let landed = self.onLanded
                    self.phase = .idle
                    self.flight = nil
                    self.onLanded = nil
                    if let landed {
                        self.refitDeadline = ContinuousClock.now.advanced(by: .milliseconds(500))
                        landed()
                    }
                    return
                }
            }
        }
    }
}


/// Shared, sample-only camera motion. SDK orbit gestures continue to own the live pose.
@MainActor @Observable
final class DemoViewerCamera {
    private(set) var requested: SceneCameraPose?
    private(set) var home: SceneCameraPose?
    private(set) var touched = false
    private(set) var isMoving = false
    @ObservationIgnored private(set) var live: SceneCameraPose?
    @ObservationIgnored private var motion: Task<Void, Never>?
    @ObservationIgnored private var closeUp = false
    @ObservationIgnored private var userOriented = false
    @ObservationIgnored private var touching = false
    @ObservationIgnored private var pendingFit: SceneCameraPose?

    func report(_ pose: SceneCameraPose) { live = pose }
    func resumeRotation() { touched = false }
    func resetCloseUp() { closeUp = false; userOriented = false }
    func writeSweep(_ pose: SceneCameraPose) {
        guard !touching, !isMoving else { return }
        requested = pose
    }

    func touch(orbited: Bool = false) {
        userOriented = userOriented || orbited
        touched = true
        touching = true
        motion?.cancel()
        motion = nil
        isMoving = false
    }

    func release(reduceMotion: Bool) {
        touching = false
        if let fit = pendingFit {
            pendingFit = nil
            fitTo(fit, reduceMotion: reduceMotion)
        }
    }

    func fitTo(_ fit: SceneCameraPose, reduceMotion: Bool) {
        if touching { pendingFit = fit; return }
        let oldHome = home
        home = fit
        guard let current = live ?? requested, let oldHome else {
            if reduceMotion {
                requested = fit
                live = fit
            } else {
                let start = ViewerEntranceFlight.pose(rest: fit, start: .arrival, progress: 0)
                requested = start
                live = start
                move(to: fit, reduceMotion: false)
            }
            return
        }
        // A resize changes framing distance, keeping the angle and pan the user chose.
        var next = current
        next.distance *= fit.distance / max(oldHome.distance, 1e-4)
        next.target += fit.target - oldHome.target
        move(to: next, reduceMotion: reduceMotion)
    }

    func move(to destination: SceneCameraPose, reduceMotion: Bool) {
        motion?.cancel()
        isMoving = false
        guard !touching else { return }
        guard let start = live ?? requested else {
            requested = destination
            live = destination
            return
        }
        isMoving = true
        // First echo the live pose so an unchanged destination is a fresh SDK request.
        requested = start
        if reduceMotion {
            motion = Task { [weak self] in
                try? await Task.sleep(for: .milliseconds(32))
                guard let self, !Task.isCancelled else { return }
                self.requested = destination
                self.live = destination
                self.isMoving = false
                self.motion = nil
            }
            return
        }
        motion = Task { [weak self] in
            var elapsed = 0.0
            var last = ContinuousClock.now
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(16))
                guard let self, !Task.isCancelled else { return }
                let now = ContinuousClock.now
                let delta = last.duration(to: now).components
                elapsed += min(0.05, Double(delta.seconds) + Double(delta.attoseconds) * 1e-18)
                last = now
                let t = Float(ViewerEntranceFlight.curve.value(at: min(elapsed / 0.45, 1)))
                var yaw = destination.azimuth - start.azimuth
                while yaw > .pi { yaw -= 2 * .pi }
                while yaw < -.pi { yaw += 2 * .pi }
                let pose = SceneCameraPose(
                    azimuth: start.azimuth + yaw * t,
                    elevation: start.elevation + (destination.elevation - start.elevation) * t,
                    distance: start.distance + (destination.distance - start.distance) * t,
                    target: start.target + (destination.target - start.target) * t)
                self.requested = pose
                self.live = pose
                if elapsed >= 0.45 { self.motion = nil; self.isMoving = false; return }
            }
        }
    }

    func doubleTap(at point: CGPoint, size: CGSize, entity: Entity?,
                   home override: SceneCameraPose? = nil, reduceMotion: Bool) {
        touching = false
        guard let home = override ?? home, let current = live ?? requested else { return }
        let nearHome = Self.isNearHome(current, home: home)
        let close = !closeUp && !userOriented && nearHome
        closeUp = close
        userOriented = false
        if close {
            let center = entity?.visualBounds(relativeTo: nil).center ?? home.target
            let target = hit(at: point, size: size, pose: current, entity: entity) ?? center
            let eye = target + (current.cameraPosition() - target) * 0.5
            guard let pose = ViewerEntranceFlight.orbitPose(eye: eye, target: target) else { return }
            move(to: pose, reduceMotion: reduceMotion)
        } else {
            move(to: home, reduceMotion: reduceMotion)
        }
    }

    /// An automatic orbit changes azimuth without changing the starting framing.
    static func isNearHome(_ current: SceneCameraPose, home: SceneCameraPose) -> Bool {
        home.distance.isFinite && home.distance > 0 && current.distance.isFinite &&
            abs(current.distance - home.distance) <= home.distance * 0.1 &&
            simd_distance(current.target, home.target) <= home.distance * 0.01
    }

    /// Same bounding-box hit policy as Android's scene collision system, using the 60° lens.
    private func hit(at point: CGPoint, size: CGSize, pose: SceneCameraPose, entity: Entity?) -> SIMD3<Float>? {
        guard let entity, size.width > 0, size.height > 0 else { return nil }
        let eye = pose.cameraPosition()
        let forward = simd_normalize(pose.target - eye)
        let right = simd_normalize(simd_cross(forward, SIMD3<Float>(0, 1, 0)))
        let up = simd_cross(right, forward)
        let x = Float(2 * point.x / size.width - 1) * Float(size.width / size.height) * tan(Float.pi / 6)
        let y = Float(1 - 2 * point.y / size.height) * tan(Float.pi / 6)
        let ray = simd_normalize(forward + right * x + up * y)
        let box = entity.visualBounds(relativeTo: nil)
        let lo = box.center - box.extents / 2
        let hi = box.center + box.extents / 2
        var near: Float = 0
        var far = Float.infinity
        for axis in 0..<3 {
            if abs(ray[axis]) < 1e-6 {
                if eye[axis] < lo[axis] || eye[axis] > hi[axis] { return nil }
            } else {
                let a = (lo[axis] - eye[axis]) / ray[axis]
                let b = (hi[axis] - eye[axis]) / ray[axis]
                near = max(near, min(a, b))
                far = min(far, max(a, b))
                if near > far { return nil }
            }
        }
        return eye + ray * near
    }

    func reset() {
        clearRequest()
        home = nil
        live = nil
        touched = false
        closeUp = false
        userOriented = false
        touching = false
        pendingFit = nil
    }
    func clearRequest() { stop(); requested = nil }
    func stop() { motion?.cancel(); motion = nil; isMoving = false }
}

/// Explore and Animation use explicit framing so late bounds cannot trigger the SDK's instant fit.
struct DemoOrbitStage: View {
    let scene: SceneView
    let entity: Entity?
    var initialPose: ((CGSize) -> SceneCameraPose)? = nil
    var rotating = false
    var rotationGeneration = 0
    var rotationSpeed: Float = 0.4
    var elevation: Float = .pi / 12
    var framingMargin: Float = SceneViewSwift.CameraControls.defaultFitMargin
    var framingToken = 0
    @State private var camera = DemoViewerCamera()
    @State private var revealFallback = false
    @AppStorage(DeepLinkRouter.qaModeDefaultsKey) private var qaMode = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        GeometryReader { proxy in
            scene
                .autoCenterContent(camera.home == nil)
                .autoRotate(speed: rotating && camera.home != nil && !camera.touched && !reduceMotion ? rotationSpeed : 0)
                .cameraPose(camera.requested)
                .onCameraChanged { pose in
                    Task { @MainActor in
                        camera.report(pose)
                        if camera.home == nil, entity?.parent != nil { fit(proxy.size, initialize: true) }
                    }
                }
                .opacity(camera.home == nil && !revealFallback ? 0 : 1)
                .task(id: entity?.id) {
                    revealFallback = false
                    try? await Task.sleep(for: .seconds(1.5))
                    if !Task.isCancelled { revealFallback = true }
                }
                .simultaneousGesture(DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        camera.touch(orbited: value.translation.width * value.translation.width +
                                     value.translation.height * value.translation.height > 64)
                    }
                    .onEnded { _ in camera.release(reduceMotion: reduceMotion || qaMode) })
                .simultaneousGesture(MagnifyGesture()
                    .onChanged { _ in camera.touch() }
                    .onEnded { _ in camera.release(reduceMotion: reduceMotion || qaMode) })
                .simultaneousGesture(SpatialTapGesture(count: 2).onEnded { tap in
                    camera.doubleTap(at: tap.location, size: proxy.size, entity: entity, reduceMotion: reduceMotion)
                })
                .onChange(of: proxy.size, initial: true) { _, size in fit(size) }
                .onChange(of: entity?.id) { _, _ in fit(proxy.size) }
                .onChange(of: framingToken) { _, _ in fit(proxy.size) }
                .onChange(of: rotationGeneration) { _, _ in camera.resumeRotation() }
        }
        .onDisappear { camera.stop() }
    }

    private func fit(_ size: CGSize, initialize: Bool = false) {
        guard size.width > 0, size.height > 0, initialize || camera.home != nil else { return }
        if let initialPose {
            camera.fitTo(initialPose(size), reduceMotion: reduceMotion || qaMode)
        } else if let entity {
            let box = entity.visualBounds(relativeTo: nil)
            guard simd_length(box.extents) > 1e-4 else { return }
            var controls = SceneViewSwift.CameraControls(mode: .orbit)
            controls.elevation = elevation
            let distance = controls.fitRadius(boundsExtents: box.extents, fovYDegrees: 60,
                                               aspect: Float(size.width / size.height), margin: framingMargin)
            camera.fitTo(SceneCameraPose(azimuth: 0, elevation: elevation,
                                         distance: distance, target: box.center),
                         reduceMotion: reduceMotion || qaMode)
        }
    }
}
