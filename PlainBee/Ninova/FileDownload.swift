import Foundation
import WebKit

/// Streams one file to the caches folder using the web view's session.
@MainActor
final class FileDownload: NSObject, WKDownloadDelegate {
    static let directory = URL.cachesDirectory.appending(path: "Downloads", directoryHint: .isDirectory)

    private var continuation: CheckedContinuation<URL, any Error>?
    private var destination: URL?

    func run(_ request: URLRequest, in webView: WKWebView) async throws -> URL {
        let download = await webView.startDownload(using: request)
        return try await finish(download)
    }

    func finish(_ download: WKDownload) async throws -> URL {
        defer { withExtendedLifetime(self) {} } // WKDownload holds its delegate weakly.
        return try await withCheckedThrowingContinuation {
            continuation = $0
            download.delegate = self
        }
    }

    static func clear() {
        try? FileManager.default.removeItem(at: directory)
    }

    func download(_ download: WKDownload, decideDestinationUsing response: URLResponse, suggestedFilename: String) async -> URL? {
        // A login page instead of a file means the session is over.
        guard response.url?.host() == Site.ninova.host, response.mimeType != "text/html" else {
            resume(.failure(LiveSite.SessionEnded.ended))
            return nil
        }
        let folder = Self.directory.appending(path: UUID().uuidString, directoryHint: .isDirectory)
        try? FileManager.default.createDirectory(
            at: folder, withIntermediateDirectories: true, attributes: [.protectionKey: FileProtectionType.complete])
        let name = URL(filePath: suggestedFilename).lastPathComponent
        destination = folder.appending(path: name.isEmpty ? "dosya" : name, directoryHint: .notDirectory)
        return destination
    }

    func downloadDidFinish(_ download: WKDownload) {
        resume(destination.map { .success($0) } ?? .failure(NinovaError.unexpectedPage))
    }

    func download(_ download: WKDownload, didFailWithError error: any Error, resumeData: Data?) {
        resume(.failure(NinovaError(error)))
    }

    private func resume(_ result: Result<URL, any Error>) {
        continuation?.resume(with: result)
        continuation = nil
    }
}
