package com.plainbee.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.plainbee.app.AppModel
import com.plainbee.app.Route
import com.plainbee.app.Tab
import com.plainbee.data.Page

@Composable
fun RootScreen(app: AppModel) = CompositionLocalProvider(LocalApp provides app) {
    val context = LocalContext.current
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (app.phase == AppModel.Phase.WELCOME) WelcomeScreen() else MainTabs()
        app.navigator.webPage?.let { page ->
            NinovaWebScreen(page) {
                app.navigator.webPage = null
                app.reload() // An assignment may have been handed in.
            }
        }
        app.loginSite?.let { LoginScreen(it) }
    }
    app.downloads.finished?.let { file ->
        LaunchedEffect(file) {
            app.downloads.finished = null
            app.downloads.open(file, context)
        }
    }
    DownloadErrorDialog(app.downloads)
    if (app.isAutoLoginFailurePresented) {
        val close = { app.isAutoLoginFailurePresented = false }
        AlertDialog(
            close, confirmButton = { TextButton(close) { Text("Tamam") } }, title = { Text("Otomatik giriş açılamadı") },
            text = { Text("Giriş yapıldı ama şifre saklanamadı. Oturum dolunca yeniden giriş yapman gerekecek.") },
        )
    }
}

@Composable
private fun WelcomeScreen() {
    val app = LocalApp.current
    Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Icon(Icons.Filled.School, null, Modifier.size(72.dp), MaterialTheme.colorScheme.primary)
        Text("PlainBee", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        Text(
            "Duyuruların, ödevlerin, notların ve ders dosyaların tek yerde.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.weight(1f))
        Button({ app.requestLogin() }, Modifier.fillMaxWidth()) { Text("İTÜ hesabınla giriş yap") }
        TextButton(app::startSample) { Text("Örnek verilerle dene") }
    }
}

@Composable
private fun MainTabs() {
    val navigator = LocalApp.current.navigator
    val states = rememberSaveableStateHolder()
    val backdrop = rememberBackdrop()
    BackHandler(navigator.canGoBack, navigator::back)
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBottomSpace provides islandBarSpace()) {
            AnimatedContent(navigator.current, Modifier.fillMaxSize().recordedIn(backdrop, MaterialTheme.colorScheme.background), transitionSpec = {
                val direction = if (initialState.tab != targetState.tab) 0 else targetState.depth.compareTo(initialState.depth)
                (fadeIn() + slideInHorizontally { it / 8 * direction }) togetherWith (fadeOut() + slideOutHorizontally { -it / 8 * direction })
            }) { entry ->
                // Keeps scroll positions while another screen is on top.
                states.SaveableStateProvider("${entry.tab}/${entry.depth}/${entry.route.hashCode()}") { Screen(entry.route) }
            }
        }
        CompositionLocalProvider(LocalBackdrop provides backdrop) { IslandBar(navigator.tab, navigator::select, Modifier.align(Alignment.BottomCenter)) }
    }
}

@Composable
private fun Screen(route: Route) = when (route) {
    is Route.Root -> when (route.tab) {
        Tab.HOME -> HomeScreen()
        Tab.COURSES -> CoursesScreen()
        Tab.ANNOUNCEMENTS -> AnnouncementsScreen(Page.announcements)
        Tab.MENU -> MenuScreen()
    }
    is Route.CoursePage -> CourseScreen(route.course)
    is Route.Announcement -> AnnouncementScreen(route.path)
    is Route.Assignment -> AssignmentScreen(route.path)
    is Route.CourseAnnouncements -> AnnouncementsScreen(remember(route) { Page.announcements(route.course) })
    is Route.CourseAssignments -> AssignmentsScreen(remember(route) { Page.assignments(route.course) })
    is Route.Files -> FilesScreen(route.path, route.title)
    is Route.Grades -> GradesScreen(route.course)
    is Route.Attendance -> AttendanceScreen(route.course)
    is Route.Info -> CourseInfoScreen(route.course)
    Route.Graduation -> GraduationScreen()
    Route.GradePlanner -> GradePlannerScreen()
    is Route.RequirementOptions -> RequirementScreen(route.requirement)
    Route.Settings -> SettingsScreen()
}

@Composable
private fun SettingsScreen() {
    val app = LocalApp.current
    var isConfirming by remember { mutableStateOf(false) }
    ListScreen("Ayarlar", onRefresh = null) {
        if (app.phase == AppModel.Phase.SAMPLE) {
            section(footer = "Şu an uydurma örnek veriler gösteriliyor.") {
                row({ app.requestLogin() }) { Tinted("İTÜ hesabınla giriş yap") }
            }
        } else {
            section(footer = "Şifren yalnızca bu telefonda, şifreli olarak durur ve yalnızca İTÜ giriş sayfasına gönderilir.") {
                row { LabeledRow("Otomatik giriş", if (app.hasSavedCredentials) "Açık" else "Kapalı") }
                if (app.hasSavedCredentials) row(app::forgetCredentials) { Tinted("Kayıtlı şifreyi sil") }
            }
        }
        section { row({ isConfirming = true }) { Text("Çıkış yap", color = MaterialTheme.colorScheme.error) } }
    }
    if (isConfirming) {
        AlertDialog(
            { isConfirming = false }, title = { Text("Çıkış yapılsın mı?") },
            text = { Text("Oturum, kayıtlı şifre ve indirilen veriler bu telefondan silinir.") },
            confirmButton = {
                TextButton({
                    isConfirming = false
                    app.signOut()
                }) { Text("Çıkış yap", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ isConfirming = false }) { Text("Vazgeç") } },
        )
    }
}
