import SwiftUI

struct AssignmentListView: View {
    let page: Page<[Assignment]>

    var body: some View {
        PageList(page, emptyTitle: "Ödev yok", emptyIcon: "checkmark.circle", isEmpty: \.isEmpty) { items in
            ForEach(items) { AssignmentRow(assignment: $0) }
        }
    }
}

struct AssignmentRow: View {
    let assignment: Assignment

    var body: some View {
        NavigationLink(value: Route.assignment(path: assignment.path)) {
            VStack(alignment: .leading, spacing: 4) {
                Text(assignment.title).font(.headline)
                if let course = assignment.course {
                    Text(course).font(.subheadline).foregroundStyle(.tint)
                }
                if let end = assignment.end { DueLabel(end: end, isComplete: assignment.isComplete) }
                if let uploaded = assignment.uploadedFiles, let required = assignment.requiredFiles {
                    HStack(spacing: 4) {
                        Image(systemName: assignment.isComplete ? "checkmark.circle.fill" : "tray.and.arrow.up")
                            .accessibilityHidden(true)
                        Text("\(uploaded)/\(required) dosya yüklendi")
                    }
                    .font(.caption)
                    .foregroundStyle(assignment.isComplete ? AnyShapeStyle(.green) : AnyShapeStyle(.secondary))
                }
            }
        }
    }
}

/// Deadline with the time left; stands out when it is close and files are still missing.
struct DueLabel: View {
    let end: Date
    let isComplete: Bool

    private var isUrgent: Bool { !isComplete && end > .now && end.timeIntervalSinceNow < 48 * 3600 }

    var body: some View {
        Text("\(end, format: .ninova) · \(end, format: .relative(presentation: .named))")
            .font(.subheadline)
            .foregroundStyle(isUrgent ? AnyShapeStyle(.red) : AnyShapeStyle(.secondary))
    }
}

struct AssignmentDetailView: View {
    let path: String

    @Environment(AppModel.self) private var app
    @State private var isUploading = false

    var body: some View {
        PageList(.assignment(path)) { detail in
            Section {
                Text(detail.title).font(.title2.bold())
                if let start = detail.start { LabeledContent("Başlangıç") { Text(start, format: .ninova) } }
                if let end = detail.end {
                    LabeledContent("Bitiş") {
                        VStack(alignment: .trailing) {
                            Text(end, format: .ninova)
                            Text(end, format: .relative(presentation: .named)).font(.caption)
                        }
                    }
                }
            }
            if !detail.body.isEmpty {
                Section("Açıklama") { RichText(paragraphs: detail.body) }
            }
            if !detail.files.isEmpty {
                Section("Kaynak dosyalar") { FileRows(files: detail.files) }
            }
            if !detail.requirements.isEmpty {
                Section("İstenen dosyalar") {
                    ForEach(detail.requirements, id: \.self) { LabeledContent($0.label, value: $0.value) }
                }
            }
            if detail.canSubmit {
                Section {
                    Button("Ödevi yükle", systemImage: "square.and.arrow.up") { isUploading = true }
                } footer: {
                    Text("Yükleme Ninova'nın kendi sayfasında yapılır.")
                }
            }
        }
        .navigationTitle("Ödev")
        .navigationBarTitleDisplayMode(.inline)
        .sheet(isPresented: $isUploading, onDismiss: app.reload) {
            NinovaWebSheet(path: path + "/OdevGonder", title: "Ödevi yükle")
        }
    }
}
