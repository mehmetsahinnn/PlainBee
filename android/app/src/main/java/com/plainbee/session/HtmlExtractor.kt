package com.plainbee.session

import android.annotation.SuppressLint
import android.content.Context
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import com.plainbee.data.Extractor
import com.plainbee.data.NinovaError
import com.plainbee.data.ninovaJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/** Runs `Extractors.js` over an HTML string in an offline web view. `DOMParser` never runs the page's own scripts. */
class HtmlExtractor(private val context: Context) : Extractor {
    private val source by lazy { context.assets.open("Extractors.js").bufferedReader().use { it.readText() } }
    private var view: WebView? = null

    override suspend fun run(name: String, html: String): String = withContext(Dispatchers.Main) {
        val script = """(() => { try { $source
            return JSON.stringify(Ninova[${quoted(name)}](new DOMParser().parseFromString(${quoted(html)}, 'text/html')));
        } catch (error) { return null; } })()"""
        val result = withTimeoutOrNull(15.seconds) { (view ?: create().also { view = it }).evaluate(script) }
        if (result == null) discard()
        if (result == null || result == "null") throw NinovaError.UnexpectedPage
        ninovaJson.decodeFromString<String>(result)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create() = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.blockNetworkLoads = true
        webViewClient = object : WebViewClient() {
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                discard()
                return true
            }
        }
    }

    private fun discard() {
        view?.destroy()
        view = null
    }
}
