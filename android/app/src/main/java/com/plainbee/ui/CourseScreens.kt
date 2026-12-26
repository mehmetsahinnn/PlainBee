package com.plainbee.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.LazyListScope
import com.plainbee.app.Resource
import com.plainbee.app.Route
import com.plainbee.app.Tab
import com.plainbee.app.WebPage
import com.plainbee.app.AppModel
import com.plainbee.data.Course
import com.plainbee.data.Exam
import com.plainbee.data.ExamCalendar
import com.plainbee.data.LabeledSection
import com.plainbee.data.NinovaError
import com.plainbee.data.Page
import com.plainbee.data.Site
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.time.Instant

@Composable
fun HomeScreen() {
    val app = LocalApp.current
    val assignments = remember(app.phase) { app.resource(Page.assignments) }
    val announcements = remember(app.phase) { app.resource(Page.announcements) }
    val load: suspend () -> Unit = {
        coroutineScope {
            launch { assignments.load() }
            launch { announcements.load() }
        }
    }
    LaunchedEffect(app.phase, app.reloadToken) { load() }
    val error = assignments.error ?: announcements.error
    val hasNothing = assignments.value == null && announcements.value == null
    ListScreen(
        "PlainBee", load,
        actions = { GlassButton({ app.navigator.push(Route.Settings) }) { Icon(Icons.Outlined.Settings, "Ayarlar") } },
        placeholder = if (hasNothing) ({ PagePlaceholder(error, retry = load) }) else null,
    ) {
        (assignments.snapshot?.date ?: announcements.snapshot?.date)?.let { date -> error?.let { staleNotice(it, date) } }
        assignments.value?.let { items ->
            section("Yaklaşan teslimler") {
                if (items.isEmpty()) row { EmptyRow(Icons.Outlined.CheckCircle, "Yaklaşan teslim yok") }
                items.forEach { assignmentRow(it, app) }
            }
        }
        announcements.value?.let { items ->
            section("Son duyurular") {
                if (items.isEmpty()) row { EmptyRow(Icons.Outlined.Campaign, "Duyuru yok") }
                items.take(4).forEach { announcementRow(it, app) }
                if (items.size > 4) row({ app.navigator.select(Tab.ANNOUNCEMENTS) }) { Tinted("Tüm duyurular") }
            }
        }
    }
}

/** The courses, the way to the degree, the final exams, and the open assignments of all courses. */
@Composable
fun CoursesScreen() {
    val app = LocalApp.current
    val courses = remember(app.phase) { app.resource(Page.courses) }
    val assignments = remember(app.phase) { app.resource(Page.assignments) }
    val exams = remember(app.phase) { app.resource(Page.exams) }
    val load: suspend () -> Unit = {
        coroutineScope {
            launch { courses.load() }
            launch { assignments.load() }
            // The exams come from OBS. Its login is offered in their section instead of covering this screen.
            launch { exams.load(asksForLogin = false) }
        }
    }
    LaunchedEffect(app.phase, app.reloadToken) { load() }
    val error = courses.error ?: assignments.error
    ListScreen("Dersler", load) {
        (courses.snapshot?.date ?: assignments.snapshot?.date)?.let { date -> error?.let { staleNotice(it, date) } }
        if (courses.value == null && assignments.value == null) {
            item { Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { PagePlaceholder(error, retry = load) } }
        }
        courses.value?.let { items ->
            section {
                if (items.isEmpty()) row { EmptyRow(Icons.AutoMirrored.Outlined.MenuBook, "Ders yok") }
                items.forEach { course -> row({ app.navigator.push(Route.CoursePage(course)) }) { CourseLines(course) } }
            }
        }
        section {
            row({ app.navigator.push(Route.Graduation) }) { IconLabel(Icons.Outlined.School, "Mezuniyetime ne kaldı?") }
            row({ app.navigator.push(Route.GradePlanner) }) { IconLabel(Icons.Outlined.Calculate, "Ortalama hesapla") }
        }
        examSection(exams, app)
        assignments.value?.let { items ->
            section("Ödevler", footer = "Süresi geçmiş ödevler ders sayfalarında.") {
                if (items.isEmpty()) row { EmptyRow(Icons.Outlined.CheckCircle, "Ödev yok") }
                items.forEach { assignmentRow(it, app) }
            }
        }
    }
}

@Composable
private fun CourseLines(course: Course) {
    val app = LocalApp.current
    val info = remember(course, app.phase) { app.resource(Page.info(course)) }
    LaunchedEffect(info) { info.loadOnce() }
    Lines {
        Headline(course.code)
        info.value?.name?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Caption(course.className)
    }
}

