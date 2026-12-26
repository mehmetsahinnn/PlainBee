import SwiftUI

/// The courses, the way to the degree, the final exams, and the open assignments of all courses.
struct CoursesView: View {
    @Environment(AppModel.self) private var app
    @State private var courses = Resource<[Course]>()
    @State private var assignments = Resource<[Assignment]>()
    @State private var exams = Resource<ExamCalendar>()

    var body: some View {
        List {
            if let error = courses.error ?? assignments.error, let date = courses.snapshot?.date ?? assignments.snapshot?.date {
                StaleNotice(error: error, date: date)
            }
            if courses.value == nil, assignments.value == nil {
                PagePlaceholder(error: courses.error ?? assignments.error, retry: load)
                    .frame(maxWidth: .infinity)
                    .listRowBackground(Color.clear)
            }
            if let items = courses.value {
                Section {
                    if items.isEmpty { Label("Ders yok", systemImage: "books.vertical").foregroundStyle(.secondary) }
                    ForEach(items) { course in
                        NavigationLink(value: Route.course(course)) { CourseRow(course: course) }
                    }
                }
            }
            Section {
                NavigationLink(value: Route.graduation) { Label("Mezuniyetime ne kaldı?", systemImage: "graduationcap") }
                NavigationLink(value: Route.gradePlanner) { Label("Ortalama hesapla", systemImage: "plusminus.circle") }
            }
            ExamSection(resource: exams)
            if let items = assignments.value {
                Section {
                    if items.isEmpty { Label("Ödev yok", systemImage: "checkmark.circle").foregroundStyle(.secondary) }
                    ForEach(items) { AssignmentRow(assignment: $0) }
                } header: {
                    Text("Ödevler")
                } footer: {
                    Text("Süresi geçmiş ödevler ders sayfalarında.")
                }
            }
        }
        .navigationTitle("Dersler")
        .refreshable { await load() }
        .task(id: app.reloadToken) { await load() }
    }

    private func load() async {
        async let first: Void = courses.load(.courses, from: app)
        async let second: Void = assignments.load(.assignments, from: app)
        // The exams come from OBS. Its login is offered in their section instead of covering this screen.
        async let third: Void = exams.load(.exams, from: app, asksForLogin: false)
        _ = await (first, second, third)
    }
}

struct CourseRow: View {
    let course: Course

    @Environment(AppModel.self) private var app
    @State private var info = Resource<CourseInfo>()

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(course.code).font(.headline)
            if let name = info.value?.name { Text(name).font(.subheadline) }
            Text(course.className).font(.caption).foregroundStyle(.secondary)
        }
        .task { await info.loadOnce(.info(of: course), from: app) }
    }
}

struct CourseView: View {
    let course: Course

    private struct WebDestination: Identifiable {
        let path: String
        let title: String
        var id: String { path }
    }
    @State private var web: WebDestination?

    var body: some View {
        List {
            Section {
                NavigationLink(value: Route.courseAnnouncements(course)) { Label("Duyurular", systemImage: "megaphone") }
                NavigationLink(value: Route.courseAssignments(course)) { Label("Ödevler", systemImage: "checklist") }
                NavigationLink(value: Route.grades(course)) { Label("Notlar", systemImage: "chart.bar") }
                NavigationLink(value: Route.attendance(course)) { Label("Yoklama", systemImage: "person.badge.clock") }
            }
            Section("Dosyalar") {
                NavigationLink(value: Route.files(path: course.path + "/SinifDosyalari", title: "Sınıf dosyaları")) {
                    Label("Sınıf dosyaları", systemImage: "folder")
                }
                NavigationLink(value: Route.files(path: course.path + "/DersDosyalari", title: "Ders dosyaları")) {
                    Label("Ders dosyaları", systemImage: "folder.badge.person.crop")
                }
            }
            Section {
                NavigationLink(value: Route.info(course)) { Label("Ders bilgileri", systemImage: "info.circle") }
            }
            Section("Ninova sayfasında aç") {
                Button("Mesaj panosu", systemImage: "bubble.left.and.bubble.right") {
                    web = WebDestination(path: course.path + "/MesajPanosu", title: "Mesaj panosu")
                }
                Button("Uzaktan eğitim", systemImage: "video") {
                    web = WebDestination(path: course.path + "/UzaktanEgitim", title: "Uzaktan eğitim")
                }
            }
        }
        .navigationTitle(course.code)
        .sheet(item: $web) { NinovaWebSheet(path: $0.path, title: $0.title) }
    }
}

struct GradesView: View {
    let course: Course

    var body: some View {
        PageList(.grades(of: course), emptyTitle: "Not yok", emptyIcon: "chart.bar", isEmpty: \.items.isEmpty) { book in
            ForEach(book.items) { grade in
                Section {
                    LabeledContent {
                        Text(grade.value ?? "–").font(.title2.bold()).monospacedDigit().foregroundStyle(.primary)
                    } label: {
                        Text(grade.name).font(.headline)
                    }
                    if let note = grade.note { Text(note).font(.subheadline).foregroundStyle(.secondary) }
                    ForEach(grade.stats, id: \.self) { stat in
                        LabeledContent(stat.label, value: stat.value).font(.subheadline)
                    }
                }
            }
            if let average = book.average {
                Section { LabeledContent(average.label, value: average.value).bold() }
            }
        }
        .navigationTitle("Notlar")
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct AttendanceView: View {
    let course: Course

    var body: some View {
        PageList(.attendance(of: course), emptyTitle: "Yoklama bilgisi yok", emptyIcon: "person.badge.clock", isEmpty: \.isEmpty) { sections in
            LabeledSections(sections: sections)
            Section {} footer: { Text("Değerler Ninova'da göründüğü gibidir. Hangi yoklamanın geçerli olduğunu dersin hocası belirler.") }
        }
        .navigationTitle("Yoklama")
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct CourseInfoView: View {
    let course: Course

    var body: some View {
        PageList(.info(of: course), emptyTitle: "Bilgi yok", emptyIcon: "info.circle", isEmpty: \.sections.isEmpty) { info in
            LabeledSections(sections: info.sections)
        }
        .navigationTitle("Ders bilgileri")
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct LabeledSections: View {
    let sections: [LabeledSection]

    var body: some View {
        ForEach(sections, id: \.self) { section in
            Section(section.title) {
                ForEach(section.items, id: \.self) { item in
                    if item.value.count > 40 {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(item.label).font(.subheadline.bold())
                            Text(item.value).foregroundStyle(.secondary)
                        }
                    } else {
                        LabeledContent(item.label, value: item.value)
                    }
                }
            }
        }
    }
}
