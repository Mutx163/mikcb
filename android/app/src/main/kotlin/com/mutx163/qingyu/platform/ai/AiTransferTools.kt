package com.mutx163.qingyu.platform.ai

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import com.mutx163.qingyu.CalendarSync
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.calendar.HolidayPreferences
import com.mutx163.qingyu.calendar.HolidayProvider
import com.mutx163.qingyu.calendar.HolidayService
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.export.*
import com.mutx163.qingyu.pages.timetable.month.readMonthHolidayYears
import com.mutx163.qingyu.pages.transfer.*
import com.mutx163.qingyu.platform.*
import com.mutx163.qingyu.share.*
import com.mutx163.qingyu.transfer.IcsExportEventKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

internal class AiTransferTools(
    private val context: Context,
    private val repository: TimetableRepository,
    private val host: AiHostActions,
) : AiToolProvider {
    private val restores = AiTransferRestoreLedger(repository)
    private val restoreMutex = Mutex()
    private val prefs = PrefsKeyValueStore(context)
    private val holidays = HolidayProvider(HolidayService(OkHttpHolidayHttp()), HolidayPreferences(prefs), { year ->
        runCatching { context.assets.open("holidays/$year.json").bufferedReader().use { it.readText() } }.getOrNull()
    })

    override fun definitions(context: AiExecutionContext) = listOf(
        appTool("transfer_export", "Build a backup with the original transfer packager. scope=current_timetable/all_data/time_template/week_timetable/selected_courses/selected_course; destination=content/save/share/qr. selectedCourseIds with omitted/current_timetable scope creates a selected_courses partial package; explicit selected scopes require existing course IDs (selected_course exactly one). Other scopes reject course IDs. selectedTimeSchemeIds is only for time_template. week_timetable uses the current displayed week and original date/attachment filtering.", true,
            mapOf("scope" to "string", "destination" to "string", "selectedCourseIds" to "array", "selectedTimeSchemeIds" to "array", "includeSharedRules" to "boolean"),
            choices = mapOf("scope" to TransferScope.entries.map { it.value }, "destination" to listOf("content", "save", "share", "qr")))
            .copy(identityUsesProfile = { it["scope"] !in setOf("all_data", "time_template") }, requiresActiveProfile = { true }),
        appTool("transfer_restore", "Select and preview a real backup. source=file/qr; scope defaults current_timetable and must match the package. Other scopes include all_data/time_template/selected_courses/selected_course/week_timetable. includeSharedRules defaults false and requires explicit full-data authorization. mode=overwrite/merge/new. New activates the imported timetable and always excludes shared date rules and location groups.", true, mapOf("mode" to "string", "scope" to "string", "source" to "string", "includeSharedRules" to "boolean"),
            choices = mapOf("mode" to listOf("overwrite", "merge", "new"), "source" to listOf("file", "qr"), "scope" to TransferScope.entries.map { it.value }))
            .copy(identityUsesProfile = { it["mode"] != "new" && it["scope"] !in setOf("all_data", "time_template") }, requiresActiveProfile = { true }),
        appTool("transfer_undo", "Undo the restore using its receipt id and scope. Reject changed targets, wrong owners and intervening modifications.", true, mapOf("id" to "string", "scope" to "string"), listOf("id", "scope")),
        appTool("calendar_export", "Generate ICS for target profile, date range, course/exam/schedule kinds and holiday filtering. destination=content/save/share/sync.", true,
            mapOf("from" to "string", "to" to "string", "kinds" to "array", "skipHolidayCourses" to "boolean", "destination" to "string"), scope = AiCapabilityScope.PROFILE,
            choices = mapOf("destination" to listOf("content", "save", "share", "sync"))).copy(identityUsesProfile = { true }),
        appTool("calendar_remove", "Confirm then remove the dedicated application system calendar and all its synchronized events.", true),
        appTool("lan_status", "Read actual LAN editor service status, address and keep-alive preference."),
        appTool("lan_set_running", "Start or stop the LAN editor service and foreground notification.", true, mapOf("enabled" to "boolean"), listOf("enabled")),
        appTool("lan_set_keep_alive", "Set whether LAN editing stays running after leaving the page.", true, mapOf("enabled" to "boolean"), listOf("enabled")),
        appTool("lan_copy_address", "Copy the current actual LAN editor address.", true),
    )

    override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
        val args = appArguments(arguments, definitions(context).first { it.name == name })
        context.checkpoint()?.let { return it }
        val commit = currentCoroutineContext()[AiOperationCommitState]
        if (name == "transfer_restore") return restoreMutex.withLock { restore(args, context) }
        if (name == "transfer_export") return export(args, context)
        if (name == "calendar_export") return exportCalendar(args, context)
        if (name == "calendar_remove") {
            val confirmed = host.perform(appRequest(context, AiUserActionKind.CONFIRM, name, MiniJson.encode(mapOf(
                "action" to "delete_application_calendar", "scope" to "all_events_in_dedicated_application_calendar", "otherCalendarsAffected" to false))))
            if (confirmed !is AiOperationResult.Completed) return confirmed
            return calendarCall("deleteCalendar", emptyMap(), context)
        }
        return withContext(Dispatchers.IO) {
            context.checkpoint()?.let { return@withContext it }
            when (name) {
                "transfer_undo" -> {
                    val id = args["id"] as String
                    context.checkpoint()?.let { return@withContext it }
                    restores.undo(id, context.requestId.substringBefore(':', "local"), context.profileId, args["scope"] as String,
                        onProfileActivated = context.onProfileActivated,
                        authorize = { context.authorize?.invoke() }).also { if (it is AiOperationResult.Completed) commit?.record(it) }
                }
                "lan_status" -> {
                    val state = LanEditServiceRuntime.snapshot()
                    appCompleted(mapOf("running" to state.running, "address" to address(),
                        "keepAlive" to prefs.getBool(LanEditPageLogic.KEEP_ALIVE_PREF_KEY, LanEditPageLogic.DEFAULT_KEEP_ALIVE_WHEN_LEAVING)))
                }
                "lan_set_running" -> {
                    if (args["enabled"] == true) {
                        val error = LanEditServiceRuntime.start(repository, this@AiTransferTools.context)
                        if (error != null) return@withContext AiOperationResult.Failed("lan_start_failed", error)
                    }
                    if (args["enabled"] == false) LanEditServiceRuntime.stop()
                    appCompleted(mapOf("running" to LanEditServiceRuntime.isRunning, "address" to address()))
                }
                "lan_set_keep_alive" -> {
                    prefs.putBool(LanEditPageLogic.KEEP_ALIVE_PREF_KEY, args["enabled"] as Boolean)
                    appCompleted(mapOf("keepAlive" to args["enabled"]))
                }
                "lan_copy_address" -> {
                    val address = address() ?: return@withContext AiOperationResult.Failed("lan_address_unavailable", "lan_address_unavailable")
                    withContext(Dispatchers.Main) {
                        context.checkpoint()?.let { return@withContext it }
                        (this@AiTransferTools.context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("LAN", address))
                        appCompleted(mapOf("copied" to true)).also { commit?.record(it) }
                    }
                }
                else -> AiOperationResult.Failed("unknown_tool", name)
            }.also { result -> if (result is AiOperationResult.Completed && name != "lan_status") commit?.record(result) }
        }
    }

    private fun address(): String? {
        val state = LanEditServiceRuntime.snapshot()
        return state.ipAddress?.let { ip -> state.port?.let { "http://$ip:$it" } }
    }

    private suspend fun export(args: Map<String, Any?>, execution: AiExecutionContext): AiOperationResult {
        val requestedScope = (args["scope"] as? String)?.let { value -> TransferScope.entries.first { it.value == value } } ?: TransferScope.CURRENT_TIMETABLE
        val courseIds = (args["selectedCourseIds"] as? List<*>)?.map { it as String }?.toSet().orEmpty()
        val schemeIds = (args["selectedTimeSchemeIds"] as? List<*>)?.map { it as String }?.toSet().orEmpty()
        val scope = if (courseIds.isNotEmpty() && requestedScope == TransferScope.CURRENT_TIMETABLE) TransferScope.SELECTED_COURSES else requestedScope
        require(courseIds.isEmpty() || scope in setOf(TransferScope.SELECTED_COURSE, TransferScope.SELECTED_COURSES)) { "ai_scope_mismatch" }
        require(scope !in setOf(TransferScope.SELECTED_COURSE, TransferScope.SELECTED_COURSES) || courseIds.isNotEmpty()) { "no_selected_courses" }
        require(scope != TransferScope.SELECTED_COURSE || courseIds.size == 1) { "ai_scope_mismatch" }
        require(schemeIds.isEmpty() || scope == TransferScope.TIME_TEMPLATE) { "ai_scope_mismatch" }
        val destination = args["destination"] as? String ?: "share"
        require(destination in setOf("content", "save", "share", "qr"))
        val built = withContext(Dispatchers.IO) {
            require(repository.snapshot.activeProfileId == execution.profileId) { "ai_stale" }
            val snapshot = repository.snapshot
            require(snapshot.courses.map { it.id }.containsAll(courseIds)) { "course_not_found" }
            val packageSnapshot = if (scope == TransferScope.ALL_DATA || scope == TransferScope.TIME_TEMPLATE || args["includeSharedRules"] == true) snapshot
                else snapshot.copy(scheduleDateRules = emptyList(), locationTimeGroups = emptyList(),
                    timeSchemes = snapshot.timeSchemes.filter { scheme -> scheme.id == snapshot.activeTimeSchemeId ||
                        snapshot.courses.any { it.timeSchemeIdOverride == scheme.id } })
            DataTransferPackageLogic.build(packageSnapshot, TransferPackageRequest(scope,
                if (destination == "qr") TransferChannel.QR else TransferChannel.FILE, TransferEnvelope.newPackageId(), LocalDateTime.now(),
                courseIds, schemeIds),
                repository.readRawSettings(), repository.embeddedSettingsById())
        }
        if (built is TransferPackageResult.Failure) return AiOperationResult.Failed(built.code, built.code)
        built as TransferPackageResult.Success
        if (destination == "content") return appCompleted(mapOf("fileName" to built.fileName, "content" to built.json))
        if (destination == "qr") {
            val bytes = built.json.toByteArray(Charsets.UTF_8)
            val prepared = withContext(Dispatchers.IO) { QrTransferSendSession.prepare(bytes) }
            if (prepared.overResourceLimit) return AiOperationResult.Failed("qr_resource_limit", TransferStrings.qrTransferResourceLimit.text)
            val session = AiQrTransferSession(bytes)
            val commits = currentCoroutineContext()[AiOperationCommitState]
            fun recordStopped() { session.stopSending()?.let { commits?.record(appCompleted(it)) } }
            val request = appRequest(execution, AiUserActionKind.SHARE, built.shareSubject, "{\"action\":\"send\"}").copy(pageId = "ai.transfer.qr")
                .copy(onFinished = { recordStopped() })
            AiQrTransferSession.register(request.id, session)
            return try { host.perform(request) } finally {
                recordStopped()
                AiQrTransferSession.remove(request.id)
            }
        }
        return shareAppFile(context, host, execution, built.fileName, built.json, built.shareText, destination == "save")
    }

    private suspend fun restore(args: Map<String, Any?>, execution: AiExecutionContext): AiOperationResult {
        val owner = execution.requestId.substringBefore(':', "local")
        val ledgerKey = MiniJson.encode(args)
        restores.previous(execution.operationId, owner, execution.profileId, ledgerKey)?.let { return it }
        val mode = args["mode"] as? String ?: "overwrite"
        require(mode in setOf("overwrite", "merge", "new"))
        val source = args["source"] as? String ?: "file"
        require(source in setOf("file", "qr"))
        val request = appRequest(execution, AiUserActionKind.PICK_FILE, "transfer_restore", MiniJson.encode(mapOf("mimeTypes" to listOf("*/*"))))
            .let { if (source == "qr") it.copy(pageId = "ai.transfer.qr") else it }
        val scan = AiQrTransferSession()
        if (source == "qr") AiQrTransferSession.register(request.id, scan)
        val picked = try { host.perform(request) } finally { if (source == "qr") AiQrTransferSession.remove(request.id) }
        if (picked !is AiOperationResult.Completed) return picked
        execution.checkpoint()?.let { return it }
        val read = withContext(Dispatchers.IO) {
            if (source == "qr") return@withContext AndroidTransferDocumentAdapter.ReadResult.Success(requireNotNull(scan.received).toString(Charsets.UTF_8))
            val selected = MiniJson.parse(picked.text) as Map<*, *>
            AndroidTransferDocumentAdapter(context).readText(android.net.Uri.parse(selected["uri"] as String))
        }
        if (read !is AndroidTransferDocumentAdapter.ReadResult.Success) return AiOperationResult.Failed("file_read_failed", read.toString())
        val parsed = withContext(Dispatchers.IO) { DataTransferLegacyBackupLogic.parseCompatible(read.text, if (source == "qr") TransferChannel.QR else TransferChannel.FILE) }
        if (parsed is TransferImportParseResult.Invalid) return AiOperationResult.Failed(parsed.code, parsed.code)
        parsed as TransferImportParseResult.Valid
        require(parsed.info.scope.value == (args["scope"] as? String ?: TransferScope.CURRENT_TIMETABLE.value)) { "ai_scope_mismatch" }
        val includeSharedRules = mode != "new" && (parsed.info.scope == TransferScope.ALL_DATA || args["includeSharedRules"] == true)
        val plan = if (includeSharedRules) parsed.plan else parsed.plan.copy(scheduleDateRules = emptyList(), locationTimeGroups = emptyList())
        val rejection = if (mode == "new") DataTransferApplyLogic.importAsNewRejectionCode(parsed.plan) else DataTransferApplyLogic.rejectionCode(parsed.plan,
            if (mode == "merge") TransferApplyMode.MERGE else TransferApplyMode.OVERWRITE)
        if (rejection != null) return AiOperationResult.Failed(rejection, rejection)
        val baseline = repository.snapshot
        val baselineState = restores.state()
        require(baseline.activeProfileId == execution.profileId) { "ai_stale" }
        val confirmed = host.perform(appRequest(execution, AiUserActionKind.CONFIRM, "transfer_restore", MiniJson.encode(mapOf(
            "mode" to mode, "scope" to parsed.info.scope.value, "sharedRulesIncluded" to includeSharedRules, "preview" to DataTransferDiffLogic.compare(
                TransferDiffCurrent.ofSnapshot(baseline, repository.tasks, repository.exams), plan, parsed.info.scope,
                if (mode == "merge") TransferApplyMode.MERGE else TransferApplyMode.OVERWRITE).toSummaries().map { mapOf("kind" to it.kind, "added" to it.added, "updated" to it.updated, "removed" to it.removed) }))))
        if (confirmed !is AiOperationResult.Completed) return confirmed
        execution.checkpoint()?.let { return it }
        val commit = currentCoroutineContext()[AiOperationCommitState]
        return withContext(Dispatchers.IO) {
            currentCoroutineContext().ensureActive()
            val pending = PendingImport(parsed.info, plan, ImportEntry.FILE_PICK)
            restores.apply(execution.operationId, owner, execution.profileId, ledgerKey, baselineState, pending, mode,
                onProfileActivated = execution.onProfileActivated,
                authorize = { execution.authorize?.invoke() }).also { if (it is AiOperationResult.Completed) commit?.record(it) }
        }
    }

    private suspend fun exportCalendar(args: Map<String, Any?>, execution: AiExecutionContext): AiOperationResult {
        val profile = AiCalendar.profile(repository.snapshot)
        val row = IcsExportProfile(profile.id, profile.name, profile.settings.semesterStartDate?.toLocalDate(), profile.settings.semesterWeekCount)
        val range = IcsExportLogic.defaultRangeFor(row, execution.date)
        val from = (args["from"] as? String)?.let(LocalDate::parse) ?: range.from
        val to = (args["to"] as? String)?.let(LocalDate::parse) ?: range.to
        require(!to.isBefore(from))
        val kinds = (args["kinds"] as? List<*>)?.map { IcsExportEventKind.valueOf((it as String).uppercase()) }?.toSet() ?: IcsExportLogic.defaultEventKinds
        val skipHoliday = args["skipHolidayCourses"] as? Boolean ?: true
        val blocker = IcsExportLogic.validate(row, IcsExportOptions(from, to, kinds, skipHoliday))
        if (blocker != null) return AiOperationResult.Failed(blocker.name, blocker.name)
        val collected = withContext(Dispatchers.IO) {
            val byYear = readMonthHolidayYears(holidays, from.year..to.year)
            IcsEventCollection.collect(IcsExportSource(profile.id, profile.name, repository.snapshot.scheduledCoursesFor(profile), profile.exams, profile.scheduleItems, profile.settings.semesterStartDate),
                kinds, from, to, skipHoliday && TimetableSettingsModel.fromJson(repository.readRawSettings()).enableHolidayMarking,
                if (byYear.values.all { it == null }) null else { date -> byYear[date.year]?.isHoliday(date.atStartOfDay()) == true })
        }
        if (collected.events.isEmpty()) return AiOperationResult.Failed("no_events", ExportStrings.icsExportNoEvents.text)
        val destination = args["destination"] as? String ?: "share"
        require(destination in setOf("content", "save", "share", "sync"))
        if (destination == "sync") {
            val confirmed = host.perform(appRequest(execution, AiUserActionKind.CONFIRM, "calendar_sync", MiniJson.encode(mapOf("events" to collected.events.size, "profile" to profile.name))))
            if (confirmed !is AiOperationResult.Completed) return confirmed
            execution.checkpoint()?.let { return it }
            return calendarCall("sync", mapOf("calendarName" to IcsExportLogic.syncCalendarName(profile.name), "events" to IcsEventCollection.syncPayload(collected.events)), execution, profile)
        }
        val request = IcsShareWiring.requestFromEvents(IcsEventCollection.exportCalendarName(profile.name, from, to), from.atStartOfDay(), to.atStartOfDay(),
            LocalDateTime.now(), collected.events, context.packageName, profile.name, from, to)
        if (destination == "content") return appCompleted(mapOf("fileName" to request.fileName, "content" to request.content, "events" to collected.events.size))
        return shareAppFile(context, host, execution, request.fileName, request.content, request.spec.text, destination == "save", request.mimeType)
    }

    private suspend fun calendarCall(method: String, args: Map<String, Any?>, execution: AiExecutionContext, baseline: com.mutx163.qingyu.core.TimetableProfile? = null): AiOperationResult {
        if (!CalendarSync.hasCalendarPermission(context)) {
            val granted = host.perform(appRequest(execution, AiUserActionKind.REQUEST_PERMISSION, "calendar_permission", MiniJson.encode(mapOf("permissions" to listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)))))
            if (granted !is AiOperationResult.Completed) return granted
            if (!CalendarSync.hasCalendarPermission(context)) return AiOperationResult.Failed("permission_denied", ExportStrings.icsExportSyncCalendarPermissionDenied.text)
        }
        currentCoroutineContext().ensureActive()
        execution.checkpoint()?.let { return it }
        require(baseline == null || repository.snapshot.profiles.firstOrNull { it.id == execution.profileId } == baseline) { "ai_stale" }
        val commit = currentCoroutineContext()[AiOperationCommitState]
        return withContext(NonCancellable) { suspendCoroutine { continuation ->
            CalendarSync.handle(method, args, null, context, object : ResultSink {
                override fun success(value: Any?) {
                    val result = appCompleted(mapOf("result" to value, "systemActionCompleted" to true))
                    commit?.record(result)
                    continuation.resume(result)
                }
                override fun error(code: String, message: String?, details: Any?) = continuation.resume(AiOperationResult.Failed(code, message ?: code))
                override fun notImplemented() = continuation.resume(AiOperationResult.Failed("not_implemented", method))
            })
        } }
    }
}
