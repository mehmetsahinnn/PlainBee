import SwiftUI

struct HomeView: View {
    let showAnnouncements: () -> Void

    @Environment(AppModel.self) private var app
    @State private var assignments = Resource<[Assignment]>()
    @State private var announcements = Resource<[Announcement]>()

    var body: some View {
        List {
            if let error = assignments.error ?? announcements.error, let date = (assignments.snapshot?.date ?? announcements.snapshot?.date) {
                StaleNotice(error: error, date: date)
            }
            if let items = assignments.value {
                Section("Yaklaşan teslimler") {
                    if items.isEmpty {
                        Label("Yaklaşan teslim yok", systemImage: "checkmark.circle").foregroundStyle(.secondary)
                    }
                    ForEach(items) { AssignmentRow(assignment: $0) }
                }
            }
            if let items = announcements.value {
                Section {
                    ForEach(items.prefix(4)) { AnnouncementRow(announcement: $0) }
                    if items.count > 4 { Button("Tüm duyurular", action: showAnnouncements) }
                } header: {
                    Text("Son duyurular")
                }
            }
        }
        .overlay {
            if assignments.value == nil, announcements.value == nil {
                PagePlaceholder(error: assignments.error ?? announcements.error, retry: load)
            }
        }
        .navigationTitle("PlainBee")
        .toolbar {
            NavigationLink(value: Route.settings) { Label("Ayarlar", systemImage: "gearshape") }
        }
        .refreshable { await load() }
        .task(id: app.reloadToken) { await load() }
    }

    private func load() async {
        async let first: Void = assignments.load(.assignments, from: app)
        async let second: Void = announcements.load(.announcements, from: app)
        _ = await (first, second)
    }
}
