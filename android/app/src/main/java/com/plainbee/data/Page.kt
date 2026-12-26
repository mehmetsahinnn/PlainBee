package com.plainbee.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** A page of an İTÜ site and how it becomes `T`. */
class Page<T>(
    val site: Site,
    val path: String,
    val cacheKey: String,
    /** The function in `Extractors.js` that turns the page's HTML into JSON; null when the site answers with JSON. */
    val extractor: String?,
    val decode: (String) -> T,
) {
    override fun equals(other: Any?) = other is Page<*> && other.cacheKey == cacheKey
    override fun hashCode() = cacheKey.hashCode()

    companion object {
        private inline fun <reified T> ninova(path: String, extractor: String) =
            Page<T>(Site.NINOVA, path, path, extractor) { ninovaJson.decodeFromString(it) }

        val courses: Page<List<Course>> = ninova("/Kampus?1", "courses")
        val announcements: Page<List<Announcement>> = ninova("/Kampus?1/Duyurular", "announcements")
        val assignments: Page<List<Assignment>> = ninova("/Kampus?1/Odevler", "assignments")

        fun announcements(course: Course): Page<List<Announcement>> = ninova("${course.path}/Duyurular", "announcements")
        fun announcement(path: String): Page<AnnouncementDetail> = ninova(path, "announcement")
        fun assignments(course: Course): Page<List<Assignment>> = ninova("${course.path}/Odevler", "assignments")
        fun assignment(path: String): Page<AssignmentDetail> = ninova(path, "assignment")
        fun files(path: String): Page<List<FileItem>> = ninova(path, "files")
        fun grades(course: Course): Page<GradeBook> = ninova("${course.path}/Notlar", "grades")
        fun attendance(course: Course): Page<List<LabeledSection>> = ninova("${course.path}/Yoklama", "attendance")
        fun info(course: Course): Page<CourseInfo> = ninova("${course.path}/SinifBilgileri", "info")

        private val menuDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

        fun menu(meal: Meal, vegan: Boolean, day: LocalDate): Page<DailyMenu> {
            val date = day.format(menuDate)
            val kind = "itu-${meal.key}-yemegi-${if (vegan) "vegan" else "genel"}"
            // The same values the portal's own page sends. %27 is a quote, which ASP.NET expects around strings.
            val excluded = if (vegan) "ana-yemek" else "vejeteryan"
            return Page(
                Site.PORTAL,
                "/apps/default/service/service.aspx/GetFoodMenu2?notIncludeKey=%27$excluded%27&ogunKey=%27$kind%27&date=%27$date%27",
                "portal-menu-$kind-$date", null, DailyMenu::decode,
            )
        }

        val graduation = Page(Site.OBS, OBSSource.GRADUATION, OBSSource.GRADUATION, null, Graduation::decode)
        val exams = Page(Site.OBS, OBSSource.EXAMS, OBSSource.EXAMS, null, ExamCalendar::decode)
    }
}
