package com.plainbee.app

import android.app.Application
import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.plainbee.data.GradePlan
import com.plainbee.data.Page
import com.plainbee.data.PageCache
import com.plainbee.data.PageStore
import com.plainbee.data.OBSSource
import com.plainbee.data.SampleNinova
import com.plainbee.data.Site
import com.plainbee.data.ninovaJson
import com.plainbee.session.Credentials
import com.plainbee.session.HtmlExtractor
import com.plainbee.session.LiveSite
import com.plainbee.session.SessionVault
import com.plainbee.ui.Downloads
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.time.Duration
import java.time.Instant

/** The state of the whole app. Lives as long as the process and is used on the main thread. */
class AppModel(private val context: Application) {
    enum class Phase { WELCOME, LIVE, SAMPLE }

    val scope = MainScope()
    val navigator = Navigator()
    val downloads = Downloads(this)

    var phase by mutableStateOf(Phase.WELCOME)
        private set
    var store: PageStore? = null
        private set

    /** Changes whenever visible pages should fetch again. */
    var reloadToken by mutableIntStateOf(0)
        private set
    var hasSavedCredentials by mutableStateOf(false)
        private set

    /** The site whose login is on screen. */
    var loginSite by mutableStateOf<Site?>(null)
        private set

    /** The user asked for automatic login but the password could not be read from the form. */
    var isAutoLoginFailurePresented by mutableStateOf(false)

    private val preferences = context.getSharedPreferences("app", Context.MODE_PRIVATE)
    private val vault = SessionVault(context)
    private val cache = PageCache(File(context.cacheDir, "pages"))
    private val extractor = HtmlExtractor(context)
    private val turnstile = Mutex()
    private val resources = HashMap<Page<*>, Resource<*>>()
    private var live: List<LiveSite> = emptyList()
    private var prefetching: Job? = null
    private var lastReload = Instant.now()

    private var plan by mutableStateOf(GradePlan())

    /** Expected grades of the GPA calculator. Kept between launches, except in sample mode. */
    var gradePlan: GradePlan
        get() = plan
        set(value) {
            plan = value
            if (phase == Phase.LIVE) preferences.edit { putString(GRADE_PLAN, ninovaJson.encodeToString(value)) }
        }

    private var prefersVegan by mutableStateOf(preferences.getBoolean(VEGAN_MENU, false))
    var isVegan: Boolean
        get() = prefersVegan
        set(value) {
            prefersVegan = value
            preferences.edit { putBoolean(VEGAN_MENU, value) }
        }

    init {
        if (preferences.getBoolean(SIGNED_IN, false)) {
            phase = Phase.LIVE
            hasSavedCredentials = vault.credentials != null
            startLive()
            prefetch()
        }
    }

    /** The shared state of a page, so going back to a screen shows it at once. */
    @Suppress("UNCHECKED_CAST")
    fun <T> resource(page: Page<T>): Resource<T> = resources.getOrPut(page) { Resource(page, this) } as Resource<T>

    fun requestLogin(site: Site = Site.NINOVA) {
        if (loginSite != null) return
        hasSavedCredentials = vault.credentials != null
        loginSite = site
    }

    fun cancelLogin() {
        loginSite = null
    }

    /** `typed` is null when the shared İTÜ session opened the site without asking; a saved password then stays. */
    fun loginFinished(typed: Credentials?, remembers: Boolean) {
        vault.credentials = if (remembers) typed ?: vault.credentials else null
        hasSavedCredentials = vault.credentials != null
        isAutoLoginFailurePresented = remembers && !hasSavedCredentials
        preferences.edit { putBoolean(SIGNED_IN, true) }
        CookieManager.getInstance().flush()
        loginSite = null
        if (phase != Phase.LIVE) {
            resources.clear()
            navigator.reset()
            startLive()
        }
        live.forEach { it.loginCompleted() }
        phase = Phase.LIVE
        reload()
    }

    fun forgetCredentials() {
        vault.credentials = null
        hasSavedCredentials = false
    }

    fun startSample() {
        val source = SampleNinova(
            sample = { name -> runCatching { context.assets.open("Samples/$name").bufferedReader().use { it.readText() } }.getOrNull() },
            sampleFile = ::samplePdf,
        )
        store = PageStore(source, cache = null, extractor = extractor)
        phase = Phase.SAMPLE
    }

    fun reload() {
        lastReload = Instant.now()
        reloadToken += 1
        prefetch()
    }

    /** Opening the app shows current data, but a quick app switch does not refetch everything. */
    fun becameActive() {
        if (phase == Phase.LIVE && Duration.between(lastReload, Instant.now()).seconds > 60) reload()
    }

    fun enteredBackground() = CookieManager.getInstance().flush()

    /**
     * Caches a week of menus, the exams and the graduation status in the background, so their screens open at once.
     * Failures stay silent: the screens load and report for themselves.
     */
    private fun prefetch() {
        prefetching?.cancel()
        val store = store ?: return
        if (phase != Phase.LIVE) return
        prefetching = scope.launch {
            // The other sites sign in through the session Ninova opens, and stay out of the way while the user logs in.
            val courses = resource(Page.courses)
            courses.load(asksForLogin = false)
            if (courses.error != null) return@launch
            quietly { store.cacheWeekOfMenus(isVegan, Instant.now()) }
            quietly { store.cache(Page.exams, Instant.now()) }
            quietly { store.cache(Page.graduation, Instant.now()) }
        }
    }

    private suspend fun quietly(work: suspend () -> Unit) = try {
        work()
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (_: Exception) {
    }

    /** Removes the session, credentials, cached pages and downloads from this phone. */
    fun signOut() {
        store?.close()
        live.forEach { it.close() }
        scope.coroutineContext.cancelChildren()
        phase = Phase.WELCOME
        plan = GradePlan()
        store = null
        live = emptyList()
        resources.clear()
        navigator.reset()
        preferences.edit(commit = true) {
            remove(SIGNED_IN)
            remove(GRADE_PLAN)
        }
        vault.clear()
        hasSavedCredentials = false
        cache.clear()
        LiveSite.downloads(context).deleteRecursively()
        // A login that is still running ends first, so it cannot leave its cookies behind.
        scope.launch {
            turnstile.withLock {
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
            }
        }
    }

    private fun startLive() {
        live = listOf(Site.NINOVA, Site.PORTAL, Site.OBS).map { LiveSite(it, context, vault, turnstile) }
        val (ninova, portal, obs) = live
        store = PageStore(ninova, mapOf(Site.PORTAL to portal, Site.OBS to OBSSource(obs)), cache, extractor)
        plan = preferences.getString(GRADE_PLAN, null)?.let { runCatching { ninovaJson.decodeFromString<GradePlan>(it) }.getOrNull() } ?: GradePlan()
    }

    private fun samplePdf(): File {
        val file = File(LiveSite.downloads(context).apply { mkdirs() }, "Ornek.pdf")
        val document = PdfDocument()
        val page = document.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        page.canvas.drawText("Örnek dosya", 60f, 90f, Paint().apply { textSize = 28f })
        document.finishPage(page)
        file.outputStream().use(document::writeTo)
        document.close()
        return file
    }

    private companion object {
        const val SIGNED_IN = "signedIn"
        const val GRADE_PLAN = "gradePlan"
        const val VEGAN_MENU = "veganMenu"
    }
}
