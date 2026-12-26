package com.plainbee.session

import android.annotation.SuppressLint
import android.content.Context
import android.net.http.SslError
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.plainbee.data.NinovaError
import com.plainbee.data.Site
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** A web view nobody sees, for the redirects and the form of İTÜ's login. Used on the main thread. */
class HiddenBrowser(context: Context) {
    enum class Landing { SITE, LOGIN_FORM }

    private var committed: String? = null
    private var error: NinovaError? = null

    @SuppressLint("SetJavaScriptEnabled")
    val view = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        webViewClient = object : LoginNavigation() {
            override fun onCommitted(address: String) {
                committed = address
            }

            override fun onFailed(failure: NinovaError) {
                error = failure
            }
        }
    }

    fun open(address: String) = view.loadUrl(address)

    /** Waits until the redirects end on the site or on İTÜ's login form. */
    suspend fun landing(site: Site): Landing = try {
        withTimeout(30.seconds) {
            while (true) {
                delay(100.milliseconds)
                error?.let { throw it }
                if (site.isSignedIn(committed)) return@withTimeout Landing.SITE
                if (Site.parse(committed)?.host == LoginForm.HOST && LoginForm.isWaiting(view)) return@withTimeout Landing.LOGIN_FORM
            }
            @Suppress("UNREACHABLE_CODE")
            throw NinovaError.Timeout
        }
    } catch (_: TimeoutCancellationException) {
        throw NinovaError.Timeout
    }

    suspend fun use(work: suspend (HiddenBrowser) -> Unit) = try {
        work(this)
    } finally {
        view.stopLoading()
        view.destroy()
    }
}

/** Reports where the main page really arrived, after all redirects, and why it could not be loaded. */
abstract class LoginNavigation : WebViewClient() {
    abstract fun onCommitted(address: String)
    abstract fun onFailed(failure: NinovaError)

    override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = onCommitted(url)

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) onFailed(failure(error.errorCode))
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.cancel() // An untrusted certificate is never accepted.
        onFailed(NinovaError.UntrustedNetwork)
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        onFailed(NinovaError.Timeout)
        return true
    }

    companion object {
        fun failure(code: Int): NinovaError = when (code) {
            ERROR_TIMEOUT -> NinovaError.Timeout
            ERROR_FAILED_SSL_HANDSHAKE -> NinovaError.UntrustedNetwork
            else -> NinovaError.Offline
        }
    }
}
