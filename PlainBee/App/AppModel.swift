import Foundation
import Observation
import WebKit

@MainActor
@Observable
final class AppModel {
    enum Phase { case welcome, live, sample }

    private(set) var phase: Phase
    private(set) var store: PageStore?
    /// Changes whenever visible pages should fetch again.
    private(set) var reloadToken = 0
    private(set) var hasSavedCredentials: Bool
    /// The site whose login is on screen.
    var loginSite: Site?
    /// The user asked for automatic login but the password could not be read from the form.
    var isAutoLoginFailurePresented = false
    /// Expected grades of the GPA calculator. Kept between launches, except in sample mode.
    var gradePlan = GradePlan() {
        didSet { if phase == .live { defaults.set(try? JSONEncoder().encode(gradePlan), forKey: Self.gradePlanKey) } }
    }

    @ObservationIgnored private let vault = SessionVault()
    @ObservationIgnored private let defaults = UserDefaults.standard
    @ObservationIgnored private var lastReload = Date.now
    @ObservationIgnored private(set) var live: [LiveSite] = []
    @ObservationIgnored private var prefetching: Task<Void, Never>?

    private static let signedInKey = "signedIn"
    private static let gradePlanKey = "gradePlan"

    init() {
        let signedIn = defaults.bool(forKey: Self.signedInKey)
        // Keychain items outlive the app, so a fresh install starts clean.
        if !signedIn { vault.clear() }
        phase = signedIn ? .live : .welcome
        hasSavedCredentials = signedIn && vault.credentials != nil
        if signedIn {
            startLive()
            prefetch()
        } else if ProcessInfo.processInfo.arguments.contains("-ornekVeri") {
            startSample()
        }
    }

    func requestLogin(to site: Site = .ninova) {
        hasSavedCredentials = vault.credentials != nil
        loginSite = site
    }

    /// `typed` is nil when the shared İTÜ session opened the site without asking; a saved password then stays.
    func loginFinished(on site: Site, typed: Credentials?, remembers: Bool) {
        vault.credentials = remembers ? typed ?? vault.credentials : nil
        hasSavedCredentials = vault.credentials != nil
        isAutoLoginFailurePresented = remembers && !hasSavedCredentials
        defaults.set(true, forKey: Self.signedInKey)
        loginSite = nil
        if live.isEmpty { startLive() }
        live.forEach { $0.loginCompleted(on: site) }
        phase = .live
        reload()
    }

    func forgetCredentials() {
        vault.credentials = nil
        hasSavedCredentials = false
    }

    func startSample() {
        store = PageStore(source: SampleNinova(), cache: nil)
        phase = .sample
    }

    func reload() {
        lastReload = .now
        reloadToken += 1
        prefetch()
    }

    /// Caches a week of menus, the exams and the graduation status in the background, so their screens open at once.
    /// Failures stay silent: the screens load and report for themselves.
    private func prefetch() {
        prefetching?.cancel()
        guard phase == .live, let store, let ninova = live.first else { return }
        let vegan = defaults.bool(forKey: MenuSelection.veganKey)
        prefetching = Task {
            // The other sites sign in through the session Ninova opens, and stay out of the way while the user logs in.
            guard (try? await ninova.openSession()) != nil, !Task.isCancelled else { return }
            try? await store.cacheWeekOfMenus(vegan: vegan, from: .now)
            guard !Task.isCancelled else { return }
            try? await store.cache(.exams, unlessFetchedOn: .now)
            try? await store.cache(.graduation, unlessFetchedOn: .now)
        }
    }

    /// Opening the app shows current data, but a quick app switch does not refetch everything.
    func becameActive() {
        if phase == .live, Date.now.timeIntervalSince(lastReload) > 60 { reload() }
    }

    func enteredBackground() async {
        for site in live { await site.saveSession() }
    }

    /// Removes the session, credentials, cached pages and downloads from this device.
    func signOut() async {
        prefetching?.cancel()
        store?.close()
        phase = .welcome
        gradePlan = GradePlan()
        store = nil
        live = []
        defaults.set(false, forKey: Self.signedInKey)
        defaults.removeObject(forKey: Self.gradePlanKey)
        vault.clear()
        hasSavedCredentials = false
        PageCache.standard.clear()
        FileDownload.clear()
        await WKWebsiteDataStore.default().removeData(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes(), modifiedSince: .distantPast)
    }

    private func startLive() {
        let ninova = LiveSite(.ninova, vault: vault)
        let portal = LiveSite(.portal, vault: vault, after: [ninova])
        let obs = LiveSite(.obs, vault: vault, after: [ninova, portal])
        live = [ninova, portal, obs]
        store = PageStore(source: ninova, others: [.portal: portal, .obs: OBSSource(obs)], cache: .standard)
        gradePlan = defaults.data(forKey: Self.gradePlanKey).flatMap { try? JSONDecoder().decode(GradePlan.self, from: $0) } ?? GradePlan()
    }
}
