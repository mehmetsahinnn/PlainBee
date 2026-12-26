package com.plainbee.ui

import com.plainbee.data.istanbul
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

val turkish: Locale = Locale.forLanguageTag("tr-TR")

private fun formatter(pattern: String) = DateTimeFormatter.ofPattern(pattern, turkish).withZone(istanbul)
private val short = formatter("d MMM HH:mm")
private val date = formatter("d MMM yyyy")
private val dayAndWeekday = formatter("d MMMM EEEE")
private val time = formatter("HH:mm")

/** "21 Ara 11:51" */
fun Instant.short(): String = short.format(this)

/** "21 Ara 2026" */
fun Instant.date(): String = date.format(this)

/** "5 Ocak Salı" */
fun Instant.day(): String = dayAndWeekday.format(this)

fun Instant.time(): String = time.format(this)

/** "yarın", "5 gün sonra", "2 saat önce": calendar days, and hours only within the same day. */
fun Instant.relative(now: Instant): String {
    val days = calendarDays(now)
    val minutes = Duration.between(now, this).toMinutes()
    val direction = if (minutes >= 0) "sonra" else "önce"
    return when {
        days == 1L -> "yarın"
        days == -1L -> "dün"
        days != 0L -> "${abs(days)} gün $direction"
        abs(minutes) >= 60 -> "${abs(minutes) / 60} saat $direction"
        minutes == 0L -> "şimdi"
        else -> "${abs(minutes)} dakika $direction"
    }
}

fun Instant.calendarDays(now: Instant): Long =
    ChronoUnit.DAYS.between(now.atZone(istanbul).toLocalDate(), atZone(istanbul).toLocalDate())

/** "2,90" */
fun Double.two(): String = String.format(turkish, "%.2f", this)

/** "15" or "7,2" */
fun Double.brief(): String = if (this % 1.0 == 0.0) toLong().toString() else String.format(turkish, "%.1f", this)
