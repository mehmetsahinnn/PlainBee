package com.plainbee

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.test.platform.app.InstrumentationRegistry
import com.plainbee.data.Site
import com.plainbee.session.Credentials
import com.plainbee.session.LoginForm
import com.plainbee.session.SessionVault
import com.plainbee.session.evaluate
import com.plainbee.session.quoted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val loginPage = "https://girisv3.itu.edu.tr/Login.aspx"

    /** Structure copied from İTÜ's login page, nested form and click handler included; only `onsubmit` is ours. */
    private val form = """
        <form method="post" action="./Login.aspx" id="form1" onsubmit="document.title =
            [ContentPlaceHolder1_tbUserName.value, ContentPlaceHolder1_tbPassword.value].join('|'); return false">
        <input type="hidden" name="__VIEWSTATE" id="__VIEWSTATE" value="x" />
        <input type="hidden" name="ctl00${'$'}ContentPlaceHolder1${'$'}hfAppName" id="ContentPlaceHolder1_hfAppName" value="Ninova" />
        <div class="login-box"><form><ul><li>
        <input name="ctl00${'$'}ContentPlaceHolder1${'$'}tbUserName" type="text" id="ContentPlaceHolder1_tbUserName" />
        <input name="ctl00${'$'}ContentPlaceHolder1${'$'}tbPassword" type="password" id="ContentPlaceHolder1_tbPassword" />
        <input type="submit" name="ctl00${'$'}ContentPlaceHolder1${'$'}btnLogin" value="Giriş / Login" onclick="disable();" id="ContentPlaceHolder1_btnLogin" />
        </li></ul></form></div></form>
        <script>function disable() { setTimeout(() => { document.getElementById('ContentPlaceHolder1_btnLogin').disabled = true; }, 10); return true; }</script>
    """

    /** A fake login page; nothing is sent over the network. */
    @SuppressLint("SetJavaScriptEnabled")
    private fun onPage(address: String, setUp: WebView.() -> Unit = {}, test: suspend (WebView) -> Unit) = runBlocking {
        withContext(Dispatchers.Main) {
            val view = WebView(context)
            view.settings.javaScriptEnabled = true
            view.settings.blockNetworkLoads = true
            view.setUp()
            view.loadDataWithBaseURL(address, form, "text/html", "utf-8", address)
            // Without this the "returns false" expectations below could pass on an empty page.
            val ready = "document.readyState === 'complete' && document.forms.length === 1 && location.href === ${quoted(address)}"
            var tries = 0
            while (view.evaluate(ready) != "true") {
                check(tries++ < 200) { "The page did not load" }
                delay(50)
            }
            test(view)
            view.destroy()
        }
    }

    private suspend fun WebView.pageTitle() = evaluate("document.title")

    @Test fun savedCredentialsAreSubmittedOnce() = onPage(loginPage) { view ->
        assertTrue(LoginForm.isWaiting(view))
        assertTrue(LoginForm.submit(Credentials("ornek", "gizli\"'1\\\u2028</script>"), view))
        delay(200)
        assertEquals(quoted("ornek|gizli\"'1\\\u2028</script>").replace("\u2028", "\\u2028").replace("<", "\\u003C"), view.pageTitle())
        assertFalse(LoginForm.isWaiting(view))
    }

    @Test fun credentialsNeverGoToAnotherSite() = listOf(
        "https://girisv3.itu.edu.tr.example.com/Login.aspx", "http://girisv3.itu.edu.tr/Login.aspx", "https://ninova.itu.edu.tr/Login.aspx",
    ).forEach { address ->
        var captured: Credentials? = null
        onPage(address, { LoginForm.capture(this) { captured = it } }) { view ->
            assertFalse(LoginForm.isWaiting(view))
            assertFalse(LoginForm.submit(Credentials("ornek", "gizli"), view))
            assertEquals("\"\"", view.pageTitle())
            assertEquals("\"undefined\"", view.evaluate("typeof ninovaCredentials"))
            type(view)
            delay(300)
            assertNull(captured)
        }
    }

    @Test fun typedCredentialsAreCapturedOnTheLoginPage() {
        var captured: Credentials? = null
        onPage(loginPage, { LoginForm.capture(this) { captured = it } }) { view ->
            type(view)
            repeat(40) { if (captured == null) delay(50) }
        }
        assertEquals(Credentials("ornek", "gizli"), captured)
    }

    private suspend fun type(view: WebView) {
        view.evaluate("ContentPlaceHolder1_tbUserName.value = 'ornek'; ContentPlaceHolder1_tbPassword.value = 'gizli'; ContentPlaceHolder1_btnLogin.click();")
    }

    @Test fun vaultKeepsAndClears() {
        val vault = SessionVault(context, "test-vault")
        val credentials = Credentials("ornek", "gizli-parola")
        try {
            vault.credentials = credentials
            assertEquals(credentials, SessionVault(context, "test-vault").credentials)
            val stored = context.getSharedPreferences("test-vault", 0).all.toString()
            assertFalse("ornek" in stored || "gizli" in stored)
            assertFalse("gizli" in credentials.toString())

            // A refusal by one site survives a restart, leaves the others alone and ends when a password is entered again.
            assertTrue(vault.refusals.isEmpty())
            vault.refusals += Site.PORTAL
            assertEquals(setOf(Site.PORTAL), SessionVault(context, "test-vault").refusals)
            vault.credentials = credentials
            assertTrue(vault.refusals.isEmpty())
        } finally {
            vault.clear()
        }
        assertNull(vault.credentials)
    }
}
