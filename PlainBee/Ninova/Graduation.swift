import Foundation

/// What is done and what is left for the degree, from OBS's "Mezuniyetime Ne Kaldı?" page.
struct Graduation: Equatable, Sendable {
    let gpa: Double
    let requiredGPA: Double
    let earnedCredits: Double
    let requiredCredits: Double
    let earnedEnglishCredits: Double
    let requiredEnglishCredits: Double
    let finishedCourses: Int
    let requiredCourses: Int
    let completed: [CompletedCourse]
    let remaining: [Requirement]
    /// This term's courses that will count towards the degree's credits. Leaves out the seminar, the thesis and
    /// anything that fills no requirement, because OBS does not say how many credits a current course has.
    let enrolled: [CourseOption]

    /// Credits of courses OBS lists without any.
    static let usualCredits = 3.0

    /// The GPA these courses add up to. If OBS disagrees, forecasts would start from a wrong value.
    var isConsistent: Bool {
        guard let computed = GradeForecast(self, plan: GradePlan()).gpa else { return true }
        return abs(computed - gpa) < 0.01
    }

    /// Courses to choose from for the requirements this term does not fill, each listed once.
    var openOptions: [CourseOption] {
        var seen = Set<String>()
        return remaining.filter { $0.current == nil }.flatMap(\.options)
            .filter { seen.insert($0.code).inserted }
            .sorted { $0.code < $1.code }
    }
}

struct CompletedCourse: Hashable, Identifiable, Sendable {
    let code: String
    let name: String
    /// "202610"
    let term: String
    let letter: String
    let credits: Double

    var id: String { term + code }
    /// Nil for results without a value, such as a passed seminar.
    var grade: LetterGrade? { LetterGrade(rawValue: letter) }

    /// "202610" -> "2025-2026 Güz"
    var termName: String? {
        guard term.count == 6, let year = Int(term.prefix(4)),
              let season = ["10": "Güz", "20": "Bahar", "30": "Yaz"][term.suffix(2)] else { return nil }
        return "\(year - 1)-\(year) \(season)"
    }
}

struct CourseOption: Hashable, Identifiable, Sendable {
    let code: String
    let name: String

    var id: String { code }
    var baseCode: String { Self.baseCode(code) }

    /// "BLG 503E" and "BLG 503" are the English and Turkish classes of one course.
    static func baseCode(_ code: String) -> String {
        code.hasSuffix("E") ? String(code.dropLast()) : code
    }
}

struct Requirement: Hashable, Identifiable, Sendable {
    let id: String
    let title: String
    /// Set for a fixed course, such as the thesis.
    fileprivate(set) var codes: [String]
    /// The courses to pick from, without the ones passed or being taken. OBS leaves some groups unlisted.
    fileprivate(set) var options: [CourseOption]
    let hasCredits: Bool
    /// The course of this term that fills this requirement once it is passed.
    fileprivate(set) var current: CourseOption?

    var isGroup: Bool { codes.isEmpty }
}

// MARK: - Decoding `OBSSource`'s answer

extension Graduation: Decodable {
    struct Plan: Decodable {
        struct Info: Decodable {
            let gpa: Double
            let metKrediTotal: Double
            let metIngKrediTotal: Double
            let tamamlananDersSayisi: Int
            let toplamDersSayisi: Int
            let dersPlaniVM: Rules
            let checkMetMezuniyetList: [Row]
        }
        struct Rules: Decodable {
            let gerekliMinGPA: Double
            let gerekliMezuniyetKredisi: Double
            let gerekliIngilizceKredi: Double
        }
        struct Row: Decodable {
            let isMet: Bool
            let siraNo: Int
            let bransKodu: String?
            let dersAdi: String?
            let dersId: Int?
            let donem: String?
            let grupId: Int?
            let grupName: String?
            let harfNotu: String?
            /// The credits that count. "kredisiDec" is zero for electives, even for passed ones.
            let sayilanKredi: Double?
            let kredisiDec: Double?
        }
        let mezuniyetimeNeKaldiBilgi: Info

        var openGroups: [Int] {
            mezuniyetimeNeKaldiBilgi.checkMetMezuniyetList.filter { !$0.isMet }.compactMap(\.grupId)
        }
    }

    private struct Group: Decodable {
        struct Courses: Decodable { let grupDersBilgiList: [Course]? }
        struct Course: Decodable {
            let dersKodu: String
            let dersAdi: String
        }
        let id: Int
        let courses: Courses
    }

