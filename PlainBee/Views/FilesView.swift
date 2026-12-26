import QuickLook
import SwiftUI

struct FilesView: View {
    let path: String
    let title: String

    var body: some View {
        PageList(.files(path), emptyTitle: "Dosya yok", emptyIcon: "folder", isEmpty: \.isEmpty) { files in
            FileRows(files: files)
        }
        .navigationTitle(title)
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct FileRows: View {
    let files: [FileItem]

    var body: some View {
        ForEach(files) { file in
            switch file.kind {
            case .folder:
                NavigationLink(value: Route.files(path: file.path, title: file.name)) { FileLabel(file: file) }
            case .file:
                DownloadRow(file: file)
            case .link:
                LinkRow(file: file)
            }
        }
    }
}

private struct FileLabel: View {
    let file: FileItem

    private var icon: String {
        switch (file.kind, file.type) {
        case (.folder, _): "folder.fill"
        case (.link, _): "link"
        case (_, "pdf"): "doc.richtext"
        case (_, "zip"), (_, "rar"): "doc.zipper"
        default: "doc"
        }
    }

    var body: some View {
        Label {
            VStack(alignment: .leading, spacing: 2) {
                Text(file.name).foregroundStyle(Color.primary) // Inside a button, .primary would mean the tint.
                HStack(spacing: 8) {
                    if !file.size.isEmpty { Text(file.size) }
                    if let date = file.date { Text(date, format: .dateTime.day().month().year()) }
                }
                .font(.caption)
                .foregroundStyle(Color.secondary)
            }
        } icon: {
            Image(systemName: icon)
        }
    }
}

private struct DownloadRow: View {
    let file: FileItem

    @Environment(AppModel.self) private var app
    @State private var isDownloading = false
    @State private var preview: URL?
    @State private var error: NinovaError?

    var body: some View {
        Button { Task { await open() } } label: {
            HStack {
                FileLabel(file: file)
                Spacer()
                if isDownloading { ProgressView() }
            }
        }
        .disabled(isDownloading)
        .quickLookPreview($preview)
        .alert("Dosya açılamadı", isPresented: .constant(error != nil), presenting: error) { _ in
            Button("Tamam") { error = nil }
        } message: { Text($0.localizedDescription) }
    }

    private func open() async {
        guard let source = app.store?.source else { return }
        isDownloading = true
        defer { isDownloading = false }
        do {
            preview = try await source.download(file.path)
        } catch {
            let error = NinovaError(error)
            if error == .loginRequired { app.requestLogin() } else { self.error = error }
        }
    }
}

/// Ninova links redirect to the real address, so they open in the in-app browser.
private struct LinkRow: View {
    let file: FileItem
    @State private var isPresented = false

    var body: some View {
        Button { isPresented = true } label: { FileLabel(file: file) }
            .sheet(isPresented: $isPresented) { NinovaWebSheet(path: file.path, title: file.name) }
    }
}
