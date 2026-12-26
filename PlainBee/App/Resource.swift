import Observation

/// Loading state of one page: shows the cached copy at once, then replaces it with the current one.
@MainActor
@Observable
final class Resource<Value: Decodable & Sendable> {
    private(set) var snapshot: Snapshot<Value>?
    private(set) var error: NinovaError?

    var value: Value? { snapshot?.value }

    /// `asksForLogin` is off where the page is only a side note on another screen.
    func load(_ page: Page<Value>, from app: AppModel, asksForLogin: Bool = true) async {
        guard let store = app.store else { return }
        if snapshot == nil { snapshot = store.cached(page) }
        do {
            snapshot = try await store.load(page)
            error = nil
        } catch is CancellationError {
            // The view went away.
        } catch {
            let error = NinovaError(error)
            self.error = error
            if asksForLogin, error == .loginRequired { app.requestLogin(to: page.site) }
        }
    }

    /// For data that rarely changes: fetches only when nothing is cached.
    func loadOnce(_ page: Page<Value>, from app: AppModel) async {
        if snapshot == nil { snapshot = app.store?.cached(page) }
        if snapshot == nil { await load(page, from: app) }
    }
}
