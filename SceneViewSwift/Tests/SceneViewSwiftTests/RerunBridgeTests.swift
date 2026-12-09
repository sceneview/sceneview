#if os(iOS)
import XCTest
import Network
@testable import SceneViewSwift

/// Tests for ``RerunBridge``'s coalesced `eventCount` publishing (#2331 iOS7).
///
/// The bridge used to schedule one `DispatchQueue.main.async { eventCount += 1 }`
/// per emitted line (~420/s under a busy ARKit stream). The count is now bumped
/// on the bridge's I/O queue and published to the `@Published var eventCount`
/// in a coalesced fashion. These tests assert the observable contract is
/// preserved: after N flushes, `eventCount` converges to N — no count is lost,
/// no count is double-applied — while the per-line main-thread hop is gone.
///
/// `eventCount` is `@Published` (main-actor observed in SwiftUI), so the
/// assertions poll on the main run loop until the coalesced publish lands.
final class RerunBridgeTests: XCTestCase {

    /// N flushes through the real coalescing path must leave `eventCount == N`.
    func testEventCountConvergesToTotalAfterBurst() {
        let bridge = RerunBridge()
        XCTAssertEqual(bridge.eventCount, 0, "fresh bridge starts at 0")

        bridge.testOnlyRecordSent(420)

        let exp = expectation(description: "eventCount reaches 420")
        waitUntil(exp) { bridge.eventCount == 420 }
        wait(for: [exp], timeout: 5)
        XCTAssertEqual(bridge.eventCount, 420)
    }

    /// Multiple separate bursts accumulate — `eventCount` is cumulative and
    /// never resets between bursts (matching the pre-change behaviour, where
    /// the counter only ever incremented).
    func testEventCountAccumulatesAcrossBursts() {
        let bridge = RerunBridge()

        bridge.testOnlyRecordSent(10)
        let first = expectation(description: "reaches 10")
        waitUntil(first) { bridge.eventCount == 10 }
        wait(for: [first], timeout: 5)

        bridge.testOnlyRecordSent(15)
        let second = expectation(description: "reaches 25")
        waitUntil(second) { bridge.eventCount == 25 }
        wait(for: [second], timeout: 5)

        XCTAssertEqual(bridge.eventCount, 25, "cumulative across bursts, never reset")
    }

    /// A single flush still lands — the coalescing must not swallow the only
    /// event when there is no burst to batch it with.
    func testSingleFlushPublishesOne() {
        let bridge = RerunBridge()
        bridge.testOnlyRecordSent(1)
        let exp = expectation(description: "reaches 1")
        waitUntil(exp) { bridge.eventCount == 1 }
        wait(for: [exp], timeout: 5)
        XCTAssertEqual(bridge.eventCount, 1)
    }

    // MARK: - Connection generations (no sockets or wall-clock sleeps)

    func testConnectReusesWaitingConnectionAndStartsOnlyOneReadLoop() {
        let harness = BridgeHarness()
        let bridge = harness.bridge
        bridge.connect()
        harness.drain()
        harness.onQueue { harness.sockets[0].emit(.waiting(.posix(.ENETDOWN))) }
        bridge.connect()
        bridge.connect()
        harness.drain()
        harness.onQueue {
            XCTAssertEqual(harness.sockets.count, 1)
            XCTAssertEqual(harness.sockets[0].starts, 1)
            harness.sockets[0].emit(.ready)
            harness.sockets[0].emit(.ready)
        }
        harness.drain()
        harness.onQueue { XCTAssertEqual(harness.sockets[0].reads.count, 1) }
        bridge.disconnect()
        harness.drain()
    }

