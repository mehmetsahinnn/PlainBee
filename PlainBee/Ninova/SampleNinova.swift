import UIKit

/// Invented pages with Ninova's real structure, for trying the app and testing without an account.
/// `{{+3 23:00}}` in a sample becomes "three days from now, 23:00" in Ninova's date format, `{{iso+3 23:00}}` in OBS's.
@MainActor
final class SampleNinova: NinovaSource {
    private let now: Date

    init(now: Date = .now) {
        self.now = now
    }

    func text(for path: String) async throws -> String {
        if path.contains("GetFoodMenu2") { return menu(for: path) }
        switch OBSSource.Answer(rawValue: path) {
        case .graduation: return Self.json("Mezuniyet") ?? "{}"
        case .exams: return fillDates(in: Self.json("Finaller") ?? "{}")
        case nil: break
        }
        guard let template = Self.names(for: path).lazy.compactMap(Self.template).first else { throw NinovaError.server(404) }
        return fillDates(in: template)
    }

    func download(_ path: String) async throws -> URL {
        let url = URL.temporaryDirectory.appending(path: "Ornek.pdf", directoryHint: .notDirectory)
        let bounds = CGRect(x: 0, y: 0, width: 595, height: 842)
        try UIGraphicsPDFRenderer(bounds: bounds).writePDF(to: url) { context in
            context.beginPage()
            ("Örnek dosya" as NSString).draw(at: CGPoint(x: 60, y: 60), withAttributes: [.font: UIFont.boldSystemFont(ofSize: 28)])
        }
        return url
    }

    /// Every day up to a week ahead has the same menu; later days are not published yet, as on the portal.
    private func menu(for path: String) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = MenuSelection.calendar.timeZone
        formatter.dateFormat = "dd.MM.yyyy"
        let isPublished = path.firstMatch(of: /date=%27([\d.]+)%27/)
            .flatMap { formatter.date(from: String($0.1)) }
            .map { $0 < now.addingTimeInterval(7 * 86_400) } ?? false
        let kind = path.firstMatch(of: /itu-(ogle|aksam)-yemegi-(genel|vegan)/).map { "Menu-\($0.1)-\($0.2)" }
        return (isPublished ? kind.flatMap(Self.json) : nil) ?? #"{"d":{"FoodList":null,"StatusCode":0}}"#
    }

    /// "/Sinif/1.10/Notlar" -> ["1.10-Notlar", "Notlar"]: a course may have its own page or share one.
    private static func names(for path: String) -> [String] {
        let parts = path.replacing("?", with: "/").split(separator: "/").map(String.init)
        guard parts.first == "Sinif" else { return [parts.joined(separator: "-")] }
        return [parts.dropFirst().joined(separator: "-"), parts.dropFirst(2).joined(separator: "-")]
    }

    private static func template(_ name: String) -> String? { resource(name, "html") }
    private static func json(_ name: String) -> String? { resource(name, "json") }

    private static func resource(_ name: String, _ type: String) -> String? {
        Bundle.main.url(forResource: name, withExtension: type).flatMap { try? String(contentsOf: $0, encoding: .utf8) }
    }

    private func fillDates(in template: String) -> String {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Istanbul") ?? .gmt
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "tr_TR")
        formatter.timeZone = calendar.timeZone
        return template.replacing(/\{\{(iso)?([+-]\d+) (\d\d:\d\d)\}\}/) { match in
            let day = calendar.date(byAdding: .day, value: Int(match.2) ?? 0, to: now) ?? now
            formatter.dateFormat = match.1 == nil ? "dd MMMM yyyy" : "yyyy-MM-dd"
            return formatter.string(from: day) + (match.1 == nil ? " " : "T") + match.3
        }
    }
}
