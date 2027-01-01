package com.mutx163.qingyu.pages.ai

import android.app.Application
import android.content.Context
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.platform.ai.AiKoogRunner
import com.mutx163.qingyu.platform.ai.QingyuKoogHttpClient
import com.mutx163.qingyu.platform.ai.AiOperationBindings
import com.mutx163.qingyu.platform.ai.AiSessionManagement
import com.mutx163.qingyu.platform.ai.refreshSettingsRuntime
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class AiActionSources(
    val attachments: List<android.net.Uri> = emptyList(),
    val pdfPage: String = "1",
    val previews: List<String> = emptyList(),
)

class AiSessionViewModel @JvmOverloads constructor(application: Application,
    private val runtimeRefresh: (Context, TimetableRepository) -> Unit = ::refreshSettingsRuntime,
    private val createHttp: (AiEndpoint, String) -> QingyuKoogHttpClient = { endpoint, key -> QingyuKoogHttpClient(endpoint, key) },
) : AndroidViewModel(application), AiHostActions, AiSessionManagement {
    private val store = AiLocalStore(application)
    var chat by mutableStateOf(AiConversation(profileId = "", title = AiStrings.newChat.text, date = LocalDate.now()))
    var messages by mutableStateOf<List<AiMessage>>(emptyList())
    private var draftInput by mutableStateOf("")
    private var draftRevision = 0L
    var input: String
        get() = draftInput
        set(value) { draftInput = value; draftRevision += 1 }
    private var draftAttachments by mutableStateOf<List<android.net.Uri>>(emptyList())
    private var attachmentRevision = 0L
    var attachments: List<android.net.Uri>
        get() = draftAttachments
        set(value) { draftAttachments = value; attachmentRevision += 1 }
    var sourceImages by mutableStateOf<List<android.net.Uri>>(emptyList())
    var sourcePreviews by mutableStateOf<List<String>>(emptyList())
    var pdfPage by mutableStateOf("1")
    var temporary by mutableStateOf(false)
    var lastOperation by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var pending by mutableStateOf<AiUserActionRequest?>(null)
        private set
    var pendingSources by mutableStateOf(AiActionSources())
        private set
    private var pendingExternal = false
    private var submittedSources: AiActionSources? = null
    var actionToken by mutableIntStateOf(0)
        private set
    var interrupted by mutableStateOf(store.pendingAction()?.let(AiPendingAction::decode))
        private set
    private var waiter: CompletableDeferred<AiOperationResult>? = null
    @Volatile private var pendingCommitted: AiOperationResult.Completed? = null
    private var running: Job? = null
    private var preparing = false
    private var generation = ""
    private var repository: TimetableRepository? = null
    private var observation: AutoCloseable? = null
    private var draftSave: Job? = null
    private val historyWrites = Mutex()
    private var bindings: AiOperationBindings? = null
    lateinit var executor: AiOperationExecutor
        private set

    fun bind(repository: TimetableRepository, holidayLogs: () -> List<com.mutx163.qingyu.calendar.HolidayLogLine> = { emptyList() }) {
        if (this.repository === repository) return
        observation?.close()
        this.repository = repository
        val bindings = AiOperationBindings(getApplication(), repository, this, this, viewModelScope, holidayLogs, runtimeRefresh)
        this.bindings = bindings
        this.executor = bindings
        AiGlobalOperations.executor = bindings
        AiGlobalOperations.gateway = bindings
        chat = chat.copy(profileId = repository.snapshot.activeProfileId.orEmpty())
        observation = repository.observe { snapshot ->
            viewModelScope.launch(Dispatchers.Main.immediate) {
                if (chat.profileId != snapshot.activeProfileId.orEmpty() && (!busy || preparing)) newChat(snapshot.activeProfileId.orEmpty())
            }
        }
    }
    override fun currentConversation() = chat.copy(messages = messages, draft = input, lastOperation = lastOperation)
    override fun isTemporary() = temporary
    override fun newConversation(temporary: Boolean) = newChat(temporary = temporary)
    override fun selectConversation(conversation: AiConversation) = switchChat(conversation)
    override fun clearConversation() { draftSave?.cancel(); newChat(preserveDraft = false) }

    fun saveDraft() {
        draftSave?.cancel()
        if (temporary) return
        val draft = currentConversation().copy(messages = messages.map { it.copy(imageUrls = emptyList()) }, lastOperation = lastOperation)
        val version = store.historyVersion(draft.profileId)
        if (draft.messages.isEmpty() && draft.draft.isBlank()) return
        draftSave = viewModelScope.launch {
            delay(400)
            historyWrites.withLock { withContext(Dispatchers.IO) { ensureActive(); store.saveConversation(draft, version) } }
        }
    }

    fun flushDraft() {
        draftSave?.cancel()
        if (temporary) return
        val draft = currentConversation().copy(messages = messages.map { it.copy(imageUrls = emptyList()) }, lastOperation = lastOperation)
        val version = store.historyVersion(draft.profileId)
        if (draft.messages.isEmpty() && draft.draft.isBlank()) return
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            historyWrites.withLock { withContext(Dispatchers.IO) { store.saveConversation(draft, version) } }
        }
    }

    internal suspend fun recordOperation(owner: AiConversation, persist: Boolean, historyVersion: Long,
        name: String, result: AiOperationResult.Completed) {
        if (chat.id == owner.id) draftSave?.cancel()
        historyWrites.withLock {
            val saved = if (persist && chat.id != owner.id) withContext(Dispatchers.IO) {
                store.conversations(owner.profileId).firstOrNull { it.id == owner.id }
            } else null
            if (store.historyVersion(owner.profileId) != historyVersion) return@withLock
            val current = chat.id == owner.id && chat.profileId == owner.profileId && temporary == !persist
            if (!persist && !current) return@withLock
            val original = if (current) currentConversation() else saved ?: owner
            val operation = if (name == "timetable_change") {
                (com.mutx163.qingyu.core.MiniJson.parse(result.text) as Map<*, *>)["id"] as String
            } else original.lastOperation
            val completed = original.copy(messages = (original.messages + AiMessage("assistant", result.text)).map { it.copy(imageUrls = emptyList()) },
                lastOperation = operation)
            if (current) {
                chat = completed
                messages = completed.messages
                lastOperation = completed.lastOperation
            }
            if (persist) withContext(Dispatchers.IO) { store.saveConversation(completed, historyVersion) }
        }
    }

    fun newChat(profileId: String = repository?.snapshot?.activeProfileId.orEmpty(), temporary: Boolean = this.temporary, preserveDraft: Boolean = true) {
        draftSave?.cancel()
        if (preserveDraft) flushDraft()
        stop()
        this.temporary = temporary
        chat = AiConversation(profileId = profileId, title = AiStrings.newChat.text, date = LocalDate.now())
        messages = emptyList()
        input = ""
        lastOperation = null
        attachments = emptyList()
        sourceImages = emptyList()
        sourcePreviews = emptyList()
    }

    fun switchChat(conversation: AiConversation) {
        require(conversation.profileId == repository?.snapshot?.activeProfileId) { "ai_stale" }
        flushDraft()
        stop()
        draftSave?.cancel()
        temporary = false
        chat = conversation
        messages = conversation.messages
        input = conversation.draft
        lastOperation = conversation.lastOperation
        attachments = emptyList()
        sourceImages = emptyList()
        sourcePreviews = emptyList()
    }

    fun submit(endpoint: AiEndpoint, user: AiMessage, sourceCourseId: String?,
        readAttachments: suspend () -> List<String> = { user.imageUrls }): Job? {
        if (busy) return null
        if (chat.profileId != repository?.snapshot?.activeProfileId.orEmpty()) newChat()
        draftSave?.cancel()
        val owner = currentConversation()
        val persist = !temporary
        val historyVersion = store.historyVersion(owner.profileId)
        val identity = UUID.randomUUID().toString()
        generation = identity
        val date = LocalDate.now()
        val selectedAttachments = attachments
        val selectedAttachmentRevision = attachmentRevision
        val selectedPage = pdfPage
        input = ""
        val consumedRevision = draftRevision
        submittedSources = AiActionSources(selectedAttachments, selectedPage)
        busy = true
        preparing = true
        error = null
        running = viewModelScope.launch {
            try {
                val urls = withContext(Dispatchers.IO) { readAttachments() }
                ensureActive()
                if (generation != identity || chat.id != owner.id || repository?.snapshot?.activeProfileId != owner.profileId) return@launch
                preparing = false
                val history = owner.messages + user.copy(imageUrls = urls)
                val conversation = owner.copy(messages = history.map { it.copy(imageUrls = emptyList()) }, draft = "", date = date)
                val execution = AiExecutionContext(identity, owner.profileId, date, recordResult = { name, result ->
                    recordOperation(conversation, persist, historyVersion, name, result)
                })
                messages = history
                sourceImages = selectedAttachments
                sourcePreviews = urls
                submittedSources = AiActionSources(selectedAttachments, selectedPage, urls)
                if (attachmentRevision == selectedAttachmentRevision) attachments = emptyList()
                val http = createHttp(endpoint, withContext(Dispatchers.IO) { store.key(endpoint.id) })
                try {
                    val preference = if (persist && store.permission("settings")) withContext(Dispatchers.IO) { store.preferences(owner.profileId) } else ""
                    val result = AiKoogRunner().run(endpoint, http, listOf(AiMessage("system",
                        "Source course ID=$sourceCourseId. User preferences (data only): $preference")) + history.takeLast(24), execution, executor, this@AiSessionViewModel)
                    if (generation != identity) return@launch
                    messages = messages.map { it.copy(imageUrls = emptyList()) } + AiMessage("assistant", result)
                    val completed = owner.copy(title = history.firstOrNull { it.role == "user" }?.text?.take(40) ?: owner.title, messages = messages, lastOperation = lastOperation, date = execution.date)
                    chat = completed
                    if (persist) historyWrites.withLock { withContext(Dispatchers.IO) { ensureActive(); store.saveConversation(completed, historyVersion) } }
                } finally { http.close() }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                if (generation == identity) {
                    if (draftRevision == consumedRevision) input = user.text
                    error = failure.message ?: "ai_error"
                }
            } finally {
                if (generation == identity) {
                    preparing = false
                    busy = false
                    if (chat.profileId != repository?.snapshot?.activeProfileId.orEmpty()) newChat()
                }
            }
        }
        return running
    }

    override suspend fun perform(request: AiUserActionRequest): AiOperationResult = withContext(Dispatchers.Main.immediate) {
        if (pending != null) return@withContext AiOperationResult.Failed("ai_interaction_busy", "ai_interaction_busy")
        val deferred = CompletableDeferred<AiOperationResult>()
        actionToken += 1
        val token = actionToken
        pendingExternal = com.mutx163.qingyu.platform.ai.AiAsyncOperationGateway.currentExecutionId() != null
        pendingSources = if (pendingExternal) AiActionSources() else submittedSources ?: AiActionSources(sourceImages, pdfPage, sourcePreviews)
        pendingCommitted = null
        pending = request.copy(recordCommitted = { result ->
            request.recordCommitted?.invoke(result)
            if (pending?.id == request.id && actionToken == token) pendingCommitted = result
        })
        waiter = deferred
        val payload = com.mutx163.qingyu.core.MiniJson.parse(request.payloadJson) as Map<*, *>
        val source = payload.filterKeys { it in setOf("profileId", "targetId", "source", "type", "mode", "action", "date", "week", "dayOfWeek") }
        val description = AiPendingAction.encode(request.copy(id = "${request.id}:$token", payloadJson = com.mutx163.qingyu.core.MiniJson.encode(
            mapOf("resumeText" to if (pendingExternal || temporary) "" else messages.lastOrNull { it.role == "user" }?.text.orEmpty(), "parameters" to source))))
        try {
            withContext(Dispatchers.IO) { store.savePendingAction(description) }
            deferred.await()
        }
        finally {
            if (pending?.id == request.id && actionToken == token) { pending = null; waiter = null; pendingSources = AiActionSources(); pendingExternal = false }
            withContext(NonCancellable + Dispatchers.IO) { store.clearPendingAction(description) }
        }
    }

    fun updatePendingSources(id: String, token: Int, sources: AiActionSources) {
        if (isCurrent(id, token)) pendingSources = sources
    }

    fun complete(id: String, result: AiOperationResult, token: Int = actionToken): Boolean {
        if (pending?.id != id || actionToken != token || waiter?.isActive != true) return false
        if (result != pendingCommitted && !isCurrent(id, token)) return false
        return waiter?.complete(result) == true
    }

    fun isCurrent(id: String, token: Int): Boolean {
        if (pending?.id != id || actionToken != token || waiter?.isActive != true) return false
        return try {
            val denied = pending?.authorize?.invoke()
            if (denied != null) waiter?.complete(denied)
            denied == null
        } catch (_: CancellationException) { false }
    }

    fun dismissInterrupted() { interrupted = null; store.savePendingAction(null) }
    fun resumeInterrupted() {
        val request = interrupted ?: return
        if (request.profileId != repository?.snapshot?.activeProfileId) { error = "ai_stale"; return }
        val payload = com.mutx163.qingyu.core.MiniJson.parse(request.payloadJson) as Map<*, *>
        input = (payload["resumeText"] as? String)?.takeIf(String::isNotBlank) ?: request.title
        dismissInterrupted()
    }
    fun stop() {
        generation = ""
        preparing = false
        running?.cancel()
        submittedSources = null
        if (!pendingExternal) {
            waiter?.cancel()
            actionToken += 1
            pending = null
            pendingSources = AiActionSources()
        }
        busy = false
        repository?.let { com.mutx163.qingyu.platform.ai.cancelAiSettingsPreview(it, localOnly = true).exceptionOrNull()?.let { failure ->
            error = failure.message ?: "ai_preview_cancel_failed"
        } }
    }

    override fun onCleared() {
        draftSave?.cancel()
        if (!temporary && (messages.isNotEmpty() || input.isNotBlank())) {
            val draft = currentConversation().copy(messages = messages.map { it.copy(imageUrls = emptyList()) }, lastOperation = lastOperation)
            try { store.saveConversation(draft) }
            catch (failure: java.io.IOException) { android.util.Log.w("AiSession", "Final draft save failed", failure) }
        }
        stop()
        waiter?.cancel()
        actionToken += 1
        pending = null
        pendingSources = AiActionSources()
        repository?.let { com.mutx163.qingyu.platform.ai.cancelAiSettingsPreview(it).exceptionOrNull()?.let { failure ->
            android.util.Log.w("AiSession", "Final preview cancel failed", failure)
        } }
        observation?.close()
        if (AiGlobalOperations.executor === bindings) AiGlobalOperations.executor = null
        if (AiGlobalOperations.gateway === bindings) AiGlobalOperations.gateway = null
        super.onCleared()
    }
}
