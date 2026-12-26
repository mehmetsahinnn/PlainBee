package com.plainbee.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.plainbee.data.Course
import com.plainbee.data.Requirement

enum class Tab(val title: String) { HOME("Ana Sayfa"), COURSES("Dersler"), ANNOUNCEMENTS("Duyurular"), MENU("Yemekhane") }

sealed interface Route {
    /** The first screen of a tab. */
    data class Root(val tab: Tab) : Route
    data class CoursePage(val course: Course) : Route
    data class Announcement(val path: String) : Route
    data class Assignment(val path: String) : Route
    data class CourseAnnouncements(val course: Course) : Route
    data class CourseAssignments(val course: Course) : Route
    data class Files(val path: String, val title: String) : Route
    data class Grades(val course: Course) : Route
    data class Attendance(val course: Course) : Route
    data class Info(val course: Course) : Route
    data object Graduation : Route
    data object GradePlanner : Route
    data class RequirementOptions(val requirement: Requirement) : Route
    data object Settings : Route
}

/** One of Ninova's own pages, shown over everything else. */
data class WebPage(val path: String, val title: String)

/** Each tab keeps its own way back. */
class Navigator {
    data class Entry(val tab: Tab, val depth: Int, val route: Route)

    var tab by mutableStateOf(Tab.HOME)
        private set
    var webPage by mutableStateOf<WebPage?>(null)
    private val stacks = Tab.entries.associateWith { mutableStateListOf<Route>() }

    val current: Entry
        get() = stacks.getValue(tab).let { Entry(tab, it.size, it.lastOrNull() ?: Route.Root(tab)) }
    val canGoBack: Boolean get() = current.depth > 0 || tab != Tab.HOME

    fun push(route: Route) {
        stacks.getValue(tab).add(route)
    }

    /** Choosing the tab that is already open returns to its first screen. */
    fun select(tab: Tab) {
        if (tab == this.tab) stacks.getValue(tab).clear() else this.tab = tab
    }

    fun back() {
        if (current.depth > 0) stacks.getValue(tab).removeAt(current.depth - 1) else tab = Tab.HOME
    }

    fun reset() {
        stacks.values.forEach { it.clear() }
        tab = Tab.HOME
        webPage = null
    }
}
