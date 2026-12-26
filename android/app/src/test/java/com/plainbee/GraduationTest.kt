package com.plainbee

import com.plainbee.data.CourseOption
import com.plainbee.data.ExamCalendar
import com.plainbee.data.GradeForecast
import com.plainbee.data.GradeForecast.Outlook
import com.plainbee.data.GradePlan
import com.plainbee.data.Graduation
import com.plainbee.data.LetterGrade
import com.plainbee.data.Meal
import com.plainbee.data.NinovaError
import com.plainbee.data.NinovaSource
import com.plainbee.data.OBSSource
import com.plainbee.data.Page
import com.plainbee.data.Site
import com.plainbee.data.ninovaJson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class GraduationTest {
    private val graduation: Graduation = runBlocking { store().load(Page.graduation).value }

    private fun forecast(plan: GradePlan) = GradeForecast.of(graduation, plan)
    private fun course(grade: LetterGrade?, code: String? = null) = GradePlan.Course(code, "Örnek", grade)
    private fun assertClose(expected: Double, actual: Double?) = assertEquals(expected, actual ?: Double.NaN, 1e-9)

    // MARK: Graduation status

    @Test fun recordAndTotals() {
        assertEquals(2.94, graduation.gpa, 0.0)
        assertEquals(3.0, graduation.requiredGpa, 0.0)
        assertEquals(12.0 to 24.0, graduation.earnedCredits to graduation.requiredCredits)
        assertEquals(4 to 10, graduation.finishedCourses to graduation.requiredCourses)
        assertEquals(listOf("ORN 711E", "ORN 712E", "ORN 713E", "ORN 714E"), graduation.completed.map { it.code })
        assertEquals(listOf(LetterGrade.BB, LetterGrade.CB_PLUS, LetterGrade.AA, LetterGrade.CC), graduation.completed.map { it.grade })
        // Electives have an empty credit field; what counts is in another one.
        assertTrue(graduation.completed.all { it.credits == 3.0 })
        assertEquals("Örnek Geometri", graduation.completed[0].name)
        assertEquals(listOf("2025-2026 Güz", "2025-2026 Güz", "2025-2026 Bahar", "2025-2026 Bahar"), graduation.completed.map { it.termName })
        assertTrue(graduation.isConsistent)
    }

    @Test fun remainingRequirements() {
        val remaining = graduation.remaining
        assertEquals(
            listOf("Zorunlu Seçmeli Ders II", "Zorunlu Seçmeli Ders III", "Seçmeli Ders III", "Seçmeli Ders IV", "Tez Çalışması", "Örnek Seminer"),
            remaining.map { it.title },
        )
        // The seminar's two languages are one requirement.
        assertEquals(listOf("ORN 790", "ORN 790E"), remaining.last().codes)
        // Courses that are passed or being taken cannot be picked for the group that is left.
        assertEquals(listOf("ORN 721", "ORN 721E", "ORN 722E", "ORN 723E"), remaining[1].options.map { it.code })
        assertTrue(remaining[2].options.isEmpty() && remaining[3].options.isEmpty())
        // A listed course fills one group, not both. An unlisted one counts as a free elective.
        assertEquals(listOf("BLG 101E", null, "BLG 202", null, null, null), remaining.map { it.current?.code })
    }

    /** The term of the thesis: neither it, the seminar nor a course without a place may look like three credits. */
    @Test fun onlyCoursesWithCreditsEnterTheForecast() = runBlocking {
        val obs = FakeOBS()
        val group = """"grupName":"Örnek"}"""
        val plan = obs.answers.getValue("MezuniyetimeNeKaldi/42")
        assertTrue(group in plan)
        obs.answers["MezuniyetimeNeKaldi/42"] = plan.replace(
            group,
            """$group,{"isMet":false,"siraNo":3,"bransKodu":"ORN 790","dersAdi":"Seminer","dersId":1,"kredisiDec":0},{"isMet":false,"siraNo":3,"bransKodu":"ORN 790E","dersAdi":"Seminar","dersId":1,"kredisiDec":0},{"isMet":false,"siraNo":4,"bransKodu":"ORN TEZ","dersAdi":"Tez","dersId":2,"kredisiDec":0}""",
        )
        val courses = listOf("9" to "Yersiz ders", "790E" to "Seminar", "TEZ" to "Tez", "2" to "Örnek 2")
            .map { (code, name) -> """{"bransKodu":"ORN","dersKodu":"$code","dersAdiTR":"$name"}""" }
        obs.answers["sinif/KayitliSinifListesi/7"] = """{"kayitSinifResultList":[${courses.joinToString(",")}]}"""

        val graduation = store(OBSSource(obs)).load(Page.graduation).value
        assertEquals(listOf("Örnek", "Seminer", "Tez"), graduation.remaining.map { it.title })
        assertEquals(listOf("ORN 2", "ORN 790E", "ORN TEZ"), graduation.remaining.map { it.current?.code })
        assertEquals(listOf("ORN 2"), graduation.enrolled.map { it.code })
        assertEquals(3.0, GradeForecast.of(graduation, GradePlan()).openCredits, 0.0)
    }

    @Test fun coursesOfThisTermAndOpenOptions() {
        assertEquals(listOf("BLG 101E", "BLG 202"), graduation.enrolled.map { it.code })
        assertEquals("Örnek Programlama", graduation.enrolled[0].name)
        assertEquals(listOf("ORN 721", "ORN 721E", "ORN 722E", "ORN 723E"), graduation.openOptions.map { it.code })
    }

    // MARK: Forecast. The sample has AA, BB, CB+ and CC in 12 credits: 35.25 points.

    @Test fun withoutAPlanItMatchesOBS() {
        val forecast = forecast(GradePlan())
        assertClose(2.9375, forecast.gpa)
        assertEquals(12.0 to 12.0, forecast.earnedCredits to forecast.openCredits)
        // (3.00 x 24 - 35.25) / 12 = 3.0625
        assertEquals(Outlook.Needs(3.07, LetterGrade.BB_PLUS), forecast.outlook)
    }

    @Test fun expectedGradesCount() {
        var plan = GradePlan(enrolled = mapOf("BLG 101E" to LetterGrade.AA, "BLG 202" to LetterGrade.BB))
        assertClose(56.25 / 18, forecast(plan).gpa)
        assertEquals(18.0 to 6.0, forecast(plan).earnedCredits to forecast(plan).openCredits)
        // (72 - 56.25) / 6 = 2.625
        assertEquals(Outlook.Needs(2.63, LetterGrade.CB_PLUS), forecast(plan).outlook)

        plan = plan.copy(future = listOf(course(LetterGrade.CB, "ORN 722E"), course(LetterGrade.CB)))
        assertClose(71.25 / 24, forecast(plan).gpa)
        assertEquals(0.0, forecast(plan).openCredits, 0.0)
        assertClose(0.75 / 24, (forecast(plan).outlook as Outlook.Missed).by)

        plan = plan.copy(future = listOf(plan.future[0], plan.future[1].copy(grade = LetterGrade.CB_PLUS)))
        assertEquals(Outlook.Reached, forecast(plan).outlook) // Exactly 3.00.
    }

    @Test fun aRepeatedCourseReplacesItsOldGrade() {
        val worst = graduation.completed.last()
        val plan = GradePlan(retakenId = worst.id)
        assertEquals(forecast(GradePlan()), forecast(plan))

        val better = forecast(plan.copy(retakenGrade = LetterGrade.AA))
        assertClose(41.25 / 12, better.gpa)
        assertEquals(12.0, better.earnedCredits, 0.0)
        assertEquals(Outlook.Needs(2.57, LetterGrade.CB_PLUS), better.outlook)

        // A worse grade replaces the old one too, and a failed course has to be made up.
        val failed = plan.copy(retakenGrade = LetterGrade.FF)
        assertClose(29.25 / 12, forecast(failed).gpa)
        assertEquals(9.0 to 15.0, forecast(failed).earnedCredits to forecast(failed).openCredits)

        // Once OBS shows another attempt, the plan for the old one no longer applies.
        assertClose(2.9375, forecast(failed.copy(retakenId = "202710" + worst.code)).gpa)
    }

    @Test fun extremes() {
        val best = GradePlan(mapOf("BLG 101E" to LetterGrade.AA, "BLG 202" to LetterGrade.AA), listOf(course(LetterGrade.AA)))
        assertEquals(Outlook.PassingIsEnough, forecast(best).outlook)
        val worst = GradePlan(mapOf("BLG 101E" to LetterGrade.CC, "BLG 202" to LetterGrade.CC), listOf(course(LetterGrade.CC)))
        assertClose(65.25 / 24, (forecast(worst).outlook as Outlook.Unreachable).best)
    }

    @Test fun plannedCoursesGiveWayToRealOnes() {
        // Already passed, already taken this term (in the other language), and still ahead.
        val plan = GradePlan(mapOf("ORN 999E" to LetterGrade.FF), listOf(course(LetterGrade.FF, "ORN 713E"), course(LetterGrade.FF, "BLG 101"), course(null, "ORN 722E")))
        assertEquals(listOf("ORN 722E"), plan.futureCourses(graduation).map { it.code })
        assertClose(2.9375, forecast(plan).gpa)
    }

    @Test fun gradesFollowTheOfficialTable() {
        assertEquals(listOf("AA", "BA+", "BA", "BB+", "BB", "CB+", "CB", "CC+", "CC"), LetterGrade.passing.map { it.letter })
        assertEquals(listOf(4.0, 3.75, 3.5, 3.25, 3.0, 2.75, 2.5, 2.25, 2.0), LetterGrade.passing.map { it.points })
        assertEquals(LetterGrade.FF, LetterGrade.expectable.last())
    }

    @Test fun plansSurviveARestart() {
        val plan = GradePlan(mapOf("BLG 202" to LetterGrade.BA_PLUS), listOf(course(LetterGrade.CC)), "202620ORN 714E", LetterGrade.BA)
        assertEquals(plan, ninovaJson.decodeFromString<GradePlan>(ninovaJson.encodeToString(plan)))
    }

    // MARK: Exams

    @Test fun examsAreSortedAndPastOnesHidden() = runBlocking {
        val calendar = store().load(Page.exams).value
        assertEquals(listOf("BLG 303", "BLG 101E", "BLG 202"), calendar.exams.map { it.code })
        val upcoming = calendar.upcoming(christmasEve)
        assertEquals(listOf("Örnek Programlama", "Örnek Veri Yapıları"), upcoming.map { it.name })
        assertEquals(Instant.parse("2027-01-03T07:00:00Z"), upcoming[0].start) // 10:00 in Istanbul.
        assertEquals(listOf("Örnek Bina A 101", "İlgili Bölümce Açıklanacak"), upcoming.map { it.place })
    }

    @Test fun noExams() = listOf("""{"finalBilgiList":null}""", """{"finalBilgiList":[]}""").forEach {
        assertTrue(ExamCalendar.decode(it).exams.isEmpty())
    }

    @Test fun anExamWithoutADateStaysVisible() {
        val json = """{"finalBilgiList":[{"crn":"1","dersKodu":"BLG 1","dersAdiTR":"Örnek","baslangicTarihi":null,"bitisTarihi":null,"finalMekanList":null}]}"""
        assertEquals(1, ExamCalendar.decode(json).upcoming(Instant.now()).size)
    }

    // MARK: OBS services

    /** Answers like OBS and records what was asked. */
    private class FakeOBS : NinovaSource {
        val requests = mutableListOf<String>()
        val answers = mutableMapOf(
            "OgrenciProgamListesi/" to """{"ogrenciProgramBilgiListesi":[{"ogrenciNo":"0","ogrenciProgramId":42,"programAdi":"Örnek"}]}""",
            // The term OBS marks as the last graded one is not the current one.
            "DonemListesi/" to """{"ogrenciDonemListesi":[{"donemKodu":"202710","akademikDonemId":7,"sonAkademikDurumDonemId":false},{"donemKodu":"202620","akademikDonemId":9,"sonAkademikDurumDonemId":true}]}""",
            "MezuniyetimeNeKaldi/42" to """{"mezuniyetimeNeKaldiBilgi":{"gpa":3,"metKrediTotal":3,"metIngKrediTotal":0,"tamamlananDersSayisi":1,"toplamDersSayisi":2,"dersPlaniVM":{"gerekliMinGPA":3,"gerekliMezuniyetKredisi":6,"gerekliIngilizceKredi":0},"checkMetMezuniyetList":[{"isMet":true,"siraNo":1,"grupId":5,"bransKodu":"ORN 1","harfNotu":"BB","donem":"202610","sayilanKredi":3},{"isMet":false,"siraNo":2,"grupId":6,"grupName":"Örnek"}]}}""",
            "GrupDersBilgi/6" to """{"grupDersBilgiList":[{"dersKodu":"ORN 2","dersAdi":"Örnek 2"},{"dersKodu":"ORN 3","dersAdi":"Örnek 3"}]}""",
            "sinif/KayitliSinifListesi/7" to """{"kayitSinifResultList":[{"bransKodu":"ORN","dersKodu":"2","dersAdiTR":"Örnek 2"}]}""",
            "Takvim/FinalTakvimi?donemId=7" to """{"finalBilgiList":[{"crn":"1","dersKodu":"ORN 2","dersAdiTR":"Örnek 2","baslangicTarihi":"2027-02-01T10:00:00","bitisTarihi":"2027-02-01T12:00:00"}]}""",
        )

        override suspend fun text(path: String): String {
            requests += path
            return answers[path.removePrefix("/api/ogrenci/")] ?: throw NinovaError.Server(404)
        }

        override suspend fun download(path: String) = throw NinovaError.Offline
    }

    @Test fun servicesAreJoinedIntoOnePage() = runBlocking {
        val obs = FakeOBS()
        val store = store(others = mapOf(Site.OBS to OBSSource(obs)))
        val graduation = store.load(Page.graduation).value
        assertEquals(listOf("ORN 1"), graduation.completed.map { it.code })
        assertEquals(listOf(listOf(CourseOption("ORN 3", "Örnek 3"))), graduation.remaining.map { it.options })
        assertEquals("ORN 2", graduation.remaining.first().current?.code)
        // Only what is needed is asked for, and only the open group.
        assertEquals(5, obs.requests.size)

        assertEquals(listOf("ORN 2"), store.load(Page.exams).value.exams.map { it.code })
        // The menus still come from the other source.
        assertFalse(store.load(Page.menu(Meal.LUNCH, false, LocalDate.of(2026, 12, 24))).value.isEmpty)
    }

    @Test fun aStudentWithoutTerms() = runBlocking {
        val obs = FakeOBS()
        obs.answers["DonemListesi/"] = """{"ogrenciDonemListesi":[]}"""
        val store = store(OBSSource(obs))
        assertTrue(store.load(Page.exams).value.exams.isEmpty())
        assertTrue(store.load(Page.graduation).value.enrolled.isEmpty())
    }

    @Test fun changedAnswersAreReported() = runBlocking {
        val obs = FakeOBS()
        obs.answers["OgrenciProgamListesi/"] = "<html>"
        assertFails(NinovaError.UnexpectedPage) { store(OBSSource(obs)).load(Page.graduation) }
    }
}