    func testDisconnectFinishesAcceptedShareOnceAndIgnoresEveryOldCallback() {
        let harness = BridgeHarness()
        let bridge = harness.bridge
        harness.connectReady()
        var oldResults: [RerunBridge.ShareResult] = []
        weak var retainedByListener: ListenerProbe?
        do {
            let probe = ListenerProbe()
            retainedByListener = probe
            bridge.requestSaveAndShare { [probe] result in
                _ = probe
                oldResults.append(result)
            }
        }
        bridge.testOnlyEnqueue("{}\n")
        harness.drain()
        let oldState = harness.onQueue { harness.sockets[0].stateUpdateHandler! }
        let oldRead = harness.onQueue { harness.sockets[0].reads[0] }
        let oldControlWrite = harness.onQueue { harness.sockets[0].writes[0] }
        let oldEventWrite = harness.onQueue { harness.sockets[0].writes[1] }
        harness.onQueue {
            oldControlWrite(nil) // The socket accepted save_now, but the sidecar never ACKed.
            oldRead(Data("{\"type\":\"control\",\"ack\":".utf8), false, nil)
        }
        harness.drain()
        bridge.disconnect()
        bridge.disconnect()
        harness.drain()
        harness.onQueue {
            XCTAssertEqual(oldResults.count, 1)
            XCTAssertFalse(oldResults[0].success)
            XCTAssertNil(retainedByListener, "closed generations release their listener captures")
            XCTAssertEqual(harness.sockets[0].cancels, 1)
            XCTAssertNil(harness.sockets[0].stateUpdateHandler)
        }

        harness.connectReady()
        var newResults: [RerunBridge.ShareResult] = []
        bridge.requestSaveAndShare { newResults.append($0) }
        harness.drain()
        harness.onQueue {
            oldState(.ready)
            oldState(.failed(.posix(.ECONNRESET)))
            oldRead(Self.savedAck, true, nil)
            oldControlWrite(.posix(.EPIPE))
            oldEventWrite(nil)
            harness.timeouts[0].perform()
        }
        harness.drain()
        harness.onQueue {
            XCTAssertEqual(oldResults.count, 1)
            XCTAssertTrue(newResults.isEmpty, "old replies cannot consume a new listener")
            XCTAssertEqual(harness.sockets[1].reads.count, 1, "old ready cannot restart reading")
            XCTAssertEqual(harness.sockets[1].cancels, 0)
            harness.sockets[1].reads[0](Self.savedAck, false, nil)
        }
        harness.drain()
        harness.onQueue {
            XCTAssertEqual(newResults.count, 1, "the previous partial inbox must be discarded")
            XCTAssertTrue(newResults[0].success)
        }
        let published = expectation(description: "current state published on main")
        DispatchQueue.main.async {
            XCTAssertTrue(bridge.isConnected)
            XCTAssertEqual(bridge.eventCount, 0, "old event completion cannot increment the count")
            published.fulfill()
        }
        wait(for: [published], timeout: 5)
        bridge.disconnect()
        harness.drain()
    }

    func testConnectReplacesTerminalSocketAndFailsItsListeners() {
        let harness = BridgeHarness()
        let bridge = harness.bridge
        harness.connectReady()
        var results: [RerunBridge.ShareResult] = []
        bridge.requestSaveAndShare { results.append($0) }
        harness.drain()
        // Observe a terminal state before Network.framework delivers its state callback.
        harness.onQueue { harness.sockets[0].state = .failed(.posix(.ECONNRESET)) }
        bridge.connect()
        harness.drain()
        harness.onQueue {
            XCTAssertEqual(harness.sockets.count, 2)
            XCTAssertEqual(harness.sockets[0].cancels, 1)
            XCTAssertEqual(results.count, 1)
            XCTAssertFalse(results[0].success)
        }
        bridge.disconnect()
        harness.drain()
    }

    func testTerminalPathsFailAllPendingSharesExactlyOnce() {
        for termination in ["failure", "cancel", "eof", "read", "control", "event", "timeout"] {
            let harness = BridgeHarness()
            let bridge = harness.bridge
            harness.connectReady()
            var results: [RerunBridge.ShareResult] = []
            bridge.requestSaveAndShare { results.append($0) }
            bridge.requestSaveAndShare { results.append($0) }
            bridge.testOnlyEnqueue("{}\n")
            harness.drain()
            harness.onQueue {
                let socket = harness.sockets[0]
                switch termination {
                case "failure": socket.emit(.failed(.posix(.ECONNRESET)))
                case "cancel": socket.emit(.cancelled)
                case "eof": socket.reads[0](nil, true, nil)
                case "read": socket.reads[0](nil, false, .posix(.ECONNRESET))
                case "control": socket.writes[1](.posix(.EPIPE))
                case "event": socket.writes[2](.posix(.EPIPE))
                default: harness.timeouts[0].perform()
                }
            }
            bridge.disconnect()
            harness.drain()
            harness.onQueue {
                harness.timeouts.forEach { $0.perform() }
                XCTAssertEqual(results.count, 2, termination)
                XCTAssertTrue(results.allSatisfy { !$0.success }, termination)
                XCTAssertEqual(harness.sockets[0].cancels, 1, termination)
            }
        }
    }

