import Foundation

/// The final exams of the newest term, soonest first.
struct ExamCalendar: Equatable, Sendable {
    let exams: [Exam]

    /// Exams that are not over, and those without a date yet.
    func upcoming(at now: Date) -> [Exam] {
        exams.filter { ($0.end ?? $0.start ?? .distantFuture) > now }
    }
}

struct Exam: Hashable, Identifiable, Sendable {
    let crn: String
    let code: String
    let name: String
    let start: Date?
    let end: Date?
    let place: String?

    var id: String { crn }
}

extension ExamCalendar: Decodable {
    private struct Row: Decodable {
        struct Place: Decodable {
            let binaAdi: String?
            let derslikKodu: String?
        }
        let crn: String
        let dersKodu: String
        let dersAdiTR: String
        let baslangicTarihi: Date?
        let bitisTarihi: Date?
        let finalMekanList: [Place]?
    }

    private enum CodingKeys: CodingKey { case finalBilgiList }

    init(from decoder: any Decoder) throws {
        let rows = try decoder.container(keyedBy: CodingKeys.self).decodeIfPresent([Row].self, forKey: .finalBilgiList) ?? []
        exams = rows.map { row in
            let places = (row.finalMekanList ?? []).map { place in
                // Until a room is assigned OBS repeats the same sentence as building and room.
                let parts = [place.binaAdi, place.derslikKodu].compactMap { $0?.tidied }.filter { !$0.isEmpty }
                return parts.first == parts.last ? parts.first ?? "" : parts.joined(separator: " ")
            }.filter { !$0.isEmpty }
            return Exam(
                crn: row.crn, code: row.dersKodu.tidied, name: row.dersAdiTR.tidied, start: row.baslangicTarihi, end: row.bitisTarihi,
                place: places.isEmpty ? nil : places.joined(separator: ", "))
        }
        .sorted { ($0.start ?? .distantFuture, $0.code) < ($1.start ?? .distantFuture, $1.code) }
    }
}
