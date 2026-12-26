import Foundation
import Testing
@testable import PlainBee

/// Runs the real extractors over the invented sample pages.
@MainActor
struct ExtractorTests {
    private static let extractor = HTMLExtractor()
    private let store: PageStore
    private let algorithms = Course(path: "/Sinif/1.10", code: "BLG 101E", className: "CRN: 10001")
    private let design = Course(path: "/Sinif/2.20", code: "BLG 202", className: "CRN: 20002")

    init() throws {
        // 24 December 2026 12:00 in Istanbul
        store = PageStore(source: SampleNinova(now: try Date("2026-12-24T09:00:00Z", strategy: .iso8601)), cache: nil, extractor: Self.extractor)
    }

    private func date(_ iso: String) throws -> Date { try Date(iso, strategy: .iso8601) }

    @Test func courses() async throws {
        let courses = try await store.load(.courses).value
        #expect(courses == [algorithms, design])
    }

    @Test func announcementsAcrossCourses() async throws {
        let items = try await store.load(.announcements).value
        #expect(items.map(\.title) == ["Sunum programı", "Ara sınav sonuçları", "Derslik değişikliği"])
        let first = try #require(items.first)
        #expect(first.course == "BLG 101E - Örnek Algoritmalar")
        #expect(first.className == "CRN: 10001")
        #expect(first.author == "Deniz Örnek")
        #expect(first.date == (try date("2026-12-23T08:51:00Z")))
        // The entity Ninova cuts in half is dropped instead of being shown.
        #expect(first.excerpt == "Merhaba, sunum programı sınıf dosyalarına eklendi. Her grubun s...")
    }

    @Test func announcementsOfOneCourse() async throws {
        let items = try await store.load(.announcements(of: design)).value
        #expect(items.count == 1)
        #expect(items.first?.course == nil)
        #expect(items.first?.excerpt == "Ara sınav notları açıklandı.")
        #expect(items.first?.author == "Ekin Deneme")
    }

    @Test func announcementBodyKeepsStyleAndLinks() async throws {
        let detail = try await store.load(.announcement("/Sinif/1.10/Duyuru/1")).value
        #expect(detail.body.map { $0.map(\.text).joined() } == [
            "Merhaba,", "Sunum programı sınıf dosyalarına eklendi. Her grubun süresi 12 dakika.",
            "• Sunumu PDF olarak yükleyin.", "• Ayrıntılar: https://example.com/program", "Yardım sayfası",
        ])
        #expect(detail.body[1].filter(\.bold).map(\.text) == ["sınıf dosyalarına", "12 dakika"])
        #expect(detail.body[3].last?.link == URL(string: "https://example.com/program"))
        #expect(detail.body[4].first?.link == URL(string: "https://ninova.itu.edu.tr/tr/yardim/"))
    }

    @Test func assignments() async throws {
        let items = try await store.load(.assignments).value
        #expect(items.map(\.isComplete) == [false, true])
        #expect(items[0].end == (try date("2026-12-25T20:00:00Z")))
        #expect(items[0].course == "BLG 101E - Örnek Algoritmalar")
        let past = try await store.load(.assignments(of: algorithms)).value
        #expect(past.map(\.canSubmit) == [true, false])
    }

    @Test func assignmentDetail() async throws {
        let detail = try await store.load(.assignment("/Sinif/1.10/Odev/7")).value
        #expect(detail.canSubmit)
        #expect(detail.start == (try date("2026-12-17T21:00:00Z")))
        #expect(detail.end == (try date("2026-12-25T20:00:00Z")))
        #expect(detail.body.map { $0.map(\.text).joined() } == [
            "Derste anlatılan yöntemleri örnek veri üzerinde uygulayın.", "• Teslim:", "◦ Geç gönderilen dosyalar kabul edilmez.",
        ])
        #expect(detail.files.map(\.name) == ["odev-aciklama.pdf"])
        #expect(detail.requirements == [LabeledItem(label: "Rapor", value: ".pdf, .docx")])
        #expect(try await !store.load(.assignment("/Sinif/1.10/Odev/6")).value.canSubmit)
    }

    @Test func filesFoldersAndLinks() async throws {
        let files = try await store.load(.files("/Sinif/1.10/SinifDosyalari")).value
        #expect(files.map(\.kind) == [.folder, .file, .link])
        #expect(files[1].type == "pdf")
        let folder = try await store.load(.files(files[0].path)).value
        #expect(folder.map(\.name) == ["Hafta 1", "Hafta 2"])
        #expect(try await store.load(.files("/Sinif/1.10/DersDosyalari")).value.isEmpty)
    }

    @Test func gradesWithStatistics() async throws {
        let book = try await store.load(.grades(of: algorithms)).value
        #expect(book.items.map(\.value) == ["74,00", "90,00", nil])
        #expect(book.items[0].stats.contains(LabeledItem(label: "Sıralamanız", value: "12")))
        #expect(book.items[1].stats.contains(LabeledItem(label: "Ortalama", value: "78,10")))
        #expect(book.items[2].stats.isEmpty)
        #expect(book.average == LabeledItem(label: "Ağırlıklı Ortalamanız", value: "40,20"))
    }

    @Test func attendance() async throws {
        let sections = try await store.load(.attendance(of: algorithms)).value
        #expect(sections.map(\.title) == ["Kepler Yoklama Bilgileri"])
        #expect(sections[0].items[2] == LabeledItem(label: "3. Hafta", value: "1 1 0"))
        #expect(try await store.load(.attendance(of: design)).value.isEmpty)
    }

    @Test func courseInfo() async throws {
        let info = try await store.load(.info(of: algorithms)).value
        #expect(info.name == "Örnek Algoritmalar")
        let items = info.sections.flatMap(\.items)
        #expect(items.contains(LabeledItem(label: "Ders Kodu", value: "BLG 101E")))
        #expect(items.contains(LabeledItem(label: "Perşembe 09:30 - 12:29", value: "D-201")))
        #expect(items.contains(LabeledItem(label: "Kredi", value: "3")))
        #expect(!items.contains { $0.label == "Sınıf Yardımcıları" })
    }

    @Test func changedLayoutIsReported() async throws {
        await #expect(throws: (any Error).self) {
            try await Self.extractor.run("grades", on: "<html><body>Bakım çalışması</body></html>")
        }
    }
}
