package com.plainbee.session

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebSettings
import com.plainbee.data.NinovaError
import com.plainbee.data.NinovaSource
import com.plainbee.data.Site
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.Charset
import java.util.UUID

/**
 * Reads one İTÜ site with the user's own session. Only GET requests are made here, with the cookies the web views
 * share; the single POST is İTÜ's own login form when saved credentials are used.
 */
class LiveSite(
    val site: Site,
    private val context: Context,
    private val vault: SessionVault,
    /** Shared by all sites, so they sign in one after another and a wrong password is not submitted by all at once. */
    private val turnstile: Mutex,
) : NinovaSource {
    private class SessionEnded : Exception()

    // Changed on the main thread only.
    private var needsLogin = false
    private var renewals = 0

    @Volatile
    private var isClosed = false

    /** Never leaves this object: not cached, not logged. */
    @Volatile
    private var token: String? = null

    /** A visible login on one site can renew the shared İTÜ session, so every site may try again. */
    fun loginCompleted() {
        needsLogin = false
    }

    /** After signing out, an answer that arrives late must not bring its cookies back. */
    fun close() {
        isClosed = true
        token = null
    }

    override suspend fun text(path: String): String = withSession { fetch(path) }

    override suspend fun download(path: String): File = withSession {
        val connection = open(path)
        try {
            if (connection.responseCode != 200) throw NinovaError.Server(connection.responseCode)
            val disposition = connection.getHeaderField("Content-Disposition").orEmpty()
            // A page instead of a file means the session is over.
            if (connection.contentType.orEmpty().startsWith("text/html") && !disposition.startsWith("attachment", ignoreCase = true)) throw SessionEnded()
            val folder = File(downloads(context), UUID.randomUUID().toString()).apply { mkdirs() }
            File(folder, fileName(disposition, path)).also { file -> connection.inputStream.use { input -> file.outputStream().use(input::copyTo) } }
        } finally {
            connection.disconnect()
        }
    }

    // MARK: Session

    /** Runs `work` in the open session. If it turns out to be over, renews it once and retries. */
    private suspend fun <T> withSession(work: () -> T): T = withContext(Dispatchers.Main.immediate) {
        if (needsLogin) throw NinovaError.LoginRequired
        val seen = renewals
        try {
            attempt(work)
        } catch (_: SessionEnded) {
            renew(seen)
            try {
                attempt(work)
            } catch (_: SessionEnded) {
                throw NinovaError.UnexpectedPage
            }
        }
    }

    private suspend fun <T> attempt(work: () -> T): T = withContext(Dispatchers.IO) {
        try {
            work()
        } catch (error: java.io.IOException) {
            throw NinovaError.of(error)
        }
    }

    /** Signs in without any visible screen, or throws `LoginRequired`. */
    private suspend fun renew(seen: Int) = turnstile.withLock {
        if (needsLogin) throw NinovaError.LoginRequired
        if (renewals != seen) return@withLock // Another request already did it.
        // Leaving a screen must not interrupt a login whose outcome decides whether the password may be used again.
        withContext(NonCancellable) {
            signIn()
            // Written out now, so the session is not lost if the app is killed before the system saves it.
            withContext(Dispatchers.IO) { CookieManager.getInstance().flush() }
        }
        token = null
        renewals += 1
    }

    private suspend fun signIn() = HiddenBrowser(context).use { browser ->
        browser.open(site.homeUrl)
        if (browser.landing(site) == HiddenBrowser.Landing.SITE) return@use
        val credentials = vault.credentials
        if (credentials == null || site in vault.refusals || !LoginForm.submit(credentials, browser.view)) {
            needsLogin = true
            throw NinovaError.LoginRequired
        }
        if (browser.landing(site) == HiddenBrowser.Landing.LOGIN_FORM) {
            // Rejected: never submit these credentials here again, so the account is not locked.
            // The other sites may refuse for their own reasons, which must not end Ninova's automatic login.
            if (site == Site.NINOVA) vault.credentials = null else vault.refusals += site
            needsLogin = true
            throw NinovaError.LoginRequired
        }
    }

    // MARK: Requests

    private fun fetch(path: String): String {
        val tokenPath = site.tokenPath
        if (tokenPath == null) {
            // The portal's ASP.NET services answer with JSON only when asked this way.
            val headers = if (site == Site.PORTAL) mapOf("Content-Type" to "application/json; charset=utf-8") else emptyMap()
            return read(path, headers).ok()
        }
        fun authorized(token: String) = read(path, mapOf("Authorization" to "Bearer $token"))
        fun renewToken() = read(tokenPath).ok().trim().trim('"').also { token = it }

        var response = authorized(token ?: renewToken())
        if (response.status == 401) response = authorized(renewToken())
        if (response.status == 401) {
            token = null
            throw SessionEnded()
        }
        return response.ok()
    }

    private class Response(val status: Int, private val text: String) {
        fun ok(): String = if (status == 200) text else throw NinovaError.Server(status)
    }

    private fun read(path: String, headers: Map<String, String> = emptyMap()): Response {
        val connection = open(path, headers)
        try {
            val status = connection.responseCode
            val charset = connection.contentType?.substringAfter("charset=", "")?.trim(' ', '"')?.takeIf(String::isNotEmpty)
                ?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
            val stream = if (status == 200) connection.inputStream else connection.errorStream
            return Response(status, stream?.use { it.readBytes().toString(charset) }.orEmpty())
        } finally {
            connection.disconnect()
        }
    }

    /** Follows redirects only within the signed-in part of this site. Any other one means the session is over. */
    private fun open(path: String, headers: Map<String, String> = emptyMap()): HttpURLConnection {
        val cookies = CookieManager.getInstance()
        var address = site.url(path)
        repeat(MAX_REDIRECTS) {
            if (!site.isSignedIn(address)) throw SessionEnded()
            val connection = URL(address).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 25_000
            connection.setRequestProperty("User-Agent", WebSettings.getDefaultUserAgent(context))
            connection.setRequestProperty("Accept-Language", "tr-TR,tr;q=0.9")
            cookies.getCookie(address)?.let { connection.setRequestProperty("Cookie", it) }
            headers.forEach(connection::setRequestProperty)

            val status = connection.responseCode
            if (!isClosed) {
                connection.headerFields.filterKeys { it.equals("Set-Cookie", ignoreCase = true) }.values.flatten().forEach { cookies.setCookie(address, it) }
            }
            if (status !in 300..399 || status == 304) return connection
            val location = connection.getHeaderField("Location")
            connection.disconnect()
            address = URL(URL(address), location ?: throw NinovaError.Server(status)).toString()
        }
        throw NinovaError.UnexpectedPage
    }

    companion object {
        private const val MAX_REDIRECTS = 10

        fun downloads(context: Context) = File(context.cacheDir, "downloads")
    }
}

/** The name a server suggests for a download, reduced to something safe to create. */
fun fileName(disposition: String, path: String): String {
    val extended = Regex("filename\\*\\s*=\\s*([\\w-]+)'[^']*'([^;]+)", RegexOption.IGNORE_CASE).find(disposition)?.let { match ->
        runCatching { java.net.URLDecoder.decode(match.groupValues[2].trim().replace("+", "%2B"), match.groupValues[1]) }.getOrNull()
    }
    val plain = Regex("filename\\s*=\\s*(?:\"([^\"]*)\"|([^;]+))", RegexOption.IGNORE_CASE).find(disposition)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
    val name = (extended ?: plain ?: path.substringBefore('?')).substringAfterLast('/').substringAfterLast('\\')
        .filterNot { it.isISOControl() || it in ":*?\"<>|" }.trim().trimStart('.')
    return name.takeLast(120).ifEmpty { "dosya" }
}
