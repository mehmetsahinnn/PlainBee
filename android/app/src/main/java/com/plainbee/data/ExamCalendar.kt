package com.plainbee.data

import kotlinx.serialization.Serializable
import java.time.Instant

/** The final exams of the newest term, soonest first. */
data class ExamCalendar(val exams: List<Exam>) {
    /** Exams that are not over, and those without a date yet. */
    fun upcoming(now: Instant): List<Exam> = exams.filter { (it.end ?: it.start ?: Instant.MAX) > now }

    companion object {
        fun decode(json: String) = ExamCalendar(
            ninovaJson.decodeFromString<ExamResponse>(json).finalBilgiList.orEmpty().map { row ->
                val places = row.finalMekanList.orEmpty().mapNotNull { place ->
                    // Until a room is assigned OBS repeats the same sentence as building and room.
                    listOfNotNull(place.binaAdi?.tidied, place.derslikKodu?.tidied).filter(String::isNotEmpty).distinct()
                        .joinToString(" ").ifEmpty { null }
                }
                Exam(row.crn, row.dersKodu.tidied, row.dersAdiTR.tidied, row.baslangicTarihi, row.bitisTarihi, places.joinToString(", ").ifEmpty { null })
            }.sortedWith(compareBy({ it.start ?: Instant.MAX }, { it.code })),
        )
    }
}

data class Exam(val crn: String, val code: String, val name: String, val start: Instant?, val end: Instant?, val place: String?)

@Serializable
private data class ExamResponse(val finalBilgiList: List<Row>? = null) {
    @Serializable
    data class Place(val binaAdi: String? = null, val derslikKodu: String? = null)

    @Serializable
    data class Row(
        val crn: String,
        val dersKodu: String,
        val dersAdiTR: String,
        @Serializable(IstanbulTime::class) val baslangicTarihi: Instant? = null,
        @Serializable(IstanbulTime::class) val bitisTarihi: Instant? = null,
        val finalMekanList: List<Place>? = null,
    )
}
