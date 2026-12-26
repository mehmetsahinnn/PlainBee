import SwiftUI

struct AnnouncementListView: View {
    let page: Page<[Announcement]>

    var body: some View {
        PageList(page, emptyTitle: "Duyuru yok", emptyIcon: "megaphone", isEmpty: \.isEmpty) { items in
            ForEach(items) { AnnouncementRow(announcement: $0) }
        }
    }
}

struct AnnouncementRow: View {
    let announcement: Announcement

    var body: some View {
        NavigationLink(value: Route.announcement(path: announcement.path)) {
            VStack(alignment: .leading, spacing: 4) {
                Text(announcement.title).font(.headline)
                if let course = announcement.course {
                    Text(course).font(.subheadline).foregroundStyle(.tint)
                }
                Text(announcement.excerpt)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .lineLimit(2)
                if let date = announcement.date {
                    Text(date, format: .ninova).font(.caption).foregroundStyle(.secondary)
                }
            }
        }
    }
}

struct AnnouncementDetailView: View {
    let path: String

    var body: some View {
        PageList(.announcement(path)) { detail in
            Section {
                VStack(alignment: .leading, spacing: 6) {
                    Text(detail.title).font(.title2.bold())
                    if let author = detail.author { Text(author).font(.subheadline).foregroundStyle(.secondary) }
                    if let date = detail.date {
                        Text(date, format: .ninova).font(.caption).foregroundStyle(.secondary)
                    }
                }
                RichText(paragraphs: detail.body)
            }
        }
        .navigationTitle("Duyuru")
        .navigationBarTitleDisplayMode(.inline)
    }
}
