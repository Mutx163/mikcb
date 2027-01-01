package com.mutx163.qingyu.platform.ai

import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.calendar.HolidayLogLine
import com.mutx163.qingyu.pages.ai.*
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*

internal fun AiSessionViewModel.bind(repository: TimetableRepository, holidayLogs: () -> List<HolidayLogLine> = { emptyList() }) {
    if (!viewModelScope.isActive || operations?.repository === repository) return
    operations?.let {
        stop()
        it.close()
    }
    val runtime = AiOperationRuntime(repository, this, holidayLogs)
    attach(runtime)
    AiGlobalOperations.executor = runtime.bindings
    AiGlobalOperations.gateway = runtime.bindings
}

/** Chat runs in viewModelScope. Only external submissions use this runtime's job. */
internal class AiOperationRuntime(
    val repository: TimetableRepository,
    session: AiSessionViewModel,
    holidayLogs: () -> List<HolidayLogLine>,
) : AiHostActions, AiSessionManagement, AutoCloseable {
    private val external = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ui: AiSessionViewModel? = session
    @Volatile private var logs = holidayLogs
    val bindings = AiOperationBindings(session.getApplication(), repository, this, this, external, { logs() }, session.runtimeRefresh)

    private fun activeSession() = ui ?: throw CancellationException("ai_session_ended")

    override suspend fun perform(request: AiUserActionRequest) = withContext(Dispatchers.Main.immediate) {
        activeSession().perform(request)
    }

    override fun currentConversation() = activeSession().currentConversation()
    override fun isTemporary() = activeSession().isTemporary()
    override fun newConversation(temporary: Boolean) = activeSession().newConversation(temporary)
    override fun selectConversation(conversation: AiConversation) = activeSession().selectConversation(conversation)
    override fun clearConversation() = activeSession().clearConversation()

    override fun close() {
        if (AiGlobalOperations.gateway === bindings) AiGlobalOperations.gateway = null
        if (AiGlobalOperations.executor === bindings) AiGlobalOperations.executor = null
        ui = null
        logs = { emptyList() }
        external.cancel()
        bindings.cancelPreview().onFailure { android.util.Log.w("AiSession", "Final preview cancel failed", it) }
    }
}
