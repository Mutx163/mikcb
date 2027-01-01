package com.mutx163.qingyu.platform.ai

import android.content.Context
import android.os.Build
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.sync.*
import com.mutx163.qingyu.platform.*
import com.mutx163.qingyu.sync.SyncConflictChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.mutx163.qingyu.sync.WebdavSyncConfig
import java.util.concurrent.atomic.AtomicBoolean

internal class AiSyncTools(
    private val context: Context,
    private val repository: TimetableRepository,
    private val host: AiHostActions,
) : AiToolProvider {
    private var activeExecution: AiExecutionContext? = null
    private var expectedLocalState: String? = null
    private var restoreOwner: String? = null
    private var restoreConfiguration: WebdavSyncConfig? = null
    private var restoreProfileId: String? = null
    private var restoreOperationId: String? = null
    private val restoreUndo = CloudSyncUndoStore()
    private val prefs = PrefsKeyValueStore(context)
    private val cloudStore = WebdavConfigStoreImpl(prefs, KeystoreSecretCipher())
    private fun newCloud() = CloudSyncController(cloudStore, AppLocalSnapshotStore(context),
        deviceLabel = cloudStore.readDeviceLabel() ?: "${Build.MANUFACTURER} ${Build.MODEL}",
        persistDeviceLabel = cloudStore::writeDeviceLabel, repository = repository, passwordProvider = cloudStore::readPassword,
        undoStore = restoreUndo, beforeApply = {
            authorizeApply()
        })
    private var cloud = newCloud()
    private val coupleStore = CoupleConfigStoreImpl(prefs, KeystoreSecretCipher("qingyu_couple_webdav"))
    private val partner = CouplePartnerPortImpl(repository, prefs)
    private val couple = CoupleTimetableSettingsController(coupleStore, partner, beforeApply = ::authorizeApply)
    private val executing = AtomicBoolean(false)
    private var restoreBaseline: String? = null

    override fun definitions(context: AiExecutionContext) = listOf(
        appTool("sync_status", "Read cloud configuration, backups and undo state without exposing credentials."),
        appTool("sync_configure", "Change cloud configuration atomically after validation. Index options are returned by sync_status.", true,
            mapOf("enabled" to "boolean", "providerIndex" to "integer", "modeIndex" to "integer", "maxCountIndex" to "integer", "maxAgeIndex" to "integer",
                "manualBackupProtected" to "boolean", "baseUrl" to "string", "remoteFolder" to "string", "deviceLabel" to "string"),
            bounds = mapOf("providerIndex" to CloudSyncLogic.PROVIDER_ORDER.indices, "modeIndex" to CloudSyncLogic.MODE_ORDER.indices,
                "maxCountIndex" to CloudSyncLogic.MAX_BACKUP_COUNT_OPTIONS.indices, "maxAgeIndex" to CloudSyncLogic.MAX_BACKUP_AGE_OPTIONS.indices)),
        appTool("sync_login", "Enter cloud credentials securely on phone and connect or test; credentials never enter model arguments.", true, mapOf("testOnly" to "boolean")),
        appTool("sync_disconnect", "Confirm then disconnect cloud synchronization.", true),
        appTool("sync_now", "Synchronize now and await an actual conflict choice when required.", true),
        appTool("sync_backup_detail", "Read backup time, device, source, app version, profile/course counts and available actions.", properties = mapOf("id" to "string"), required = listOf("id")),
        appTool("sync_create_backup", "Create an actual manual cloud backup.", true),
        appTool("sync_restore_backup", "Download and preview a backup, confirm on phone, then restore.", true, mapOf("id" to "string"), listOf("id")),
        appTool("sync_delete_backup", "Confirm then delete the selected cloud backup.", true, mapOf("id" to "string"), listOf("id")),
        appTool("sync_undo_restore", "Undo the completed cloud restore identified by its receipt id, using its original profile and unchanged post-restore baseline.", true, mapOf("id" to "string"), listOf("id")),
        appTool("couple_status", "Read partner binding, week offset and the three overlay colors."),
        appTool("couple_login", "Enter partner cloud credentials on phone and connect/pull or test. slot is 1 or 2.", true, mapOf("testOnly" to "boolean", "slot" to "integer"), bounds = mapOf("slot" to 1..2)),
        appTool("couple_disconnect", "Confirm then disconnect partner cloud while retaining the imported partner timetable.", true),
        appTool("couple_pull", "Pull the partner timetable while preserving its read-only status.", true),
        appTool("couple_upload", "Upload my timetable for the partner.", true).copy(identityUsesProfile = { true }, requiresActiveProfile = { true }),
        appTool("couple_import", "Select a single-timetable file and import the partner timetable.", true),
        appTool("couple_export", "Export my single timetable and launch system sharing.", true).copy(identityUsesProfile = { true }, requiresActiveProfile = { true }),
        appTool("couple_unlink", "Confirm then unlink and delete the local partner profile.", true),
        appTool("couple_set_offset", "Change the partner week offset by delta.", true, mapOf("delta" to "integer"), listOf("delta")),
        appTool("couple_set_color", "Set overlay color: row=0 mine, 1 partner, 2 shared; hex is a six-digit #RRGGBB color.", true, mapOf("row" to "integer", "hex" to "string"), listOf("row", "hex"), bounds = mapOf("row" to 0..2)),
    )

    override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
        if (!executing.compareAndSet(false, true)) return AiOperationResult.Failed("sync_busy", "sync_busy")
        activeExecution = context
        expectedLocalState = localState()
        return try {
            context.checkpoint()?.let { return it }
            executeOperation(name, arguments, context)
        } finally { activeExecution = null; expectedLocalState = null; executing.set(false) }
    }

    private suspend fun executeOperation(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
        val commits = currentCoroutineContext()[AiOperationCommitState]
        val interactionContext = currentCoroutineContext()
        val args = appArguments(arguments, definitions(context).first { it.name == name })
        if (name == "sync_configure") return configure(args, context)
        if (cloud.config != cloudStore.loadConfig()) { cloud.dispose(); cloud = newCloud() }
        val configuration = cloudStore.loadConfig()
        val localBaseline = localState()
        couple.refresh()
        if (name in setOf("sync_login", "couple_login")) {
            val isCouple = name == "couple_login"
            val config = coupleStore.loadConfig()
            val requestedSlot = (args["slot"] as? Number)?.toInt() ?: config.mySlot
            require(requestedSlot in 1..2) { "ai_invalid_request" }
            AiSyncLoginSession.register(context.operationId + ":login", AiSyncLoginSession(isCouple, if (isCouple) config.username else cloud.config.username, requestedSlot) perform@{ username, password, slot, testOnly ->
                context.checkpoint()?.let { return@perform it }
                require(configuration == cloudStore.loadConfig() && config == coupleStore.loadConfig() && localBaseline == localState()) { "ai_stale" }
                withContext(Dispatchers.IO + NonCancellable) {
                    val test = testOnly || args["testOnly"] == true
                    run { if (test) {
                        val ok = if (isCouple) couple.testConnection(username, password) else cloud.testConnection(username, password)
                        if (ok) appCompleted(mapOf("connected" to false, "tested" to true)) else AiOperationResult.Failed("connection_failed", "connection_failed")
                    } else {
                        if (isCouple) {
                            val result = couple.connect(username, password, slot)
                            if (!result.ok) return@run AiOperationResult.Failed("connection_failed", "connection_failed")
                            if (result.pullToast?.isError == true) return@run appCompleted(mapOf("connected" to true, "pulled" to false, "pullError" to result.pullToast.message))
                            appCompleted(mapOf("connected" to true, "pulled" to true))
                        } else {
                            val result = cloud.connect(username, password)
                            if (result.success) appCompleted(mapOf("connected" to true)) else AiOperationResult.Failed(result.errorCode ?: "connection_failed", "connection_failed")
                        }
                    } }.also { if (!test && it is AiOperationResult.Completed) commits?.record(it) }
                }
            })
            return try {
                host.perform(AiUserActionRequest(context.operationId + ":login", AiUserActionKind.LOGIN, "ai.sync.login", name, MiniJson.encode(arguments), context.profileId))
            } finally { AiSyncLoginSession.remove(context.operationId + ":login") }
        }
        if (name in setOf("sync_delete_backup", "couple_unlink", "sync_disconnect", "couple_disconnect")) {
            val view = cloud.cloudSyncViewState()
            val confirmation = host.perform(appRequest(context, AiUserActionKind.CONFIRM,
                if (name == "sync_disconnect") view.disconnectTitle else name,
                MiniJson.encode(mapOf("operation" to name, "arguments" to args, "target" to configuration.baseUrl,
                    "message" to if (name == "sync_disconnect") view.disconnectBody else MiniJson.encode(arguments)))))
            if (confirmation !is AiOperationResult.Completed) return confirmation
            context.checkpoint()?.let { return it }
            require(configuration == cloudStore.loadConfig() && localBaseline == localState()) { "ai_stale" }
        }
        if (name == "couple_import") {
            val picked = host.perform(appRequest(context, AiUserActionKind.PICK_FILE, name, MiniJson.encode(mapOf("mimeTypes" to listOf("application/json", "application/octet-stream", "*/*")))))
            if (picked !is AiOperationResult.Completed) return picked
            context.checkpoint()?.let { return it }
            return withContext(Dispatchers.IO + NonCancellable) {
                require(localBaseline == localState()) { "ai_stale" }
                val selected = MiniJson.parse(picked.text) as Map<*, *>
                val read = AndroidTransferDocumentAdapter(this@AiSyncTools.context).readText(android.net.Uri.parse(selected["uri"] as String))
                if (read !is AndroidTransferDocumentAdapter.ReadResult.Success) return@withContext AiOperationResult.Failed("file_read_failed", read.toString())
                context.checkpoint()?.let { return@withContext it }
                toastResult(couple.importFromContent(read.text)).also { if (it is AiOperationResult.Completed) commits?.record(it) }
            }
        }
        if (name == "couple_export") {
            val content = withContext(Dispatchers.IO) { requireActiveProfile(context); partner.buildMyPackage() }
            return shareAppFile(this.context, host, context, "couple-${context.date}.json", content, CoupleStrings.coupleTimetableShareText.text)
        }
        currentCoroutineContext().ensureActive()
        return withContext(Dispatchers.IO + NonCancellable) {
            context.checkpoint()?.let { return@withContext it }
            run { when (name) {
                "sync_status" -> {
                    cloud.refreshBackups()
                    appCompleted(mapOf("config" to cloud.config.toJson(), "hasPassword" to cloud.hasStoredPassword(),
                        "backups" to cloud.backupListViewState().rows.map { mapOf("id" to it.entryId, "title" to it.title, "details" to it.details) },
                        "canUndo" to (restoreBaseline != null && cloud.canUndoLastRestore), "error" to cloud.lastErrorCode,
                        "options" to mapOf("providers" to CloudSyncLogic.PROVIDER_ORDER.map { it.name },
                            "modes" to CloudSyncLogic.MODE_ORDER.map { it.name }, "maxCounts" to CloudSyncLogic.MAX_BACKUP_COUNT_OPTIONS,
                            "maxAges" to CloudSyncLogic.MAX_BACKUP_AGE_OPTIONS)))
                }
                "sync_backup_detail" -> {
                    cloud.refreshBackups()
                    val entry = cloud.backupEntry(args["id"] as String) ?: return@run AiOperationResult.Failed("backup_not_found", "backup_not_found")
                    val detail = CloudBackupListLogic.buildDetail(entry)
                    appCompleted(mapOf("id" to entry.id, "fileName" to entry.fileName, "exportedAt" to entry.exportedAtIso,
                        "deviceId" to entry.deviceId, "deviceLabel" to entry.deviceLabel, "source" to entry.source.wire, "appVersion" to entry.appVersion,
                        "profileCount" to entry.profileCount, "courseCount" to entry.courseCount, "isCurrent" to entry.isCurrent,
                        "actions" to detail.actions.map { it.name }))
                }
                "sync_disconnect" -> { cloud.disconnect(); appCompleted(mapOf("disconnected" to true)) }
                "sync_now" -> {
                    val result = cloud.syncNow()
                    val conflict = cloud.pendingSyncConflict
                    if (conflict == null) return@run syncResult(result)
                    val baseline = localState()
                    val config = cloudStore.loadConfig()
                    AiSyncConflictSession.register(context.operationId + ":conflict", conflict)
                    try {
                        val choice = withContext(interactionContext) { host.perform(AiUserActionRequest(context.operationId + ":conflict", AiUserActionKind.CONFIRM, "ai.sync.conflict",
                            CloudSyncLogic.conflictDialog(conflict.isFirstSyncDivergence).title, MiniJson.encode(mapOf("operationId" to context.operationId,
                                "profileId" to context.profileId, "localTime" to conflict.localExportedAtMillis, "remoteTime" to conflict.remoteExportedAtMillis,
                                "choices" to SyncConflictChoice.entries.map { it.name })), context.profileId)) }
                        if (choice !is AiOperationResult.Completed) return@run choice
                        context.checkpoint()?.let { return@run it }
                        require(config == cloudStore.loadConfig() && baseline == localState()) { "ai_stale" }
                        syncResult(cloud.resolveSyncConflict(SyncConflictChoice.valueOf((MiniJson.parse(choice.text) as Map<*, *>)["choice"] as String), requireOriginalVersion = true))
                    } finally {
                        AiSyncConflictSession.remove(context.operationId + ":conflict")
                        cloud.resolveSyncConflict(SyncConflictChoice.CANCEL)
                    }
                }
                "sync_create_backup" -> syncResult(cloud.createBackup())
                "sync_restore_backup" -> {
                    cloud.refreshBackups()
                    val baseline = localState()
                    val config = cloudStore.loadConfig()
                    val prepared = cloud.prepareRestore(args["id"] as String)
                    if (prepared is RestorePrepareOutcome.Ready) try {
                        val confirmed = withContext(interactionContext) { host.perform(appRequest(context, AiUserActionKind.CONFIRM, name, MiniJson.encode(mapOf(
                            "id" to args["id"], "diff" to mapOf(
                                "profiles" to prepared.diff.profiles?.let { mapOf("added" to it.added, "overridden" to it.overridden, "removed" to it.removed) },
                                "courses" to prepared.diff.courses?.let { mapOf("added" to it.added, "overridden" to it.overridden, "removed" to it.removed) },
                                "timeSchemes" to prepared.diff.timeSchemes?.let { mapOf("added" to it.added, "overridden" to it.overridden, "removed" to it.removed) })))) ) }
                        if (confirmed !is AiOperationResult.Completed) { cloud.discardPreparedRestore(); return@run confirmed }
                        context.checkpoint()?.let { cloud.discardPreparedRestore(); return@run it }
                        require(localState() == baseline && config == cloudStore.loadConfig()) { "ai_stale" }
                        val result = syncResult(cloud.confirmPreparedRestore())
                        if (result is AiOperationResult.Completed) {
                            restoreBaseline = localState()
                            restoreOwner = context.requestId.substringBefore(':', "local")
                            restoreConfiguration = cloudStore.loadConfig()
                            restoreProfileId = context.profileId
                            restoreOperationId = context.operationId
                            return@run appCompleted(mapOf("restored" to true, "undo" to mapOf(
                                "tool" to "sync_undo_restore", "profileId" to context.profileId,
                                "arguments" to mapOf("id" to context.operationId))))
                        }
                        return@run result
                    } finally { cloud.discardPreparedRestore() }
                    AiOperationResult.Failed("restore_not_prepared", prepared.toString())
                }
                "sync_delete_backup" -> syncResult(cloud.deleteBackup(args["id"] as String))
                "sync_undo_restore" -> {
                    require(restoreProfileId == context.profileId && args["id"] == restoreOperationId &&
                        restoreOwner == context.requestId.substringBefore(':', "local") && restoreConfiguration == cloudStore.loadConfig() && restoreBaseline != null && restoreBaseline == localState()) { "ai_stale" }
                    restoreBaseline = null
                    if (cloud.undoLastRestore()) appCompleted(mapOf("undone" to true)) else AiOperationResult.Failed("undo_unavailable", "undo_unavailable")
                }
                "couple_status" -> { couple.refresh(); appCompleted(mapOf("binding" to partner.loadBinding()?.let { MiniJson.parse(CoupleBindingCodec.encode(it)) }, "courses" to partner.partnerCourseCount(), "connected" to coupleStore.hasStoredPassword())) }
                "couple_disconnect" -> toastResult(couple.disconnect())
                "couple_pull" -> toastResult(couple.pullNow())
                "couple_upload" -> { requireActiveProfile(context); toastResult(couple.uploadMine()) }
                "couple_unlink" -> toastResult(couple.unlink())
                "couple_set_offset" -> { requireNotNull(partner.loadBinding()) { "couple_not_bound" }; couple.refresh(); toastResult(couple.shiftWeekOffset((args["delta"] as Number).toInt())) }
                "couple_set_color" -> {
                    val row = (args["row"] as Number).toInt()
                    val hex = args["hex"] as String
                    require(row in 0..2 && Regex("#[0-9a-fA-F]{6}").matches(hex))
                    requireNotNull(partner.loadBinding()) { "couple_not_bound" }
                    couple.refresh()
                    toastResult(couple.pickColor(row, hex))
                }
                else -> AiOperationResult.Failed("unknown_tool", name)
            } }.also { result ->
                if (result is AiOperationResult.Completed && definitions(context).first { it.name == name }.access.mutating)
                    commits?.record(result)
            }
        }
    }

    private fun authorizeApply(): String? {
        val execution = activeExecution ?: return "ai_session_ended"
        val denied = try { execution.authorize?.invoke()?.code } catch (_: kotlinx.coroutines.CancellationException) { return "ai_cancelled" }
        if (denied != null) return denied
        if (expectedLocalState != null && expectedLocalState != localState()) return "ai_stale"
        return null
    }

    private fun localState() = MiniJson.encode(mapOf("snapshot" to repository.snapshot.toString(),
        "settings" to repository.readRawSettings(), "profiles" to repository.embeddedSettingsById(),
        "coupleBinding" to prefs.getString(CouplePartnerStorage.BINDING_KEY)))

    private suspend fun configure(args: Map<String, Any?>, execution: AiExecutionContext): AiOperationResult {
        val original = cloudStore.loadConfig()
        val provider = (args["providerIndex"] as? Number)?.toInt()?.let { require(it in CloudSyncLogic.PROVIDER_ORDER.indices); CloudSyncLogic.PROVIDER_ORDER[it] }
        val mode = (args["modeIndex"] as? Number)?.toInt()?.let { require(it in CloudSyncLogic.MODE_ORDER.indices); CloudSyncLogic.MODE_ORDER[it] }
        val count = (args["maxCountIndex"] as? Number)?.toInt()?.let { require(it in CloudSyncLogic.MAX_BACKUP_COUNT_OPTIONS.indices); CloudSyncLogic.MAX_BACKUP_COUNT_OPTIONS[it] }
        val age = (args["maxAgeIndex"] as? Number)?.toInt()?.let { require(it in CloudSyncLogic.MAX_BACKUP_AGE_OPTIONS.indices); CloudSyncLogic.MAX_BACKUP_AGE_OPTIONS[it] }
        val providerConfig = provider?.let { CloudSyncLogic.buildProviderChangeConfig(original, it, null) } ?: original
        val resolution = CloudSyncLogic.resolveBaseUrl(args["baseUrl"] as? String ?: providerConfig.baseUrl)
        require(resolution.verdict != BaseUrlVerdict.INVALID) { "invalid_url" }
        val next = providerConfig.copy(enabled = args["enabled"] as? Boolean ?: original.enabled, syncMode = mode ?: original.syncMode,
            maxBackupCount = count ?: original.maxBackupCount, maxBackupAgeDays = age ?: original.maxBackupAgeDays,
            manualBackupProtected = args["manualBackupProtected"] as? Boolean ?: original.manualBackupProtected,
            baseUrl = requireNotNull(resolution.resolvedUrl), remoteFolder = args["remoteFolder"] as? String ?: original.remoteFolder)
        if (resolution.verdict == BaseUrlVerdict.NEED_HTTP_CONFIRM) {
            val answer = host.perform(appRequest(execution, AiUserActionKind.CONFIRM, SyncStrings.cloudSyncSaved.text, MiniJson.encode(next.toJson())))
            if (answer !is AiOperationResult.Completed) return answer
        }
        currentCoroutineContext().ensureActive()
        execution.checkpoint()?.let { return it }
        return withContext(Dispatchers.IO) {
            require(original == cloudStore.loadConfig()) { "ai_stale" }
            execution.commit {
            val label = args["deviceLabel"] as? String
            if (label != null) cloudStore.saveConfigAndDeviceLabel(next, label)
            if (label == null) cloudStore.saveConfig(next)
            cloud.dispose()
            cloud = newCloud()
            appCompleted(mapOf("config" to cloudStore.loadConfig().toJson(), "deviceLabel" to cloudStore.readDeviceLabel(),
                "options" to mapOf("providers" to CloudSyncLogic.PROVIDER_ORDER.map { it.name }, "modes" to CloudSyncLogic.MODE_ORDER.map { it.name },
                    "maxCounts" to CloudSyncLogic.MAX_BACKUP_COUNT_OPTIONS, "maxAges" to CloudSyncLogic.MAX_BACKUP_AGE_OPTIONS)))
            }
        }
    }

    private fun requireActiveProfile(context: AiExecutionContext) {
        require(repository.snapshot.activeProfileId == context.profileId) { "ai_stale" }
        require(repository.snapshot.profiles.first { it.id == context.profileId }.isPartnerImported.not()) { "ai_read_only" }
    }

    private fun syncResult(kind: SyncResultKind): AiOperationResult {
        val conflict = cloud.pendingSyncConflict
        if (conflict != null) return AiOperationResult.Failed("unresolved_conflict", "unresolved_conflict")
        if (cloud.lastErrorCode != null) return AiOperationResult.Failed(cloud.lastErrorCode!!, kind.toString())
        if (kind == SyncResultKind.FAILED || kind == SyncResultKind.UNKNOWN) return AiOperationResult.Failed("sync_failed", kind.name)
        if (kind == SyncResultKind.CANCELLED) return AiOperationResult.Cancelled("sync_cancelled")
        return appCompleted(mapOf("status" to kind.name, "canUndo" to cloud.canUndoLastRestore))
    }

    private fun toastResult(toast: SyncToast?): AiOperationResult {
        val changed = expectedLocalState != localState()
        val actual = mapOf("success" to (toast?.isError != true), "partial" to (toast?.isError == true && changed),
            "message" to toast?.message, "binding" to partner.loadBinding()?.let { MiniJson.parse(CoupleBindingCodec.encode(it)) },
            "courses" to partner.partnerCourseCount(), "hasCredentials" to coupleStore.hasStoredPassword())
        if (toast?.isError == true && !changed) return AiOperationResult.Failed("sync_failed", MiniJson.encode(actual))
        return appCompleted(actual)
    }
}
