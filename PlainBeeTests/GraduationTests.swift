import Foundation
import Testing
@testable import PlainBee

@MainActor
struct GraduationTests {
    private func sample() async throws -> Graduation {
        try await PageStore(source: SampleNinova(), cache: nil).load(.graduation).value
    }

    // MARK: Graduation status

    @Test func recordAndTotals() async throws {
        let graduation = try await sample()
        #expect(graduation.gpa == 2.94 && graduation.requiredGPA == 3)
        #expect(graduation.earnedCredits == 12 && graduation.requiredCredits == 24)
        #expect(graduation.finishedCourses == 4 && graduation.requiredCourses == 10)
        #expect(graduation.completed.map(\.code) == ["ORN 711E", "ORN 712E", "ORN 713E", "ORN 714E"])
        #expect(graduation.completed.map(\.grade) == [.bb, .cbPlus, .aa, .cc])
        // Electives have an empty credit field; what counts is in another one.
        #expect(graduation.completed.allSatisfy { $0.credits == 3 })
        #expect(graduation.completed[0].name == "Örnek Geometri")
        #expect(graduation.completed.map(\.termName) == ["2025-2026 Güz", "2025-2026 Güz", "2025-2026 Bahar", "2025-2026 Bahar"])
        #expect(graduation.isConsistent)
    }

