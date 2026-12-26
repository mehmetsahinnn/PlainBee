import SwiftUI
import WebKit

/// İTÜ's real login page, on the way to `site`. The password is kept only if the user turns the switch on.
struct LoginView: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss
    let site: Site
    @State private var remembers: Bool
    @State private var status = WebStatus()

    init(site: Site, remembers: Bool) {
        self.site = site
        _remembers = State(initialValue: remembers)
    }

    var body: some View {
        NavigationStack {
            LoginWebView(site: site, status: status) { credentials in
                app.loginFinished(on: site, typed: credentials, remembers: remembers)
            }
            .webStatus(status)
            .safeAreaInset(edge: .top, spacing: 0) {
                Toggle(isOn: $remembers) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Otomatik giriş")
                        Text("Şifremi bu iPhone'un Anahtar Zinciri'nde sakla")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                }
                .padding()
                .background(.bar)
            }
            .navigationTitle("İTÜ girişi")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Vazgeç") { dismiss() } }
            }
        }
        .interactiveDismissDisabled()
    }
}

private struct LoginWebView: UIViewRepresentable {
    let site: Site
    let status: WebStatus
    let onSuccess: (Credentials?) -> Void

    func makeCoordinator() -> Coordinator { Coordinator(site: site, status: status, onSuccess: onSuccess) }

    func makeUIView(context: Context) -> WKWebView {
        let configuration = WKWebViewConfiguration()
        configuration.userContentController.addUserScript(LoginForm.captureScript)
        configuration.userContentController.add(context.coordinator, contentWorld: LoginForm.world, name: LoginForm.messageName)
        let webView = WKWebView(frame: .zero, configuration: configuration)
        webView.navigationDelegate = context.coordinator
        webView.load(URLRequest(url: site.homeURL))
        return webView
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        context.coordinator.onSuccess = onSuccess
    }

    static func dismantleUIView(_ webView: WKWebView, coordinator: Coordinator) {
        webView.configuration.userContentController.removeAllScriptMessageHandlers()
    }

    @MainActor
    final class Coordinator: NSObject, WKNavigationDelegate, WKScriptMessageHandler {
        var onSuccess: (Credentials?) -> Void
        private let site: Site
        private let status: WebStatus
        private var typed: Credentials?
        private var isDone = false

        init(site: Site, status: WebStatus, onSuccess: @escaping (Credentials?) -> Void) {
            self.site = site
            self.status = status
            self.onSuccess = onSuccess
        }

        func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
            typed = LoginForm.credentials(from: message) ?? typed
        }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: any Error) {
            status.failed(error)
        }

        func webView(_ webView: WKWebView, didCommit navigation: WKNavigation!) {
            status.committed()
            guard !isDone, site.isSignedIn(at: webView.url) else { return }
            isDone = true
            webView.isHidden = true // OBS lands on its bare token, which is nothing to look at.
            onSuccess(typed)
        }
    }
}
