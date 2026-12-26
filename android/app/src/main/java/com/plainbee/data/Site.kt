package com.plainbee.data

import kotlinx.serialization.Serializable
import java.net.URI

/** The İTÜ sites this app reads. All sign in through the same İTÜ login page. */
@Serializable
enum class Site(val host: String, homePath: String) {
    NINOVA("ninova.itu.edu.tr", "/Kampus?1"),
    PORTAL("portal.itu.edu.tr", "/apps/default/"),

    /** Öğrenci Bilgi Sistemi. It serves its start page to everyone; only the token address asks for a login. */
    OBS("obs.itu.edu.tr", "/ogrenci/auth/jwt");

    /** A page that only opens with a valid session. */
    val homeUrl = "https://$host$homePath"

    /** Where the site hands out the bearer token its services want, if they want one. */
    val tokenPath: String? get() = if (this == OBS) "/ogrenci/auth/jwt" else null

    fun url(path: String) = "https://$host$path"

    /**
     * True for pages of this site that are only reachable with a valid session.
     * Without one Ninova goes to its login page, and the portal's services to `/public/error.aspx`.
     */
    fun isSignedIn(address: String?): Boolean {
        val uri = parse(address) ?: return false
        if (uri.scheme != "https" || uri.host != host) return false
        val path = uri.path.orEmpty().lowercase()
        return when (this) {
            NINOVA -> !path.startsWith("/login")
            PORTAL -> path.startsWith("/apps/")
            // Starting from `homeUrl`, the student pages are reached only after a login.
            OBS -> path.startsWith("/api/ogrenci/") || (path.startsWith("/ogrenci/") && !path.startsWith("/ogrenci/auth/login"))
        }
    }

    companion object {
        /** Query strings of these sites are not always valid URIs, and only the part before them matters here. */
        fun parse(address: String?): URI? = address?.let { runCatching { URI(it.substringBefore('?').substringBefore('#')) }.getOrNull() }
    }
}
