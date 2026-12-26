package com.plainbee.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.plainbee.app.Route
import com.plainbee.data.CompletedCourse
import com.plainbee.data.CourseOption
import com.plainbee.data.GradeForecast
import com.plainbee.data.GradeForecast.Outlook
import com.plainbee.data.GradePlan
import com.plainbee.data.Graduation
import com.plainbee.data.LetterGrade
import com.plainbee.data.Page
import com.plainbee.data.Requirement
import kotlin.math.max

/** OBS's "Mezuniyetime Ne Kaldı?" page: what is done and which courses are left. */
@Composable
fun GraduationScreen() {
    val navigator = LocalApp.current.navigator
    PageScreen(Page.graduation, "Mezuniyet") { graduation ->
        section {
            row { ProgressRow("Ortalama", graduation.gpa, graduation.requiredGpa, Double::two) }
            row { ProgressRow("Kredi", graduation.earnedCredits, graduation.requiredCredits) }
            row { ProgressRow("İngilizce kredi", graduation.earnedEnglishCredits, graduation.requiredEnglishCredits) }
            row { ProgressRow("Ders, seminer ve tez", graduation.finishedCourses.toDouble(), graduation.requiredCourses.toDouble()) }
            row({ navigator.push(Route.GradePlanner) }) { IconLabel(Icons.Outlined.Calculate, "Ortalama hesapla") }
        }
        val (open, current) = graduation.remaining.partition { it.current == null }
        if (current.isNotEmpty()) {
            section("Bu dönem aldıkların") {
                current.forEach { requirement ->
                    row {
                        Lines {
                            requirement.current?.let {
                                Headline(it.name)
                                Tinted(it.code)
                            }
                            Caption("${requirement.title} yerine sayılır")
                        }
                    }
                }
            }
        }
        section(if (current.isEmpty()) "Kalanlar" else "Daha alman gerekenler") {
            if (open.isEmpty()) row { EmptyRow(Icons.Outlined.CheckCircle, "Başka ders kalmadı") }
            open.forEach { requirement ->
                row({ navigator.push(Route.RequirementOptions(requirement)) }.takeIf { requirement.options.isNotEmpty() }) {
                    Lines {
                        Headline(requirement.title)
                        Caption(
                            when {
                                !requirement.isGroup -> requirement.codes.joinToString(" veya ")
                                requirement.options.isEmpty() -> "Serbest seçmeli, OBS ders listesi vermiyor"
                                else -> "${requirement.options.size} dersten biri"
                            },
                        )
                    }
                }
            }
        }
        section("Tamamlanan dersler") {
            graduation.completed.forEach { course ->
                row {
                    LabeledRow({
                        Lines {
                            Headline(course.name)
                            Caption(listOfNotNull(course.code, course.termName, "${course.credits.brief()} kredi").joinToString(" · "))
                        }
                    }) { Text(course.letter, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun ProgressRow(title: String, value: Double, goal: Double, format: (Double) -> String = Double::brief) = LabeledRow({ Text(title, style = MaterialTheme.typography.bodyLarge) }) {
    val isReached = value >= goal
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${format(value)} / ${format(goal)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
        Icon(
            if (isReached) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked, if (isReached) "Tamam" else "Eksik", Modifier.size(20.dp),
            if (isReached) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline,
        )
    }
}

/** The courses that can fill one requirement. */
@Composable
fun RequirementScreen(requirement: Requirement) = ListScreen(requirement.title, onRefresh = null) {
    section(footer = "Geçtiğin ve bu dönem aldığın dersler listede yok. Dersin açılıp açılmadığı ders programından görülür.") {
        requirement.options.forEach { option ->
            row {
                Lines {
                    Headline(option.name)
                    Secondary(option.code)
                }
            }
        }
    }
}

// MARK: GPA calculator

/** "What will my GPA be if…": expected grades for this term, future courses and one repeated course. */
@Composable
fun GradePlannerScreen() {
    val app = LocalApp.current
    val resource = remember(app.phase) { app.resource(Page.graduation) }
    val plan = app.gradePlan
    PageScreen(
        Page.graduation, "Ortalama hesapla",
        actions = { GlassButton({ app.gradePlan = GradePlan() }, enabled = plan != GradePlan()) { ButtonLabel("Sıfırla") } },
        top = resource.value?.let { graduation -> { ForecastBar(graduation, GradeForecast.of(graduation, plan)) } },
    ) { graduation ->
        if (!graduation.isConsistent) {
            section { row { Warning("Derslerinden hesaplanan ortalama OBS'tekiyle aynı değil. Sonuçlar yaklaşıktır.") } }
        }
        if (graduation.enrolled.isNotEmpty()) {
            section("Bu dönem") {
                graduation.enrolled.forEach { course ->
                    row {
                        GradePicker(course.name, course.code, plan.enrolled[course.code]) { grade ->
                            app.gradePlan = plan.copy(enrolled = if (grade == null) plan.enrolled - course.code else plan.enrolled + (course.code to grade))
                        }
                    }
                }
            }
        }
        val future = plan.futureCourses(graduation)
        section("Gelecekte alacakların", footer = "Her ders 3 kredi sayılır.") {
            future.forEach { course ->
                row {
                    GradePicker(course.name, course.code, course.grade, onRemove = { app.gradePlan = plan.copy(future = plan.future - course) }) { grade ->
                        app.gradePlan = plan.copy(future = plan.future.map { if (it.id == course.id) it.copy(grade = grade) else it })
                    }
                }
            }
            row {
                val planned = future.mapNotNull { it.code }.map(CourseOption::baseCode).toSet()
                AddCourse(graduation.openOptions.filter { it.baseCode !in planned }) { app.gradePlan = plan.copy(future = plan.future + it) }
            }
        }
        val gradable = graduation.completed.filter { it.grade != null && it.credits > 0 }
        val retaken = gradable.firstOrNull { it.id == plan.retakenId }
        section("Ders tekrarı (1 hak)", footer = "Yeni not eskisinin yerine geçer, daha düşük olsa bile.") {
            row {
                RetakePicker(gradable, retaken) { app.gradePlan = plan.copy(retakenId = it?.id, retakenGrade = null) }
            }
            if (retaken != null) {
                row {
                    GradePicker(retaken.name, "${retaken.code}, eski not ${retaken.letter}", plan.retakenGrade) { app.gradePlan = plan.copy(retakenGrade = it) }
                }
            }
        }
    }
}

/** The result, always in view while grades are being changed below it. */
@Composable
private fun ForecastBar(graduation: Graduation, forecast: GradeForecast) = Glass(
    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp).fillMaxWidth(), RoundedCornerShape(24.dp),
) {
    Lines(Modifier.padding(16.dp)) {
        val gpa = forecast.gpa ?: graduation.gpa
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Text(
                gpa.two(), Modifier.alignByBaseline(), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold,
                color = if (gpa >= graduation.requiredGpa) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
            )
            Text("şu an ${graduation.gpa.two()}", Modifier.alignByBaseline().weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "${forecast.earnedCredits.brief()} / ${graduation.requiredCredits.brief()} kredi", Modifier.alignByBaseline(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(outlookText(forecast, graduation.requiredGpa), style = MaterialTheme.typography.bodyMedium)
    }
}

private fun outlookText(forecast: GradeForecast, required: Double): String {
    val goal = required.two()
    val open = forecast.openCredits.brief()
    return when (val outlook = forecast.outlook) {
        Outlook.Reached -> "Bu notlarla mezuniyet için gereken $goal tutuyor."
        is Outlook.Missed -> "Bu notlarla $goal tutmuyor, ${max(outlook.by, 0.01).two()} eksik kalıyor."
        Outlook.PassingIsEnough -> "Kalan $open kredide derslerden geçmen $goal için yeterli."
        is Outlook.Needs -> "$goal için kalan $open kredide ortalama en az ${outlook.average.two()} gerekiyor. Hepsinden ${outlook.grade.letter} alırsan yeter."
        is Outlook.Unreachable -> "Kalan $open kredi $goal için yetmiyor, en fazla ${outlook.best.two()} olur. Ders tekrarı veya daha yüksek not gerekir."
    }
}

@Composable
private fun GradePicker(name: String, code: String?, grade: LetterGrade?, onRemove: (() -> Unit)? = null, onPick: (LetterGrade?) -> Unit) = LabeledRow({
    Column {
        Text(name, style = MaterialTheme.typography.bodyLarge)
        code?.let { Caption(it) }
    }
}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Choice(grade?.letter ?: "Not seç") { close ->
            (listOf<LetterGrade?>(null) + LetterGrade.expectable).forEach { choice ->
                DropdownMenuItem({ Text(choice?.letter ?: "Not seç") }, onClick = {
                    onPick(choice)
                    close()
                })
            }
        }
        if (onRemove != null) IconButton(onRemove) { Icon(Icons.Outlined.Close, "$name dersini sil", tint = MaterialTheme.colorScheme.outline) }
    }
}

@Composable
private fun RetakePicker(courses: List<CompletedCourse>, retaken: CompletedCourse?, onPick: (CompletedCourse?) -> Unit) =
    LabeledRow({ Text("Ders", style = MaterialTheme.typography.bodyLarge) }) {
        Choice(retaken?.let { "${it.name} (${it.letter})" } ?: "Yok") { close ->
            (listOf<CompletedCourse?>(null) + courses).forEach { course ->
                DropdownMenuItem({ Text(course?.let { "${it.name} (${it.letter})" } ?: "Yok") }, onClick = {
                    onPick(course)
                    close()
                })
            }
        }
    }

/** The current value, opening a menu with the others. */
@Composable
private fun Choice(value: String, items: @Composable (close: () -> Unit) -> Unit) = Box {
    var isOpen by remember { mutableStateOf(false) }
    TextButton({ isOpen = true }) {
        Text(value)
        Icon(Icons.Outlined.UnfoldMore, null, Modifier.padding(start = 4.dp).size(18.dp))
    }
    DropdownMenu(isOpen, { isOpen = false }) { items { isOpen = false } }
}

@Composable
private fun AddCourse(options: List<CourseOption>, onAdd: (GradePlan.Course) -> Unit) = Box {
    var isOpen by remember { mutableStateOf(false) }
    TextButton({ isOpen = true }) {
        Icon(Icons.Outlined.Add, null, Modifier.padding(end = 8.dp))
        Text("Ders ekle")
    }
    DropdownMenu(isOpen, { isOpen = false }) {
        fun add(course: GradePlan.Course) {
            onAdd(course)
            isOpen = false
        }
        DropdownMenuItem({ Text("Henüz belli değil") }, onClick = { add(GradePlan.Course(null, "Seçmeli ders")) })
        if (options.isNotEmpty()) HorizontalDivider()
        options.forEach { option ->
            DropdownMenuItem({ Text("${option.code} ${option.name}") }, onClick = { add(GradePlan.Course(option.code, option.name)) })
        }
    }
}