    private struct Enrolled: Decodable {
        struct Course: Decodable {
            let bransKodu: String
            let dersKodu: String
            let dersAdiTR: String
        }
        let kayitSinifResultList: [Course]?
    }

    private enum CodingKeys: CodingKey { case plan, groups, enrolled }

    init(from decoder: any Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        let info = try container.decode(Plan.self, forKey: .plan).mezuniyetimeNeKaldiBilgi
        let groups = try container.decode([Group].self, forKey: .groups)
        let current = try container.decode(Enrolled.self, forKey: .enrolled).kayitSinifResultList ?? []

        gpa = info.gpa
        requiredGPA = info.dersPlaniVM.gerekliMinGPA
        earnedCredits = info.metKrediTotal
        requiredCredits = info.dersPlaniVM.gerekliMezuniyetKredisi
        earnedEnglishCredits = info.metIngKrediTotal
        requiredEnglishCredits = info.dersPlaniVM.gerekliIngilizceKredi
        finishedCourses = info.tamamlananDersSayisi
        requiredCourses = info.toplamDersSayisi

        completed = info.checkMetMezuniyetList.filter(\.isMet)
            .map { row in
                CompletedCourse(
                    code: (row.bransKodu ?? "").tidied, name: (row.dersAdi ?? "").tidied, term: row.donem ?? "",
                    letter: (row.harfNotu ?? "").tidied, credits: row.sayilanKredi ?? 0)
            }
            .sorted { ($0.term, $0.code) < ($1.term, $1.code) }
        let passed = Set(completed.map { CourseOption.baseCode($0.code) })
        let courses = current
            .map { CourseOption(code: "\($0.bransKodu) \($0.dersKodu)".tidied, name: $0.dersAdiTR.tidied) }
            .filter { !passed.contains($0.baseCode) }

        let options = Dictionary(groups.map { ($0.id, $0.courses.grupDersBilgiList ?? []) }, uniquingKeysWith: { first, _ in first })
        remaining = Self.requirements(
            info.checkMetMezuniyetList.filter { !$0.isMet }.sorted { ($0.siraNo, $0.grupId ?? 0) < ($1.siraNo, $1.grupId ?? 0) },
            options: options.mapValues { courses in
                courses.map { CourseOption(code: $0.dersKodu.tidied, name: $0.dersAdi.tidied) }.filter { !passed.contains($0.baseCode) }
            },
            taking: courses)
        let credited = Set(remaining.filter(\.hasCredits).compactMap(\.current))
        enrolled = courses.filter(credited.contains)
    }

    /// Course groups first, then fixed courses such as the seminar and the thesis.
    private static func requirements(_ rows: [Plan.Row], options: [Int: [CourseOption]], taking courses: [CourseOption]) -> [Requirement] {
        let groups = rows.compactMap { row in
            row.grupId.map { id in
                Requirement(
                    id: "g\(id)", title: (row.grupName ?? row.dersAdi ?? "Seçmeli ders").tidied, codes: [], options: options[id] ?? [], hasCredits: true)
            }
        }
        var fixed: [Requirement] = []
        for row in rows where row.grupId == nil {
            let code = (row.bransKodu ?? "").tidied
            // OBS lists the Turkish and English classes of one course as two rows with the same id.
            let id = row.dersId.map { "d\($0)" } ?? code
            if let index = fixed.firstIndex(where: { $0.id == id }) {
                fixed[index].codes.append(code)
            } else {
                fixed.append(Requirement(
                    id: id, title: (row.dersAdi ?? code).tidied, codes: [code], options: [], hasCredits: (row.kredisiDec ?? 0) > 0))
            }
        }

        // A course fills the group that lists it or its own requirement. One that is listed nowhere is a free elective,
        // which OBS shows as a group without a list.
        var result = groups + fixed
        var free = courses
        func assign(to isCandidate: (Requirement) -> Bool, where fits: (CourseOption, Requirement) -> Bool) {
            for index in result.indices where result[index].current == nil && isCandidate(result[index]) {
                if let match = free.firstIndex(where: { fits($0, result[index]) }) { result[index].current = free.remove(at: match) }
            }
        }
        assign(to: { !$0.options.isEmpty }) { course, group in group.options.contains { $0.baseCode == course.baseCode } }
        assign(to: { !$0.isGroup }) { course, requirement in requirement.codes.contains { CourseOption.baseCode($0) == course.baseCode } }
        assign(to: { $0.isGroup && $0.options.isEmpty }) { _, _ in true }

        let taken = Set(courses.map(\.baseCode))
        for index in result.indices { result[index].options.removeAll { taken.contains($0.baseCode) } }
        return result
    }
}
