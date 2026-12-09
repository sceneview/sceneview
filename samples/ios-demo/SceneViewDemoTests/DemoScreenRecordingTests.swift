#if os(iOS)
import Foundation
import XCTest
@testable import SceneViewDemo

@MainActor
final class DemoScreenRecordingTests: XCTestCase {
    private func waitUntil(_ condition: () -> Bool) async {
        let deadline = Date().addingTimeInterval(5)
        while !condition(), Date() < deadline {
            try? await Task.sleep(for: .milliseconds(10))
        }
        XCTAssertTrue(condition(), "The recording lifecycle did not settle")
    }

    func testALateStartStopsAfterTheLastScreenDisappears() async throws {
        let recorder = DelayedScreenRecorder()
        let recording = DemoScreenRecording(recorder: recorder)
        recording.screenAppeared()
        recording.toggle()
        await waitUntil { recorder.isStarting }

        recording.screenDisappeared()
        // Reproduce ReplayKit completing after the existing 500 ms stop check gave up.
        try await Task.sleep(for: .milliseconds(650))
        XCTAssertTrue(recording.isBusy)
        XCTAssertEqual(recorder.stopCount, 0)
        recorder.completeStart()
        await waitUntil { !recording.isBusy }

        XCTAssertFalse(recorder.isRecording)
        XCTAssertFalse(recording.isRecording)
        XCTAssertEqual(recorder.stopCount, 1)
        XCTAssertEqual(recording.lastClip, recorder.outputURL)
    }

    func testAStartCompletingBeforeTheDelayedCheckStopsImmediately() async {
        let recorder = DelayedScreenRecorder()
        let recording = DemoScreenRecording(recorder: recorder)
        recording.screenAppeared()
        recording.toggle()
        await waitUntil { recorder.isStarting }

        recording.screenDisappeared()
        recorder.completeStart()
        await waitUntil { !recording.isBusy }

        XCTAssertFalse(recorder.isRecording)
        XCTAssertFalse(recording.isRecording)
        XCTAssertEqual(recorder.stopCount, 1)
    }

    func testAModeSwitchCancelsThePendingStopDuringStart() async throws {
        let recorder = DelayedScreenRecorder()
        let recording = DemoScreenRecording(recorder: recorder)
        recording.screenAppeared()
        recording.toggle()
        await waitUntil { recorder.isStarting }

        recording.screenDisappeared()
        recording.screenAppeared()
        try await Task.sleep(for: .milliseconds(650))
        recorder.completeStart()
        await waitUntil { !recording.isBusy }

        XCTAssertTrue(recorder.isRecording)
        XCTAssertTrue(recording.isRecording)
        XCTAssertEqual(recorder.stopCount, 0)
        recording.toggle()
        await waitUntil { !recording.isBusy }
        XCTAssertFalse(recorder.isRecording)
    }

    func testLeavingTheLastScreenStillStopsAnActiveRecording() async {
        let recorder = DelayedScreenRecorder()
        let recording = DemoScreenRecording(recorder: recorder)
        recording.screenAppeared()
        recording.toggle()
        await waitUntil { recorder.isStarting }
        recorder.completeStart()
        await waitUntil { !recording.isBusy }
        XCTAssertTrue(recording.isRecording)

        recording.screenDisappeared()
        await waitUntil { recorder.stopCount == 1 && !recording.isBusy }

        XCTAssertFalse(recorder.isRecording)
        XCTAssertFalse(recording.isRecording)
    }

    func testLeavingOneOfTwoScreensDoesNotStopALateStart() async {
        let recorder = DelayedScreenRecorder()
        let recording = DemoScreenRecording(recorder: recorder)
        recording.screenAppeared()
        recording.screenAppeared()
        recording.toggle()
        await waitUntil { recorder.isStarting }

        recording.screenDisappeared()
        recorder.completeStart()
        await waitUntil { !recording.isBusy }

        XCTAssertTrue(recording.isRecording)
        XCTAssertEqual(recorder.stopCount, 0)
        recording.toggle()
        await waitUntil { !recording.isBusy }
        XCTAssertFalse(recorder.isRecording)
    }
}

@MainActor
private final class DelayedScreenRecorder: DemoScreenRecorder {
    var isAvailable = true
    private(set) var isRecording = false
    private(set) var stopCount = 0
    let outputURL = FileManager.default.temporaryDirectory.appendingPathComponent("screen-recording-test.mov")
    private var start: CheckedContinuation<Void, Never>?
    var isStarting: Bool { start != nil }

    func startRecording() async throws {
        await withCheckedContinuation { start = $0 }
        isRecording = true
    }

    func completeStart() {
        start?.resume()
        start = nil
    }

    func stopRecording(outputURL: URL?) async throws -> URL {
        stopCount += 1
        isRecording = false
        return outputURL ?? self.outputURL
    }
}
#endif
