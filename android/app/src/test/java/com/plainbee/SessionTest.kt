package com.plainbee

import com.plainbee.data.NinovaError
import com.plainbee.data.Site
import com.plainbee.session.fileName
import com.plainbee.ui.relative
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.Instant
import javax.net.ssl.SSLHandshakeException

class SessionTest {
    private fun assertSignedIn(site: Site, expected: Boolean, vararg addresses: String?) =
        addresses.forEach { assertEquals(it, expected, site.isSignedIn(it)) }

    @Test fun ninovaSession() {
        assertSignedIn(Site.NINOVA, true, "https://ninova.itu.edu.tr/Kampus?1", "https://ninova.itu.edu.tr/Kampus?1|x#y")
        assertSignedIn(
            Site.NINOVA, false, "https://ninova.itu.edu.tr/Login.aspx?ReturnUrl=x", "https://girisv3.itu.edu.tr/Login.aspx", null, "about:blank",
            "http://ninova.itu.edu.tr/Kampus?1", "https://ninova.itu.edu.tr.example.com/Kampus?1", "https://ninova.itu.edu.tr@example.com/Kampus",
        )
    }

    @Test fun portalSession() {
        assertSignedIn(
            Site.PORTAL, true, "https://portal.itu.edu.tr/apps/default/",
            "https://portal.itu.edu.tr/apps/default/service/service.aspx/GetFoodMenu2?date=1",
        )
        assertSignedIn(
            Site.PORTAL, false, "https://portal.itu.edu.tr/public/error.aspx?type=401", "https://portal.itu.edu.tr/login.aspx?ReturnUrl=%2fapps%2fdefault%2f",
            "https://girisv3.itu.edu.tr/Login.aspx", "https://ninova.itu.edu.tr/apps/default/",
        )
    }

    @Test fun obsSession() {
        assertEquals("https://obs.itu.edu.tr/ogrenci/auth/jwt", Site.OBS.homeUrl)
        assertSignedIn(Site.OBS, true, "https://obs.itu.edu.tr/ogrenci/auth/jwt", "https://obs.itu.edu.tr/api/ogrenci/DonemListesi/")
        assertSignedIn(
            Site.OBS, false, "https://obs.itu.edu.tr/ogrenci/Auth/Login?ReturnUrl=%2Fogrenci%2Fauth%2Fjwt",
            "https://obs.itu.edu.tr/login/auth/login?ReturnUrl=/ogrenci/auth/jwt", "https://girisv3.itu.edu.tr/Login.aspx", "https://portal.itu.edu.tr/ogrenci/auth/jwt",
        )
    }

    @Test fun networkErrorsAreExplained() {
        assertEquals(NinovaError.UntrustedNetwork, NinovaError.of(SSLHandshakeException("")))
        assertEquals(NinovaError.Timeout, NinovaError.of(SocketTimeoutException()))
        assertEquals(NinovaError.Offline, NinovaError.of(UnknownHostException()))
    }

    @Test fun downloadNames() = mapOf(
        "attachment; filename=\"odev 1.pdf\"" to "odev 1.pdf",
        "attachment; filename=odev.pdf; size=3" to "odev.pdf",
        "attachment; filename=\"x.pdf\"; filename*=UTF-8''%C3%96dev+1.pdf" to "Ödev+1.pdf",
        "attachment; filename=\"../../databases/x.db\"" to "x.db",
        "attachment; filename=\"..\\\\x.pdf\"" to "x.pdf",
        "attachment; filename=\"..\"" to "dosya",
        "" to "SinifDosyalari",
    ).forEach { (disposition, expected) -> assertEquals(disposition, expected, fileName(disposition, "/Sinif/1.10/SinifDosyalari?g50")) }

    @Test fun relativeTimes() {
        fun at(text: String) = Instant.parse(text).relative(christmasEve)
        assertEquals("yarın", at("2026-12-25T20:00:00Z"))
        assertEquals("yarın", at("2026-12-24T21:30:00Z")) // Past midnight in Istanbul.
        assertEquals("5 gün sonra", at("2026-12-29T01:00:00Z"))
        assertEquals("2 saat sonra", at("2026-12-24T11:30:00Z"))
        assertEquals("15 dakika önce", at("2026-12-24T08:45:00Z"))
        assertEquals("dün", at("2026-12-23T08:45:00Z"))
        assertEquals("3 gün önce", at("2026-12-21T08:45:00Z"))
    }
}
