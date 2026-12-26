import Foundation

/// The İTÜ sites this app reads. All sign in through the same İTÜ login page.
enum Site: String, Codable, Identifiable, Sendable {
    case ninova, portal
    /// Öğrenci Bilgi Sistemi: grades, graduation status and exam dates.
    case obs

    var id: Self { self }

    var host: String {
        switch self {
        case .ninova: "ninova.itu.edu.tr"
        case .portal: "portal.itu.edu.tr"
        case .obs: "obs.itu.edu.tr"
        }
    }

    /// A page that only opens with a valid session.
    var homeURL: URL {
        switch self {
        case .ninova: url(for: "/Kampus?1")
        case .portal: url(for: "/apps/default/")
        // OBS serves its start page to everyone; only the token address asks for a login.
        case .obs: url(for: "/ogrenci/auth/jwt")
        }
    }

    /// Where the site hands out the bearer token its services want, if they want one.
    var tokenPath: String? { self == .obs ? homeURL.path() : nil }

    func url(for path: String) -> URL {
        URL(string: "https://\(host)\(path)") ?? URL(string: "https://\(host)/")!
    }

    /// True for pages of this site that are only reachable with a valid session.
    /// Without one Ninova goes to its login page, and the portal's services to `/public/error.aspx`.
    func isSignedIn(at url: URL?) -> Bool {
        guard let url, url.scheme == "https", url.host() == host else { return false }
        let path = url.path().lowercased()
        switch self {
        case .ninova: return !path.hasPrefix("/login")
        case .portal: return path.hasPrefix("/apps/")
        // Starting from `homeURL`, the student pages are reached only after a login.
        case .obs: return path.hasPrefix("/api/ogrenci/") || (path.hasPrefix("/ogrenci/") && !path.hasPrefix("/ogrenci/auth/login"))
        }
    }
}
