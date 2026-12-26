import Foundation
import WebKit

enum NinovaError: LocalizedError, Equatable {
    case loginRequired
    case offline
    case untrustedNetwork
    case timeout
    case server(Int)
    case unexpectedPage
    case menuUnavailable
    case other(String)

    init(_ error: any Error) {
        if let error = error as? NinovaError { self = error; return }
        let error = error as NSError
        switch (error.domain, error.code) {
        case (NSURLErrorDomain, NSURLErrorTimedOut):
            self = .timeout
        case (NSURLErrorDomain, NSURLErrorClientCertificateRequired...NSURLErrorSecureConnectionFailed):
            self = .untrustedNetwork
        case (NSURLErrorDomain, _):
            self = .offline
        case (WKError.errorDomain, WKError.javaScriptExceptionOccurred.rawValue):
            self = .unexpectedPage
        default:
            self = .other(error.localizedDescription)
        }
    }

    var errorDescription: String? {
        switch self {
        case .loginRequired: "Oturumun süresi dolmuş. Yeniden giriş yapman gerekiyor."
        case .offline: "İTÜ sunucusuna ulaşılamıyor. İnternet bağlantını kontrol et."
        case .untrustedNetwork: "Bu ağda İTÜ'nün güvenlik sertifikası doğrulanamıyor. Kurumsal ağ veya VPN kullanıyorsan kapatıp mobil veriyle dene."
        case .timeout: "İTÜ sunucusu zamanında yanıt vermedi."
        case .server(let status): "İTÜ sunucusu hata verdi (\(status))."
        case .unexpectedPage: "Sayfa beklenen yapıda değil. Sitenin tasarımı değişmiş olabilir."
        case .menuUnavailable: "Yemek listesi şu an alınamıyor."
        case .other(let message): message
        }
    }
}