    func testAcksAreFIFOAndCompletedRequestDeadlineCannotCloseConnection() {
        let harness = BridgeHarness()
        let bridge = harness.bridge
        harness.connectReady()
        var results: [RerunBridge.ShareResult] = []
        bridge.requestSaveAndShare { results.append($0) }
        bridge.requestSaveAndShare { results.append($0) }
        harness.drain()
        harness.onQueue {
            let first = Self.savedAck.prefix(12)
            harness.sockets[0].reads[0](Data(first), false, nil)
        }
        harness.drain()
        harness.onQueue {
            XCTAssertTrue(results.isEmpty)
            harness.sockets[0].reads[1](Data(Self.savedAck.dropFirst(12)), false, nil)
        }
        harness.drain()
        harness.onQueue {
            XCTAssertEqual(results.count, 1)
            XCTAssertTrue(results[0].success)
            harness.timeouts[0].perform()
            XCTAssertEqual(harness.sockets[0].cancels, 0)
            // Final bytes before EOF may complete one request; nothing can fire twice.
            harness.sockets[0].reads[2](Self.savedAck, true, nil)
        }
        harness.drain()
        harness.onQueue {
            XCTAssertEqual(results.count, 2)
            XCTAssertTrue(results.allSatisfy(\.success))
            XCTAssertEqual(harness.sockets[0].cancels, 1)
            harness.timeouts.forEach { $0.perform() }
            XCTAssertEqual(results.count, 2)
        }
    }

    func testDeallocationClosesSocketAndReleasesPendingListener() {
        let harness = BridgeHarness()
        harness.connectReady()
        var results: [RerunBridge.ShareResult] = []
        weak var probe: ListenerProbe?
        do {
            let capture = ListenerProbe()
            probe = capture
            harness.bridge.requestSaveAndShare { [capture] result in
                _ = capture
                results.append(result)
            }
        }
        harness.drain()
        weak var bridge = harness.bridge
        harness.releaseBridge()
        harness.drain()
        XCTAssertNil(bridge)
        harness.onQueue {
            XCTAssertEqual(results.count, 1)
            XCTAssertFalse(results[0].success)
            XCTAssertNil(probe)
            XCTAssertEqual(harness.sockets[0].cancels, 1)
        }
    }

    private static let savedAck = Data("{\"type\":\"control\",\"ack\":\"saved\",\"path\":\"/tmp/a.rrd\",\"events\":1}\n".utf8)

    // MARK: - Helpers

    /// Polls `condition` on the main run loop and fulfils `exp` once it holds.
    /// Used instead of a fixed sleep so the test is robust to scheduling
    /// jitter on the coalesced publish without being slow on the happy path.
    private func waitUntil(_ exp: XCTestExpectation, _ condition: @escaping () -> Bool) {
        func poll() {
            if condition() {
                exp.fulfill()
                return
            }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.01) { poll() }
        }
        poll()
    }
}

private final class ListenerProbe {}

private final class BridgeHarness {
    let queue = DispatchQueue(label: "RerunBridgeTests")
    var sockets: [FakeRerunConnection] = []
    var timeouts: [DispatchWorkItem] = []
    private var ownedBridge: RerunBridge?
    var bridge: RerunBridge { ownedBridge! }

    init() {
        ownedBridge = RerunBridge(queue: queue, makeConnection: { [unowned self] in
            let socket = FakeRerunConnection()
            self.sockets.append(socket)
            return socket
        }, scheduleAckTimeout: { [unowned self] in self.timeouts.append($0) })
    }

    func onQueue<T>(_ body: () -> T) -> T { queue.sync(execute: body) }
    func drain() {
        // A transport callback re-enters the bridge queue asynchronously.
        queue.sync {}
        queue.sync {}
    }
    func connectReady() {
        bridge.connect()
        drain()
        onQueue { sockets.last!.emit(.ready) }
        drain()
    }
    func releaseBridge() { ownedBridge = nil }
}

/// Intentionally retains callbacks after cancel, as Network.framework may do.
private final class FakeRerunConnection: RerunConnection {
    var state: NWConnection.State = .setup
    var stateUpdateHandler: ((NWConnection.State) -> Void)?
    var writes: [(NWError?) -> Void] = []
    var reads: [(Data?, Bool, NWError?) -> Void] = []
    var starts = 0
    var cancels = 0

    func start(queue: DispatchQueue) { starts += 1 }
    func cancel() { cancels += 1; state = .cancelled }
    func send(_ data: Data, completion: @escaping (NWError?) -> Void) { writes.append(completion) }
    func receive(completion: @escaping (Data?, Bool, NWError?) -> Void) { reads.append(completion) }
    func emit(_ state: NWConnection.State) {
        self.state = state
        stateUpdateHandler?(state)
    }
}
#endif
