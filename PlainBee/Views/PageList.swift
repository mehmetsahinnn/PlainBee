import SwiftUI

/// A list backed by one page, with loading, error, empty and pull-to-refresh states.
struct PageList<Value: Decodable & Sendable, Rows: View>: View {
    let page: Page<Value>
    let emptyTitle: LocalizedStringKey
    let emptyIcon: String
    let isEmpty: (Value) -> Bool
    @ViewBuilder let rows: (Value) -> Rows

    @Environment(AppModel.self) private var app
    @State private var resource = Resource<Value>()

    init(
        _ page: Page<Value>, emptyTitle: LocalizedStringKey = "Kayıt yok", emptyIcon: String = "tray",
        isEmpty: @escaping (Value) -> Bool = { _ in false }, @ViewBuilder rows: @escaping (Value) -> Rows
    ) {
        self.page = page
        self.emptyTitle = emptyTitle
        self.emptyIcon = emptyIcon
        self.isEmpty = isEmpty
        self.rows = rows
    }

    var body: some View {
        List {
            if let snapshot = resource.snapshot {
                if let error = resource.error { StaleNotice(error: error, date: snapshot.date) }
                if !isEmpty(snapshot.value) { rows(snapshot.value) }
            }
        }
        .overlay {
            if let value = resource.value {
                if isEmpty(value) { ContentUnavailableView(emptyTitle, systemImage: emptyIcon) }
            } else {
                PagePlaceholder(error: resource.error, site: page.site) { await resource.load(page, from: app) }
            }
        }
        .refreshable { await resource.load(page, from: app) }
        .task(id: app.reloadToken) { await resource.load(page, from: app) }
    }
}

/// Shown while there is nothing to display yet.
struct PagePlaceholder: View {
    let error: NinovaError?
    var site = Site.ninova
    let retry: () async -> Void
    @Environment(AppModel.self) private var app

    var body: some View {
        switch error {
        case nil:
            ProgressView("Yükleniyor")
        case .loginRequired:
            ContentUnavailableView {
                Label("Giriş gerekli", systemImage: "person.crop.circle.badge.exclamationmark")
            } actions: {
                Button("Giriş yap") { app.requestLogin(to: site) }.buttonStyle(.borderedProminent)
            }
        case .some(let error):
            ContentUnavailableView {
                Label("Yüklenemedi", systemImage: "wifi.exclamationmark")
            } description: {
                Text(error.localizedDescription)
            } actions: {
                Button("Tekrar dene") { Task { await retry() } }.buttonStyle(.bordered)
            }
        }
    }
}

struct StaleNotice: View {
    let error: NinovaError
    let date: Date

    var body: some View {
        Label {
            VStack(alignment: .leading, spacing: 2) {
                Text("Güncellenemedi, son veri: \(date, format: .ninova)")
                Text(error.localizedDescription).foregroundStyle(.secondary)
            }
            .font(.footnote)
        } icon: {
            Image(systemName: "exclamationmark.triangle").foregroundStyle(.orange)
        }
    }
}

extension FormatStyle where Self == Date.FormatStyle {
    /// "21 Ara 11:51"
    static var ninova: Date.FormatStyle { .dateTime.day().month(.abbreviated).hour().minute() }
}

/// Native rendering of a Ninova rich text body.
struct RichText: View {
    let paragraphs: [[TextRun]]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            // Paragraphs are static content without an identity of their own.
            ForEach(Array(paragraphs.enumerated()), id: \.offset) { _, runs in
                Text(runs.attributed)
            }
        }
        .textSelection(.enabled)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
