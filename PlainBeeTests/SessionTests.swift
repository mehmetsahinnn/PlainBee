import Foundation
import Testing
import WebKit
@testable import PlainBee

@MainActor
struct SessionTests {
    /// Structure copied from İTÜ's login page, nested form and click handler included; only `onsubmit` is ours.
    private static let form = """
        <form method="post" action="./Login.aspx" id="form1" onsubmit="document.title =
            [ContentPlaceHolder1_tbUserName.value, ContentPlaceHolder1_tbPassword.value].join('|'); return false">
        <input type="hidden" name="__VIEWSTATE" id="__VIEWSTATE" value="x" />
        <input type="hidden" name="ctl00$ContentPlaceHolder1$hfAppName" id="ContentPlaceHolder1_hfAppName" value="Ninova" />
        <div class="login-box"><form><ul><li>
        <input name="ctl00$ContentPlaceHolder1$tbUserName" type="text" id="ContentPlaceHolder1_tbUserName" />
        <input name="ctl00$ContentPlaceHolder1$tbPassword" type="password" id="ContentPlaceHolder1_tbPassword" />
        <input type="submit" name="ctl00$ContentPlaceHolder1$btnLogin" value="Giriş / Login" onclick="disable();" id="ContentPlaceHolder1_btnLogin" />
        </li></ul></form></div></form>
        <script>function disable() { setTimeout(() => { document.getElementById('ContentPlaceHolder1_btnLogin').disabled = true; }, 10); return true; }</script>
        """

    /// A fake login page; nothing is sent over the network.
    private func page(at address: String, scripts: [WKUserScript] = [], handler: MessageBox? = nil) async throws -> WKWebView {
        let configuration = WKWebViewConfiguration()
        configuration.websiteDataStore = .nonPersistent()
        scripts.forEach(configuration.userContentController.addUserScript)
        if let handler {
            configuration.userContentController.add(handler, contentWorld: LoginForm.world, name: LoginForm.messageName)
        }
        let webView = WKWebView(frame: CGRect(x: 0, y: 0, width: 390, height: 800), configuration: configuration)
        let url = try #require(URL(string: address))
        webView.loadSimulatedRequest(URLRequest(url: url), responseHTML: Self.form)
        // Without this the "returns false" expectations below could pass on an empty page.
        for _ in 0..<300 {
            let ready = try? await webView.callAsyncJavaScript(
                "return document.readyState === 'complete' && document.forms.length === 1 && location.href === address",
                arguments: ["address": address], in: nil, contentWorld: .page) as? Bool
            if ready == true { return webView }
            try await Task.sleep(for: .milliseconds(50))
        }
        throw NinovaError.timeout
    }

