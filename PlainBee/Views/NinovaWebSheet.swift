import QuickLook
import SwiftUI
import WebKit

/// Ninova's own page inside the app, for the things this app does not reimplement.
struct NinovaWebSheet: View {
    let path: String
    let title: String

    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss
    @State private var preview: URL?
    @State private var status = WebStatus()

    var body: some View {
        NavigationStack {
            Group {
                if app.phase == .sample {
                    ContentUnavailableView(
                        "Örnek modda açılmaz", systemImage: "safari",
                        description: Text("Bu bölüm Ninova'nın gerçek sayfasını açar. Önce giriş yapman gerekir."))
                } else {
                    NinovaWebView(url: Site.ninova.url(for: path), status: status) { preview = $0 }
                        .webStatus(status)
                        .ignoresSafeArea(edges: .bottom)
                }
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Kapat") { dismiss() } }
            }
            .quickLookPreview($preview)
        }
    }
}

/// Loading and failure state of a visible web page, so a failed load is never just a blank screen.
@MainActor
@Observable
final class WebStatus {
    private(set) var isLoading = true
    private(set) var error: NinovaError?
    /// Changing the attempt recreates the web view.
    private(set) var attempt = 0

    func started() { isLoading = true; error = nil }
    func committed() { isLoading = false }

    func failed(_ error: any Error) {
        let error = error as NSError
        guard error.domain == NSURLErrorDomain, error.code != NSURLErrorCancelled else { return }
        isLoading = false
        self.error = NinovaError(error)
    }

    func retry() { started(); attempt += 1 }
}

extension View {
    func webStatus(_ status: WebStatus) -> some View {
        id(status.attempt)
            .overlay {
                if let error = status.error {
                    ContentUnavailableView {
                        Label("Sayfa açılamadı", systemImage: "wifi.exclamationmark")
                    } description: {
                        Text(error.localizedDescription)
                    } actions: {
                        Button("Tekrar dene", action: status.retry).buttonStyle(.bordered)
                    }
                    .background(.background)
                } else if status.isLoading {
                    ProgressView("Yükleniyor")
                }
            }
    }
}

struct WebViewHost: UIViewRepresentable {
    let webView: WKWebView
    func makeUIView(context: Context) -> WKWebView { webView }
    func updateUIView(_ uiView: WKWebView, context: Context) {}
}

private struct NinovaWebView: UIViewRepresentable {
    let url: URL
    let status: WebStatus
    let onDownload: (URL) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(status: status, onDownload: onDownload) }

    func makeUIView(context: Context) -> WKWebView {
        let webView = WKWebView()
        webView.navigationDelegate = context.coordinator
        webView.uiDelegate = context.coordinator
        webView.allowsBackForwardNavigationGestures = true
        webView.load(URLRequest(url: url))
        return webView
    }

    func updateUIView(_ webView: WKWebView, context: Context) {}

    @MainActor
    final class Coordinator: NSObject, WKNavigationDelegate, WKUIDelegate {
        private let status: WebStatus
        private let onDownload: (URL) -> Void

        init(status: WebStatus, onDownload: @escaping (URL) -> Void) {
            self.status = status
            self.onDownload = onDownload
        }

        func webView(_ webView: WKWebView, didCommit navigation: WKNavigation!) { status.committed() }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: any Error) {
            status.failed(error)
        }

        func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction) async -> WKNavigationActionPolicy {
            // App Transport Security blocks plain http here, so those links go to Safari.
            guard let url = action.request.url, url.scheme == "http" else { return .allow }
            await UIApplication.shared.open(url)
            return .cancel
        }

        func webView(_ webView: WKWebView, decidePolicyFor response: WKNavigationResponse) async -> WKNavigationResponsePolicy {
            let disposition = (response.response as? HTTPURLResponse)?.value(forHTTPHeaderField: "Content-Disposition") ?? ""
            return disposition.lowercased().hasPrefix("attachment") || !response.canShowMIMEType ? .download : .allow
        }

        func webView(_ webView: WKWebView, navigationResponse: WKNavigationResponse, didBecome download: WKDownload) {
            let file = FileDownload()
            Task {
                if let url = try? await file.finish(download) { onDownload(url) }
            }
        }

        func webView(
            _ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
            for action: WKNavigationAction, windowFeatures: WKWindowFeatures
        ) -> WKWebView? {
            webView.load(action.request) // target="_blank"
            return nil
        }

        // Without these WebKit silently answers "no" to the page's own confirmations.
        func webView(_ webView: WKWebView, runJavaScriptAlertPanelWithMessage message: String, initiatedByFrame frame: WKFrameInfo) async {
            _ = await ask(message, in: webView, canCancel: false)
        }

        func webView(_ webView: WKWebView, runJavaScriptConfirmPanelWithMessage message: String, initiatedByFrame frame: WKFrameInfo) async -> Bool {
            await ask(message, in: webView, canCancel: true)
        }

        private func ask(_ message: String, in webView: WKWebView, canCancel: Bool) async -> Bool {
            guard var presenter = webView.window?.rootViewController else { return false }
            while let next = presenter.presentedViewController { presenter = next }
            return await withCheckedContinuation { continuation in
                let alert = UIAlertController(title: "Ninova", message: message, preferredStyle: .alert)
                if canCancel {
                    alert.addAction(UIAlertAction(title: "Vazgeç", style: .cancel) { _ in continuation.resume(returning: false) })
                }
                alert.addAction(UIAlertAction(title: "Tamam", style: .default) { _ in continuation.resume(returning: true) })
                presenter.present(alert, animated: true)
            }
        }
    }
}
