#if os(iOS)
import Foundation
import SceneViewSwift
import XCTest
@testable import SceneViewDemo

@MainActor
final class DemoDocumentTests: XCTestCase {
    func testSavedCapturesUseTheDirectorySharedWithFiles() throws {
        for key in ["UIFileSharingEnabled", "LSSupportsOpeningDocumentsInPlace"] {
            XCTAssertEqual(Bundle.main.object(forInfoDictionaryKey: key) as? Bool, true, key)
        }
        let documents = try FileManager.default.url(
            for: .documentDirectory, in: .userDomainMask, appropriateFor: nil, create: false
        )
        let captures = documents.appendingPathComponent("captures", isDirectory: true)
        for ext in ["jpg", "mp4"] {
            let file = SceneRecorder.newCaptureFile(extension: ext)
            XCTAssertEqual(file.deletingLastPathComponent().standardizedFileURL, captures.standardizedFileURL)
        }
    }

    func testWorkingCopySurvivesALateARReadAndIsRemovedWhenTheDocumentCloses() throws {
        let source = FileManager.default.temporaryDirectory
            .appendingPathComponent("\(UUID().uuidString).stl")
        defer { try? FileManager.default.removeItem(at: source) }
        let original = Data("solid first".utf8)
        try original.write(to: source)

        var presented: OpenedDocument? = OpenedDocument(url: source)
        let viewerURL = try XCTUnwrap(presented).prepareWorkingCopy()
        XCTAssertNotEqual(viewerURL, source)
        XCTAssertEqual(viewerURL.pathExtension, source.pathExtension)

        // The file provider can change the original after 3D has opened it.
        let edited = Data("solid second".utf8)
        try edited.write(to: source)
        let arURL = try XCTUnwrap(presented?.workingCopy)
        XCTAssertEqual(arURL, viewerURL)
        XCTAssertEqual(try Data(contentsOf: arURL), original)
        XCTAssertEqual(try XCTUnwrap(presented).prepareWorkingCopy(), viewerURL)

        presented = nil
        XCTAssertFalse(FileManager.default.fileExists(atPath: viewerURL.path))
        XCTAssertEqual(try Data(contentsOf: source), edited)
    }
}
#endif
