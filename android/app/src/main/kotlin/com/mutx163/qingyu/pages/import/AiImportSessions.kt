package com.mutx163.qingyu.pages.import

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import com.mutx163.qingyu.app.TimeSchemePreview
import com.mutx163.qingyu.pages.import.warehouse.parseAiImageImportJson
import com.mutx163.qingyu.pages.import.warehouse.AiImageImportApply

/** 只持有当前进程中的原确认会话；进程重建后旧请求不能再次提交。 */
object AiImportSessions {
    class Session(val confirmation: ImportConfirmation, val source: String, file: FileImportReview? = null) {
        @Volatile var file = file
            private set
        private val observers = CopyOnWriteArrayList<() -> Unit>()
        fun observe(observer: () -> Unit): AutoCloseable {
            observers += observer
            return AutoCloseable { observers -= observer }
        }
        fun recognize(json: String) {
            require(source == "image") { "ai_invalid_parameters" }
            val parsed = parseAiImageImportJson(json, requireExplicitSchedule = true)
            val review = AiImageImportApply.review(confirmation, parsed) ?: error("ai_import_empty")
            file = FileImportReview(requireNotNull(confirmation.target), TimeSchemePreview(confirmation.baseline),
                review.calendar.originalCourses, warnings = parsed.warnings)
            observers.forEach { it() }
        }
    }
    private val sessions = ConcurrentHashMap<String, Session>()

    fun register(id: String, session: Session) {
        require(sessions.putIfAbsent(id, session) == null) { "ai_import_running" }
    }
    fun find(id: String): Session? = sessions[id]
    fun recognize(id: String, json: String): Boolean {
        val session = sessions[id] ?: return false
        session.recognize(json)
        return true
    }
    fun close(id: String) { sessions.remove(id)?.confirmation?.cancel() }
}