    @Test func remainingRequirements() async throws {
        let remaining = try await sample().remaining
        #expect(remaining.map(\.title) == [
            "Zorunlu Seçmeli Ders II", "Zorunlu Seçmeli Ders III", "Seçmeli Ders III", "Seçmeli Ders IV", "Tez Çalışması", "Örnek Seminer",
        ])
        // The seminar's two languages are one requirement.
        #expect(remaining.last?.codes == ["ORN 790", "ORN 790E"])
        // Courses that are passed or being taken cannot be picked for the group that is left.
        #expect(remaining[1].options.map(\.code) == ["ORN 721", "ORN 721E", "ORN 722E", "ORN 723E"])
        #expect(remaining[2].options.isEmpty && remaining[3].options.isEmpty)
        // A listed course fills one group, not both. An unlisted one counts as a free elective.
        #expect(remaining.map(\.current?.code) == ["BLG 101E", nil, "BLG 202", nil, nil, nil])
    }

    /// The term of the thesis: neither it, the seminar nor a course without a place may look like three credits.
    @Test func onlyCoursesWithCreditsEnterTheForecast() async throws {
        let obs = FakeOBS()
        obs.answers["MezuniyetimeNeKaldi/42"] = obs.answers["MezuniyetimeNeKaldi/42"]?.replacing(
            #""grupName":"Örnek"}"#,
            with: #""grupName":"Örnek"},{"isMet":false,"siraNo":3,"bransKodu":"ORN 790","dersAdi":"Seminer","dersId":1,"kredisiDec":0},{"isMet":false,"siraNo":3,"bransKodu":"ORN 790E","dersAdi":"Seminar","dersId":1,"kredisiDec":0},{"isMet":false,"siraNo":4,"bransKodu":"ORN TEZ","dersAdi":"Tez","dersId":2,"kredisiDec":0}"#)
        let courses = [("9", "Yersiz ders"), ("790E", "Seminar"), ("TEZ", "Tez"), ("2", "Örnek 2")]
            .map { #"{"bransKodu":"ORN","dersKodu":"\#($0.0)","dersAdiTR":"\#($0.1)"}"# }
        obs.answers["sinif/KayitliSinifListesi/7"] = #"{"kayitSinifResultList":[\#(courses.joined(separator: ","))]}"#

        let graduation = try await PageStore(source: OBSSource(obs), cache: nil).load(.graduation).value
        #expect(graduation.remaining.map(\.title) == ["Örnek", "Seminer", "Tez"])
        #expect(graduation.remaining.map(\.current?.code) == ["ORN 2", "ORN 790E", "ORN TEZ"])
        #expect(graduation.enrolled.map(\.code) == ["ORN 2"])
        #expect(GradeForecast(graduation, plan: GradePlan()).openCredits == 3)
    }

    @Test func coursesOfThisTermAndOpenOptions() async throws {
        let graduation = try await sample()
        #expect(graduation.enrolled.map(\.code) == ["BLG 101E", "BLG 202"])
        #expect(graduation.enrolled[0].name == "Örnek Programlama")
        #expect(graduation.openOptions.map(\.code) == ["ORN 721", "ORN 721E", "ORN 722E", "ORN 723E"])
    }

    // MARK: Forecast. The sample has AA, BB, CB+ and CC in 12 credits: 35.25 points.

    @Test func withoutAPlanItMatchesOBS() async throws {
        let forecast = GradeForecast(try await sample(), plan: GradePlan())
        #expect(forecast.gpa == 2.9375)
        #expect(forecast.earnedCredits == 12 && forecast.openCredits == 12)
        // (3.00 x 24 - 35.25) / 12 = 3.0625
        #expect(forecast.outlook == .needs(average: 3.07, grade: .bbPlus))
    }

    @Test func expectedGradesCount() async throws {
        let graduation = try await sample()
        var plan = GradePlan(enrolled: ["BLG 101E": .aa, "BLG 202": .bb])
        var forecast = GradeForecast(graduation, plan: plan)
        #expect(forecast.gpa == 56.25 / 18)
        #expect(forecast.earnedCredits == 18 && forecast.openCredits == 6)
        // (72 - 56.25) / 6 = 2.625
        #expect(forecast.outlook == .needs(average: 2.63, grade: .cbPlus))

        plan.future = [.init(code: "ORN 722E", name: "Örnek", grade: .cb), .init(code: nil, name: "Seçmeli ders", grade: .cb)]
        forecast = GradeForecast(graduation, plan: plan)
        #expect(forecast.gpa == 71.25 / 24)
        #expect(forecast.openCredits == 0)
        #expect(forecast.outlook == .missed(by: 0.75 / 24))

        plan.future[1].grade = .cbPlus
        #expect(GradeForecast(graduation, plan: plan).outlook == .reached) // Exactly 3.00.
    }

    @Test func aRepeatedCourseReplacesItsOldGrade() async throws {
        let graduation = try await sample()
        let worst = try #require(graduation.completed.last)
        var plan = GradePlan(retakenID: worst.id)
        #expect(GradeForecast(graduation, plan: plan) == GradeForecast(graduation, plan: GradePlan()))

        plan.retakenGrade = .aa
        var forecast = GradeForecast(graduation, plan: plan)
        #expect(forecast.gpa == 41.25 / 12)
        #expect(forecast.earnedCredits == 12)
        #expect(forecast.outlook == .needs(average: 2.57, grade: .cbPlus))

        // A worse grade replaces the old one too, and a failed course has to be made up.
        plan.retakenGrade = .ff
        forecast = GradeForecast(graduation, plan: plan)
        #expect(forecast.gpa == 29.25 / 12)
        #expect(forecast.earnedCredits == 9 && forecast.openCredits == 15)

        // Once OBS shows another attempt, the plan for the old one no longer applies.
        plan.retakenID = "202710" + worst.code
        #expect(GradeForecast(graduation, plan: plan).gpa == 2.9375)
    }

    @Test func extremes() async throws {
        let graduation = try await sample()
        var plan = GradePlan(enrolled: ["BLG 101E": .aa, "BLG 202": .aa])
        plan.future = [.init(code: nil, name: "Seçmeli ders", grade: .aa)]
        #expect(GradeForecast(graduation, plan: plan).outlook == .passingIsEnough)

        plan = GradePlan(enrolled: ["BLG 101E": .cc, "BLG 202": .cc])
        plan.future = [.init(code: nil, name: "Seçmeli ders", grade: .cc)]
        #expect(GradeForecast(graduation, plan: plan).outlook == .unreachable(best: 65.25 / 24))
    }

    @Test func plannedCoursesGiveWayToRealOnes() async throws {
        let graduation = try await sample()
        var plan = GradePlan(enrolled: ["ORN 999E": .ff])
        // Already passed, already taken this term (in the other language), and still ahead.
        plan.future = [
            .init(code: "ORN 713E", name: "Örnek", grade: .ff), .init(code: "BLG 101", name: "Örnek", grade: .ff), .init(code: "ORN 722E", name: "Örnek"),
        ]
        #expect(plan.futureCourses(for: graduation).map(\.code) == ["ORN 722E"])
        #expect(GradeForecast(graduation, plan: plan).gpa == 2.9375)
    }

    @Test func gradesFollowTheOfficialTable() {
        #expect(LetterGrade.passing.map(\.rawValue) == ["AA", "BA+", "BA", "BB+", "BB", "CB+", "CB", "CC+", "CC"])
        #expect(LetterGrade.passing.map(\.points) == [4, 3.75, 3.5, 3.25, 3, 2.75, 2.5, 2.25, 2])
        #expect(LetterGrade.expectable.last == .ff)
    }

    @Test func plansSurviveARestart() throws {
        var plan = GradePlan(enrolled: ["BLG 202": .baPlus], retakenID: "202620ORN 714E", retakenGrade: .ba)
        plan.future = [.init(code: nil, name: "Seçmeli ders", grade: .cc)]
        #expect(try JSONDecoder().decode(GradePlan.self, from: JSONEncoder().encode(plan)) == plan)
    }

    // MARK: Exams

    @Test func examsAreSortedAndPastOnesHidden() async throws {
        let now = try Date("2026-12-24T09:00:00Z", strategy: .iso8601)
        let calendar = try await PageStore(source: SampleNinova(now: now), cache: nil).load(.exams).value
        #expect(calendar.exams.map(\.code) == ["BLG 303", "BLG 101E", "BLG 202"])
        let upcoming = calendar.upcoming(at: now)
        #expect(upcoming.map(\.name) == ["Örnek Programlama", "Örnek Veri Yapıları"])
        // 10:00 in Istanbul.
        #expect(upcoming[0].start == (try Date("2027-01-03T07:00:00Z", strategy: .iso8601)))
        #expect(upcoming.map(\.place) == ["Örnek Bina A 101", "İlgili Bölümce Açıklanacak"])
    }

    @Test(arguments: [
        #"{"finalBilgiList":null}"#, #"{"finalBilgiList":[]}"#,
    ])
    func noExams(json: String) throws {
        #expect(try PageStore.decode(ExamCalendar.self, from: Data(json.utf8)).exams.isEmpty)
    }

    @Test func anExamWithoutADateStaysVisible() throws {
        let json = #"{"finalBilgiList":[{"crn":"1","dersKodu":"BLG 1","dersAdiTR":"Örnek","baslangicTarihi":null,"bitisTarihi":null,"finalMekanList":null}]}"#
        #expect(try PageStore.decode(ExamCalendar.self, from: Data(json.utf8)).upcoming(at: .now).count == 1)
    }

    // MARK: OBS services

    /// Answers like OBS and records what was asked.
    private final class FakeOBS: NinovaSource {
        var requests: [String] = []
        var answers = [
            "OgrenciProgamListesi/": #"{"ogrenciProgramBilgiListesi":[{"ogrenciNo":"0","ogrenciProgramId":42,"programAdi":"Örnek"}]}"#,
            // The term OBS marks as the last graded one is not the current one.
            "DonemListesi/": #"{"ogrenciDonemListesi":[{"donemKodu":"202710","akademikDonemId":7,"sonAkademikDurumDonemId":false},{"donemKodu":"202620","akademikDonemId":9,"sonAkademikDurumDonemId":true}]}"#,
            "MezuniyetimeNeKaldi/42": #"{"mezuniyetimeNeKaldiBilgi":{"gpa":3,"metKrediTotal":3,"metIngKrediTotal":0,"tamamlananDersSayisi":1,"toplamDersSayisi":2,"dersPlaniVM":{"gerekliMinGPA":3,"gerekliMezuniyetKredisi":6,"gerekliIngilizceKredi":0},"checkMetMezuniyetList":[{"isMet":true,"siraNo":1,"grupId":5,"bransKodu":"ORN 1","harfNotu":"BB","donem":"202610","sayilanKredi":3},{"isMet":false,"siraNo":2,"grupId":6,"grupName":"Örnek"}]}}"#,
            "GrupDersBilgi/6": #"{"grupDersBilgiList":[{"dersKodu":"ORN 2","dersAdi":"Örnek 2"},{"dersKodu":"ORN 3","dersAdi":"Örnek 3"}]}"#,
            "sinif/KayitliSinifListesi/7": #"{"kayitSinifResultList":[{"bransKodu":"ORN","dersKodu":"2","dersAdiTR":"Örnek 2"}]}"#,
            "Takvim/FinalTakvimi?donemId=7": #"{"finalBilgiList":[{"crn":"1","dersKodu":"ORN 2","dersAdiTR":"Örnek 2","baslangicTarihi":"2027-02-01T10:00:00","bitisTarihi":"2027-02-01T12:00:00"}]}"#,
        ]

        func text(for path: String) async throws -> String {
            requests.append(path)
            guard let answer = answers[path.replacing("/api/ogrenci/", with: "", maxReplacements: 1)] else { throw NinovaError.server(404) }
            return answer
        }
        func download(_ path: String) async throws -> URL { throw NinovaError.offline }
    }

    @Test func servicesAreJoinedIntoOnePage() async throws {
        let obs = FakeOBS()
        let store = PageStore(source: SampleNinova(), others: [.obs: OBSSource(obs)], cache: nil)
        let graduation = try await store.load(.graduation).value
        #expect(graduation.completed.map(\.code) == ["ORN 1"])
        #expect(graduation.remaining.map(\.options) == [[CourseOption(code: "ORN 3", name: "Örnek 3")]])
        #expect(graduation.remaining.first?.current?.code == "ORN 2")
        // Only what is needed is asked for, and only the open group.
        #expect(obs.requests.count == 5)

        let exams = try await store.load(.exams).value
        #expect(exams.exams.map(\.code) == ["ORN 2"])
        // The menus still come from the other source.
        #expect(try await !store.load(.menu(.lunch, vegan: false, on: .now)).value.isEmpty)
    }

    @Test func aStudentWithoutTerms() async throws {
        let obs = FakeOBS()
        obs.answers["DonemListesi/"] = #"{"ogrenciDonemListesi":[]}"#
        let store = PageStore(source: OBSSource(obs), cache: nil)
        #expect(try await store.load(.exams).value.exams.isEmpty)
        #expect(try await store.load(.graduation).value.enrolled.isEmpty)
    }

    @Test func changedAnswersAreReported() async throws {
        let obs = FakeOBS()
        obs.answers["OgrenciProgamListesi/"] = "<html>"
        let store = PageStore(source: OBSSource(obs), cache: nil)
        await #expect(throws: NinovaError.unexpectedPage) { try await store.load(.graduation) }
    }

    @Test func obsSession() {
        func isSignedIn(_ address: String) -> Bool { Site.obs.isSignedIn(at: URL(string: address)) }
        #expect(Site.obs.homeURL.absoluteString == "https://obs.itu.edu.tr/ogrenci/auth/jwt")
        #expect(isSignedIn("https://obs.itu.edu.tr/ogrenci/auth/jwt"))
        #expect(isSignedIn("https://obs.itu.edu.tr/api/ogrenci/DonemListesi/"))
        #expect(!isSignedIn("https://obs.itu.edu.tr/ogrenci/Auth/Login?ReturnUrl=%2Fogrenci%2Fauth%2Fjwt"))
        #expect(!isSignedIn("https://obs.itu.edu.tr/login/auth/login?ReturnUrl=/ogrenci/auth/jwt"))
        #expect(!isSignedIn("https://girisv3.itu.edu.tr/Login.aspx"))
        #expect(!isSignedIn("https://portal.itu.edu.tr/ogrenci/auth/jwt"))
    }
}
