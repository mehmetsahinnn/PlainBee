import Foundation
import Testing
@testable import PlainBee

@MainActor
struct MenuTests {
    private func date(_ iso: String) throws -> Date { try Date(iso, strategy: .iso8601) }

    private func menu(_ json: String) throws -> DailyMenu {
        try PageStore.decode(DailyMenu.self, from: Data(json.utf8))
    }

    @Test func requestMatchesThePortal() throws {
        // 22:30 UTC is already the next day in Istanbul.
        let day = try date("2026-12-24T22:30:00Z")
        let page = Page.menu(.dinner, vegan: false, on: day)
        #expect(page.site.url(for: page.path).absoluteString == "https://portal.itu.edu.tr/apps/default/service/service.aspx/GetFoodMenu2?notIncludeKey=%27vejeteryan%27&ogunKey=%27itu-aksam-yemegi-genel%27&date=%2725.12.2026%27")
        #expect(Page.menu(.lunch, vegan: true, on: day).path.hasSuffix("?notIncludeKey=%27ana-yemek%27&ogunKey=%27itu-ogle-yemegi-vegan%27&date=%2725.12.2026%27"))
    }

    @Test func dishesChoicesCaloriesAndAllergens() async throws {
        let now = try date("2026-12-24T09:00:00Z")
        let store = PageStore(source: SampleNinova(now: now), cache: nil)
        let dinner = try await store.load(.menu(.dinner, vegan: false, on: now)).value
        #expect(dinner.dishes.map(\.name) == ["Örnek Domates Çorbası", "Örnek Köfte", "Peynirli Erişte"])
        #expect(dinner.choices.map(\.name) == ["Mevsim Salatası", "Limonata"])
        #expect(dinner.dishes[1].calories == 433.49)
        #expect(dinner.dishes[1].allergens == ["Yumurta", "Gluten içeren tahıllar", "Süt (laktoz dahil)"])

        // A side dish listed after the choices is still part of the meal, and stray spaces are gone.
        let lunch = try await store.load(.menu(.lunch, vegan: false, on: now)).value
        #expect(lunch.dishes.map(\.name) == ["Örnek Sebze Çorbası", "Fırında Örnek Tavuk", "Sade Pilav", "Garnitür Havuç"])

        let vegan = try await store.load(.menu(.lunch, vegan: true, on: now)).value
        #expect(vegan.dishes[1].name == "Zeytinyağlı Örnek Fasulye")
    }

