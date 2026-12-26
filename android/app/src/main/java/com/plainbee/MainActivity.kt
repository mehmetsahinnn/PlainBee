package com.plainbee

import android.app.Application
import android.app.LocaleManager
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import com.plainbee.app.AppModel
import com.plainbee.ui.NinovaTheme
import com.plainbee.ui.RootScreen

class PlainBeeApp : Application() {
    val model by lazy { AppModel(this) }

    override fun onCreate() {
        super.onCreate()
        // The app is Turkish throughout, so the system's date picker should be too.
        getSystemService(LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags("tr-TR")
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = (application as PlainBeeApp).model
        setContent {
            // Repeated when the theme changes, so the status bar stays readable.
            val isDark = isSystemInDarkTheme()
            DisposableEffect(isDark) {
                enableEdgeToEdge()
                onDispose {}
            }
            LifecycleStartEffect(Unit) {
                app.becameActive()
                onStopOrDispose { app.enteredBackground() }
            }
            NinovaTheme { RootScreen(app) }
        }
    }
}
