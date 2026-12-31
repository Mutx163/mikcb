package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.infra.DiagnosticsLogEntry
import com.mutx163.qingyu.infra.extractDiagnosticsLogBody
import com.mutx163.qingyu.infra.parseDiagnosticsLogEntry
import java.util.Base64

internal data class ReportRecording(
    val fromMillis: Long,
    val toMillis: Long,
    val stopReason: String?,
    val entries: List<DiagnosticsLogEntry>,
    val droppedCount: Long = 0,
    val truncatedCount: Long = 0,
    val complete: Boolean = true,
    val corruptCount: Int = 0,
    val scenes: ReportScenes? = null,
) {
    companion object {
        private val start = Regex("(?m)^recordingStartedAt=(\\d+)\\r?$")
        private val stop = Regex("(?m)^recordingStopped=([^\\r\\n]+)\\r?\\nrecordingStoppedAt=(\\d+)")
        private val dropped = Regex("(?m)^recordingDropped=(\\d+)")
        private val truncated = Regex("(?m)^recordingTruncated=(\\d+)")
        private val eventStart = Regex("(?m)^time=\\d+\\r?$")

        fun completed(text: String): ReportRecording? {
            val header = start.find(text) ?: return null
            val footer = stop.findAll(text).lastOrNull()
            val from = header.groupValues[1].toLongOrNull() ?: return null
            val bodyStart = (header.range.last + 1).coerceAtMost(text.length)
            val bodyEnd = (footer?.range?.first ?: text.length).coerceAtLeast(bodyStart)
            val body = text.substring(bodyStart, bodyEnd)
            val framed = body.lineSequence().firstOrNull { it.isNotBlank() } == "recordingFormat=2"
            var corrupt = 0
            val end = maxOf(from, footer?.groupValues?.get(2)?.toLongOrNull() ?: from)
            val entries = when {
                framed -> {
                    var previous = 0L
                    body.lineSequence().filter { it.startsWith("entry=") }.mapNotNull { line ->
                        val decoded = try {
                            require(line.endsWith('.'))
                            Base64.getDecoder().decode(line.substringAfter('=').dropLast(1)).decodeToString()
                        } catch (_: IllegalArgumentException) {
                            corrupt++
                            null
                        }
                        if (decoded == null) return@mapNotNull null
                        val entry = parseDiagnosticsLogEntry(decoded.trimEnd().lines())
                        val sequence = entry?.fields?.get("seq")?.toLongOrNull()
                        if (sequence == null || sequence <= previous || entry.fields["time"]?.toLongOrNull() == null) {
                            corrupt++
                            return@mapNotNull null
                        }
                        previous = sequence
                        entry
                    }.toList()
                }
                footer == null -> entriesIn(body, 0..Long.MAX_VALUE)
                else -> entriesIn(body, from..end)
            }
            return ReportRecording(from, maxOf(end, entries.maxOfOrNull { it.timeMillis } ?: from),
                footer?.groupValues?.get(1)?.let { com.mutx163.qingyu.infra.reportToken(it) } ?: "interrupted", entries,
                dropped.findAll(text).lastOrNull()?.groupValues?.get(1)?.toLongOrNull() ?: 0,
                truncated.findAll(text).lastOrNull()?.groupValues?.get(1)?.toLongOrNull() ?: 0,
                complete = footer != null, corruptCount = corrupt)
        }

        fun recent(text: String, fromMillis: Long, toMillis: Long): ReportRecording {
            val end = maxOf(fromMillis, toMillis)
            return ReportRecording(fromMillis, end, null, entriesIn(extractDiagnosticsLogBody(text), fromMillis..end), complete = false)
        }

        private fun entriesIn(body: String, window: LongRange): List<DiagnosticsLogEntry> {
            val starts = eventStart.findAll(body).map { it.range.first }.toList()
            return starts.mapIndexedNotNull { index, offset ->
                val end = starts.getOrElse(index + 1) { body.length }
                parseDiagnosticsLogEntry(body.substring(offset, end).trimEnd().lines())?.takeIf { it.timeMillis in window }
            }
        }
    }
}
