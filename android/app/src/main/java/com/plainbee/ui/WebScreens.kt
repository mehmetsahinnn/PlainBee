package com.plainbee.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.plainbee.app.AppModel
import com.plainbee.app.WebPage
import com.plainbee.data.NinovaError
import com.plainbee.data.Site
import com.plainbee.session.Credentials
import com.plainbee.session.LoginForm
import com.plainbee.session.LoginNavigation

/** Loading and failure state of a visible web page, so a failed load is never just a blank screen. */
private class WebStatus {
    var isLoading by mutableStateOf(true)
    var error by mutableStateOf<NinovaError?>(null)

    /** Changing the attempt recreates the web view. */
    var attempt by mutableIntStateOf(0)

    fun committed() {
        isLoading = false
    }

    fun failed(failure: NinovaError) {
        isLoading = false
        error = failure
    }

    fun retry() {
        isLoading = true
        error = null
        attempt += 1
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebScreen(title: String, onClose: () -> Unit, top: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    BackHandler(onBack = onClose)
    Scaffold(topBar = {
        TopAppBar({ Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }, navigationIcon = {
            IconButton(onClose) { Icon(Icons.Outlined.Close, "Kapat") }
        })
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            top()
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Browser(status: WebStatus, setUp: WebView.() -> Unit) = Box(Modifier.fillMaxSize().clipToBounds()) { // A web view draws outside its frame.
    key(status.attempt) {
        AndroidView({ context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                setUp()
            }
        }, Modifier.fillMaxSize(), onRelease = { it.destroy() })
    }
    val error = status.error
    if (error != null) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(32.dp), Alignment.Center) {
            Notice(Icons.Outlined.CloudOff, "Sayfa açılamadı", error.message) { OutlinedButton(status::retry) { Text("Tekrar dene") } }
        }
    } else if (status.isLoading) {
        CircularProgressIndicator(Modifier.align(Alignment.Center))
    }
}

// MARK: Login

/** İTÜ's real login page, on the way to `site`. The password is kept only if the user turns the switch on. */
@Composable
fun LoginScreen(site: Site) {
    val app = LocalApp.current
    var remembers by remember { mutableStateOf(app.hasSavedCredentials) }
    val status = remember { WebStatus() }
    WebScreen("İTÜ girişi", app::cancelLogin, top = {
        Row(
            Modifier.fillMaxWidth().toggleable(remembers, role = Role.Switch) { remembers = it }.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Otomatik giriş", style = MaterialTheme.typography.bodyLarge)
                Caption("Şifremi bu telefonda şifreli olarak sakla")
            }
            Switch(remembers, null)
        }
    }) {
        Browser(status) {
            var typed: Credentials? = null
            var isDone = false
            LoginForm.capture(this) { typed = it }
            webViewClient = object : LoginNavigation() {
                override fun onCommitted(address: String) {
                    status.committed()
                    if (isDone || !site.isSignedIn(address)) return
                    isDone = true
                    this@Browser.visibility = View.INVISIBLE // OBS lands on its bare token, which is nothing to look at.
                    app.loginFinished(typed, remembers)
                }

                override fun onFailed(failure: NinovaError) = status.failed(failure)
            }
            loadUrl(site.homeUrl)
        }
    }
}

// MARK: Ninova's own pages

/** Ninova's own page inside the app, for the things this app does not reimplement, such as handing in an assignment. */
@Composable
fun NinovaWebScreen(page: WebPage, onClose: () -> Unit) {
    val app = LocalApp.current
    val status = remember { WebStatus() }
    WebScreen(page.title, onClose) {
        if (app.phase == AppModel.Phase.SAMPLE) {
            Box(Modifier.fillMaxSize().padding(32.dp), Alignment.Center) {
                Notice(Icons.Outlined.Language, "Örnek modda açılmaz", "Bu bölüm Ninova'nın gerçek sayfasını açar. Önce giriş yapman gerekir.")
            }
            return@WebScreen
        }
        // The page waits for an answer to its file field, also when nothing was chosen.
        var pending by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
        fun answer(files: List<Uri>) {
            pending?.onReceiveValue(files.toTypedArray().takeIf { it.isNotEmpty() })
            pending = null
        }
        val one = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { answer(listOfNotNull(it)) }
        val several = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { answer(it) }
        val choose by rememberUpdatedState { callback: ValueCallback<Array<Uri>>, multiple: Boolean ->
            answer(emptyList())
            pending = callback
            // Every type is offered; Ninova itself checks what the assignment accepts.
            try {
                (if (multiple) several else one).launch(arrayOf("*/*"))
            } catch (_: ActivityNotFoundException) {
                answer(emptyList())
            }
        }
        Browser(status) {
            webViewClient = object : LoginNavigation() {
                override fun onCommitted(address: String) = status.committed()
                override fun onFailed(failure: NinovaError) = status.failed(failure)

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (request.url.scheme == "https") return false
                    // Unencrypted pages and links of other apps, such as a video call, open outside.
                    if (request.isForMainFrame) openOutside(request.url)
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() { // Also shows the page's own confirmations.
                override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                    choose(callback, params.mode == FileChooserParams.MODE_OPEN_MULTIPLE)
                    return true
                }
            }
            setDownloadListener { address, _, _, _, _ ->
                val home = "https://${Site.NINOVA.host}"
                if (address.startsWith("$home/")) app.downloads.start(address.removePrefix(home)) else openOutside(Uri.parse(address))
            }
            loadUrl(Site.NINOVA.url(page.path))
        }
    }
}

/** Only for addresses a browser or another app is meant to receive from a web page. */
private fun WebView.openOutside(address: Uri) {
    if (address.scheme?.lowercase() in setOf(null, "intent", "file", "content", "javascript", "data", "about", "blob")) return
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, address).addCategory(Intent.CATEGORY_BROWSABLE))
    } catch (_: ActivityNotFoundException) {
    }
}
