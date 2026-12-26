import Foundation

enum Meal: String, CaseIterable, Identifiable, Sendable {
    case lunch = "ogle"
    case dinner = "aksam"

    var id: Self { self }

    var title: String {
        switch self {
        case .lunch: "Öğle"
        case .dinner: "Akşam"
        }
    }
}

/// One meal of one day in İTÜ's dining halls.
struct DailyMenu: Equatable, Sendable {
    let dishes: [Dish]
    /// "Seçmeli 4. Çeşit": the diner picks one of these.
    let choices: [Dish]
    let isHoliday: Bool

    var isEmpty: Bool { dishes.isEmpty && choices.isEmpty && !isHoliday }
}

struct Dish: Hashable, Identifiable, Sendable {
    let id: Int
    let name: String
    let calories: Double?
    let allergens: [String]
}

/// Decodes the portal's `GetFoodMenu2` response.
extension DailyMenu: Decodable {
    private struct Response: Decodable {
        struct Content: Decodable {
            let FoodList: [Food]?
            let StatusCode: Int
        }
        struct Food: Decodable {
            let ObjectId: Int
            let FoodName: String
            let FoodType: String?
            /// Calories in spite of the name, with a decimal comma.
            let TotalWeight: String?
            let FoodSideEffectInformationList: [Allergen]?
        }
        struct Allergen: Decodable {
            let ObjectId: Int
            let SideEffectName: String
        }
        let d: Content
    }

    private static let choiceType = "Tatlı-Salata-Meyve-İçecek Çeşitleri"

    init(from decoder: any Decoder) throws {
        let content = try Response(from: decoder).d
        // The portal's own page treats 1 as a holiday and anything above as a failure.
        guard (0...1).contains(content.StatusCode) else { throw NinovaError.menuUnavailable }
        isHoliday = content.StatusCode == 1
        let foods = isHoliday ? [] : content.FoodList ?? []
        dishes = foods.filter { $0.FoodType != Self.choiceType }.map(Self.dish)
        choices = foods.filter { $0.FoodType == Self.choiceType }.map(Self.dish)
    }

    private static func dish(_ food: Response.Food) -> Dish {
        var seen = Set<Int>() // The portal repeats an allergen once per ingredient.
        let allergens = (food.FoodSideEffectInformationList ?? []).filter { seen.insert($0.ObjectId).inserted }
        return Dish(
            id: food.ObjectId,
            name: food.FoodName.tidied,
            calories: food.TotalWeight.flatMap { Double($0.replacing(",", with: ".")) },
            allergens: allergens.map { shortAllergen($0.SideEffectName.tidied) })
    }

    /// "Süt ve süt ürünleri (laktoz dahil)" -> "Süt (laktoz dahil)".
    /// Shortened only when the second half repeats the first, so no allergen can get lost.
    private static func shortAllergen(_ name: String) -> String {
        guard let match = name.wholeMatch(of: /(.+?) ve (.+?) ürünleri( \(.+\))?/),
              match.2 == "bunların" || match.2.lowercased() == match.1.lowercased() else { return name }
        return String(match.1) + (match.3.map(String.init) ?? "")
    }
}

/// The day and meal on screen. Until the user picks something it follows the clock,
/// and a pick is dropped the next day so the tab always opens on the current menu.
struct MenuSelection: Equatable {
    /// User defaults key of the vegetarian/vegan switch.
    static let veganKey = "veganMenu"

    private var pickedDay: Date?
    private var pickedMeal: Meal?
    private var pickedAt = Date.distantPast

    static let calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = Locale(identifier: "tr_TR")
        calendar.timeZone = TimeZone(identifier: "Europe/Istanbul") ?? .gmt
        return calendar
    }()

    func day(at now: Date) -> Date {
        Self.calendar.startOfDay(for: isCurrent(at: now) ? pickedDay ?? now : now)
    }

    /// Switches to dinner at 14:00, as the portal does.
    func meal(at now: Date) -> Meal {
        if isCurrent(at: now), let pickedMeal { return pickedMeal }
        return Self.calendar.component(.hour, from: now) < 14 ? .lunch : .dinner
    }

    mutating func pick(day: Date, at now: Date) {
        keepOnlyCurrentPicks(at: now)
        pickedDay = Self.calendar.isDate(day, inSameDayAs: now) ? nil : day
    }

    mutating func pick(meal: Meal, at now: Date) {
        keepOnlyCurrentPicks(at: now)
        pickedMeal = meal
    }

    mutating func move(byDays days: Int, at now: Date) {
        guard let day = Self.calendar.date(byAdding: .day, value: days, to: day(at: now)) else { return }
        pick(day: day, at: now)
    }

    private func isCurrent(at now: Date) -> Bool {
        Self.calendar.isDate(pickedAt, inSameDayAs: now)
    }

    private mutating func keepOnlyCurrentPicks(at now: Date) {
        if !isCurrent(at: now) { pickedDay = nil; pickedMeal = nil }
        pickedAt = now
    }
}
