package com.mutx163.qingyu.platform.ai

import android.content.Context
import com.mutx163.qingyu.MemoryStatsCollector
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.AiSelfCheckSession
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.infra.*
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.diagnostics.AiDiagnosticsPreferences
import com.mutx163.qingyu.pages.guide.UserGuideModel
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.platform.AndroidTransferShareAdapter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.withTimeoutOrNull
import com.mutx163.qingyu.pages.diagnostics.chronologicalDiagnosticsEntries

fun createAiAppTools(context: Context, repository: TimetableRepository, host: AiHostActions): List<AiToolProvider> = listOf(
    AiTransferTools(context, repository, host), AiSyncTools(context, repository, host),
    AiStatisticsTools(context, repository, host), AiAppTools(context, repository, host), AiUpdateTools(context, repository, host),
    AiUtilityTools(context, repository, host),
    AiDiagnosticsTestTools(context, repository, host),
)

internal fun appTool(name: String, description: String, mutating: Boolean = false,
    properties: Map<String, String> = emptyMap(), required: List<String> = emptyList(),
    scope: AiCapabilityScope = AiCapabilityScope.APP,
    actionAccess: Map<String, AiToolAccess> = emptyMap(),
    choices: Map<String, List<String>> = emptyMap(), bounds: Map<String, IntRange> = emptyMap()) = AiToolDefinition(name, description, MiniJson.encode(mapOf(
        "type" to "object", "properties" to properties.mapValues { (key, type) ->
            mapOf("type" to type) +
                (if (key == "action" && actionAccess.isNotEmpty()) mapOf("enum" to actionAccess.keys.toList())
                    else choices[key]?.let { mapOf("enum" to it) }.orEmpty()) +
                (if (type == "array") mapOf("items" to mapOf("type" to "string")) else emptyMap()) +
                bounds[key]?.let { mapOf("minimum" to it.first, "maximum" to it.last) }.orEmpty()
        }, "required" to required, "additionalProperties" to false)), scope, mutating,
    access = AiToolAccess(when {
        name in setOf("statistics_weekly_report", "statistics_set_weekly_report") -> setOf(AiDataPermission.READ_TIMETABLE, AiDataPermission.READ_SETTINGS)
        name.startsWith("statistics_") || name.startsWith("calendar_") || name == "timetable_share_image" -> setOf(AiDataPermission.READ_TIMETABLE)
        name.startsWith("transfer_") || name.startsWith("sync_") || name.startsWith("couple_") || name.startsWith("diagnostics_") -> setOf(AiDataPermission.READ_TIMETABLE, AiDataPermission.READ_SETTINGS)
        else -> setOf(AiDataPermission.READ_SETTINGS)
    } + if (mutating) setOf(AiDataPermission.WRITE) else emptySet(), mutating), actionAccess = actionAccess)

internal fun appArguments(json: String, definition: AiToolDefinition, parsed: Map<*, *>? = null): Map<*, *> {
    val arguments = parsed ?: MiniJson.parse(json) as? Map<*, *> ?: error("ai_invalid_request")
    val schema = MiniJson.parse(definition.inputSchema) as Map<*, *>
    val properties = schema["properties"] as Map<*, *>
    require((schema["required"] as List<*>).all { it in arguments }) { "ai_invalid_request" }
    require(arguments.keys.all { it in properties }) { "ai_invalid_request" }
    arguments.forEach { (key, value) ->
        val property = properties[key] as Map<*, *>
        val type = property["type"]
        require(when (type) {
            "string" -> value is String
            "boolean" -> value is Boolean
            "integer" -> value is Number && value.toDouble() % 1.0 == 0.0 && value.toDouble() in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble()
            "number" -> value is Number && value.toDouble().isFinite()
            "array" -> value is List<*> && value.all { it is String }
            else -> false
        }) { "ai_invalid_request" }
        require(property["enum"] == null || value in property["enum"] as List<*>) { "ai_invalid_request" }
        if (value is Number) {
            require(property["minimum"] == null || value.toDouble() >= (property["minimum"] as Number).toDouble()) { "ai_invalid_request" }
            require(property["maximum"] == null || value.toDouble() <= (property["maximum"] as Number).toDouble()) { "ai_invalid_request" }
        }
    }
    return arguments
}
internal fun appCompleted(value: Any?) = AiOperationResult.Completed(MiniJson.encode(value))
internal fun appRequest(context: AiExecutionContext, kind: AiUserActionKind, title: String, payload: String) =
    AiUserActionRequest(context.operationId + ":" + kind.name.lowercase(), kind, null, when (kind) {
        AiUserActionKind.CONFIRM -> title
        AiUserActionKind.PICK_FILE -> com.mutx163.qingyu.pages.transfer.TransferStrings.restoreFromFile.text
        else -> title
    }, payload, context.profileId)

