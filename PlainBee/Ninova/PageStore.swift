import Foundation

@MainActor
protocol NinovaSource: AnyObject {
    func text(for path: String) async throws -> String
    func download(_ path: String) async throws -> URL
}

struct Snapshot<Value: Sendable>: Sendable {
    let value: Value
    let date: Date
}

/// Reads pages through a source and keeps the last good result of each on disk.
@MainActor
final class PageStore {
    let source: any NinovaSource
    private let others: [Site: any NinovaSource]
    private let cache: PageCache?
    private let extractor: HTMLExtractor
    private var isClosed = false

    /// `source` serves every site that has no source of its own in `others`; sample data serves them all.
    init(source: any NinovaSource, others: [Site: any NinovaSource] = [:], cache: PageCache?, extractor: HTMLExtractor = HTMLExtractor()) {
        self.source = source
        self.others = others
        self.cache = cache
        self.extractor = extractor
    }

    /// Signing out clears the cache; answers that arrive later must not fill it again.
    func close() {
        isClosed = true
    }

    func cached<Value>(_ page: Page<Value>) -> Snapshot<Value>? {
        guard let entry = cache?.read(page.cacheKey), let value = try? Self.decode(Value.self, from: entry.data) else { return nil }
        return Snapshot(value: value, date: entry.date)
    }

    func load<Value>(_ page: Page<Value>) async throws -> Snapshot<Value> {
        let text = try await (others[page.site] ?? source).text(for: page.path)
        let data = switch page.content {
        case .html(let extractor): try await self.extractor.run(extractor, on: text)
        case .json: Data(text.utf8)
        }
        let value: Value
        do {
            value = try Self.decode(Value.self, from: data)
        } catch let error as NinovaError {
            throw error
        } catch {
            throw NinovaError.unexpectedPage
        }
        if !isClosed { cache?.write(data, for: page.cacheKey) }
        return Snapshot(value: value, date: .now)
    }

    /// Fetches the menus of today and the next six days, today first, so the tab opens without waiting.
    /// Menus already fetched today are skipped. Stops at the first error; the next call picks up from there.
    func cacheWeekOfMenus(vegan: Bool, from now: Date) async throws {
        for offset in 0..<7 {
            try Task.checkCancellation()
            guard let day = MenuSelection.calendar.date(byAdding: .day, value: offset, to: now) else { continue }
            async let lunch: Void = cache(.menu(.lunch, vegan: vegan, on: day), unlessFetchedOn: now)
            async let dinner: Void = cache(.menu(.dinner, vegan: vegan, on: day), unlessFetchedOn: now)
            _ = try await (lunch, dinner)
        }
    }

    func cache<Value>(_ page: Page<Value>, unlessFetchedOn today: Date) async throws {
        if let date = cached(page)?.date, MenuSelection.calendar.isDate(date, inSameDayAs: today) { return }
        _ = try await load(page)
    }

    /// İTÜ's sites give local Istanbul times without a zone, some with seconds.
    static func decode<Value: Decodable>(_ type: Value.Type, from data: Data) throws -> Value {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(identifier: "Europe/Istanbul")
        formatter.dateFormat = "yyyy-MM-dd'T'HH:mm"
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .custom { decoder in
            let text = try decoder.singleValueContainer().decode(String.self)
            guard let date = formatter.date(from: String(text.prefix(16))) else {
                throw DecodingError.dataCorrupted(.init(codingPath: decoder.codingPath, debugDescription: "Not a date: \(text)"))
            }
            return date
        }
        return try decoder.decode(type, from: data)
    }
}

/// One protected JSON file per page.
struct PageCache {
    let directory: URL

    static var standard: PageCache {
        PageCache(directory: .cachesDirectory.appending(path: "Pages", directoryHint: .isDirectory))
    }

    func read(_ key: String) -> (data: Data, date: Date)? {
        let url = url(for: key)
        guard let data = try? Data(contentsOf: url),
              let date = try? url.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate else { return nil }
        return (data, date)
    }

    func write(_ data: Data, for key: String) {
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        try? data.write(to: url(for: key), options: [.atomic, .completeFileProtection])
    }

    func clear() {
        try? FileManager.default.removeItem(at: directory)
    }

    private func url(for key: String) -> URL {
        let name = key.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? "page"
        return directory.appending(path: name + ".json", directoryHint: .notDirectory)
    }
}
