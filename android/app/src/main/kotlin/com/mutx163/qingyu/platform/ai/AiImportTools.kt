package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.*
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.import.*
import com.mutx163.qingyu.pages.import.warehouse.*
import com.mutx163.qingyu.pages.timetable.TimetableProfilesController
import java.net.URI
import java.time.LocalDateTime
import java.util.Base64

class AiImportTools(
    private val repository: TimetableRepository,
    private val store: KeyValueStore,
    private val host: AiHostActions,
) : AiToolProvider {
    override fun definitions(context: AiExecutionContext) = listOf(
        AiToolDefinition("timetable_import_template", "Download the real CSV import template through the existing system share sheet. Reports external_started, not that another app saved it.",
            """{"type":"object","properties":{},"additionalProperties":false}""", AiCapabilityScope.INTERACTION, access = AiToolAccess(emptySet(), true)),
        AiToolDefinition("timetable_import", "Import ICS, CSV/XLSX, images/PDF recognition JSON, legacy pasted recognition JSON or school schedules through the existing review. targetId selects an existing profile; newProfileName creates a draft. text supplies raw ICS/CSV or recognized JSON. File selection, login, corrections, colors, calendar, week alignment, clock expansion and update/replace choices remain in the original review. Success requires the original confirmation to save.", importSchema, AiCapabilityScope.PROFILE, true, access = AiToolAccess(AiDataPermission.entries.toSet(), true),
            identityUsesProfile = { it["targetId"] == null && it["newProfileName"] == null }),
        AiToolDefinition("timetable_import_colors", "Read or explicitly assign random import colors, palette group and text colors.", colorSchema, AiCapabilityScope.APP, true,
            access = AiToolAccess(setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.WRITE), true),
            actionAccess = mapOf("get" to AiToolAccess(setOf(AiDataPermission.READ_SETTINGS)), "set" to AiToolAccess(setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.WRITE), true))),
        AiToolDefinition("timetable_auto_refresh", "Read or assign school refresh enabled, everyLaunch/intervalHours/dailyAt, interval and daily minute. run and review resume the real school check. undo uses the original partial undo; unbind removes the school update binding.", refreshSchema, AiCapabilityScope.PROFILE, true,
            actionAccess = mapOf("get" to AiToolAccess(setOf(AiDataPermission.READ_TIMETABLE, AiDataPermission.READ_SETTINGS))) +
                setOf("set", "run", "review", "undo", "unbind").associateWith { AiToolAccess(AiDataPermission.entries.toSet(), true) },
            identityUsesProfile = { it["action"] in setOf("run", "review", "undo", "unbind") }),
        AiToolDefinition("timetable_warehouse_records", "List macro and debug records, read/set/clear adapter login URLs, or delete macro/debug records with confirmation. Credentials stay in the login UI. To run a recording or school import use timetable_import.", warehouseSchema, AiCapabilityScope.APP, true,
            actionAccess = setOf("list", "get_url", "get_debug", "active_sessions", "read_log").associateWith { AiToolAccess(setOf(AiDataPermission.READ_SETTINGS)) } +
                setOf("set_url", "delete_macro", "delete_debug", "save_debug", "control", "copy_log", "export_log").associateWith { AiToolAccess(setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.WRITE), true) }),
    )

    override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
        val args = context.arguments ?: MiniJson.parse(argumentsJson) as Map<*, *>
        if (name == "timetable_import_template") {
            require(args.isEmpty()) { "ai_invalid_parameters" }
            context.checkpoint()?.let { return it }
            val commitState = kotlin.coroutines.coroutineContext[AiOperationCommitState]
            return host.perform(AiUserActionRequest(context.operationId + ":template", AiUserActionKind.SHARE, "ai_import_template",
                ImportStrings.downloadSpreadsheetTemplateAction.text, "{}", context.profileId, context.authorize, { commitState?.record(it) }))
        }
        if (name == "timetable_import_colors") return colors(args, context)
        if (name == "timetable_warehouse_records") return records(args, context)
        if (context.profileId != repository.snapshot.activeProfileId) return AiOperationResult.Failed("ai_stale", AiStrings.stale.text)
        if (name == "timetable_auto_refresh") return refresh(args, context)
        require(name == "timetable_import") { "ai_unknown_action" }
        require(args.keys.all { it in setOf("source", "targetId", "newProfileName", "text", "bytesBase64", "fileName", "schoolId", "adapterId", "mode", "debugRecordId") } && args.values.all { it is String }) { "ai_invalid_parameters" }
        val source = args["source"] as? String ?: error("ai_information_missing")
        require(source in setOf("ics", "spreadsheet", "image", "paste", "warehouse")) { "ai_invalid_parameters" }
        require(args["mode"] == null || source == "warehouse" && args["mode"] in setOf("import", "record", "replay", "debug")) { "ai_invalid_parameters" }
        require(args["adapterId"] == null || args["schoolId"] != null) { "ai_information_missing" }
        if (args["mode"] == "replay") require(args["schoolId"] != null && args["adapterId"] != null) { "ai_information_missing" }
        require(args["mode"] != "debug" || args["debugRecordId"] is String) { "ai_information_missing" }
        val newName = args["newProfileName"] as? String
        require(newName == null || args["targetId"] == null) { "ai_invalid_parameters" }
        val draft = newName?.let { TimetableProfilesController(repository, idFactory = { context.operationId }).prepareProfile(it) }
        val targetId = draft?.id ?: args["targetId"] as? String ?: requireNotNull(context.profileId)
        val commitState = kotlin.coroutines.coroutineContext[AiOperationCommitState]
        val facts = linkedMapOf<String, Any?>("courseStatus" to "not_applied", "macroStatus" to "not_requested",
            "bindingStatus" to "not_offered", "sharedSteps" to emptyMap<String, Any?>())
        fun record(update: Map<*, *>): AiOperationResult.Completed = synchronized(facts) {
            val shared = (facts["sharedSteps"] as Map<*, *>) + (update["sharedSteps"] as? Map<*, *> ?: emptyMap<String, Nothing>())
            facts.putAll(update.entries.associate { it.key as String to it.value })
            facts["sharedSteps"] = shared
            AiOperationResult.Completed(MiniJson.encode(facts)).also { commitState?.record(it) }
        }
        fun finishWaiting(status: String) = synchronized(facts) {
            val pending = facts.filter { (key, value) ->
                key == "macroStatus" && value in setOf("recording", "awaiting_save") || key == "bindingStatus" && value == "offered"
            }.mapValues { status }
            if (pending.isNotEmpty()) record(pending + mapOf("interactionStatus" to status))
        }
        val confirmation = ImportConfirmation(repository, targetId, draft,
            authorize = { context.authorize?.invoke()?.code }, onApplied = { result ->
                record(mapOf("profileId" to result.profileId, "importedCount" to result.importedCount, "courseStatus" to "saved"))
                context.activateImportTarget?.invoke(result.profileId)
            })
        val target = confirmation.target ?: return AiOperationResult.Failed("ai_target_missing", AiStrings.missingInfo.text)
        if (target.isPartnerImported) return AiOperationResult.Failed("ai_read_only", AiStrings.permissionDenied.text)
        val times = TimeSchemePreview(confirmation.baseline)
        val text = args["text"] as? String
        val file = when {
            source in setOf("image", "paste") && text != null -> {
                val parsed = parseAiImageImportJson(text, requireExplicitSchedule = true)
                val review = AiImageImportApply.review(confirmation, parsed) ?: error("ai_information_missing")
                FileImportReview(target, times, review.calendar.originalCourses, warnings = parsed.warnings)
            }
            source == "ics" && text != null -> {
                val parsed = IcsImportModel.parseWakeUpSchedule(text)
                FileImportReview(target, times, parsed.courses, parsed.semesterStart)
            }
            source == "spreadsheet" && (text != null || args["bytesBase64"] != null) -> {
                val bytes = text?.toByteArray(Charsets.UTF_8) ?: Base64.getDecoder().decode(args["bytesBase64"] as String)
                require(bytes.size <= SpreadsheetImportModel.MAX_FILE_BYTES) { "ai_file_too_large" }
                val fileName = args["fileName"] as? String ?: "courses.csv"
                val sections = confirmation.baseline.timeSchemes.firstOrNull { it.id == target.settings.activeTimeSchemeId }?.sections ?: target.settings.sections
                val settings = target.settings.copy(sections = sections)
                val parsed = when (ImportFlowModel.isXlsxFile(fileName)) {
                    true -> SpreadsheetImportModel.parseRows(XlsxSheetDecoder.decodeFirstSheet(bytes), fileName, settings)
                    false -> SpreadsheetImportModel.parseBytes(bytes, fileName, settings)
                }
                FileImportReview(target, times, parsed.courses, warnings = parsed.warnings)
            }
            else -> null
        }
        if (file != null && file.draft.calendar.originalCourses.isEmpty()) return AiOperationResult.Failed("ai_import_empty", AiStrings.missingInfo.text)
        val sessionId = context.operationId + ":import"
        AiImportSessions.register(sessionId, AiImportSessions.Session(confirmation, source, file))
        try {
            val request = AiUserActionRequest(sessionId, when (source) { "warehouse" -> AiUserActionKind.LOGIN; else -> AiUserActionKind.CONFIRM },
                "ai_import_$source", AiStrings.changesTitle.text, MiniJson.encode(args + mapOf("sessionId" to sessionId, "targetId" to targetId, "ownerProfileId" to context.profileId)), targetId,
                authorize = context.authorize, recordCommitted = { record(MiniJson.parse(it.text) as Map<*, *>) },
                authorizeSharedWrite = context.authorizeSharedWrite, onFinished = { result ->
                    if (result is AiOperationResult.Cancelled) finishWaiting("cancelled")
                    if (result is AiOperationResult.Failed) finishWaiting("failed")
                })
            val result = host.perform(request)
            if (result is AiOperationResult.Cancelled) finishWaiting("cancelled")
            if (result is AiOperationResult.Failed) finishWaiting("failed")
            val applied = confirmation.appliedResult
            if (applied != null) {
                if (result is AiOperationResult.Completed) (MiniJson.tryParse(result.text) as? Map<*, *>)?.let(::record)
                return record(mapOf("profileId" to applied.profileId, "importedCount" to applied.importedCount, "courseStatus" to "saved"))
            }
            if (result is AiOperationResult.Completed) return AiOperationResult.Failed("ai_import_not_applied", AiStrings.error.text)
            return result
        } catch (cancelled: java.util.concurrent.CancellationException) {
            finishWaiting("cancelled")
            throw cancelled
        } finally {
            AiImportSessions.close(sessionId)
        }
    }

    private suspend fun colors(args: Map<*, *>, context: AiExecutionContext): AiOperationResult {
        require(args.keys.all { it in setOf("action", "enabled", "groupId", "textColorEnabled") }) { "ai_invalid_parameters" }
        require(args["action"] == null || args["action"] in setOf("get", "set")) { "ai_unknown_action" }
        require(args["enabled"] == null || args["enabled"] is Boolean) { "ai_invalid_parameters" }
        require(args["textColorEnabled"] == null || args["textColorEnabled"] is Boolean) { "ai_invalid_parameters" }
        require(args["groupId"] == null || args["groupId"] in ImportRandomColorStore.GROUP_OPTIONS) { "ai_invalid_parameters" }
        require(args["action"] != "get" || args.keys.all { it == "action" }) { "ai_invalid_parameters" }
        context.checkpoint()?.let { return it }
        val commitState = kotlin.coroutines.coroutineContext[AiOperationCommitState]
        val colors = ImportRandomColorStore(store)
        val savedFields = mutableListOf<String>()
        fun result(status: String, failedField: String? = null): AiOperationResult.Completed {
            val saved = colors.snapshot()
            return AiOperationResult.Completed(MiniJson.encode(mapOf("enabled" to saved.enabled, "groupId" to saved.groupId,
                "textColorEnabled" to saved.textColorEnabled, "availableGroups" to ImportRandomColorStore.GROUP_OPTIONS,
                "status" to status, "savedFields" to savedFields.toList(), "failedField" to failedField)))
        }
        for (field in listOf("enabled", "groupId", "textColorEnabled").filter { it in args }) {
            context.checkpoint()?.let { return it }
            val saved = try {
                when (field) {
                    "enabled" -> colors.setEnabled(args[field] as Boolean)
                    "groupId" -> colors.setGroupId(args[field] as String)
                    else -> colors.setTextColorEnabled(args[field] as Boolean)
                }
            } catch (_: java.io.IOException) {
                return result("save_failed", field).also { if (savedFields.isNotEmpty()) commitState?.record(it) }
            }
            if (!saved) return result("save_failed", field).also { if (savedFields.isNotEmpty()) commitState?.record(it) }
            savedFields += field
            commitState?.record(result("saved"))
        }
        return result(if (savedFields.isEmpty()) "read" else "saved")
    }

    private suspend fun refresh(args: Map<*, *>, context: AiExecutionContext): AiOperationResult {
        require(args.keys.all { it in setOf("action", "enabled", "mode", "intervalHours", "dailyMinuteOfDay") }) { "ai_invalid_parameters" }
        val prefs = CourseAutoRefreshStore(store)
        context.checkpoint()?.let { return it }
        val commitState = kotlin.coroutines.coroutineContext[AiOperationCommitState]
        if (args["action"] in setOf("run", "review")) return host.perform(AiUserActionRequest(context.operationId, AiUserActionKind.CONFIRM,
            "ai_course_auto_refresh", AiStrings.changesTitle.text, MiniJson.encode(args), context.profileId, context.authorize, { commitState?.record(it) }))
        if (args["action"] in setOf("undo", "unbind")) {
            val before = repository.snapshot
            val result = host.perform(AiUserActionRequest(context.operationId, AiUserActionKind.CONFIRM, "ai_course_auto_refresh_confirm",
                when (args["action"]) { "undo" -> AiStrings.undo.text; else -> AiStrings.delete.text }, MiniJson.encode(args), context.profileId))
            if (result !is AiOperationResult.Completed) return result
            context.checkpoint()?.let { return it }
            if (repository.snapshot != before) return AiOperationResult.Failed("ai_stale", AiStrings.stale.text)
            if (args["action"] == "undo") {
                val undo = repository.undoSchoolCourseUpdate()
                return AiOperationResult.Completed(MiniJson.encode(mapOf("restored" to undo.restored, "skipped" to undo.skipped))).also { commitState?.record(it) }
            }
            val checks = WarehouseBoundCourseCheckStore(store)
            checks.unbind(requireNotNull(context.profileId))
            require(checks.binding(repository.snapshot) == null) { "ai_save_failed" }
            return AiOperationResult.Completed(AiStrings.success.text).also { commitState?.record(it) }
        }
        require(args["action"] == null || args["action"] in setOf("get", "set")) { "ai_unknown_action" }
        if (args["action"] == "set") {
            val current = prefs.load()
            val next = current.copy(
                enabled = args["enabled"]?.let { require(it is Boolean); it } ?: current.enabled,
                mode = args["mode"]?.let { value -> CourseAutoRefreshMode.entries.firstOrNull { it.serialName == value } ?: error("ai_invalid_parameters") } ?: current.mode,
                intervalHours = args["intervalHours"]?.let { require(it is Number && it.toDouble() == it.toInt().toDouble() && it.toInt() in 1..168); it.toInt() } ?: current.intervalHours,
                dailyMinuteOfDay = args["dailyMinuteOfDay"]?.let { require(it is Number && it.toDouble() == it.toInt().toDouble() && it.toInt() in 0..1439); it.toInt() } ?: current.dailyMinuteOfDay,
            )
            require(prefs.saveSchedule(next)) { "ai_save_failed" }
        }
        val checks = WarehouseBoundCourseCheckStore(store)
        val binding = checks.binding(repository.snapshot)
        val lastSuccess = binding?.let(checks::lastSuccess)
        val draft = checks.draft(repository.snapshot)
        return AiOperationResult.Completed(MiniJson.encode(prefs.load().toJson() + mapOf(
            "binding" to binding?.let { mapOf("schoolId" to it.schoolId, "adapterId" to it.adapterId, "semesterStart" to it.semesterStart) },
            "lastSuccess" to lastSuccess?.toString(), "lastAttempt" to binding?.let(checks::lastAttempt)?.toString(),
            "nextRun" to binding?.let { CourseAutoRefreshModel.nextRunAt(prefs.load(), lastSuccess, LocalDateTime.now()) }?.toString(),
            "pendingChanges" to draft?.changes?.size, "pendingReview" to draft?.review?.size,
            "canUndo" to repository.canUndoSchoolCourseUpdate(), "busy" to WarehouseCourseCheckGate.busy(repository)))).also {
                if (args["action"] == "set") commitState?.record(it)
            }
    }

    private suspend fun records(args: Map<*, *>, context: AiExecutionContext): AiOperationResult {
        require(args.keys.all { it in setOf("action", "schoolId", "adapterId", "id", "url", "name", "script", "sessionId", "command", "enabled", "category", "query") }) { "ai_invalid_parameters" }
        context.checkpoint()?.let { return it }
        val commitState = kotlin.coroutines.coroutineContext[AiOperationCommitState]
        val macros = WarehouseMacroStore(store)
        val debug = WarehouseCustomDebugStore(store)
        val prefs = WarehouseImportPrefs(store)
        when (args["action"]) {
            "active_sessions" -> return AiOperationResult.Completed(MiniJson.encode(AiWarehouseControls.active(context.profileId)))
            "control" -> {
                require(args["command"] in AiWarehouseControls.actions) { "ai_unknown_action" }
                require(args["enabled"] == null || args["enabled"] is Boolean) { "ai_invalid_parameters" }
                return AiWarehouseControls.execute(args["sessionId"] as String, context.profileId, AiWarehouseControl(args["command"] as String, args["enabled"] as? Boolean, context.authorize, { commitState?.record(it) }))
            }
            "read_log", "copy_log", "export_log" -> {
                val category = (args["category"] as? String)?.let { value -> WarehouseLogCategory.entries.first { it.name == value } }
                val query = (args["query"] as? String).orEmpty()
                val snapshot = WarehouseImportLog.snapshot()
                val filtered = snapshot.copy(runs = snapshot.runs.map { run -> run.copy(entries = run.entries.filter {
                    (category == null || it.category == category) && (query.isBlank() || WarehouseImportLogView.formatEntryLine(it).contains(query, true))
                }) })
                val text = WarehouseImportLogExport.buildText(filtered, WarehouseDeviceInfo.UNKNOWN)
                if (args["action"] == "read_log") return AiOperationResult.Completed(MiniJson.encode(mapOf("text" to text, "entries" to filtered.entryCount)))
                return host.perform(AiUserActionRequest(context.operationId + ":log", AiUserActionKind.SHARE, "ai_import_warehouse_action",
                    AiStrings.changesTitle.text, MiniJson.encode(mapOf("action" to args["action"], "text" to text)), context.profileId,
                    context.authorize, { commitState?.record(it) }))
            }
            "get_debug" -> {
                val record = debug.load().firstOrNull { it.id == args["id"] } ?: return AiOperationResult.Failed("ai_target_missing", AiStrings.missingInfo.text)
                return AiOperationResult.Completed(MiniJson.encode(mapOf("id" to record.id, "name" to record.name, "script" to record.script, "url" to record.customUrl)))
            }
            "save_debug" -> {
                val old = (args["id"] as? String)?.let { id -> debug.load().firstOrNull { it.id == id } ?: error("ai_target_missing") }
                val record = WarehouseCustomDebugRecord(id = old?.id ?: context.operationId,
                    name = args["name"] as? String ?: old?.name ?: error("ai_information_missing"),
                    script = args["script"] as? String ?: old?.script ?: error("ai_information_missing"),
                    customUrl = args["url"] as? String ?: old?.customUrl)
                require(record.validate() == null) { record.validate().orEmpty() }
                record.customUrl?.takeIf { it.isNotBlank() }?.let { val uri = URI(it); require(uri.scheme in setOf("https", "http") && !uri.host.isNullOrBlank() && uri.userInfo == null) { "ai_invalid_parameters" } }
                val confirmation = host.perform(AiUserActionRequest(context.operationId + ":debug", AiUserActionKind.CONFIRM, "ai_warehouse_debug_save",
                    AiStrings.changesTitle.text, MiniJson.encode(mapOf("id" to record.id, "name" to record.name, "script" to record.script, "url" to record.customUrl)), context.profileId))
                if (confirmation !is AiOperationResult.Completed) return confirmation
                return context.commit {
                    require(debug.save(record)) { "ai_save_failed" }
                    AiOperationResult.Completed(MiniJson.encode(mapOf("id" to record.id, "saved" to true)))
                }
            }
            "list" -> return AiOperationResult.Completed(MiniJson.encode(mapOf("macros" to macros.getAllMacroEntries().map {
                mapOf("schoolId" to it.schoolId, "adapterId" to it.adapterId) }, "debugRecords" to debug.load().map { mapOf("id" to it.id, "name" to it.name, "url" to it.customUrl) })))
            "get_url" -> return AiOperationResult.Completed(MiniJson.encode(mapOf("url" to prefs.customImportUrl(args["adapterId"] as String))))
            "set_url" -> {
                val id = args["adapterId"] as String
                val url = args["url"] as String
                if (url.isNotBlank()) { val uri = URI(url); require(uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank() && uri.userInfo == null) { "ai_invalid_parameters" } }
                prefs.putCustomImportUrl(id, url)
                require(prefs.customImportUrl(id).orEmpty() == url.trim()) { "ai_save_failed" }
                return AiOperationResult.Completed(MiniJson.encode(mapOf("url" to prefs.customImportUrl(id)))).also { commitState?.record(it) }
            }
            "delete_macro", "delete_debug" -> {
                val confirmation = host.perform(AiUserActionRequest(context.operationId, AiUserActionKind.CONFIRM, "ai_warehouse_delete", AiStrings.delete.text, MiniJson.encode(args), context.profileId))
                if (confirmation !is AiOperationResult.Completed) return confirmation
                context.checkpoint()?.let { return it }
                if (args["action"] == "delete_macro") {
                    val school = args["schoolId"] as String
                    val adapter = args["adapterId"] as String
                    macros.deleteMacro(school, adapter)
                    require(!macros.hasMacro(school, adapter)) { "ai_save_failed" }
                    return AiOperationResult.Completed(AiStrings.success.text).also { commitState?.record(it) }
                }
                val id = args["id"] as String
                if (!debug.delete(id)) return AiOperationResult.Failed("ai_target_missing", AiStrings.missingInfo.text)
                require(debug.load().none { it.id == id }) { "ai_save_failed" }
                return AiOperationResult.Completed(AiStrings.success.text).also { commitState?.record(it) }
            }
            else -> return AiOperationResult.Failed("ai_unknown_action", AiStrings.error.text)
        }
    }

    companion object {
        private const val importSchema = """{"type":"object","properties":{"source":{"enum":["ics","spreadsheet","image","paste","warehouse"]},"targetId":{"type":"string"},"newProfileName":{"type":"string"},"text":{"type":"string"},"bytesBase64":{"type":"string"},"fileName":{"type":"string"},"schoolId":{"type":"string"},"adapterId":{"type":"string"},"mode":{"enum":["import","record","replay","debug"]},"debugRecordId":{"type":"string"}},"required":["source"],"additionalProperties":false}"""
        private const val colorSchema = """{"type":"object","properties":{"action":{"enum":["get","set"]},"enabled":{"type":"boolean"},"groupId":{"type":"string"},"textColorEnabled":{"type":"boolean"}},"additionalProperties":false}"""
        private const val refreshSchema = """{"type":"object","properties":{"action":{"enum":["get","set","run","review","undo","unbind"]},"enabled":{"type":"boolean"},"mode":{"enum":["everyLaunch","intervalHours","dailyAt"]},"intervalHours":{"type":"integer","minimum":1,"maximum":168},"dailyMinuteOfDay":{"type":"integer","minimum":0,"maximum":1439}},"additionalProperties":false}"""
        private const val warehouseSchema = """{"type":"object","properties":{"action":{"enum":["list","get_url","set_url","delete_macro","delete_debug","get_debug","save_debug","active_sessions","control","read_log","copy_log","export_log"]},"schoolId":{"type":"string"},"adapterId":{"type":"string"},"id":{"type":"string"},"url":{"type":"string"},"name":{"type":"string"},"script":{"type":"string"},"sessionId":{"type":"string"},"command":{"enum":["status","refresh","desktop","execute_import","copy_login_url","copy_script_path","copy_current_url","copy_web_debug_report","record_start","record_pause","record_resume","record_stop","record_save","record_discard","replay_cancel","replay_retry","replay_continue","manual"]},"enabled":{"type":"boolean"},"category":{"enum":["MACRO_STEP","GATE","SCRIPT","BRIDGE","FAILURE","INTERNAL"]},"query":{"type":"string"}},"required":["action"],"additionalProperties":false}"""
    }
}
