package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.infra.DiagnosticsLogEntry
import com.mutx163.qingyu.infra.DiagnosticsLogLevel
import com.mutx163.qingyu.infra.ReportRedactor
import com.mutx163.qingyu.infra.parseDiagnosticsLogEntry

/** 从系统 `ApplicationExitInfo` 提取出的脱敏后退出记录（纯 JVM，不依赖 android.*）。 */
internal data class ExitEventRecord(
    val timestampMs: Long,
    val reasonCode: Int,
    val reasonName: String,
    val description: String?,
    val traceText: String?,
)

internal object ExitHistoryModel {
    const val MAX_TRACE_CHARS: Int = 60_000
    private const val WINDOW_BEFORE_MS: Long = 30 * 60 * 1000L
    private const val WINDOW_AFTER_MS: Long = 5 * 60 * 1000L

    /**
     * 把系统异常退出记录与应用日志合成一份 `ReportRecording`。
     * 只取最近一次异常退出前 30 分钟至后 5 分钟的应用日志。
     */
    fun buildRecording(
        records: List<ExitEventRecord>,
        appLogsText: String,
        nowMs: Long,
    ): ReportRecording? {
        val latest = records.maxByOrNull { it.timestampMs } ?: return null
        val from = latest.timestampMs - WINDOW_BEFORE_MS
        val to = minOf(nowMs, latest.timestampMs + WINDOW_AFTER_MS)
        val localEntries = ReportRecording.recent(appLogsText, from, to).entries
        val systemEntry = latest.let { rec ->
            val safeReason = rec.reasonName.filter { it.isLetterOrDigit() || it == '_' }.take(40).ifEmpty { "UNKNOWN" }
            val fields = mutableMapOf<String, String>(
                "time" to rec.timestampMs.toString(),
                "level" to "error",
                "category" to "system_exit_info",
                "message" to "reason=$safeReason code=${rec.reasonCode}",
                "description" to ReportRedactor.redact(rec.description.orEmpty().take(500)).replace('\n', ' '),
            )
            val trace = rec.traceText
                ?.let { ReportRedactor.redactLogEntry(it.take(MAX_TRACE_CHARS)) }
                .orEmpty()
            val raw = buildString {
                appendLine("time=${fields["time"]}")
                appendLine("level=error")
                appendLine("category=system_exit_info")
                appendLine("message=${fields["message"]}")
                appendLine("description=${fields["description"]}")
                if (trace.isNotBlank()) {
                    appendLine("stackTrace=")
                    trace.lineSequence().take(1500).forEach { appendLine("  $it") }
                }
            }.trimEnd('\n')
            parseDiagnosticsLogEntry(raw.lines())
                ?: DiagnosticsLogEntry(raw, fields, DiagnosticsLogLevel.ERROR, false)
        }
        return ReportRecording(
            fromMillis = from,
            toMillis = to,
            stopReason = "exit_history",
            entries = (localEntries + systemEntry).sortedBy { it.timeMillis },
            complete = false,
        )
    }
}
