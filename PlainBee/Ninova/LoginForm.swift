import Foundation
import WebKit

/// The only code that touches İTÜ's login form. Every script checks the host first,
/// so credentials can only be typed into, or read from, https://girisv3.itu.edu.tr.
@MainActor
enum LoginForm {
    static let host = "girisv3.itu.edu.tr"
    static let world = WKContentWorld.world(name: "NinovaLogin")
    static let messageName = "credentials"

    private static let guardHost = "if (location.protocol !== 'https:' || location.host !== '\(host)') return false;"
    private static let fields = """
        const password = document.querySelector('input[type=password]');
        const form = password && password.form;
        const username = form && form.querySelector('input[type=text], input[type=email]');
        """

    /// True once the page shows a login form that this app has not submitted yet.
    static func isWaiting(in webView: WKWebView) async -> Bool {
        let script = guardHost + """
            return document.readyState !== 'loading' && !window.ninovaSubmitted
                && !!document.querySelector('input[type=password]');
            """
        return (try? await webView.callAsyncJavaScript(script, arguments: [:], in: nil, contentWorld: world)) as? Bool ?? false
    }

    static func submit(_ credentials: Credentials, in webView: WKWebView) async throws -> Bool {
        let script = guardHost + fields + """
            const button = form && form.querySelector('input[type=submit], button[type=submit]');
            if (!username || !button) return false;
            username.value = user;
            password.value = secret;
            window.ninovaSubmitted = true;
            button.click();
            return true;
            """
        let arguments = ["user": credentials.username, "secret": credentials.password]
        return try await webView.callAsyncJavaScript(script, arguments: arguments, in: nil, contentWorld: world) as? Bool ?? false
    }

    /// Reports what the user typed when they submit the form themselves.
    static var captureScript: WKUserScript {
        let source = """
            (() => {
                \(guardHost)
                document.addEventListener('submit', () => {
                    \(fields)
                    if (username && password.value) {
                        window.webkit.messageHandlers.\(messageName).postMessage({ user: username.value, secret: password.value });
                    }
                }, true);
            })();
            """
        return WKUserScript(source: source, injectionTime: .atDocumentEnd, forMainFrameOnly: true, in: world)
    }

    static func credentials(from message: WKScriptMessage) -> Credentials? {
        guard message.name == messageName, message.frameInfo.isMainFrame,
              message.frameInfo.securityOrigin.host == host,
              let body = message.body as? [String: String],
              let user = body["user"], let secret = body["secret"], !user.isEmpty else { return nil }
        return Credentials(username: user, password: secret)
    }
}
