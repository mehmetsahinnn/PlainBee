import SwiftUI

/// "What will my GPA be if…": expected grades for this term, future courses and one repeated course.
struct GradePlannerView: View {
    @Environment(AppModel.self) private var app
    @State private var resource = Resource<Graduation>()

    var body: some View {
        @Bindable var app = app
        List {
            if let snapshot = resource.snapshot {
                if let error = resource.error { StaleNotice(error: error, date: snapshot.date) }
                if !snapshot.value.isConsistent {
                    Label(
                        "Derslerinden hesaplanan ortalama OBS'tekiyle aynı değil. Sonuçlar yaklaşıktır.",
                        systemImage: "exclamationmark.triangle")
                }
                PlanSections(graduation: snapshot.value, plan: $app.gradePlan)
            }
        }
        .overlay {
            if resource.value == nil { PagePlaceholder(error: resource.error, site: .obs, retry: load) }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            if let graduation = resource.value {
                ForecastBar(
                    forecast: GradeForecast(graduation, plan: app.gradePlan), gpa: graduation.gpa,
                    requiredGPA: graduation.requiredGPA, requiredCredits: graduation.requiredCredits)
            }
        }
        .navigationTitle("Ortalama hesapla")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            Button("Sıfırla") { app.gradePlan = GradePlan() }.disabled(app.gradePlan == GradePlan())
        }
        .refreshable { await load() }
        .task(id: app.reloadToken) { await load() }
    }

    private func load() async {
        await resource.load(.graduation, from: app)
    }
}

/// The result, always in view while grades are being changed below it.
private struct ForecastBar: View {
    let forecast: GradeForecast
    let gpa: Double
    let requiredGPA: Double
    let requiredCredits: Double

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline) {
                Text(two(forecast.gpa ?? gpa))
                    .font(.largeTitle.bold())
                    .foregroundStyle((forecast.gpa ?? gpa) >= requiredGPA ? AnyShapeStyle(.green) : AnyShapeStyle(.primary))
                    .contentTransition(.numericText())
                Text("şu an \(two(gpa))").foregroundStyle(.secondary)
                Spacer()
                Text("\(forecast.earnedCredits.formatted()) / \(requiredCredits.formatted()) kredi").foregroundStyle(.secondary)
            }
            .monospacedDigit()
            Text(message).font(.subheadline)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal)
        .padding(.bottom, 12)
        .background(.bar)
        .animation(.default, value: forecast)
        .accessibilityElement(children: .combine)
    }

    private var message: String {
        let goal = two(requiredGPA), open = forecast.openCredits.formatted()
        return switch forecast.outlook {
        case .reached: "Bu notlarla mezuniyet için gereken \(goal) tutuyor."
        case .missed(let gap): "Bu notlarla \(goal) tutmuyor, \(max(gap, 0.01).formatted(.number.precision(.fractionLength(2)))) eksik kalıyor."
        case .passingIsEnough: "Kalan \(open) kredide derslerden geçmen \(goal) için yeterli."
        case .needs(let average, let grade): "\(goal) için kalan \(open) kredide ortalama en az \(two(average)) gerekiyor. Hepsinden \(grade.rawValue) alırsan yeter."
        case .unreachable(let best): "Kalan \(open) kredi \(goal) için yetmiyor, en fazla \(two(best)) olur. Ders tekrarı veya daha yüksek not gerekir."
        }
    }

    private func two(_ value: Double) -> String { value.formatted(.number.precision(.fractionLength(2))) }
}

private struct PlanSections: View {
    let graduation: Graduation
    @Binding var plan: GradePlan

    var body: some View {
        if !graduation.enrolled.isEmpty {
            Section("Bu dönem") {
                ForEach(graduation.enrolled) { course in
                    GradePicker(name: course.name, code: course.code, grade: $plan.enrolled[course.code])
                }
            }
        }
        FutureCoursesSection(graduation: graduation, plan: $plan)
        RetakeSection(completed: graduation.completed.filter { $0.grade != nil && $0.credits > 0 }, plan: $plan)
    }
}

private struct FutureCoursesSection: View {
    let graduation: Graduation
    @Binding var plan: GradePlan

    var body: some View {
        let courses = plan.futureCourses(for: graduation)
        let planned = Set(courses.compactMap(\.code).map(CourseOption.baseCode))
        Section {
            ForEach(courses) { course in
                GradePicker(name: course.name, code: course.code, grade: grade(of: course.id))
            }
            .onDelete { offsets in
                let removed = Set(offsets.map { courses[$0].id })
                plan.future.removeAll { removed.contains($0.id) }
            }
            Menu("Ders ekle", systemImage: "plus") {
                Button("Henüz belli değil") { plan.future.append(.init(code: nil, name: "Seçmeli ders")) }
                Section("Kalan gruplardan") {
                    ForEach(graduation.openOptions.filter { !planned.contains($0.baseCode) }) { option in
                        Button("\(option.code) \(option.name)") { plan.future.append(.init(code: option.code, name: option.name)) }
                    }
                }
            }
        } header: {
            Text("Gelecekte alacakların")
        } footer: {
            Text(courses.isEmpty ? "Her ders 3 kredi sayılır." : "Her ders 3 kredi sayılır. Silmek için sola kaydır.")
        }
    }

    private func grade(of id: GradePlan.Course.ID) -> Binding<LetterGrade?> {
        Binding {
            plan.future.first { $0.id == id }?.grade
        } set: { grade in
            if let index = plan.future.firstIndex(where: { $0.id == id }) { plan.future[index].grade = grade }
        }
    }
}

private struct RetakeSection: View {
    let completed: [CompletedCourse]
    @Binding var plan: GradePlan

    var body: some View {
        let retaken = completed.first { $0.id == plan.retakenID }
        Section {
            Picker("Ders", selection: retakenID) {
                Text("Yok").tag(CompletedCourse.ID?.none)
                ForEach(completed) { Text("\($0.name) (\($0.letter))").tag(CompletedCourse.ID?.some($0.id)) }
            }
            if let retaken {
                GradePicker(name: retaken.name, code: "\(retaken.code), eski not \(retaken.letter)", grade: $plan.retakenGrade)
            }
        } header: {
            Text("Ders tekrarı (1 hak)")
        } footer: {
            Text("Yeni not eskisinin yerine geçer, daha düşük olsa bile.")
        }
    }

    /// A grade expected for one course says nothing about another.
    private var retakenID: Binding<CompletedCourse.ID?> {
        Binding { completed.contains { $0.id == plan.retakenID } ? plan.retakenID : nil } set: { id in
            plan.retakenID = id
            plan.retakenGrade = nil
        }
    }
}

private struct GradePicker: View {
    let name: String
    let code: String?
    @Binding var grade: LetterGrade?

    var body: some View {
        Picker(selection: $grade) {
            Text("Not seç").tag(LetterGrade?.none)
            ForEach(LetterGrade.expectable) { Text($0.rawValue).tag(LetterGrade?.some($0)) }
        } label: {
            Text(name)
            if let code { Text(code) }
        }
    }
}
