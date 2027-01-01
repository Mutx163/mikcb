package com.mutx163.qingyu.platform.ai

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.mutx163.qingyu.BuildConfig
import com.mutx163.qingyu.MemoryStatsCollector
import com.mutx163.qingyu.R
import com.mutx163.qingyu.UmengApplication
import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.diagnostics.LiveFixtureActions
import com.mutx163.qingyu.pages.live.LiveCourseTestStage
import com.mutx163.qingyu.pages.live.LiveDisplayStore
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.widgetdata.MILESTONE_RECENT_END_LABEL_KEY
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

internal class AiDiagnosticsTestTools(private val context: Context, private val repository: TimetableRepository, private val host: AiHostActions) : AiToolProvider {
    private val store = TimetableStore(PrefsKeyValueStore(context))
    private val trigger = LiveTestTrigger(context, repository, store::loadSettingsJson) { key ->
        context.getString(if (key == MILESTONE_RECENT_END_LABEL_KEY) R.string.milestone_recent_end else R.string.milestone_next_start)
    }
    override fun definitions(context: AiExecutionContext): List<AiToolDefinition> {
        if (!MemoryStatsCollector.isDiagnosticsPackage(this.context)) return emptyList()
        return listOf(appTool("diagnostics_test", "Visible diagnostic builds only. Actions status/start_session/cancel_session/start_course/stop_course/fixture_install/fixture_clear/fixture_trigger/holiday_override/showcase. Debug builds additionally expose crash/anr with confirmation.", true,
            mapOf("action" to "string", "courseId" to "string", "stage" to "string", "sectionNumber" to "integer", "leadMinutes" to "integer", "enabled" to "boolean"), listOf("action"), AiCapabilityScope.PROFILE,
            actionAccess = (listOf("status", "start_session", "cancel_session", "start_course", "stop_course", "fixture_install", "fixture_clear", "fixture_trigger", "holiday_override", "showcase") +
                if (BuildConfig.DEBUG) listOf("crash", "anr") else emptyList()).associateWith { action ->
                AiToolAccess(setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.READ_TIMETABLE) + if (action == "status") emptySet() else setOf(AiDataPermission.WRITE), action != "status")
            }, choices = mapOf("stage" to LiveCourseTestStage.entries.map { it.name }), bounds = mapOf("leadMinutes" to 1..30, "sectionNumber" to 1..repository.snapshot.settings.sections.size)))
    }

    override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
        val definition = definitions(context).singleOrNull() ?: return AiOperationResult.Failed("ai_forbidden", "diagnostics_build_required")
        val args = appArguments(argumentsJson, definition, context.arguments)
        val action = args["action"] as String
        require(action in setOf("status", "start_session", "cancel_session", "start_course", "stop_course", "fixture_install", "fixture_clear", "fixture_trigger", "holiday_override", "showcase", "crash", "anr"))
        if (action in setOf("crash", "anr")) require(BuildConfig.DEBUG) { "ai_forbidden" }
        val stage = (args["stage"] as? String)?.let(LiveCourseTestStage::valueOf) ?: LiveCourseTestStage.BEFORE_CLASS
        val section = (args["sectionNumber"] as? Number)?.toInt()
        val lead = (args["leadMinutes"] as? Number)?.toInt() ?: 1
        require(lead in 1..30)
        if (action == "fixture_trigger") require(section != null && section in repository.snapshot.settings.sections.indices.map { it + 1 })
        if (action == "start_course") require(args["courseId"] is String)
        if (action == "holiday_override") require(args["enabled"] is Boolean)
        if (action in setOf("crash", "anr", "fixture_install", "fixture_clear")) {
            val confirmation = host.perform(appRequest(context, AiUserActionKind.CONFIRM, action, MiniJson.encode(mapOf(
                "action" to action, "profileId" to context.profileId, "arguments" to args))))
            if (confirmation !is AiOperationResult.Completed) return confirmation
        }
        context.checkpoint()?.let { return it }
        require(context.profileId == repository.snapshot.activeProfileId) { "ai_stale" }
        if (action == "showcase") return AiUtilityTools(this.context, repository, host).execute("help_showcase", MiniJson.encode(mapOf("action" to "state")),
            context.copy(arguments = mapOf("action" to "state")))
        if (action == "start_course") {
            val course = repository.snapshot.courses.first { it.id == args["courseId"] }
            val display = LiveDisplayStore(store).loadDisplay(forDuringEnd = stage == LiveCourseTestStage.DURING_CLASS)
            return withContext(NonCancellable + Dispatchers.Main) {
                context.checkpoint()?.let { return@withContext it }
                when (val result = trigger.startCourseTest(course, stage, display)) {
                is LiveTestTrigger.Outcome.Started -> appCompleted(mapOf("started" to true, "courseId" to course.id, "stage" to stage.name))
                LiveTestTrigger.Outcome.InFlight -> AiOperationResult.Failed("test_busy", "test_busy")
                LiveTestTrigger.Outcome.IslandDisabled -> AiOperationResult.Failed("island_disabled", "island_disabled")
                is LiveTestTrigger.Outcome.DispatchFailed -> AiOperationResult.Failed("notification_failed", result.detail)
                }.also { if (it is AiOperationResult.Completed) kotlin.coroutines.coroutineContext[AiOperationCommitState]?.record(it) }
            }
        }
        return withContext(Dispatchers.Main) { context.commit {
            when (action) {
                "status" -> appCompleted(mapOf("selfCheckActive" to trigger.selfCheckActive, "courseTest" to trigger.courseTestLabel, "holidayOverride" to repository.readRawSettings()["holidayOverrideEnabled"]))
                "start_session" -> appCompleted(mapOf("result" to trigger.startProductionSession().name, "active" to trigger.selfCheckActive))
                "cancel_session", "stop_course" -> { trigger.cancelStagePreview(); appCompleted(mapOf("selfCheckActive" to trigger.selfCheckActive, "courseTest" to trigger.courseTestLabel)) }
                "fixture_install" -> appCompleted(mapOf("installedCourses" to LiveFixtureActions.installGrid(RepositoryFixtureHost(repository), LocalDateTime.now(), repository.snapshot.settings.semesterWeekCount)))
                "fixture_clear" -> appCompleted(mapOf("removedCourses" to LiveFixtureActions.clear(RepositoryFixtureHost(repository))))
                "fixture_trigger" -> {
                    val course = LiveFixtureActions.upsertTimed(RepositoryFixtureHost(repository), requireNotNull(section), LocalDateTime.now(), lead.toLong())
                    trigger.productionRefresh()
                    appCompleted(mapOf("savedCourseId" to course.id, "refreshRequested" to true, "notificationDelivered" to null))
                }
                "holiday_override" -> {
                    repository.updateSettingsForProfile(context.profileId) { it + ("holidayOverrideEnabled" to args["enabled"]) }
                    appCompleted(mapOf("enabled" to repository.readRawSettings()["holidayOverrideEnabled"]))
                }
                "crash", "anr" -> {
                    UmengApplication.initializeAnalyticsIfNeeded(this@AiDiagnosticsTestTools.context.applicationContext)
                    Handler(Looper.getMainLooper()).postDelayed({
                        if (action == "crash") throw RuntimeException("Manual Umeng U-APM test crash")
                        Thread.sleep(30_000L)
                    }, 300)
                    appCompleted(mapOf("status" to "test_scheduled", "action" to action, "executed" to null))
                }
                else -> error("ai_invalid_request")
            }
        } }
    }
}
