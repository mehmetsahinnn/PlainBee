package com.plainbee.data

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** What is done and what is left for the degree, from OBS's "Mezuniyetime Ne Kaldı?" page. */
data class Graduation(
    val gpa: Double,
    val requiredGpa: Double,
    val earnedCredits: Double,
    val requiredCredits: Double,
    val earnedEnglishCredits: Double,
    val requiredEnglishCredits: Double,
    val finishedCourses: Int,
    val requiredCourses: Int,
    val completed: List<CompletedCourse>,
    val remaining: List<Requirement>,
    /**
     * This term's courses that will count towards the degree's credits. Leaves out the seminar, the thesis and
     * anything that fills no requirement, because OBS does not say how many credits a current course has.
     */
    val enrolled: List<CourseOption>,
) {
    /** The GPA these courses add up to. If OBS disagrees, forecasts would start from a wrong value. */
    val isConsistent: Boolean
        get() = GradeForecast.of(this, GradePlan()).gpa?.let { abs(it - gpa) < 0.01 } ?: true

    /** Courses to choose from for the requirements this term does not fill, each listed once. */
    val openOptions: List<CourseOption>
        get() = remaining.filter { it.current == null }.flatMap { it.options }.distinctBy { it.code }.sortedBy { it.code }

    companion object {
        /** Credits of courses OBS lists without any. */
        const val USUAL_CREDITS = 3.0

        /** Decodes the answer that `OBSSource` puts together. */
        fun decode(json: String): Graduation {
            val answer = ninovaJson.decodeFromString<GraduationAnswer>(json)
            val info = answer.plan.mezuniyetimeNeKaldiBilgi

            val completed = info.checkMetMezuniyetList.filter { it.isMet }.map { row ->
                CompletedCourse(row.bransKodu.orEmpty().tidied, row.dersAdi.orEmpty().tidied, row.donem.orEmpty(), row.harfNotu.orEmpty().tidied, row.sayilanKredi ?: 0.0)
            }.sortedWith(compareBy({ it.term }, { it.code }))
            val passed = completed.map { CourseOption.baseCode(it.code) }.toSet()
            val courses = answer.enrolled.kayitSinifResultList.orEmpty()
                .map { CourseOption("${it.bransKodu} ${it.dersKodu}".tidied, it.dersAdiTR.tidied) }
                .filter { it.baseCode !in passed }

            val options = answer.groups.associate { group ->
                group.id to group.courses.grupDersBilgiList.orEmpty().map { CourseOption(it.dersKodu.tidied, it.dersAdi.tidied) }.filter { it.baseCode !in passed }
            }
            val open = info.checkMetMezuniyetList.filter { !it.isMet }.sortedWith(compareBy({ it.siraNo }, { it.grupId ?: 0 }))
            val remaining = requirements(open, options, courses)
            val credited = remaining.filter { it.hasCredits }.mapNotNull { it.current }.toSet()
            return Graduation(
                gpa = info.gpa,
                requiredGpa = info.dersPlaniVM.gerekliMinGPA,
                earnedCredits = info.metKrediTotal,
                requiredCredits = info.dersPlaniVM.gerekliMezuniyetKredisi,
                earnedEnglishCredits = info.metIngKrediTotal,
                requiredEnglishCredits = info.dersPlaniVM.gerekliIngilizceKredi,
                finishedCourses = info.tamamlananDersSayisi,
                requiredCourses = info.toplamDersSayisi,
                completed = completed,
                remaining = remaining,
                enrolled = courses.filter { it in credited },
            )
        }

        /** Course groups first, then fixed courses such as the seminar and the thesis. */
        private fun requirements(rows: List<GraduationPlan.Row>, options: Map<Int, List<CourseOption>>, courses: List<CourseOption>): List<Requirement> {
            val groups = rows.filter { it.grupId != null }.map { row ->
                Requirement("g${row.grupId}", (row.grupName ?: row.dersAdi ?: "Seçmeli ders").tidied, emptyList(), options[row.grupId].orEmpty(), hasCredits = true)
            }
            // OBS lists the Turkish and English classes of one course as two rows with the same id.
            val fixed = rows.filter { it.grupId == null }.groupBy { row -> row.dersId?.let { "d$it" } ?: row.bransKodu.orEmpty().tidied }.map { (id, same) ->
                val codes = same.map { it.bransKodu.orEmpty().tidied }
                Requirement(id, (same.first().dersAdi ?: codes.first()).tidied, codes, emptyList(), hasCredits = (same.first().kredisiDec ?: 0.0) > 0)
            }

            // A course fills the group that lists it or its own requirement. One that is listed nowhere is a free elective,
            // which OBS shows as a group without a list.
            val result = (groups + fixed).toMutableList()
            val free = courses.toMutableList()
            fun assign(isCandidate: (Requirement) -> Boolean, fits: (CourseOption, Requirement) -> Boolean) {
                for (index in result.indices) {
                    val requirement = result[index]
                    if (requirement.current != null || !isCandidate(requirement)) continue
                    val match = free.firstOrNull { fits(it, requirement) } ?: continue
                    free.remove(match)
                    result[index] = requirement.copy(current = match)
                }
            }
            assign({ it.options.isNotEmpty() }) { course, group -> group.options.any { it.baseCode == course.baseCode } }
            assign({ !it.isGroup }) { course, requirement -> requirement.codes.any { CourseOption.baseCode(it) == course.baseCode } }
            assign({ it.isGroup && it.options.isEmpty() }) { _, _ -> true }

            val taken = courses.map { it.baseCode }.toSet()
            return result.map { requirement -> requirement.copy(options = requirement.options.filter { it.baseCode !in taken }) }
        }
    }
}