    @Test func daysWithoutAMenu() async throws {
        let now = try date("2026-12-24T09:00:00Z")
        let store = PageStore(source: SampleNinova(now: now), cache: nil)
        let later = try await store.load(.menu(.lunch, vegan: false, on: now.addingTimeInterval(30 * 86_400))).value
        #expect(later.isEmpty)

        let holiday = try menu(#"{"d":{"FoodList":null,"StatusCode":1}}"#)
        #expect(holiday.isHoliday && !holiday.isEmpty)
        #expect(throws: NinovaError.menuUnavailable) { try menu(#"{"d":{"FoodList":null,"StatusCode":2}}"#) }
    }

    @Test func incompleteDishesAndUnknownAllergenNamesAreKept() throws {
        let menu = try menu(#"""
            {"d":{"StatusCode":0,"FoodList":[{"ObjectId":1,"FoodName":"Örnek","FoodType":null,"TotalWeight":"","FoodSideEffectInformationList":
            [{"ObjectId":12,"SideEffectName":"Kükürt dioksit ve sülfitler"}]},{"ObjectId":2,"FoodName":"Örnek 2","FoodType":null,"TotalWeight":null,"FoodSideEffectInformationList":null}]}}
            """#)
        #expect(menu.dishes.map(\.calories) == [nil, nil])
        #expect(menu.dishes.map(\.allergens) == [["Kükürt dioksit ve sülfitler"], []])
    }

    @Test func menusAreCachedPerDayAndMeal() async throws {
        let now = try date("2026-12-24T09:00:00Z")
        let cache = PageCache(directory: .temporaryDirectory.appending(path: UUID().uuidString, directoryHint: .isDirectory))
        defer { cache.clear() }
        let store = PageStore(source: SampleNinova(now: now), cache: cache)
        let dinner = Page.menu(.dinner, vegan: false, on: now)
        let loaded = try await store.load(dinner).value
        #expect(store.cached(dinner)?.value == loaded)
        #expect(store.cached(.menu(.lunch, vegan: false, on: now)) == nil)
        #expect(store.cached(.menu(.dinner, vegan: false, on: now.addingTimeInterval(86_400))) == nil)
    }

    /// Counts requests and can fail or stall like a real connection.
    private final class CountingSource: NinovaSource {
        let sample = SampleNinova()
        var requests: [String] = []
        var failure: NinovaError?
        var delay = Duration.zero

        func text(for path: String) async throws -> String {
            requests.append(path)
            if let failure { throw failure }
            // Like a web view script, this does not stop when the caller is cancelled.
            let pause = Task { [delay] in try? await Task.sleep(for: delay) }
            await pause.value
            return try await sample.text(for: path)
        }
        func download(_ path: String) async throws -> URL { throw NinovaError.offline }
    }

    private func temporaryCache() -> PageCache {
        PageCache(directory: .temporaryDirectory.appending(path: UUID().uuidString, directoryHint: .isDirectory))
    }

    @Test func aWeekIsCachedOncePerDay() async throws {
        let cache = temporaryCache(), source = CountingSource(), now = Date.now
        defer { cache.clear() }
        let store = PageStore(source: source, cache: cache)
        try await store.cacheWeekOfMenus(vegan: false, from: now)
        #expect(source.requests.count == 14)
        #expect(Set(source.requests).count == 14)
        for offset in 0..<7 {
            let day = try #require(MenuSelection.calendar.date(byAdding: .day, value: offset, to: now))
            for meal in Meal.allCases { #expect(store.cached(.menu(meal, vegan: false, on: day)) != nil) }
        }

        try await store.cacheWeekOfMenus(vegan: false, from: now)
        #expect(source.requests.count == 14)

        // The next day everything is fetched again, because menus can change.
        try await store.cacheWeekOfMenus(vegan: false, from: now.addingTimeInterval(86_400))
        #expect(source.requests.count == 28)
    }

    @Test func leavingAScreenStillCachesWhatArrived() async throws {
        let cache = temporaryCache(), source = CountingSource()
        defer { cache.clear() }
        source.delay = .milliseconds(200)
        let store = PageStore(source: source, cache: cache)
        let page = Page.menu(.lunch, vegan: false, on: .now)
        let work = Task { try await store.load(page) }
        while source.requests.isEmpty { try await Task.sleep(for: .milliseconds(5)) }
        work.cancel()
        _ = await work.result
        #expect(store.cached(page) != nil)
    }

    @Test(arguments: [
        ("Süt ve süt ürünleri (laktoz dahil)", "Süt (laktoz dahil)"),
        ("Gluten içeren tahıllar ve bunların ürünleri", "Gluten içeren tahıllar"),
        ("Kereviz  ve kereviz ürünleri", "Kereviz"),
        ("Susam ve hardal ürünleri", "Susam ve hardal ürünleri"),
        ("Susam ve hardal ve hardal ürünleri", "Susam ve hardal ve hardal ürünleri"),
    ])
    func allergensAreShortenedOnlyWithoutLoss(name: String, expected: String) throws {
        let menu = try menu(#"{"d":{"StatusCode":0,"FoodList":[{"ObjectId":1,"FoodName":"Örnek","FoodSideEffectInformationList":[{"ObjectId":1,"SideEffectName":"\#(name)"}]}]}}"#)
        #expect(menu.dishes.first?.allergens == [expected])
    }

    @Test func cachingStopsWhenALoginIsNeeded() async throws {
        let cache = temporaryCache(), source = CountingSource()
        defer { cache.clear() }
        source.failure = .loginRequired
        let store = PageStore(source: source, cache: cache)
        await #expect(throws: NinovaError.loginRequired) { try await store.cacheWeekOfMenus(vegan: false, from: .now) }
        #expect(source.requests.count <= 2)
    }

    @Test func nothingIsCachedAfterSigningOut() async throws {
        let cache = temporaryCache(), source = CountingSource()
        defer { cache.clear() }
        source.delay = .milliseconds(300)
        let store = PageStore(source: source, cache: cache)
        let work = Task { try await store.cacheWeekOfMenus(vegan: false, from: .now) }
        while source.requests.count < 2 { try await Task.sleep(for: .milliseconds(5)) }
        work.cancel()
        store.close()
        await #expect(throws: CancellationError.self) { try await work.value }
        #expect(source.requests.count == 2)
        #expect(store.cached(.menu(.lunch, vegan: false, on: .now)) == nil)
        #expect(store.cached(.menu(.dinner, vegan: false, on: .now)) == nil)
    }

    @Test func selectionFollowsTheClockUntilPicked() throws {
        let morning = try date("2026-12-24T09:00:00Z"), evening = try date("2026-12-24T15:00:00Z"), nextDay = try date("2026-12-25T07:00:00Z")
        let today = try date("2026-12-23T21:00:00Z")
        var selection = MenuSelection()
        #expect(selection.day(at: morning) == today)
        #expect(selection.meal(at: morning) == .lunch)
        #expect(selection.meal(at: evening) == .dinner)

        selection.pick(meal: .dinner, at: morning)
        selection.move(byDays: 2, at: morning)
        #expect(selection.day(at: evening) == today.addingTimeInterval(2 * 86_400))
        #expect(selection.meal(at: morning) == .dinner)

        // Yesterday's picks do not hide today's menu.
        #expect(selection.day(at: nextDay) == today.addingTimeInterval(86_400))
        #expect(selection.meal(at: nextDay) == .lunch)
    }

    @Test func portalSessionEnd() {
        func isSignedIn(_ address: String) -> Bool { Site.portal.isSignedIn(at: URL(string: address)) }
        #expect(isSignedIn("https://portal.itu.edu.tr/apps/default/"))
        #expect(isSignedIn("https://portal.itu.edu.tr/apps/default/service/service.aspx/GetFoodMenu2?date=1"))
        #expect(!isSignedIn("https://portal.itu.edu.tr/public/error.aspx?type=401"))
        #expect(!isSignedIn("https://portal.itu.edu.tr/login.aspx?ReturnUrl=%2fapps%2fdefault%2f"))
        #expect(!isSignedIn("https://girisv3.itu.edu.tr/Login.aspx"))
        #expect(!isSignedIn("https://ninova.itu.edu.tr/apps/default/"))
    }
}