private fun LazyListScope.examSection(resource: Resource<ExamCalendar>, app: AppModel) {
    val now = Instant.now()
    val snapshot = resource.snapshot
    val error = resource.error
    section("Finaller", footer = if (error != null && snapshot != null) "Güncellenemedi, son veri: ${snapshot.date.short()}" else null) {
        if (snapshot != null) {
            val exams = snapshot.value.upcoming(now)
            if (exams.isEmpty()) row { EmptyRow(Icons.Outlined.Event, "Yaklaşan final yok") }
            exams.forEach { exam -> row { ExamLines(exam, now) } }
        } else if (error == NinovaError.LoginRequired) {
            row({ app.requestLogin(Site.OBS) }) { IconLabel(Icons.Outlined.AccountCircle, "Görmek için OBS'e giriş yap") }
        } else if (error != null) {
            row { Warning(error.message.orEmpty()) }
        } else {
            row { Box(Modifier.fillMaxWidth(), Alignment.Center) { CircularProgressIndicator() } }
        }
    }
}

@Composable
private fun ExamLines(exam: Exam, now: Instant) = Lines {
    Headline(exam.name)
    Tinted(exam.code)
    val start = exam.start
    if (start == null) {
        Secondary("Tarih açıklanmadı")
    } else {
        Text("${start.day()} · ${start.time()}${exam.end?.let { "–${it.time()}" }.orEmpty()}", style = MaterialTheme.typography.bodyMedium)
    }
    val countdown = when (val days = start?.calendarDays(now)) {
        null -> null
        0L -> "Bugün"
        1L -> "Yarın"
        else -> if (days > 0) "$days gün sonra" else null
    }
    listOfNotNull(countdown, exam.place).joinToString(" · ").ifEmpty { null }?.let { Caption(it) }
}

@Composable
fun CourseScreen(course: Course) {
    val navigator = LocalApp.current.navigator
    ListScreen(course.code, onRefresh = null) {
        section {
            row({ navigator.push(Route.CourseAnnouncements(course)) }) { IconLabel(Icons.Outlined.Campaign, "Duyurular") }
            row({ navigator.push(Route.CourseAssignments(course)) }) { IconLabel(Icons.AutoMirrored.Outlined.Assignment, "Ödevler") }
            row({ navigator.push(Route.Grades(course)) }) { IconLabel(Icons.Outlined.BarChart, "Notlar") }
            row({ navigator.push(Route.Attendance(course)) }) { IconLabel(Icons.Outlined.HowToReg, "Yoklama") }
        }
        section("Dosyalar") {
            row({ navigator.push(Route.Files("${course.path}/SinifDosyalari", "Sınıf dosyaları")) }) { IconLabel(Icons.Outlined.Folder, "Sınıf dosyaları") }
            row({ navigator.push(Route.Files("${course.path}/DersDosyalari", "Ders dosyaları")) }) { IconLabel(Icons.Outlined.FolderShared, "Ders dosyaları") }
        }
        section { row({ navigator.push(Route.Info(course)) }) { IconLabel(Icons.Outlined.Info, "Ders bilgileri") } }
        section("Ninova sayfasında aç") {
            row({ navigator.webPage = WebPage("${course.path}/MesajPanosu", "Mesaj panosu") }) { IconLabel(Icons.Outlined.Forum, "Mesaj panosu") }
            row({ navigator.webPage = WebPage("${course.path}/UzaktanEgitim", "Uzaktan eğitim") }) { IconLabel(Icons.Outlined.Videocam, "Uzaktan eğitim") }
        }
    }
}

@Composable
fun GradesScreen(course: Course) = PageScreen(
    Page.grades(course), "Notlar", empty = Icons.Outlined.BarChart to "Not yok", isEmpty = { it.items.isEmpty() },
) { book ->
    book.items.forEach { grade ->
        section {
            row {
                LabeledRow({ Headline(grade.name) }) { Text(grade.value ?: "–", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
            }
            grade.note?.let { note -> row { Secondary(note) } }
            grade.stats.forEach { stat -> row { LabeledRow(stat.label, stat.value) } }
        }
    }
    book.average?.let { average -> section { row { LabeledRow(average.label, average.value, bold = true) } } }
}

@Composable
fun AttendanceScreen(course: Course) = PageScreen(
    Page.attendance(course), "Yoklama", empty = Icons.Outlined.HowToReg to "Yoklama bilgisi yok", isEmpty = { it.isEmpty() },
) { sections ->
    labeledSections(sections)
    item { Footer("Değerler Ninova'da göründüğü gibidir. Hangi yoklamanın geçerli olduğunu dersin hocası belirler.") }
}

@Composable
fun CourseInfoScreen(course: Course) = PageScreen(
    Page.info(course), "Ders bilgileri", empty = Icons.Outlined.Info to "Bilgi yok", isEmpty = { it.sections.isEmpty() },
) { labeledSections(it.sections) }

private fun LazyListScope.labeledSections(sections: List<LabeledSection>) = sections.forEach { section ->
    section(section.title) {
        section.items.forEach { item ->
            row {
                if (item.value.length > 40) {
                    Lines {
                        Text(item.label, style = MaterialTheme.typography.titleSmall)
                        Secondary(item.value)
                    }
                } else {
                    LabeledRow(item.label, item.value)
                }
            }
        }
    }
}
