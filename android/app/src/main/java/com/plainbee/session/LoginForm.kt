package com.plainbee.session

import android.net.Uri
import android.webkit.WebView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.plainbee.data.ninovaJson
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonPrimitive
import kotlin.coroutines.resume

/**
 * The only code that touches İTÜ's login form. Every script checks the host first,
 * so credentials can only be typed into, or read from, https://girisv3.itu.edu.tr.
 */
object LoginForm {
    const val HOST = "girisv3.itu.edu.tr"
    private const val ORIGIN = "https://$HOST"
    private const val CHANNEL = "ninovaCredentials"

    private const val GUARD_HOST = "if (location.protocol !== 'https:' || location.host !== '$HOST') return false;"
    private const val FIELDS = """
        const password = document.querySelector('input[type=password]');
        const form = password && password.form;
        const username = form && form.querySelector('input[type=text], input[type=email]');
    """

    /** True once the page shows a login form that this app has not submitted yet. */
    suspend fun isWaiting(view: WebView): Boolean = view.evaluate(
        """(() => { $GUARD_HOST
            return document.readyState !== 'loading' && !window.ninovaSubmitted && !!document.querySelector('input[type=password]');
        })()""",
    ) == "true"

    suspend fun submit(credentials: Credentials, view: WebView): Boolean = view.evaluate(
        """(() => { $GUARD_HOST $FIELDS
            const button = form && form.querySelector('input[type=submit], button[type=submit]');
            if (!username || !button) return false;
            username.value = ${quoted(credentials.username)};
            password.value = ${quoted(credentials.password)};
            window.ninovaSubmitted = true;
            button.click();
            return true;
        })()""",
    ) == "true"

    /** Reports what the user typed when they submit the form themselves. Both ends exist only on the login page. */
    fun capture(view: WebView, onSubmit: (Credentials) -> Unit) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        ) return
        WebViewCompat.addWebMessageListener(view, CHANNEL, setOf(ORIGIN)) { _, message, origin, isMainFrame, _ ->
            if (isMainFrame && isLoginPage(origin)) message.data?.let(::parse)?.let(onSubmit)
        }
        val script = """(() => { $GUARD_HOST
            const channel = window.$CHANNEL;
            document.addEventListener('submit', () => { $FIELDS
                if (username && password.value) channel.postMessage(JSON.stringify({ username: username.value, password: password.value }));
            }, true);
        })();"""
        WebViewCompat.addDocumentStartJavaScript(view, script, setOf(ORIGIN))
    }

    private fun isLoginPage(origin: Uri) = origin.scheme == "https" && origin.host == HOST

    private fun parse(message: String): Credentials? =
        runCatching { ninovaJson.decodeFromString<Credentials>(message) }.getOrNull()?.takeIf { it.username.isNotEmpty() }
}

/** A JavaScript string literal. */
fun quoted(text: String) = JsonPrimitive(text).toString()

suspend fun WebView.evaluate(script: String): String? = suspendCancellableCoroutine { continuation ->
    evaluateJavascript(script) { if (continuation.isActive) continuation.resume(it) }
}