internal suspend fun shareAppFile(context: Context, host: AiHostActions, execution: AiExecutionContext, fileName: String, content: String,
    text: String, save: Boolean = false, mimeType: String = "application/json"): AiOperationResult {
    if (save) return host.perform(appRequest(execution, AiUserActionKind.SHARE, text, MiniJson.encode(mapOf(
        "action" to "save_file", "fileName" to fileName, "content" to content, "mimeType" to mimeType, "text" to text))))
    return withContext(Dispatchers.Main) {
        execution.checkpoint()?.let { return@withContext it }
        val operationContext = currentCoroutineContext()
        val completed = appCompleted(mapOf("status" to "external_started", "fileName" to fileName, "delivered" to null))
        var denied: AiOperationResult.Failed? = null
        when (val outcome = AndroidTransferShareAdapter(context).share(fileName, content, text, text, mimeType,
            beforeLaunch = {
                operationContext.ensureActive()
                denied = execution.authorize?.invoke()
                denied == null
            }, onLaunched = { operationContext[AiOperationCommitState]?.record(completed) })) {
            is AndroidTransferShareAdapter.Outcome.Launched -> completed
            is AndroidTransferShareAdapter.Outcome.Failed -> denied ?: AiOperationResult.Failed("share_failed", outcome.failure.name)
        }
    }
}

internal class AiAppTools(private val context: Context, private val repository: TimetableRepository, private val host: AiHostActions) : AiToolProvider {
    private val preferences = AiDiagnosticsPreferences(repository, PrefsKeyValueStore(context))
    override fun definitions(context: AiExecutionContext) = listOf(
        appTool("diagnostics_reporting_status", "Read error reporting preference independently of local diagnostic recording."),
        appTool("diagnostics_set_reporting", "Set error reporting; effective after the next application start.", true, mapOf("enabled" to "boolean"), listOf("enabled")),
        appTool("diagnostics_recording_status", "Read local diagnostic recording for the target profile.", scope = AiCapabilityScope.PROFILE),
        appTool("diagnostics_set_recording", "Set local diagnostic recording for the target profile without changing error reporting.", true, mapOf("enabled" to "boolean"), listOf("enabled"), AiCapabilityScope.PROFILE).copy(identityUsesProfile = { true }),
        appTool("diagnostics_self_check_refresh", "Read the self-check page session auto-refresh state."),
        appTool("diagnostics_set_self_check_refresh", "Set self-check session auto-refresh, opening and awaiting the actual page session when needed.", true, mapOf("enabled" to "boolean"), listOf("enabled")),
        appTool("diagnostics_logs", "Read actual logs: level=all/error/warn/info/debug/verbose; order=asc/desc; source=app/native/merged; view=structured/raw; offset pages results; networkOnly filters network entries.", properties = mapOf("level" to "string", "order" to "string", "source" to "string", "limit" to "integer", "offset" to "integer", "networkOnly" to "boolean", "view" to "string")),
        appTool("diagnostics_export_logs", "Export merged application and native diagnostics. System sharing only proves launch.", true),
        appTool("diagnostics_clear_logs", "Confirm on phone, then clear application and native logs.", true),
        appTool("diagnostics_record_problem", "Start or stop an actual problem recording.", true, mapOf("enabled" to "boolean"), listOf("enabled")),
        appTool("diagnostics_mark_problem", "Mark the current scene in an active problem recording.", true),
        appTool("diagnostics_problem_records", "List recorded problem attachments by file name for report export."),
        appTool("diagnostics_memory", "Read actual application memory and performance samples, diagnostic builds only."),
        appTool("help_search", "Search existing user guide questions and answers.", properties = mapOf("query" to "string")),
    ).filter { it.name != "diagnostics_memory" || MemoryStatsCollector.isDiagnosticsPackage(this.context) }

