package com.plainbee.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.max

/** İTÜ's letter grades. */
@Serializable
enum class LetterGrade(val letter: String, val points: Double) {
    @SerialName("AA") AA("AA", 4.0),
    @SerialName("BA+") BA_PLUS("BA+", 3.75),
    @SerialName("BA") BA("BA", 3.5),
    @SerialName("BB+") BB_PLUS("BB+", 3.25),
    @SerialName("BB") BB("BB", 3.0),
    @SerialName("CB+") CB_PLUS("CB+", 2.75),
    @SerialName("CB") CB("CB", 2.5),
    @SerialName("CC+") CC_PLUS("CC+", 2.25),
    @SerialName("CC") CC("CC", 2.0),
    @SerialName("DC+") DC_PLUS("DC+", 1.75),
    @SerialName("DC") DC("DC", 1.5),
    @SerialName("DD+") DD_PLUS("DD+", 1.25),
    @SerialName("DD") DD("DD", 1.0),
    @SerialName("FF") FF("FF", 0.0),
    @SerialName("VF") VF("VF", 0.0);

    /** A graduate course is passed with at least CC. */
    val isPassing: Boolean get() = points >= 2.0

    companion object {
        val passing = entries.filter { it.isPassing }

        /** What can be expected of a course: a passing grade, or failing it. */
        val expectable = passing + FF

        fun of(letter: String) = entries.firstOrNull { it.letter == letter }
    }
}

/** The user's assumptions about grades that do not exist yet. */
@Serializable
data class GradePlan(
    /** Expected grades of this term's courses by course code. */
    val enrolled: Map<String, LetterGrade> = emptyMap(),
    val future: List<Course> = emptyList(),
    /**
     * The attempt to repeat, by `CompletedCourse.id`. Only one course may be repeated, so there is room for just one.
     * The id contains the term, so the plan stops applying once OBS shows the new attempt.
     */
    val retakenId: String? = null,
    val retakenGrade: LetterGrade? = null,
) {
    @Serializable
    data class Course(
        /** Null while the user has not decided which course it will be. */
        val code: String?,
        val name: String,
        val grade: LetterGrade? = null,
        val id: String = UUID.randomUUID().toString(),
    )

    /** Planned courses OBS does not know yet. Once one is on the student's record its real entry counts instead. */
    fun futureCourses(graduation: Graduation): List<Course> {
        val known = (graduation.completed.map { it.code } + graduation.enrolled.map { it.code }).map(CourseOption::baseCode).toSet()
        return future.filter { it.code == null || CourseOption.baseCode(it.code) !in known }
    }
}

/** The GPA that follows from the record and a plan, and what the rest must bring to graduate. */
data class GradeForecast(
    val gpa: Double?,
    val earnedCredits: Double,
    /** Credits still to come without an expected grade, whether planned or not. */
    val openCredits: Double,
    val outlook: Outlook,
) {
    sealed interface Outlook {
        /** Every credit has a grade and the GPA is high enough. */
        data object Reached : Outlook
        data class Missed(val by: Double) : Outlook

        /** Any passing grades in the open credits are enough. */
        data object PassingIsEnough : Outlook

        /** `grade` in every open course is enough. */
        data class Needs(val average: Double, val grade: LetterGrade) : Outlook
        data class Unreachable(val best: Double) : Outlook
    }

    companion object {
        private const val TOLERANCE = 1e-9

        fun of(graduation: Graduation, plan: GradePlan): GradeForecast {
            var points = 0.0
            var credits = 0.0
            var earned = 0.0
            var open = 0.0
            fun add(grade: LetterGrade?, value: Double) {
                if (grade == null) {
                    open += value
                    return
                }
                points += grade.points * value
                credits += value
                if (grade.isPassing) earned += value
            }

            for (course in graduation.completed) {
                val grade = course.grade ?: continue
                // The new grade of a repeated course replaces the old one, better or worse.
                add(plan.retakenGrade.takeIf { plan.retakenId == course.id } ?: grade, course.credits)
            }
            graduation.enrolled.forEach { add(plan.enrolled[it.code], Graduation.USUAL_CREDITS) }
            plan.futureCourses(graduation).forEach { add(it.grade, Graduation.USUAL_CREDITS) }
            open += max(0.0, graduation.requiredCredits - earned - open)
            return GradeForecast(if (credits > 0) points / credits else null, earned, open, outlook(points, credits, open, graduation.requiredGpa))
        }

        private fun outlook(points: Double, credits: Double, open: Double, required: Double): Outlook {
            val missing = required * (credits + open) - points
            if (open <= 0) return if (missing <= TOLERANCE) Outlook.Reached else Outlook.Missed(missing / credits)
            val average = missing / open
            if (average <= LetterGrade.CC.points + TOLERANCE) return Outlook.PassingIsEnough
            val grade = LetterGrade.passing.lastOrNull { it.points >= average - TOLERANCE }
                ?: return Outlook.Unreachable((points + LetterGrade.AA.points * open) / (credits + open))
            // Rounded up, so the number shown is really enough.
            return Outlook.Needs(ceil((average - TOLERANCE) * 100) / 100, grade)
        }
    }
}
