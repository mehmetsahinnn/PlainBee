import Foundation

/// OBS spreads one screen over several services, and their addresses hold ids that change per student and term.
/// This looks the ids up and joins the answers into one JSON document, so the rest of the app sees a single page.
@MainActor
final class OBSSource: NinovaSource {
    enum Answer: String, Sendable {
        case graduation = "obs-graduation"
        case exams = "obs-exams"
    }

    private let site: any NinovaSource

    init(_ site: any NinovaSource) {
        self.site = site
    }

    func text(for path: String) async throws -> String {
        switch Answer(rawValue: path) {
        case .graduation: try await graduation()
        case .exams: try await exams()
        case nil: throw NinovaError.server(404)
        }
    }

    func download(_ path: String) async throws -> URL {
        try await site.download(path)
    }

    // MARK: Services

    private struct Programs: Decodable {
        struct Program: Decodable { let ogrenciProgramId: Int }
        let ogrenciProgramBilgiListesi: [Program]
    }

    private struct Terms: Decodable {
        struct Term: Decodable {
            let donemKodu: String
            let akademikDonemId: Int
        }
        let ogrenciDonemListesi: [Term]
    }

    private func graduation() async throws -> String {
        async let enrolled = enrolledCourses()
        guard let program = try decode(Programs.self, from: await get("OgrenciProgamListesi/")).ogrenciProgramBilgiListesi.first else {
            throw NinovaError.unexpectedPage
        }
        let plan = try await get("MezuniyetimeNeKaldi/\(program.ogrenciProgramId)")
        var groups: [String] = []
        for id in try decode(Graduation.Plan.self, from: plan).openGroups {
            groups.append(#"{"id":\#(id),"courses":\#(try await get("GrupDersBilgi/\(id)"))}"#)
        }
        return #"{"plan":\#(plan),"groups":[\#(groups.joined(separator: ","))],"enrolled":\#(try await enrolled)}"#
    }

    private func exams() async throws -> String {
        guard let term = try await newestTerm() else { return #"{"finalBilgiList":[]}"# }
        return try await get("Takvim/FinalTakvimi?donemId=\(term)")
    }

    private func enrolledCourses() async throws -> String {
        guard let term = try await newestTerm() else { return #"{"kayitSinifResultList":[]}"# }
        return try await get("sinif/KayitliSinifListesi/\(term)")
    }

    /// Codes such as "202710" sort by time. OBS's own "sonAkademikDurumDonemId" marks the last graded term instead.
    private func newestTerm() async throws -> Int? {
        try decode(Terms.self, from: await get("DonemListesi/")).ogrenciDonemListesi
            .max { $0.donemKodu < $1.donemKodu }?.akademikDonemId
    }

    private func get(_ service: String) async throws -> String {
        try await site.text(for: "/api/ogrenci/" + service)
    }

    private func decode<Value: Decodable>(_ type: Value.Type, from text: String) throws -> Value {
        do { return try JSONDecoder().decode(type, from: Data(text.utf8)) } catch { throw NinovaError.unexpectedPage }
    }
}