    override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
        val args = appArguments(argumentsJson, definitions(context).first { it.name == name }, context.arguments)
        context.checkpoint()?.let { return it }
        if (name == "diagnostics_self_check_refresh") return withContext(Dispatchers.Main) { appCompleted(mapOf("active" to (AiSelfCheckSession.setAutoRefresh != null), "enabled" to AiSelfCheckSession.autoRefresh)) }
        if (name == "diagnostics_set_self_check_refresh") {
            if (withContext(Dispatchers.Main) { AiSelfCheckSession.setAutoRefresh == null }) {
                val opened = host.perform(appRequest(context, AiUserActionKind.OPEN_PAGE, AiStrings.permissions.text, "{}").copy(pageId = "b.liveSelfCheck"))
                if (opened !is AiOperationResult.Completed) return opened
            }
            return withContext(Dispatchers.Main) {
                val setter = withTimeoutOrNull(5_000) { snapshotFlow { AiSelfCheckSession.setAutoRefresh }.filterNotNull().first() }
                    ?: return@withContext AiOperationResult.Failed("page_session_unavailable", "page_session_unavailable")
                context.checkpoint()?.let { return@withContext it }
                context.commit {
                    setter.invoke(args["enabled"] as Boolean)
                    appCompleted(mapOf("enabled" to AiSelfCheckSession.autoRefresh))
                }
            }
        }
        if (name == "diagnostics_clear_logs") {
            val confirmed = host.perform(appRequest(context, AiUserActionKind.CONFIRM, name, MiniJson.encode(mapOf("sources" to listOf("app", "native"), "recordingsAffected" to false))))
            if (confirmed !is AiOperationResult.Completed) return confirmed
        }
        return withContext(Dispatchers.IO) {
            context.checkpoint()?.let { return@withContext it }
            when (name) {
                "diagnostics_reporting_status" -> appCompleted(mapOf("enabled" to preferences.reportingEnabled(), "effectiveAfterRestart" to true))
                "diagnostics_set_reporting" -> { preferences.setReportingEnabled(args["enabled"] as Boolean); appCompleted(mapOf("enabled" to preferences.reportingEnabled(), "effectiveAfterRestart" to true)) }
                "diagnostics_recording_status" -> {
                    appCompleted(mapOf("enabled" to preferences.recordingEnabled(context.profileId)))
                }
                "diagnostics_set_recording" -> {
                    preferences.setRecordingEnabled(context.profileId, args["enabled"] as Boolean)
                    appCompleted(mapOf("enabled" to preferences.recordingEnabled(context.profileId)))
                }
                "diagnostics_logs" -> {
                    val source = args["source"] as? String ?: "merged"
                    require(source in setOf("app", "native", "merged"))
                    val raw = when (source) { "app" -> AppLogStore.readText(true); "native" -> AppLogStore.readNativeText(); else -> AppLogStore.readMergedText(true) }
                    val level = DiagnosticsLogLevel.valueOf((args["level"] as? String ?: "all").uppercase())
                    val order = args["order"] as? String ?: "desc"
                    require(order in setOf("asc", "desc"))
                    val limit = (args["limit"] as? Number)?.toInt() ?: 100
                    require(limit in 1..500)
                    val offset = (args["offset"] as? Number)?.toInt() ?: 0
                    require(offset >= 0)
                    val view = args["view"] as? String ?: "structured"
                    require(view in setOf("structured", "raw"))
                    val rows = chronologicalDiagnosticsEntries(parseDiagnosticsLog(raw), level, args["networkOnly"] == true).let { if (order == "asc") it else it.reversed() }
                    val page = rows.drop(offset).take(limit)
                    appCompleted(mapOf("total" to rows.size, "offset" to offset, "nextOffset" to (offset + page.size).takeIf { it < rows.size },
                        "view" to view, "rows" to page.map {
                            if (view == "raw") return@map mapOf("id" to it.stableId, "raw" to it.rawBlock)
                            mapOf("id" to it.stableId, "time" to it.timeMillis, "level" to it.level.name, "source" to it.sourceKey, "category" to it.category, "message" to it.message, "detail" to it.detailEntries.associate { entry -> entry.key to entry.value })
                        }))
                }
                "diagnostics_export_logs" -> shareAppFile(this@AiAppTools.context, host, context, "diagnostics-${context.date}.txt", AppLogStore.readMergedText(true), "diagnostics", mimeType = "text/plain")
                "diagnostics_clear_logs" -> {
                    val app = AppLogStore.clear()
                    val native = AppLogStore.clearNative()
                    appCompleted(mapOf("cleared" to (app && native), "app" to app, "native" to native))
                }
                "diagnostics_record_problem" -> {
                    val enabled = args["enabled"] as Boolean
                    val file = if (enabled) AppLogStore.startReportRecording() else AppLogStore.stopReportRecording()
                    if (file == null) return@withContext AiOperationResult.Failed("recording_unavailable", "recording_unavailable")
                    appCompleted(mapOf("recording" to AppLogStore.isReportRecordingActive(), "fileName" to file.name))
                }
                "diagnostics_mark_problem" -> if (ReportActionTrail.markProblem()) appCompleted(mapOf("marked" to true)) else AiOperationResult.Failed("recording_unavailable", "recording_unavailable")
                "diagnostics_problem_records" -> appCompleted(AppLogStore.recentReportRecordings().map { mapOf("fileName" to it.name, "bytes" to it.length(), "modifiedAt" to it.lastModified()) })
                "diagnostics_memory" -> {
                    require(MemoryStatsCollector.isDiagnosticsPackage(this@AiAppTools.context)) { "ai_forbidden" }
                    appCompleted(MemoryStatsCollector.buildSnapshot(this@AiAppTools.context))
                }
                "help_search" -> appCompleted(UserGuideModel.filterFaq(query = args["query"] as? String ?: "").map { mapOf("id" to it.id, "question" to it.question, "answer" to it.answer) })
                else -> AiOperationResult.Failed("unknown_tool", name)
            }.also { result -> if (result is AiOperationResult.Completed && definitions(context).first { it.name == name }.access.mutating) kotlin.coroutines.coroutineContext[AiOperationCommitState]?.record(result) }
        }
    }
}
