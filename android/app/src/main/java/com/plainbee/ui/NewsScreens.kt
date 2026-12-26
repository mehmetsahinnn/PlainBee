package com.plainbee.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.plainbee.app.AppModel
import com.plainbee.app.Route
import com.plainbee.app.WebPage
import com.plainbee.data.Announcement
import com.plainbee.data.Assignment
import com.plainbee.data.Page
import com.plainbee.data.TextRun
import java.time.Duration
import java.time.Instant

// MARK: Announcements

@Composable
fun AnnouncementsScreen(page: Page<List<Announcement>>) {
    val app = LocalApp.current
    PageScreen(page, "Duyurular", empty = Icons.Outlined.Campaign to "Duyuru yok", isEmpty = { it.isEmpty() }) { items ->
        section { items.forEach { announcementRow(it, app) } }
    }
}

fun SectionScope.announcementRow(announcement: Announcement, app: AppModel) = row({ app.navigator.push(Route.Announcement(announcement.path)) }) {
    Lines {
        Headline(announcement.title)
        announcement.course?.let { Tinted(it) }
        Secondary(announcement.excerpt, maxLines = 2)
        announcement.date?.let { Caption(it.short()) }
    }
}

@Composable
fun AnnouncementScreen(path: String) = PageScreen(Page.announcement(path), "Duyuru") { detail ->
    section {
        row {
            Lines {
                Text(detail.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                detail.author?.let { Secondary(it) }
                detail.date?.let { Caption(it.short()) }
            }
        }
        row { RichText(detail.body) }
    }
}

// MARK: Assignments

@Composable
fun AssignmentsScreen(page: Page<List<Assignment>>) {
    val app = LocalApp.current
    PageScreen(page, "Ödevler", empty = Icons.Outlined.CheckCircle to "Ödev yok", isEmpty = { it.isEmpty() }) { items ->
        section { items.forEach { assignmentRow(it, app) } }
    }
}

fun SectionScope.assignmentRow(assignment: Assignment, app: AppModel) = row({ app.navigator.push(Route.Assignment(assignment.path)) }) {
    Lines {
        Headline(assignment.title)
        assignment.course?.let { Tinted(it) }
        assignment.end?.let { DueLabel(it, assignment.isComplete) }
        if (assignment.uploadedFiles != null && assignment.requiredFiles != null) {
            val color = if (assignment.isComplete) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(if (assignment.isComplete) Icons.Filled.CheckCircle else Icons.Outlined.FileUpload, null, Modifier.size(16.dp), color)
                Caption("${assignment.uploadedFiles}/${assignment.requiredFiles} dosya yüklendi", color)
            }
        }
    }
}

/** Deadline with the time left; stands out when it is close and files are still missing. */
@Composable
private fun DueLabel(end: Instant, isComplete: Boolean) {
    val now = Instant.now()
    val isUrgent = !isComplete && end > now && Duration.between(now, end).toHours() < 48
    Text(
        "${end.short()} · ${end.relative(now)}", style = MaterialTheme.typography.bodyMedium,
        color = if (isUrgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun AssignmentScreen(path: String) {
    val app = LocalApp.current
    PageScreen(Page.assignment(path), "Ödev") { detail ->
        section {
            row { Text(detail.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
            detail.start?.let { start -> row { LabeledRow("Başlangıç", start.short()) } }
            detail.end?.let { end -> row { LabeledRow("Bitiş", "${end.short()}\n${end.relative(Instant.now())}") } }
        }
        if (detail.body.isNotEmpty()) section("Açıklama") { row { RichText(detail.body) } }
        if (detail.files.isNotEmpty()) section("Kaynak dosyalar") { detail.files.forEach { fileRow(it, app) } }
        if (detail.requirements.isNotEmpty()) {
            section("İstenen dosyalar") { detail.requirements.forEach { row { LabeledRow(it.label, it.value) } } }
        }
        if (detail.canSubmit) {
            section(footer = "Yükleme Ninova'nın kendi sayfasında yapılır.") {
                row({ app.navigator.webPage = WebPage("$path/OdevGonder", "Ödevi yükle") }) { IconLabel(Icons.Outlined.FileUpload, "Ödevi yükle") }
            }
        }
    }
}

/** Native rendering of a Ninova rich text body. */
@Composable
fun RichText(paragraphs: List<List<TextRun>>) = SelectionContainer {
    val links = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        paragraphs.forEach { runs ->
            Text(buildAnnotatedString {
                runs.forEach { run ->
                    val style = SpanStyle(
                        fontWeight = FontWeight.Bold.takeIf { run.bold }, fontStyle = FontStyle.Italic.takeIf { run.italic },
                    )
                    withStyle(style) {
                        if (run.link == null) append(run.text) else withLink(LinkAnnotation.Url(run.link, links)) { append(run.text) }
                    }
                }
            }, style = MaterialTheme.typography.bodyLarge)
        }
    }
}
