package com.mutx163.qingyu.platform.ai

import android.content.Context
import com.mutx163.qingyu.WeeklyReportScheduler
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.WeeklyReportScheduleLogic
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.statistics.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime
import com.mutx163.qingyu.statistics.StatisticsExportOptions
import com.mutx163.qingyu.statistics.StatisticsExportModule
import com.mutx163.qingyu.pages.statistics.charts.StatisticsExportContent
import com.mutx163.qingyu.pages.timetable.*
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.TimetableHostLogic

internal class AiStatisticsTools(private val context: Context, private val repository: TimetableRepository, private val host: AiHostActions) : AiToolProvider {
    override fun definitions(context: AiExecutionContext) = listOf(
        appTool("statistics_facts", "Calculate actual weekly and semester facts, achievements, trend, utilization, rooms, teachers, ranking and heatmap. courseName selects session detail; compareProfileId selects another authorized profile.", properties = mapOf("week" to "integer", "courseName" to "string", "compareProfileId" to "string"), scope = AiCapabilityScope.PROFILE),
        appTool("statistics_view", "Operate the actual statistics page: state/week/range/detail/sessions. range=semester/week; module=TREND/TIME_UTIL/VENUE/TEACHER/RANKING/COMPARE. facts and share use explicit weeks independently.", true,
            mapOf("action" to "string", "week" to "integer", "range" to "string", "module" to "string"), listOf("action"), AiCapabilityScope.PROFILE,
            actionAccess = listOf("state", "week", "range", "detail", "sessions").associateWith { action -> AiToolAccess(setOf(AiDataPermission.READ_TIMETABLE) + if (action == "state") emptySet() else setOf(AiDataPermission.WRITE), action != "state") },
            choices = mapOf("range" to listOf("semester", "week"), "module" to StatisticsAnalysisModule.entries.map { it.name }), bounds = mapOf("week" to 1..30)).copy(identityUsesProfile = { true }),
        appTool("statistics_share", "Generate and share an actual statistics PNG. modules: OVERVIEW/ACHIEVEMENTS/STORIES/DAILY_DISTRIBUTION/NATURE_RATIO/RANKING. Delivery is unknown.", true, mapOf("week" to "integer", "modules" to "array"), scope = AiCapabilityScope.PROFILE).copy(identityUsesProfile = { true }),
        appTool("timetable_share_image", "Generate and share a timetable PNG for week or dayOfWeek=1..7.", true, mapOf("week" to "integer", "dayOfWeek" to "integer"), scope = AiCapabilityScope.PROFILE, bounds = mapOf("dayOfWeek" to 1..7, "week" to 1..30)).copy(identityUsesProfile = { true }),
        appTool("statistics_weekly_report", "Read persisted weekly report scheduling state and next fire time.", scope = AiCapabilityScope.PROFILE),
        appTool("statistics_set_weekly_report", "Set weekly reports using the native scheduler. Request notification permission before enabling; reject when delivery remains unavailable.", true, mapOf("enabled" to "boolean"), listOf("enabled"), AiCapabilityScope.PROFILE).copy(identityUsesProfile = { true }),
    )

