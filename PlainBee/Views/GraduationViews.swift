import SwiftUI

/// OBS's "Mezuniyetime Ne Kaldı?" page: what is done and which courses are left.
struct GraduationView: View {
    var body: some View {
        PageList(.graduation) { graduation in
            Section {
                ProgressRow(title: "Ortalama", value: graduation.gpa, goal: graduation.requiredGPA, digits: 2)
                ProgressRow(title: "Kredi", value: graduation.earnedCredits, goal: graduation.requiredCredits)
                ProgressRow(title: "İngilizce kredi", value: graduation.earnedEnglishCredits, goal: graduation.requiredEnglishCredits)
                ProgressRow(title: "Ders, seminer ve tez", value: Double(graduation.finishedCourses), goal: Double(graduation.requiredCourses))
                NavigationLink(value: Route.gradePlanner) { Label("Ortalama hesapla", systemImage: "plusminus.circle") }
            }
            let current = graduation.remaining.filter { $0.current != nil }
            if !current.isEmpty {
                Section("Bu dönem aldıkların") {
                    ForEach(current) { CurrentCourseRow(requirement: $0) }
                }
            }
            let open = graduation.remaining.filter { $0.current == nil }
            Section(current.isEmpty ? "Kalanlar" : "Daha alman gerekenler") {
                if open.isEmpty {
                    Label("Başka ders kalmadı", systemImage: "checkmark.circle").foregroundStyle(.secondary)
                }
                ForEach(open) { requirement in
                    if requirement.options.isEmpty {
                        RequirementRow(requirement: requirement)
                    } else {
                        NavigationLink(value: Route.requirement(requirement)) { RequirementRow(requirement: requirement) }
                    }
                }
            }
            Section("Tamamlanan dersler") {
                ForEach(graduation.completed) { CompletedCourseRow(course: $0) }
            }
        }
        .navigationTitle("Mezuniyet")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct ProgressRow: View {
    let title: LocalizedStringKey
    let value: Double
    let goal: Double
    var digits = 0

    private var isReached: Bool { value >= goal }

    var body: some View {
        LabeledContent {
            HStack(spacing: 6) {
                Text("\(value.formatted(format)) / \(goal.formatted(format))").monospacedDigit()
                Image(systemName: isReached ? "checkmark.circle.fill" : "circle.dotted")
                    .foregroundStyle(isReached ? AnyShapeStyle(.green) : AnyShapeStyle(.secondary))
                    .accessibilityLabel(isReached ? "Tamam" : "Eksik")
            }
        } label: {
            Text(title)
        }
    }

    private var format: FloatingPointFormatStyle<Double> { .number.precision(.fractionLength(digits...max(digits, 1))) }
}

/// A course being taken and the requirement it fills.
private struct CurrentCourseRow: View {
    let requirement: Requirement

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            if let course = requirement.current {
                Text(course.name).font(.headline)
                Text(course.code).font(.subheadline).foregroundStyle(.tint)
            }
            Text("\(requirement.title) yerine sayılır").font(.caption).foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .combine)
    }
}

private struct RequirementRow: View {
    let requirement: Requirement

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(requirement.title).font(.headline)
            detail.font(.caption).foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .combine)
    }

    private var detail: Text {
        if !requirement.isGroup { return Text(requirement.codes, format: .list(type: .or)) }
        if requirement.options.isEmpty { return Text("Serbest seçmeli, OBS ders listesi vermiyor") }
        return Text("\(requirement.options.count) dersten biri")
    }
}

private struct CompletedCourseRow: View {
    let course: CompletedCourse

    var body: some View {
        LabeledContent {
            Text(course.letter).font(.title3.bold()).foregroundStyle(.primary)
        } label: {
            Text(course.name).font(.headline)
            Text([course.code, course.termName, "\(course.credits.formatted()) kredi"].compactMap(\.self).joined(separator: " · "))
        }
    }
}

/// The courses that can fill one requirement.
struct RequirementView: View {
    let requirement: Requirement

    var body: some View {
        List {
            Section {
                ForEach(requirement.options) { option in
                    VStack(alignment: .leading, spacing: 4) {
                        Text(option.name).font(.headline)
                        Text(option.code).font(.subheadline).foregroundStyle(.secondary)
                    }
                    .accessibilityElement(children: .combine)
                }
            } footer: {
                Text("Geçtiğin ve bu dönem aldığın dersler listede yok. Dersin açılıp açılmadığı ders programından görülür.")
            }
        }
        .navigationTitle(requirement.title)
        .navigationBarTitleDisplayMode(.inline)
    }
}