data class CompletedCourse(
    val code: String,
    val name: String,
    /** "202610" */
    val term: String,
    val letter: String,
    val credits: Double,
) {
    val id: String get() = term + code

    /** Null for results without a value, such as a passed seminar. */
    val grade: LetterGrade? get() = LetterGrade.of(letter)

    /** "202610" -> "2025-2026 Güz" */
    val termName: String?
        get() {
            val year = term.take(4).toIntOrNull() ?: return null
            val season = mapOf("10" to "Güz", "20" to "Bahar", "30" to "Yaz")[term.drop(4)] ?: return null
            return "${year - 1}-$year $season"
        }
}

data class CourseOption(val code: String, val name: String) {
    val baseCode: String get() = baseCode(code)

    companion object {
        /** "BLG 503E" and "BLG 503" are the English and Turkish classes of one course. */
        fun baseCode(code: String) = code.removeSuffix("E")
    }
}

data class Requirement(
    val id: String,
    val title: String,
    /** Set for a fixed course, such as the thesis. */
    val codes: List<String>,
    /** The courses to pick from, without the ones passed or being taken. OBS leaves some groups unlisted. */
    val options: List<CourseOption>,
    val hasCredits: Boolean,
    /** The course of this term that fills this requirement once it is passed. */
    val current: CourseOption? = null,
) {
    val isGroup: Boolean get() = codes.isEmpty()
}

// MARK: OBS's own structure

@Serializable
data class GraduationPlan(val mezuniyetimeNeKaldiBilgi: Info) {
    @Serializable
    data class Info(
        val gpa: Double,
        val metKrediTotal: Double,
        val metIngKrediTotal: Double,
        val tamamlananDersSayisi: Int,
        val toplamDersSayisi: Int,
        val dersPlaniVM: Rules,
        val checkMetMezuniyetList: List<Row>,
    )

    @Serializable
    data class Rules(val gerekliMinGPA: Double, val gerekliMezuniyetKredisi: Double, val gerekliIngilizceKredi: Double)

    @Serializable
    data class Row(
        val isMet: Boolean,
        val siraNo: Int,
        val bransKodu: String? = null,
        val dersAdi: String? = null,
        val dersId: Int? = null,
        val donem: String? = null,
        val grupId: Int? = null,
        val grupName: String? = null,
        val harfNotu: String? = null,
        /** The credits that count. "kredisiDec" is zero for electives, even for passed ones. */
        val sayilanKredi: Double? = null,
        val kredisiDec: Double? = null,
    )

    val openGroups: List<Int> get() = mezuniyetimeNeKaldiBilgi.checkMetMezuniyetList.filter { !it.isMet }.mapNotNull { it.grupId }
}

@Serializable
private data class GraduationAnswer(val plan: GraduationPlan, val groups: List<Group>, val enrolled: Enrolled) {
    @Serializable
    data class Group(val id: Int, val courses: Courses)

    @Serializable
    data class Courses(val grupDersBilgiList: List<Course>? = null)

    @Serializable
    data class Course(val dersKodu: String, val dersAdi: String)

    @Serializable
    data class Enrolled(val kayitSinifResultList: List<EnrolledCourse>? = null)

    @Serializable
    data class EnrolledCourse(val bransKodu: String, val dersKodu: String, val dersAdiTR: String)
}
