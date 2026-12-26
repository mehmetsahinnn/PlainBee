import Foundation
import Security
import WebKit

struct Credentials: Codable, Equatable, Sendable {
    let username: String
    let password: String
}

/// Session cookies and, only with the user's consent, credentials. Both live in this device's Keychain.
@MainActor
final class SessionVault {
    private enum Key: String, CaseIterable { case credentials, cookies, refusals }
    private let service: String

    init(service: String = "PlainBee") {
        self.service = service
    }

    var credentials: Credentials? {
        get { read(.credentials).flatMap { try? JSONDecoder().decode(Credentials.self, from: $0) } }
        set {
            write(newValue.flatMap { try? JSONEncoder().encode($0) }, for: .credentials)
            refusals = []
        }
    }

    /// The sites that refused these credentials. Kept between launches so a refused password is not submitted
    /// again on every start, which could lock the account. Any newly set credentials get a fresh chance.
    var refusals: Set<Site> {
        get { read(.refusals).flatMap { try? JSONDecoder().decode(Set<Site>.self, from: $0) } ?? [] }
        set { write(newValue.isEmpty ? nil : try? JSONEncoder().encode(newValue), for: .refusals) }
    }

    /// WebKit drops session-only cookies when the app quits, so they are kept here between launches.
    func saveCookies(from store: WKHTTPCookieStore) async {
        let cookies = await store.allCookies().filter { $0.domain.hasSuffix("itu.edu.tr") }
        let properties = cookies.compactMap { cookie in
            cookie.properties.map { Dictionary(uniqueKeysWithValues: $0.map { ($0.key.rawValue, $0.value) }) }
        }
        guard PropertyListSerialization.propertyList(properties, isValidFor: .binary) else { return }
        write(try? PropertyListSerialization.data(fromPropertyList: properties, format: .binary, options: 0), for: .cookies)
    }

    func restoreCookies(into store: WKHTTPCookieStore) async {
        guard let data = read(.cookies),
              let saved = try? PropertyListSerialization.propertyList(from: data, format: nil) as? [[String: Any]] else { return }
        let present = Set(await store.allCookies().map { [$0.name, $0.domain, $0.path] })
        for entry in saved {
            let properties = Dictionary(uniqueKeysWithValues: entry.map { (HTTPCookiePropertyKey($0.key), $0.value) })
            guard let cookie = HTTPCookie(properties: properties),
                  !present.contains([cookie.name, cookie.domain, cookie.path]) else { continue }
            await store.setCookie(cookie)
        }
    }

    func clear() {
        Key.allCases.forEach { write(nil, for: $0) }
    }

    private func query(_ key: Key) -> [CFString: Any] {
        [kSecClass: kSecClassGenericPassword, kSecAttrService: service, kSecAttrAccount: key.rawValue]
    }

    private func read(_ key: Key) -> Data? {
        var query = query(key)
        query[kSecReturnData] = true
        var result: CFTypeRef?
        return SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess ? result as? Data : nil
    }

    private func write(_ data: Data?, for key: Key) {
        SecItemDelete(query(key) as CFDictionary)
        guard let data else { return }
        var item = query(key)
        item[kSecValueData] = data
        item[kSecAttrAccessible] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        SecItemAdd(item as CFDictionary, nil)
    }
}
