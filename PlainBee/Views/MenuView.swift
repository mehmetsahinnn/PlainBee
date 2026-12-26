import SwiftUI

/// The dining hall menu of one meal, one day at a time.
struct MenuView: View {
    @Environment(AppModel.self) private var app
    @State private var selection = MenuSelection()
    @AppStorage(MenuSelection.veganKey) private var isVegan = false

    var body: some View {
        // Reading the token re-evaluates "today" when the app comes back to the foreground.
        let _ = app.reloadToken
        let now = Date.now
        let day = selection.day(at: now)
        let meal = selection.meal(at: now)
        let page = Page.menu(meal, vegan: isVegan, on: day)

        PageList(page, emptyTitle: "Menü bulunamadı", emptyIcon: "fork.knife", isEmpty: \.isEmpty) { menu in
            MenuRows(menu: menu, isVegan: isVegan)
        }
        .id(page)
        .contentMargins(.top, 16, for: .scrollContent)
        .safeAreaInset(edge: .top, spacing: 0) {
            VStack(spacing: 12) {
                DayPicker(day: day, move: { selection.move(byDays: $0, at: .now) }, pick: { selection.pick(day: $0, at: .now) })
                Picker("Öğün", selection: Binding(get: { meal }, set: { selection.pick(meal: $0, at: .now) })) {
                    ForEach(Meal.allCases) { Text($0.title).tag($0) }
                }
                .pickerStyle(.segmented)
            }
            .padding(.horizontal)
            .padding(.bottom, 12)
            .background(.bar)
        }
        .navigationTitle("Yemekhane")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if !MenuSelection.calendar.isDate(day, inSameDayAs: now) {
                ToolbarItem(placement: .topBarLeading) { Button("Bugün") { selection.pick(day: .now, at: .now) } }
            }
            ToolbarItem(placement: .topBarTrailing) {
                Toggle("Vejetaryen/vegan menüsü", systemImage: "leaf", isOn: $isVegan)
            }
        }
    }
}

private struct DayPicker: View {
    let day: Date
    let move: (Int) -> Void
    let pick: (Date) -> Void

    var body: some View {
        HStack {
            Button("Önceki gün", systemImage: "chevron.left") { move(-1) }
            Spacer()
            HStack(spacing: 8) {
                Text(day, format: Self.weekday).foregroundStyle(.secondary)
                DatePicker("Gün", selection: Binding(get: { day }, set: { pick($0) }), displayedComponents: .date)
                    .labelsHidden()
            }
            Spacer()
            Button("Sonraki gün", systemImage: "chevron.right") { move(1) }
        }
        .labelStyle(.iconOnly)
        .buttonStyle(.bordered)
        .environment(\.calendar, MenuSelection.calendar)
        .environment(\.timeZone, MenuSelection.calendar.timeZone)
        .environment(\.locale, Locale(identifier: "tr_TR"))
    }

    private static let weekday = Date.FormatStyle(
        locale: Locale(identifier: "tr_TR"), calendar: MenuSelection.calendar, timeZone: MenuSelection.calendar.timeZone
    ).weekday(.wide)
}

private struct MenuRows: View {
    let menu: DailyMenu
    let isVegan: Bool

    var body: some View {
        if menu.isHoliday {
            Text("Yemekhanelerde resmî tatil günlerinde yemek hizmeti verilmiyor.")
        } else {
            Section {
                ForEach(menu.dishes) { DishRow(dish: $0) }
                if isVegan { ForEach(menu.choices) { DishRow(dish: $0) } }
            } header: {
                if isVegan { Text("Vejetaryen/vegan menüsü") }
            }
            if !isVegan, !menu.choices.isEmpty {
                Section("Seçmeli 4. çeşit") {
                    ForEach(menu.choices) { DishRow(dish: $0) }
                }
            }
        }
    }
}

private struct DishRow: View {
    let dish: Dish

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .firstTextBaseline) {
                Text(dish.name)
                Spacer()
                if let calories = dish.calories {
                    Text("\(calories, format: .number.precision(.fractionLength(0))) kcal")
                        .font(.subheadline)
                        .monospacedDigit()
                        .foregroundStyle(.secondary)
                }
            }
            if !dish.allergens.isEmpty {
                Text("Alerjen: \(dish.allergens.joined(separator: ", "))")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .accessibilityElement(children: .combine)
    }
}