    override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult = withContext(Dispatchers.IO) {
        val args = appArguments(argumentsJson, definitions(context).first { it.name == name }, context.arguments)
        val snapshot = repository.snapshot
        context.checkpoint()?.let { return@withContext it }
        val profile = AiCalendar.profile(snapshot)
        val week = (args["week"] as? Number)?.toInt() ?: profile.currentWeek.toInt().coerceIn(1, profile.settings.semesterWeekCount)
        require(week in 1..profile.settings.semesterWeekCount)
        val courses = snapshot.scheduledCoursesFor(profile)
        when (name) {
            "statistics_view" -> {
                val opened = host.perform(appRequest(context, AiUserActionKind.OPEN_PAGE, StatisticsStrings.statisticsTitle.text, "{}").copy(pageId = "e.statistics"))
                if (opened !is AiOperationResult.Completed) return@withContext opened
                withContext(Dispatchers.Main) {
                    val perform = kotlinx.coroutines.withTimeoutOrNull(5_000) { androidx.compose.runtime.snapshotFlow { com.mutx163.qingyu.app.AiDomainPageSessions.statistics }.filterNotNull().first() }
                        ?: return@withContext AiOperationResult.Failed("page_session_unavailable", "page_session_unavailable")
                    context.checkpoint()?.let { return@withContext it }
                    perform(args).also { if (it is AiOperationResult.Completed && args["action"] != "state") kotlin.coroutines.coroutineContext[AiOperationCommitState]?.record(it) }
                }
            }
            "statistics_facts" -> {
                val courseName = args["courseName"] as? String
                val selected = courseName?.let { selectedName ->
                    require(courses.any { it.name == selectedName }) { "course_not_found" }
                    com.mutx163.qingyu.core.CourseSessionStatsCalculator.build(selectedName, courses.filter { it.name == selectedName },
                        profile.settings, profile.tasks, profile.exams, context.date.atStartOfDay(),
                        reminderKeys = com.mutx163.qingyu.core.ClassReminderLogic.keysOf(profile.settings.classReminders))
                }
                val compare = (args["compareProfileId"] as? String)?.let { id -> snapshot.profiles.first { it.id == id } }
                appCompleted(AiStatisticsFacts.calculate(courses, week, profile.settings.semesterWeekCount, profile.settings.semesterStartDate?.toLocalDate(), context.date.atStartOfDay()) + mapOf(
                    "selectedCourse" to courseName, "sessions" to selected?.sessions?.map { mapOf("courseId" to it.courseId, "week" to it.week,
                        "date" to it.date?.toString(), "dayOfWeek" to it.dayOfWeek, "startSection" to it.startSection, "endSection" to it.endSection,
                        "startTime" to it.startTime, "endTime" to it.endTime, "location" to it.location, "phase" to it.phase.name,
                        "note" to it.noteText, "taskCount" to it.taskCount, "examCount" to it.examCount, "hasHomework" to it.hasHomework, "hasReminder" to it.hasReminder) },
                    "compareProfile" to compare?.let { mapOf("id" to it.id, "name" to it.name, "facts" to AiStatisticsFacts.calculate(snapshot.scheduledCoursesFor(it), week, it.settings.semesterWeekCount, it.settings.semesterStartDate?.toLocalDate(), context.date.atStartOfDay())) }))
            }
            "statistics_share" -> {
                val view = CourseStatisticsLogic.buildViewState(courses, profile.currentWeek.toInt(), profile.settings.semesterWeekCount,
                    profile.settings.semesterStartDate?.toLocalDate(), week, true, snapshot.profiles.size > 1,
                    now = LocalDateTime.now(), profileName = profile.name)
                val semester = view.semester ?: return@withContext AiOperationResult.Failed("no_statistics", "no_statistics")
                val modules = (args["modules"] as? List<*>)?.map { StatisticsExportModule.valueOf(it as String) }?.toSet() ?: StatisticsExportOptions.defaultModules
                require(modules.isNotEmpty())
                val ranking = StatisticsAnalysisModel.analysisViewState(StatisticsAnalysisModule.RANKING, courses, week, profile.settings.semesterWeekCount, snapshot.profiles.size > 1, profile.name).rankingRows
                context.checkpoint()?.let { return@withContext it }
                val result = appCompleted(mapOf("status" to "external_started", "mimeType" to "image/png", "delivered" to null))
                val commits = kotlin.coroutines.coroutineContext[AiOperationCommitState]
                val shared = withContext(Dispatchers.Main) {
                    context.checkpoint()?.let { return@withContext false }
                    shareStatisticsExport(this@AiStatisticsTools.context, StatisticsExportOptions(modules), StatisticsExportContent(semester, ranking), StatisticsShareText.build(view), StatisticsShareText.subject(), {},
                        fallbackToText = false, authorize = { context.authorize?.invoke() == null && repository.snapshot == snapshot }).also { if (it) commits?.record(result) }
                }
                if (shared) result else AiOperationResult.Failed("image_share_failed", "image_share_failed")
            }
            "timetable_share_image" -> {
                val model = TimetableSettingsModel.fromJson(repository.readRawSettings())
                val day = (args["dayOfWeek"] as? Number)?.toInt()
                require(day == null || day in 1..7)
                val document = day?.let { TimetableShareRequests.dayDocument(courses, week, it, profile.settings) }
                    ?: TimetableShareRequests.weekDocument(courses, week, profile.settings, TimetableStyleMapping.weekViewStyle(model),
                        TimetableHostLogic.visibleDayNumbers(model.timetableHideWeekends), context.date)
                context.checkpoint()?.let { return@withContext it }
                val result = appCompleted(mapOf("status" to "external_started", "mimeType" to "image/png", "delivered" to null))
                val commits = kotlin.coroutines.coroutineContext[AiOperationCommitState]
                val shared = shareTimetableImageResult(this@AiStatisticsTools.context, document, TimetableShareImageModel.exportWidthDp(this@AiStatisticsTools.context.resources.configuration.screenWidthDp.toFloat()),
                    authorize = { context.authorize?.invoke() == null && repository.snapshot == snapshot }, onLaunched = { commits?.record(result) })
                if (shared) result else AiOperationResult.Failed("image_share_failed", "image_share_failed")
            }
            "statistics_weekly_report" -> appCompleted(WeeklyReportScheduler.scheduleStatus(this@AiStatisticsTools.context) + mapOf("preference" to repository.readRawSettings()["weeklyReportEnabled"]))
            "statistics_set_weekly_report" -> {
                if (args["enabled"] == true && !WeeklyReportScheduler.canDeliver(this@AiStatisticsTools.context)) {
                    if (android.os.Build.VERSION.SDK_INT >= 33 &&
                        androidx.core.content.ContextCompat.checkSelfPermission(this@AiStatisticsTools.context, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                        val permission = host.perform(appRequest(context, AiUserActionKind.REQUEST_PERMISSION, StatisticsStrings.weeklyReportTitle.text,
                            com.mutx163.qingyu.core.MiniJson.encode(mapOf("permissions" to listOf(android.Manifest.permission.POST_NOTIFICATIONS)))))
                        if (permission !is AiOperationResult.Completed) return@withContext permission
                    }
                    if (!WeeklyReportScheduler.canDeliver(this@AiStatisticsTools.context)) {
                        val confirmed = host.perform(appRequest(context, AiUserActionKind.CONFIRM, StatisticsStrings.weeklyReportTitle.text,
                            com.mutx163.qingyu.core.MiniJson.encode(mapOf("message" to StatisticsStrings.weeklyReportPermissionMissing.text, "action" to "open_notification_settings"))).copy(id = context.operationId + ":notification_settings"))
                        if (confirmed !is AiOperationResult.Completed) return@withContext confirmed
                        context.checkpoint()?.let { return@withContext it }
                        val commits = kotlin.coroutines.coroutineContext[AiOperationCommitState]
                        val opened = withContext(Dispatchers.Main) {
                            context.checkpoint()?.let { return@withContext it }
                            val intent = android.content.Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, this@AiStatisticsTools.context.packageName)
                                .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, WeeklyReportScheduler.CHANNEL_ID)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            this@AiStatisticsTools.context.startActivity(intent)
                            appCompleted(mapOf("status" to "notification_settings_opened", "weeklyReportEnabled" to WeeklyReportScheduler.isEnabled(this@AiStatisticsTools.context), "permissionGranted" to null)).also { commits?.record(it) }
                        }
                        if (opened !is AiOperationResult.Completed) return@withContext opened
                        val resumed = host.perform(appRequest(context, AiUserActionKind.CONFIRM, StatisticsStrings.weeklyReportTitle.text,
                            com.mutx163.qingyu.core.MiniJson.encode(mapOf("message" to StatisticsStrings.weeklyReportPermissionMissing.text, "action" to "verify_notification_settings"))).copy(id = context.operationId + ":notification_verify"))
                        if (resumed !is AiOperationResult.Completed) return@withContext resumed
                        context.checkpoint()?.let { return@withContext it }
                        if (!WeeklyReportScheduler.canDeliver(this@AiStatisticsTools.context)) return@withContext AiOperationResult.Failed("notification_unavailable", "notification_unavailable")
                    }
                }
                require(snapshot.activeProfileId == context.profileId && !profile.isPartnerImported) { "ai_stale" }
                context.commit {
                require(repository.snapshot == snapshot) { "ai_stale" }
                WeeklyReportToggleLogic.applyToggle(args["enabled"] as Boolean, plan = {
                    WeeklyReportToggleLogic.Plan(WeeklyReportScheduleLogic.nextFireAtMillis(LocalDateTime.now()), WeeklyReportScheduleLogic.buildTitle(),
                        WeeklyReportScheduleLogic.buildBody(courses, profile.currentWeek.toInt(), profile.settings.semesterWeekCount))
                }, canDeliver = { WeeklyReportScheduler.canDeliver(this@AiStatisticsTools.context) },
                    scheduleNext = { plan -> WeeklyReportScheduler.scheduleNext(this@AiStatisticsTools.context, true, plan.fireAtMillis, plan.title, plan.body) },
                    cancel = { WeeklyReportScheduler.cancel(this@AiStatisticsTools.context) },
                    writeSettings = { enabled -> repository.updateSettingsForProfile(context.profileId) { it + ("weeklyReportEnabled" to enabled) } })
                appCompleted(mapOf("enabled" to WeeklyReportScheduler.isEnabled(this@AiStatisticsTools.context)))
                }
            }
            else -> AiOperationResult.Failed("unknown_tool", name)
        }
    }
}
