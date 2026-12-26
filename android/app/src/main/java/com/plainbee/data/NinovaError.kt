package com.plainbee.data

import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException

sealed class NinovaError(message: String) : Exception(message) {
    data object LoginRequired : NinovaError("Oturumun süresi dolmuş. Yeniden giriş yapman gerekiyor.") {
        private fun readResolve(): Any = LoginRequired
    }
    data object Offline : NinovaError("İTÜ sunucusuna ulaşılamıyor. İnternet bağlantını kontrol et.") {
        private fun readResolve(): Any = Offline
    }
    data object UntrustedNetwork : NinovaError(
        "Bu ağda İTÜ'nün güvenlik sertifikası doğrulanamıyor. Kurumsal ağ veya VPN kullanıyorsan kapatıp mobil veriyle dene.",
    ) {
        private fun readResolve(): Any = UntrustedNetwork
    }
    data object Timeout : NinovaError("İTÜ sunucusu zamanında yanıt vermedi.") {
        private fun readResolve(): Any = Timeout
    }
    data class Server(val status: Int) : NinovaError("İTÜ sunucusu hata verdi ($status).")
    data object UnexpectedPage : NinovaError("Sayfa beklenen yapıda değil. Sitenin tasarımı değişmiş olabilir.") {
        private fun readResolve(): Any = UnexpectedPage
    }
    data object MenuUnavailable : NinovaError("Yemek listesi şu an alınamıyor.") {
        private fun readResolve(): Any = MenuUnavailable
    }

    companion object {
        fun of(error: Throwable): NinovaError = when (error) {
            is NinovaError -> error
            is SocketTimeoutException -> Timeout
            is SSLException -> UntrustedNetwork
            is IOException -> Offline
            else -> UnexpectedPage
        }
    }
}
