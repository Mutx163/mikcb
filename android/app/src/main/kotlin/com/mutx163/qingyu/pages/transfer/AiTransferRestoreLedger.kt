package com.mutx163.qingyu.pages.transfer

import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.AiOperationResult
import com.mutx163.qingyu.share.TransferApplyMode

internal class AiTransferRestoreLedger(private val repository: TimetableRepository) {
    private data class Restore(val owner: String, val profileId: String?, val arguments: String, val result: AiOperationResult.Completed)
    private data class Undo(val token: TransferUndoToken, val owner: String, val profileId: String?, val activeAfter: String?, val after: String)
    private val completed = linkedMapOf<String, Restore>()
    private val retired = mutableSetOf<String>()
    private val undo = linkedMapOf<String, Undo>()

    fun state(): String {
        val snapshot = repository.snapshot
        return MiniJson.encode(mapOf("snapshot" to mapOf(
            "profiles" to snapshot.profiles.map { it.toJson() - "lastUsedAt" },
            "activeProfileId" to snapshot.activeProfileId, "courses" to snapshot.courses.map { it.toJson() },
            "tasks" to repository.tasks.map { it.toJson() }, "exams" to repository.exams.map { it.toJson() },
            "scheduleItems" to snapshot.scheduleItems.map { it.toJson() }, "settings" to snapshot.settings.toJson(),
            "currentWeek" to snapshot.currentWeek, "semesterStartEpochDay" to snapshot.semesterStartEpochDay,
            "activeTimeSchemeId" to snapshot.activeTimeSchemeId, "timeSchemes" to snapshot.timeSchemes.map { it.toJson() },
            "dateRules" to snapshot.scheduleDateRules.map { it.toJson() }, "locationGroups" to snapshot.locationTimeGroups.map { it.toJsonMap() }),
            "settings" to repository.readRawSettings(), "profileSettings" to repository.embeddedSettingsById()))
    }

    @Synchronized fun previous(operationId: String, owner: String, profileId: String?, arguments: String): AiOperationResult? {
        if (operationId in retired) return AiOperationResult.Failed("ai_receipt_expired", "ai_receipt_expired")
        val record = completed[operationId] ?: return null
        require(record.owner == owner && record.profileId == profileId && record.arguments == arguments) { "ai_stale" }
        return record.result
    }

    @Synchronized fun apply(operationId: String, owner: String, profileId: String?, arguments: String, baseline: String,
        pending: PendingImport, mode: String, onProfileActivated: ((String?) -> Unit)? = null,
        authorize: () -> AiOperationResult.Failed?): AiOperationResult = synchronized(repository) {
        previous(operationId, owner, profileId, arguments)?.let { return@synchronized it }
        require(retired.size < 2_000) { "ai_operation_limit" }
        authorize()?.let { return@synchronized it }
        require(repository.snapshot.activeProfileId == profileId && state() == baseline) { "ai_stale" }
        require(repository.snapshot.profiles.none { it.id == profileId && it.isPartnerImported }) { "ai_read_only" }
        val applied = if (mode == "new") applyImportAsNew(repository, pending)
            else applyImport(repository, pending, if (mode == "merge") TransferApplyMode.MERGE else TransferApplyMode.OVERWRITE)
        if (applied is ApplyOutcome.Failed) return@synchronized AiOperationResult.Failed(applied.code, applied.code)
        applied as ApplyOutcome.Applied
        val token = applied.token
        val target = applied.createdProfileId ?: profileId
        // 手机下一轮从新档发起撤销，LAN 只能用原授权档案和原回执。
        val undoProfileId = if (owner == "local") target else profileId
        if (token != null) {
            if (undo.size >= 200) undo.remove(undo.keys.first())
            undo[token.id] = Undo(token, owner, undoProfileId, applied.createdProfileId ?: repository.snapshot.activeProfileId, state())
        }
        val result = AiOperationResult.Completed(MiniJson.encode(mapOf("restored" to true, "profileId" to target, "undoId" to token?.id,
            "undo" to token?.let { mapOf("tool" to "transfer_undo", "profileId" to undoProfileId,
                "arguments" to mapOf("id" to it.id, "scope" to if (it.snapshot.kind == TransferUndoScope.FULL_PROFILES) "all_data" else "current_timetable")) })))
        if (completed.size >= 200) {
            val expired = completed.keys.first()
            completed.remove(expired)
            retired.add(expired)
        }
        completed[operationId] = Restore(owner, profileId, arguments, result)
        applied.createdProfileId?.let { onProfileActivated?.invoke(it) }
        result
    }

    @Synchronized fun undo(id: String, owner: String, profileId: String?, scope: String,
        onProfileActivated: ((String?) -> Unit)? = null, authorize: () -> AiOperationResult.Failed?): AiOperationResult = synchronized(repository) {
        val record = undo[id] ?: return@synchronized AiOperationResult.Failed("undo_unavailable", "undo_unavailable")
        authorize()?.let { return@synchronized it }
        require(record.owner == owner && record.profileId == profileId && repository.snapshot.activeProfileId == record.activeAfter && state() == record.after) { "ai_stale" }
        require(scope == if (record.token.snapshot.kind == TransferUndoScope.FULL_PROFILES) "all_data" else "current_timetable") { "ai_forbidden" }
        undo.remove(id)
        if (!undoImport(repository, record.token)) return@synchronized AiOperationResult.Failed("undo_failed", "undo_failed")
        val restoredProfileId = record.token.snapshot.activeProfileId ?: profileId
        if (restoredProfileId != record.activeAfter) onProfileActivated?.invoke(restoredProfileId)
        AiOperationResult.Completed(MiniJson.encode(mapOf("undone" to true, "profileId" to restoredProfileId)))
    }
}
