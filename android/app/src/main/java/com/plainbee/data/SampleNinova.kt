package com.plainbee.data

import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Invented pages with Ninova's real structure, for trying the app and testing without an account.
 * `{{+3 23:00}}` in a sample becomes "three days from now, 23:00" in Ninova's date format, `{{iso+3 23:00}}` in OBS's.
 */
class SampleNinova(
    private val now: Instant = Instant.now(),
    /** The content of a file in `Samples`, or null when there is none. */
    private val sample: (String) -> String?,
    private val sampleFile: () -> File = { throw NinovaError.Offline },
) : NinovaSource {
    override suspend fun text(path: String): String {
        if ("GetFoodMenu2" in path) return menu(path)
        return when (path) {
            OBSSource.GRADUATION -> sample("Mezuniyet.json") ?: "{}"
            OBSSource.EXAMS -> fillDates(sample("Finaller.json") ?: "{}")
            else -> fillDates(names(path).firstNotNullOfOrNull { sample("$it.html") } ?: throw NinovaError.Server(404))
        }
    }

    override suspend fun download(path: String) = sampleFile()

    /** Every day up to a week ahead has the same menu; later days are not published yet, as on the portal. */
    private fun menu(path: String): String {
        val day = Regex("date=%27([\\d.]+)%27").find(path)?.let { LocalDate.parse(it.groupValues[1], DateTimeFormatter.ofPattern("dd.MM.yyyy")) }
        val kind = Regex("itu-(ogle|aksam)-yemegi-(genel|vegan)").find(path)?.let { "Menu-${it.groupValues[1]}-${it.groupValues[2]}.json" }
        val isPublished = day != null && day <= MenuSelection.today(now).plusDays(7)
        return kind?.takeIf { isPublished }?.let(sample) ?: """{"d":{"FoodList":null,"StatusCode":0}}"""
    }

    /** "/Sinif/1.10/Notlar" -> ["1.10-Notlar", "Notlar"]: a course may have its own page or share one. */
    private fun names(path: String): List<String> {
        val parts = path.replace('?', '/').split('/').filter(String::isNotEmpty)
        if (parts.firstOrNull() != "Sinif") return listOf(parts.joinToString("-"))
        return listOf(parts.drop(1).joinToString("-"), parts.drop(2).joinToString("-"))
    }

    private fun fillDates(template: String) = Regex("\\{\\{(iso)?([+-]\\d+) (\\d\\d:\\d\\d)\\}\\}").replace(template) { match ->
        val (iso, days, time) = match.destructured
        val day = MenuSelection.today(now).plusDays(days.toLong())
        if (iso.isEmpty()) "${day.format(ninovaDate)} $time" else "${day}T$time"
    }

    private companion object {
        val ninovaDate: DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.forLanguageTag("tr-TR"))
    }
}
