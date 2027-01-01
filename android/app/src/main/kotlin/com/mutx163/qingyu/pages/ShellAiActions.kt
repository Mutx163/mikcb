package com.mutx163.qingyu.pages

import androidx.compose.runtime.Composable
import com.mutx163.qingyu.app.TimetableHomeViewMode
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.WeekCalculator
import com.mutx163.qingyu.pages.ai.AiActionHost
import com.mutx163.qingyu.pages.course.CourseOverviewSortMode
import java.time.LocalDate

@Composable
internal fun ShellAiActions(navigation: ShellNavigation) {
    val wiring = navigation.wiring
    AiActionHost(wiring.aiSession, wiring.timetable, wiring.warehouseFetch, wiring.createAiClient, navigation::openPage) { request ->
        val arguments = MiniJson.parse(request.payloadJson) as Map<*, *>
        wiring.applyAiTimetableSelection(arguments)
        (arguments["overviewSort"] as? String)?.let {
            wiring.overviewSortMode = CourseOverviewSortMode.valueOf(it)
        }
        if (request.pageId == "b.homeWidget") wiring.widgetPreviewType = arguments["type"] as? String
        if (request.pageId == "__back") {
            navigation.backStack.removeLastOrNull()
            return@AiActionHost
        }
        navigation.openPage(requireNotNull(request.pageId))
    }
}

private fun ShellWiring.applyAiTimetableSelection(arguments: Map<*, *>) {
    val week = (arguments["week"] as? Number)?.toInt()
    val day = (arguments["dayOfWeek"] as? Number)?.toInt()
    val action = arguments["action"] as? String
    val today = LocalDate.now()
    val date = when (action) {
        "today", "current_week" -> today
        "previous_month" -> homeMonthDate.minusMonths(1)
        "next_month" -> homeMonthDate.plusMonths(1)
        else -> (arguments["date"] as? String)?.let(LocalDate::parse)
    }
    if (date != null) {
        val settings = timetable.snapshot.settings
        val selectedWeek = WeekCalculator.weekForDate(
            date.atStartOfDay(),
            settings.semesterStartDate,
            settings.semesterWeekCount,
            timetable.snapshot.currentWeek,
        )
        timetable.setCurrentWeek(selectedWeek)
        setHomeSelection(selectedWeek, date.dayOfWeek.value)
        homeMonthDate = date
        homeNavigationRevision++
    }
    if (week != null) timetable.setCurrentWeek(week)
    if (week != null || day != null) {
        setHomeSelection(week ?: timetable.snapshot.currentWeek, day ?: homeSelectedDayOfWeek)
    }
    val view = arguments["view"] as? String ?: when (action) {
        "previous_month", "next_month" -> "month"
        "current_week" -> "week"
        else -> null
    }
    view?.let { switchHomeViewMode(TimetableHomeViewMode.valueOf(it.uppercase())) }

    val courseId = arguments["courseId"] as? String ?: return
    val panel = arguments["coursePanel"] as? String
    if (panel == "task") {
        pendingTaskForEdit = null
        pendingTaskCourse = timetable.snapshot.courses.first { it.id == courseId }
        pendingTaskWeek = timetable.snapshot.currentWeek
    }
    switchHomeViewMode(TimetableHomeViewMode.WEEK)
    pendingCourseDetailId = courseId.takeUnless { panel == "task" || panel == "conflicts" }
    courseDetailPanel = panel
    homeNavigationRevision++
}
