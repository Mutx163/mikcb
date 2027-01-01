package com.mutx163.qingyu.platform.ai

import android.content.Context
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.shell.ShellPageCatalog
import com.mutx163.qingyu.pages.shell.isOpenable

class AiNavigationTools(private val context: Context, private val repository: TimetableRepository, private val host: AiHostActions) : AiToolProvider {
    private fun pages() = ShellPageCatalog.openable.filter { entry ->
        ShellPageCatalog.isVisible(entry.id, !com.mutx163.qingyu.BuildConfig.DEBUG, com.mutx163.qingyu.MemoryStatsCollector.isDiagnosticsPackage(context)) &&
            (com.mutx163.qingyu.MemoryStatsCollector.isDiagnosticsPackage(context) || !entry.id.startsWith("h.") && !entry.id.startsWith("showcase."))
    }
    override fun definitions(context: AiExecutionContext) = listOf(
        AiToolDefinition("app_list_pages", "List available pages with stable IDs. Open a page only when the user requests viewing it; use business tools for saving, importing or other actions.", "{\"type\":\"object\",\"properties\":{}}", AiCapabilityScope.APP, access = AiToolAccess(emptySet())),
        AiToolDefinition("app_navigate", "Open an available page or return. Control day/week/month view and dates, open course details/related courses/notes/tasks/conflicts, or sort the course overview. Navigation opens existing UI; it does not save business changes.",
            """{"type":"object","properties":{"pageId":{"type":"string"},"back":{"type":"boolean"},"view":{"type":"string","enum":["day","week","month"]},"action":{"type":"string","enum":["show","today","current_week","previous_month","next_month"]},"date":{"type":"string","format":"date"},"courseId":{"type":"string"},"coursePanel":{"type":"string","enum":["details","related","note","task","conflicts"]},"overviewSort":{"type":"string","enum":["NAME","SCHEDULE","ADDED"]},"week":{"type":"integer","minimum":1,"maximum":30},"dayOfWeek":{"type":"integer","minimum":1,"maximum":7}},"additionalProperties":false}""", AiCapabilityScope.INTERACTION, access = AiToolAccess(setOf(AiDataPermission.READ_TIMETABLE), true)))

    override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
        if (name == "app_list_pages") return AiOperationResult.Completed(MiniJson.encode(pages().map { mapOf("id" to it.id, "title" to it.title) }))
        require(arguments.keys.all { it in setOf("pageId", "back", "week", "dayOfWeek", "view", "action", "date", "courseId", "coursePanel", "overviewSort") }) { "ai_invalid_parameters" }
        arguments["coursePanel"]?.let { require(it in setOf("details", "related", "note", "task", "conflicts") && arguments["courseId"] is String) { "ai_invalid_parameters" } }
        arguments["date"]?.let { java.time.LocalDate.parse(it as String) }
        arguments["view"]?.let { require(it in setOf("day", "week", "month")) { "ai_invalid_parameters" } }
        arguments["action"]?.let { require(it in setOf("show", "today", "current_week", "previous_month", "next_month")) { "ai_invalid_parameters" } }
        arguments["overviewSort"]?.let { com.mutx163.qingyu.pages.course.CourseOverviewSortMode.valueOf(it as String) }
        arguments["courseId"]?.let { id -> require(repository.snapshot.courses.any { it.id == id }) { "ai_course_not_found" } }
        val target = when {
            arguments["back"] == true -> "__back"
            arguments["coursePanel"] == "task" -> "d2.addTask"
            arguments["coursePanel"] == "conflicts" -> "k.conflict"
            else -> arguments["pageId"] as? String ?: if (arguments.containsKey("overviewSort")) "d1.overview" else "c1.week"
        }
        require(target == "__back" || pages().any { it.id == target } || target in setOf("ai.assistant", "ai.settings")) { "ai_page_missing" }
        arguments["week"]?.let { require(it is Number && it.toDouble() == it.toInt().toDouble() && it.toInt() in 1..repository.snapshot.settings.semesterWeekCount) { "ai_invalid_parameters" } }
        arguments["dayOfWeek"]?.let { require(it is Number && it.toDouble() == it.toInt().toDouble() && it.toInt() in 1..7) { "ai_invalid_parameters" } }
        context.checkpoint()?.let { return it }
        return host.perform(AiUserActionRequest(context.operationId, AiUserActionKind.OPEN_PAGE, target, AiStrings.assistantTitle.text, MiniJson.encode(arguments), context.profileId))
    }
}
