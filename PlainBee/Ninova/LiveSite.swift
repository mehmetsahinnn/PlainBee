import Foundation
import WebKit

/// Reads one İTÜ site with the user's own session through a hidden web view. Only GET requests are made here;
/// the single POST is İTÜ's own login form when saved credentials are used.
@MainActor
final class LiveSite: NSObject, NinovaSource {
    let site: Site
    let webView: WKWebView
    private let vault: SessionVault
    /// These sign in first when several sites need it, so a wrong saved password is not submitted by all at once.
    private let predecessors: [LiveSite]
    private var isOpen = false
    private var needsLogin = false
    private var opening: Task<Void, any Error>?
    private var committedURL: URL?
    private var navigationError: (any Error)?

    init(_ site: Site, vault: SessionVault, after predecessors: [LiveSite] = []) {
        self.site = site
        self.vault = vault
        self.predecessors = predecessors
        webView = WKWebView(frame: CGRect(x: 0, y: 0, width: 390, height: 800))
        super.init()
        webView.navigationDelegate = self
    }

    /// A visible login on one site can renew the shared İTÜ session, so the other ones may try again too.
    func loginCompleted(on site: Site) {
        needsLogin = false
        if site == self.site { isOpen = false }
    }

    func saveSession() async {
        guard isOpen else { return }
        await vault.saveCookies(from: webView.configuration.websiteDataStore.httpCookieStore)
    }

    // MARK: Reading

    func text(for path: String) async throws -> String {
        try await withSession { try await self.fetch(path) }
    }

    func download(_ path: String) async throws -> URL {
        try await withSession {
            let download = FileDownload()
            return try await download.run(URLRequest(url: self.site.url(for: path)), in: self.webView)
        }
    }

    /// Runs `work` in an open session. If the session turns out to be over, renews it once and retries.
    private func withSession<Result>(_ work: () async throws -> Result) async throws -> Result {
        try await openSession()
        do {
            return try await work()
        } catch SessionEnded.ended {
            isOpen = false
            try await openSession()
            do { return try await work() } catch SessionEnded.ended { throw NinovaError.offline }
        }
    }

    enum SessionEnded: Error { case ended }

    private func fetch(_ path: String) async throws -> String {
        let script = """
            if (location.origin !== origin) return { ended: true };
            const abort = new AbortController();
            const timer = setTimeout(() => abort.abort(), 25000);
            const get = (path, headers) => fetch(origin + path, { credentials: 'same-origin', cache: 'no-store', headers, signal: abort.signal });
            // The token stays in this script world: page scripts, the app and its cache never see it.
            const renewToken = async () => window.siteToken = (await (await get(tokenPath, {})).text()).trim().replace(/^"|"$/g, '');
            const authorized = () => get(path, { ...headers, Authorization: 'Bearer ' + window.siteToken });
            try {
                let response;
                if (tokenPath) {
                    if (!window.siteToken) await renewToken();
                    response = await authorized();
                    if (response.status === 401) { await renewToken(); response = await authorized(); }
                    if (response.status === 401) { window.siteToken = null; return { ended: true }; }
                } else {
                    response = await get(path, headers);
                }
                return { status: response.status, url: response.url, text: await response.text() };
            } catch (error) {
                return error.name === 'AbortError' ? { timeout: true } : { ended: true };
            } finally { clearTimeout(timer); }
            """
        // The portal's ASP.NET services answer with JSON only when asked this way.
        let headers = site == .portal ? ["Content-Type": "application/json; charset=utf-8"] : [:]
        let arguments: [String: Any] = [
            "origin": "https://\(site.host)", "path": path, "headers": headers, "tokenPath": site.tokenPath ?? NSNull(),
        ]
        let raw: Any?
        do {
            raw = try await webView.callAsyncJavaScript(script, arguments: arguments, in: nil, contentWorld: .defaultClient)
        } catch {
            throw SessionEnded.ended // The page was replaced or its process was killed.
        }
        guard let result = raw as? [String: Any] else { throw SessionEnded.ended }
        if result["timeout"] != nil { throw NinovaError.timeout }
        // Without a session Ninova and OBS redirect to another host, which fetch reports as a failure.
        // The portal redirects to a normal page of its own instead.
        guard let text = result["text"] as? String, let status = result["status"] as? Int,
              site.isSignedIn(at: (result["url"] as? String).flatMap(URL.init(string:))) else { throw SessionEnded.ended }
        guard status == 200 else { throw NinovaError.server(status) }
        return text
    }

    // MARK: Session

    /// Signs in without any visible screen, or throws `loginRequired`.
    func openSession() async throws {
        if isOpen { return }
        if needsLogin { throw NinovaError.loginRequired }
        if let opening { return try await opening.value }
        let task = Task { try await self.signIn() }
        opening = task
        defer { opening = nil }
        try await task.value
    }

    private func signIn() async throws {
        for site in predecessors { _ = try? await site.opening?.value }
        let cookies = webView.configuration.websiteDataStore.httpCookieStore
        await vault.restoreCookies(into: cookies)
        committedURL = nil
        navigationError = nil
        webView.load(URLRequest(url: site.homeURL, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 25))

        if try await landing() == .loginForm {
            guard !vault.refusals.contains(site), let credentials = vault.credentials, try await LoginForm.submit(credentials, in: webView) else {
                needsLogin = true
                throw NinovaError.loginRequired
            }
            if try await landing() == .loginForm {
                // Rejected: never submit these credentials here again, so the account is not locked.
                // The other sites may refuse for their own reasons, which must not end Ninova's automatic login.
                if site == .ninova { vault.credentials = nil } else { vault.refusals.insert(site) }
                needsLogin = true
                throw NinovaError.loginRequired
            }
        }
        isOpen = true
        await saveSession()
    }

    private enum Landing { case site, loginForm }

    /// Waits until the redirects end on the site or on İTÜ's login form.
    private func landing() async throws -> Landing {
        let deadline = ContinuousClock.now + .seconds(30)
        while ContinuousClock.now < deadline {
            try await Task.sleep(for: .milliseconds(100))
            if let error = navigationError {
                navigationError = nil
                throw NinovaError(error)
            }
            if site.isSignedIn(at: committedURL) { return .site }
            if committedURL?.host() == LoginForm.host, await LoginForm.isWaiting(in: webView) { return .loginForm }
        }
        throw NinovaError.timeout
    }
}

extension LiveSite: WKNavigationDelegate {
    func webView(_ webView: WKWebView, didCommit navigation: WKNavigation!) {
        committedURL = webView.url
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: any Error) {
        record(error)
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: any Error) {
        record(error)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        isOpen = false
    }

    private func record(_ error: any Error) {
        // Redirect chains cancel superseded navigations; only real network errors matter.
        let error = error as NSError
        if error.domain == NSURLErrorDomain, error.code != NSURLErrorCancelled { navigationError = error }
    }
}
