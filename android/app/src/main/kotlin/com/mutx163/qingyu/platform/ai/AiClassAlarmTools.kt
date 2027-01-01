package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.*
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.live.ClassAlarmOperation
import java.time.LocalDate
import java.time.LocalDateTime

class AiClassAlarmTools(private val repository: TimetableRepository, private val host: AiHostActions) : AiToolProvider {
    override fun definitions(context: AiExecutionContext) = listOf(settingsDefinition("course_system_alarm",
        "Preview or request the existing weekly system clock alarm for a real course occurrence, with lead minutes or a custom minute-of-day. The clock app owns the alarm: launched is not proof it was saved. Or open system alarms.", mapOf(
            "action" to mapOf("type" to "string", "enum" to listOf("plan", "set", "open_clock")),
            "courseId" to mapOf("type" to "string"), "date" to mapOf("type" to "string"),
            "leadMinutes" to mapOf("type" to "integer", "minimum" to 0, "maximum" to 120),
            "minuteOfDay" to mapOf("type" to "integer", "minimum" to 0, "maximum" to 1439)), listOf("action"),
        AiCapabilityScope.PROFILE, permissions = setOf(AiDataPermission.READ_TIMETABLE, AiDataPermission.READ_SETTINGS),
        actionAccess = mapOf("plan" to AiToolAccess(setOf(AiDataPermission.READ_TIMETABLE, AiDataPermission.READ_SETTINGS)),
            "set" to AiToolAccess(setOf(AiDataPermission.READ_TIMETABLE, AiDataPermission.READ_SETTINGS, AiDataPermission.WRITE), true),
            "open_clock" to AiToolAccess(emptySet()))))

    override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
        return try {
        val args = context.settingsArguments(argumentsJson)
        context.checkpoint()?.let { return it }
        val action = args.text("action")
        if (action == "open_clock") return settingsInteraction(host, context, AiUserActionKind.OPEN_PAGE, "ai-class-alarm",
            CourseActionStrings.classAlarmOpenClock.text, mapOf("action" to action))
        require(action == "plan" || action == "set") { "unknown_alarm_action" }
        val date = LocalDate.parse(args.text("date"))
        fun integer(key: String): Int? {
            val value = args[key] ?: return null
            require(value is Number && value.toDouble().isFinite() && value.toDouble() == value.toInt().toDouble()) { "integer_required:" + key }
            return value.toInt()
        }
        val lead = integer("leadMinutes") ?: ClassAlarmPlanLogic.leadMinutesFromSettings(repository.settingsJson())
        val minute = integer("minuteOfDay")
        val plan = ClassAlarmOperation.plan(repository.snapshot, args.text("courseId"), date, lead, minute, LocalDateTime.now())
        val payload = mapOf("action" to action, "courseId" to args.text("courseId"), "date" to date.toString(), "leadMinutes" to lead,
            "minuteOfDay" to minute, "hour" to plan.hour, "minute" to plan.minute, "label" to plan.label, "repeatDays" to plan.repeatDays)
        if (action == "plan") return AiOperationResult.Completed(MiniJson.encode(payload + ("systemSaveVerifiable" to false)))
        val confirmed = settingsInteraction(host, context, AiUserActionKind.CONFIRM, "ai-settings-confirm",
            CourseActionStrings.classAlarmCourseConfirmTitle.text, mapOf("detail" to
                (plan.label + " · " + date + " · " + ClassAlarmPlanLogic.formatClock(plan.hour * 60 + plan.minute) + " · " +
                    CourseActionStrings.classAlarmConfirmMessage(
                        com.mutx163.qingyu.pages.course.CourseActionSheetStrings.weekdayLabel(ClassAlarmPlanLogic.isoWeekdayFromCalendar(plan.repeatDays.first())),
                        ClassAlarmPlanLogic.formatClock(plan.hour * 60 + plan.minute), lead, ""))))
        if (confirmed !is AiOperationResult.Completed) return confirmed
        settingsInteraction(host, context, AiUserActionKind.OPEN_PAGE, "ai-class-alarm", CourseActionStrings.classAlarmOpenClock.text, payload)
    } catch (error: Exception) {
        if (error is java.util.concurrent.CancellationException) throw error
        AiOperationResult.Failed("class_alarm_failed", error.message ?: "class_alarm_failed")
    }
    }
}
