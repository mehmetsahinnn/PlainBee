import Foundation

struct Course: Decodable, Hashable, Identifiable, Sendable {
    let path: String
    let code: String
    let className: String
    var id: String { path }
}

struct Announcement: Decodable, Hashable, Identifiable, Sendable {
    let path: String
    let title: String
    let course: String?
    let className: String?
    let excerpt: String
    let date: Date?
    let author: String?
    var id: String { path }
}

struct AnnouncementDetail: Decodable, Sendable {
    let title: String
    let date: Date?
    let author: String?
    let body: [[TextRun]]
}

struct Assignment: Decodable, Hashable, Identifiable, Sendable {
    let path: String
    let title: String
    let course: String?
    let className: String?
    let start: Date?
    let end: Date?
    let requiredFiles: Int?
    let uploadedFiles: Int?
    let canSubmit: Bool
    var id: String { path }

    var isComplete: Bool {
        guard let requiredFiles, let uploadedFiles, requiredFiles > 0 else { return false }
        return uploadedFiles >= requiredFiles
    }
}

struct AssignmentDetail: Decodable, Sendable {
    let title: String
    let start: Date?
    let end: Date?
    let canSubmit: Bool
    let body: [[TextRun]]
    let files: [FileItem]
    let requirements: [LabeledItem]
}

struct FileItem: Decodable, Hashable, Identifiable, Sendable {
    enum Kind: String, Decodable, Sendable { case folder, link, file }
    let path: String
    let name: String
    let type: String?
    let kind: Kind
    let size: String
    let date: Date?
    var id: String { path }
}

struct GradeBook: Decodable, Sendable {
    let items: [Grade]
    let average: LabeledItem?
}

struct Grade: Decodable, Identifiable, Sendable {
    let id: String
    let name: String
    let value: String?
    let note: String?
    let stats: [LabeledItem]
}

struct LabeledItem: Decodable, Hashable, Sendable {
    let label: String
    let value: String
}

struct LabeledSection: Decodable, Hashable, Sendable {
    let title: String
    let items: [LabeledItem]
}

struct CourseInfo: Decodable, Sendable {
    let name: String?
    let sections: [LabeledSection]
}

/// A styled piece of a paragraph. Ninova's HTML never reaches the native UI, only these runs do.
struct TextRun: Decodable, Hashable, Sendable {
    let text: String
    let bold: Bool
    let italic: Bool
    let link: URL?
}

extension [TextRun] {
    var attributed: AttributedString {
        reduce(into: AttributedString()) { result, run in
            var piece = AttributedString(run.text)
            var intent: InlinePresentationIntent = []
            if run.bold { intent.insert(.stronglyEmphasized) }
            if run.italic { intent.insert(.emphasized) }
            if !intent.isEmpty { piece.inlinePresentationIntent = intent }
            piece.link = run.link
            result += piece
        }
    }
}

extension String {
    /// Without the stray spaces İTÜ's services leave in names.
    var tidied: String { split(whereSeparator: \.isWhitespace).joined(separator: " ") }
}
