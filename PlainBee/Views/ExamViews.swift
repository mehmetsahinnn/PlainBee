import SwiftUI

/// The final exams still ahead, as one section of the courses tab.
struct ExamSection: View {
    let resource: Resource<ExamCalendar>
    @Environment(AppModel.self) private var app

    var body: some View {
        Section {
            if let exams = resource.value?.upcoming(at: .now) {
                if exams.isEmpty { Label("Yaklaşan final yok", systemImage: "calendar").foregroundStyle(.secondary) }
                ForEach(exams) { ExamRow(exam: $0) }
            } else if let error = resource.error {
                if error == .loginRequired {
                    Button("Görmek için OBS'e giriş yap", systemImage: "person.crop.circle") { app.requestLogin(to: .obs) }
                } else {
                    Label(error.localizedDescription, systemImage: "exclamationmark.triangle").foregroundStyle(.secondary)
                }
            } else {
                ProgressView().frame(maxWidth: .infinity)
            }
        } header: {
            Text("Finaller")
        } footer: {
            if resource.error != nil, let date = resource.snapshot?.date {
                Text("Güncellenemedi, son veri: \(date, format: .ninova)")
            }
        }
    }
}

private struct ExamRow: View {
    let exam: Exam

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(exam.name).font(.headline)
            Text(exam.code).font(.subheadline).foregroundStyle(.tint)
            if let start = exam.start {
                Text(exam.end.map { "\(day(start)) · \(time(start))–\(time($0))" } ?? "\(day(start)) · \(time(start))")
                    .font(.subheadline)
            } else {
                Text("Tarih açıklanmadı").font(.subheadline).foregroundStyle(.secondary)
            }
            let details = [exam.start.flatMap(countdown), exam.place].compactMap(\.self)
            if !details.isEmpty {
                Text(details.joined(separator: " · ")).font(.caption).foregroundStyle(.secondary)
            }
        }
        .accessibilityElement(children: .combine)
    }

    /// Counted in calendar days; the system's relative style would round to weeks.
    private func countdown(to date: Date) -> String? {
        let calendar = MenuSelection.calendar
        let days = calendar.dateComponents([.day], from: calendar.startOfDay(for: .now), to: calendar.startOfDay(for: date)).day ?? 0
        return switch days {
        case ..<0: nil
        case 0: "Bugün"
        case 1: "Yarın"
        default: "\(days) gün sonra"
        }
    }

    private func day(_ date: Date) -> String { date.formatted(.dateTime.day().month(.wide).weekday(.wide)) }
    private func time(_ date: Date) -> String { date.formatted(.dateTime.hour().minute()) }
}