    @MainActor
    final class MessageBox: NSObject, WKScriptMessageHandler {
        var received: Credentials?
        func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
            received = LoginForm.credentials(from: message)
        }
    }

    @Test func savedCredentialsAreSubmittedOnce() async throws {
        let webView = try await page(at: "https://girisv3.itu.edu.tr/Login.aspx")
        #expect(await LoginForm.isWaiting(in: webView))
        #expect(try await LoginForm.submit(Credentials(username: "ornek", password: "gizli\"'1"), in: webView))
        try await Task.sleep(for: .milliseconds(200))
        #expect(webView.title == "ornek|gizli\"'1")
        #expect(await !LoginForm.isWaiting(in: webView))
    }

    @Test(arguments: ["https://girisv3.itu.edu.tr.example.com/Login.aspx", "http://girisv3.itu.edu.tr/Login.aspx", "https://ninova.itu.edu.tr/Login.aspx"])
    func credentialsNeverGoToAnotherSite(address: String) async throws {
        let webView = try await page(at: address)
        #expect(try await !LoginForm.submit(Credentials(username: "ornek", password: "gizli"), in: webView))
        #expect((webView.title ?? "").isEmpty)
    }

    @Test func typedCredentialsAreCapturedOnTheLoginPage() async throws {
        let box = MessageBox()
        let webView = try await page(at: "https://girisv3.itu.edu.tr/Login.aspx", scripts: [LoginForm.captureScript], handler: box)
        _ = try await webView.callAsyncJavaScript(
            "ContentPlaceHolder1_tbUserName.value = 'ornek'; ContentPlaceHolder1_tbPassword.value = 'gizli'; ContentPlaceHolder1_btnLogin.click();",
            arguments: [:], in: nil, contentWorld: .page)
        for _ in 0..<40 where box.received == nil { try await Task.sleep(for: .milliseconds(50)) }
        #expect(box.received == Credentials(username: "ornek", password: "gizli"))
    }

    @Test func networkErrorsAreExplained() {
        func error(_ code: Int) -> NinovaError { NinovaError(NSError(domain: NSURLErrorDomain, code: code)) }
        #expect(error(NSURLErrorServerCertificateUntrusted) == .untrustedNetwork)
        #expect(error(NSURLErrorSecureConnectionFailed) == .untrustedNetwork)
        #expect(error(NSURLErrorTimedOut) == .timeout)
        #expect(error(NSURLErrorNotConnectedToInternet) == .offline)
    }

    @Test func signedInPages() throws {
        #expect(Site.ninova.isSignedIn(at: URL(string: "https://ninova.itu.edu.tr/Kampus?1")))
        #expect(!Site.ninova.isSignedIn(at: URL(string: "https://ninova.itu.edu.tr/Login.aspx?ReturnUrl=x")))
        #expect(!Site.ninova.isSignedIn(at: URL(string: "https://girisv3.itu.edu.tr/Login.aspx")))
        #expect(!Site.ninova.isSignedIn(at: nil))
    }

    @Test func vaultKeepsAndClears() async throws {
        let vault = SessionVault(service: "PlainBeeTests")
        defer { vault.clear() }
        vault.credentials = Credentials(username: "ornek", password: "gizli")
        #expect(vault.credentials == Credentials(username: "ornek", password: "gizli"))

        // A refusal by one site survives a restart, leaves the others alone and ends when a password is entered again.
        #expect(vault.refusals.isEmpty)
        vault.refusals.insert(.portal)
        #expect(SessionVault(service: "PlainBeeTests").refusals == [.portal])
        vault.credentials = Credentials(username: "ornek", password: "gizli")
        #expect(vault.refusals.isEmpty)

        let sourceData = WKWebsiteDataStore.nonPersistent() // The cookie store does not keep its data store alive.
        let source = sourceData.httpCookieStore
        let session = try #require(HTTPCookie(properties: [.name: "oturum", .value: "1", .domain: "ninova.itu.edu.tr", .path: "/", .secure: "TRUE"]))
        let other = try #require(HTTPCookie(properties: [.name: "baska", .value: "1", .domain: "example.com", .path: "/"]))
        await source.setCookie(session)
        await source.setCookie(other)
        #expect(await source.allCookies().count == 2)
        await vault.saveCookies(from: source)

        let targetData = WKWebsiteDataStore.nonPersistent()
        let target = targetData.httpCookieStore
        await vault.restoreCookies(into: target)
        let restored = await target.allCookies()
        #expect(restored.map(\.name) == ["oturum"])
        #expect(restored.first?.isSecure == true)

        withExtendedLifetime((sourceData, targetData)) {}

        vault.clear()
        #expect(vault.credentials == nil)
    }

    @Test func cacheReturnsTheLastGoodPage() async throws {
        let cache = PageCache(directory: .temporaryDirectory.appending(path: UUID().uuidString, directoryHint: .isDirectory))
        defer { cache.clear() }
        let store = PageStore(source: SampleNinova(), cache: cache)
        #expect(store.cached(.courses) == nil)
        let loaded = try await store.load(.courses).value
        #expect(store.cached(.courses)?.value == loaded)
        cache.clear()
        #expect(store.cached(.courses) == nil)
    }
}
