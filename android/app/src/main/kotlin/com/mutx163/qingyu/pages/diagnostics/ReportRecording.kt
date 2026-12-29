package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.infra.DiagnosticsLogEntry
import com.mutx163.qingyu.infra.extractDiagnosticsLogBody
import com.mutx163.qingyu.infra.parseDiagnosticsLogEntry

internal data class ReportRecording(
    val fromMillis: Long,
    val toMillis: Long,
    val stopReason: String?,
    val entries: List<DiagnosticsLogEntry>,
) {
    companion object {
        private val eventStart = Regex("""(?m)^time=\d+\r?$""")
        private val start = Regex("""^recordingStartedAt=(\d+)\r?\n""")
        private val stop = Regex("""\r?\nrecordingStopped=(manual|timeout|size_limit)\r?\nrecordingStoppedAt=(\d+)\s*\z""")

        fun completed(text: String): ReportRecording? {
            val header = start.find(text) ?: return null
            val footer = stop.find(text) ?: return null
            val from = header.groupValues[1].toLongOrNull() ?: return null
            val to = footer.groupValues[2].toLongOrNull() ?: return null
            if (to < from) return null
            val body = text.substring(header.range.last + 1, footer.range.first)
            return ReportRecording(from, to, footer.groupValues[1], entriesIn(body, from..to))
        }

        fun recent(text: String, fromMillis: Long, toMillis: Long): ReportRecording =
            ReportRecording(fromMillis, toMillis, null, entriesIn(extractDiagnosticsLogBody(text), fromMillis..toMillis))

        private fun entriesIn(body: String, window: LongRange): List<DiagnosticsLogEntry> {
            val starts = eventStart.findAll(body).map { it.range.first }.toList()
            return starts.mapIndexedNotNull { index, offset ->
                val block = body.substring(offset, starts.getOrElse(index + 1) { body.length })
                parseDiagnosticsLogEntry(block.trimEnd().lines())?.takeIf { it.timeMillis in window }
            }
        }
    }
}
