import Foundation
import WebKit

/// Runs `Extractors.js` over an HTML string in an offline web view. Page scripts never run here.
@MainActor
final class HTMLExtractor {
    private let webView: WKWebView
    private let script: String

    init() {
        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = .nonPersistent()
        configuration.defaultWebpagePreferences.allowsContentJavaScript = false
        webView = WKWebView(frame: .zero, configuration: configuration)
        guard let url = Bundle.main.url(forResource: "Extractors", withExtension: "js"),
              let source = try? String(contentsOf: url, encoding: .utf8) else {
            fatalError("Extractors.js is missing from the app bundle")
        }
        script = source + "\nreturn JSON.stringify(Ninova[name](new DOMParser().parseFromString(html, 'text/html')));"
    }

    func run(_ name: String, on html: String) async throws -> Data {
        let result = try await webView.callAsyncJavaScript(
            script, arguments: ["name": name, "html": html], in: nil, contentWorld: .defaultClient)
        guard let json = result as? String else { throw NinovaError.unexpectedPage }
        return Data(json.utf8)
    }
}
