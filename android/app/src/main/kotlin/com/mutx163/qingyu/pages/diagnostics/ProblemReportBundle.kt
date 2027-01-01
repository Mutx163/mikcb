package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.infra.DiagnosticsLogLevel
import com.mutx163.qingyu.infra.InfraJson
import com.mutx163.qingyu.infra.ReportRedactor
import com.mutx163.qingyu.infra.ReportAction
import com.mutx163.qingyu.infra.ReportActionTrail
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal data class ReportEnvironment(
    val version: String,
    val model: String,
    val sdk: Int,
    val buildType: String = "unknown",
)

internal data class ReportFile(val name: String, val text: String)

internal data class ReportAttachment(val name: String, val bytes: ByteArray, val isImage: Boolean = false)

internal class ProblemReportBundle private constructor(
    val environment: ReportEnvironment,
    val fromMillis: Long,
    val toMillis: Long,
    val stopReason: String?,
    val entryCount: Int,
    val errorCount: Int,
    val lastPage: String?,
    val files: List<ReportFile>,
    val attachments: List<ReportAttachment> = emptyList(),
    val scenes: ReportScenes? = null,
) {
    fun timeDescription(): String {
        if (stopReason != "exit_history") return DiagnosticsStrings.problemReportIssueDuration.filled(
            "seconds" to ((toMillis - fromMillis).coerceAtLeast(0L) / 1000L).toString(),
        )
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        return DiagnosticsStrings.problemReportLogTimeRange.filled(
            "from" to formatter.format(Date(fromMillis)),
            "to" to formatter.format(Date(toMillis)),
        )
    }

    fun summaryText(): String {
        if (stopReason != "exit_history") return DiagnosticsStrings.problemReportSummaryLine.filled(
            "seconds" to ((toMillis - fromMillis).coerceAtLeast(0L) / 1000L).toString(),
            "shots" to attachments.size.toString(),
            "errors" to errorCount.toString(),
        )
        return timeDescription() + "\n" + DiagnosticsStrings.problemReportIssueSummary.filled(
            "count" to entryCount.toString(),
            "errors" to errorCount.toString(),
        )
    }

    fun forExport(includeTimetable: Boolean): ProblemReportBundle {
        val extra = scenes?.timetable.orEmpty()
        if (!includeTimetable || extra.isEmpty()) return this
        return ProblemReportBundle(environment, fromMillis, toMillis, stopReason, entryCount,
            errorCount, lastPage, files + extra, attachments)
    }

    val textFiles: List<ReportFile> get() = files

    fun attachmentBytes(name: String): ByteArray? = attachments.firstOrNull { it.name == name }?.bytes

    fun cacheZip(directory: File): File {
        directory.mkdirs()
        val expiry = System.currentTimeMillis() - 24 * 60 * 60 * 1_000L
        directory.listFiles()?.filter { it.lastModified() < expiry }?.forEach { it.delete() }
        val file = File.createTempFile("qingyu-report-", ".zip", directory)
        try {
            file.outputStream().use(::writeZip)
            return file
        } catch (failure: IOException) {
            file.delete()
            throw failure
        }
    }

    fun writeZip(output: OutputStream) {
        ZipOutputStream(output).use { zip ->
            for (file in files) {
                zip.putNextEntry(ZipEntry(file.name))
                zip.write(file.text.toByteArray())
                zip.closeEntry()
            }
            for (item in attachments) {
                zip.putNextEntry(ZipEntry(item.name))
                zip.write(item.bytes)
                zip.closeEntry()
            }
        }
    }

    companion object {
        fun finishSave(directory: File, name: String, openDestination: () -> OutputStream?): Boolean {
            val file = File(directory, name)
            try {
                file.inputStream().use { input ->
                    val output = openDestination() ?: return false
                    output.use { input.copyTo(it) }
                }
                return true
            } finally {
                file.delete()
            }
        }

        fun fromRecording(
            recording: ReportRecording,
            screenshots: List<Pair<String, ByteArray>>,
        ): ProblemReportBundle {
            val actions = ReportActionTrail.collect(recording.entries)
            fun result(name: String) = actions.firstOrNull { it.gesture == name }?.result
            val system = recording.scenes?.system
            val environment = ReportEnvironment(
                version = system?.get("version")?.toString() ?: recording.entries.firstOrNull { it.category == "report_environment" }
                    ?.fields?.get("version") ?: "unknown",
                model = recording.scenes?.model ?: "unknown",
                sdk = system?.get("sdkInt")?.toString()?.toIntOrNull() ?: result("sys_sdkInt")?.toIntOrNull()
                    ?: result("environment")?.removePrefix("sdk_")?.toIntOrNull() ?: -1,
                buildType = system?.get("buildType")?.toString() ?: result("sys_buildType") ?: result("render_env") ?: "unknown",
            )
            val settings = buildMap {
                result("settings")?.let { put("homeViewMode", it) }
                result("nav_back_prefs")?.let { put("backAnimationMode", it) }
            }
            return assemble(recording, environment, actions, screenshots, settings)
        }

        fun build(
            recording: ReportRecording,
            environment: ReportEnvironment,
            model: TimetableSettingsModel,
            core: TimetableSettings,
            screenshots: List<Pair<String, ByteArray>> = emptyList(),
            extraSettings: Map<String, Any?> = emptyMap(),
            perfReportText: String? = null,
        ): ProblemReportBundle {
            val settingsMap = linkedMapOf<String, Any?>(
                "semesterWeekCount" to core.semesterWeekCount,
                "hasSemesterStartDate" to (core.semesterStartDate != null),
                "sectionCount" to core.sections.size,
                "classReminderCount" to core.classReminders.size,
                "hideWeekends" to model.timetableHideWeekends,
                "homeViewMode" to model.timetableHomeViewMode.name,
                "liveLocalLogEnabled" to model.liveEnableLocalDiagnostics,
            )
            // extraSettings 直接并入 settings.json，不经过文本脱敏；只允许放构建类型、开关、枚举等非隐私字段，
            // 不要加入账号、路径或自由文本。
            settingsMap.putAll(extraSettings)
            return assemble(recording, environment, ReportActionTrail.collect(recording.entries), screenshots, settingsMap, perfReportText)
        }

        private fun assemble(
            recording: ReportRecording,
            environment: ReportEnvironment,
            actions: List<ReportAction>,
            screenshots: List<Pair<String, ByteArray>>,
            settingsMap: Map<String, Any?>,
            livePerfReportText: String? = null,
        ): ProblemReportBundle {
            val safeEnvironment = environment.copy(
                version = ReportRedactor.redact(environment.version),
                model = ReportRedactor.redact(environment.model),
                buildType = ReportRedactor.redact(environment.buildType),
            )
            val logs = recording.entries.filterNot(ReportActionTrail::isAction)
            val finished = actions.filter { it.event == "touch_end" || it.event == "touch_cancel" }
                .mapNotNullTo(mutableSetOf()) { it.operation }
            val unfinished = actions.filter { it.event == "touch_start" && it.operation !in finished }
            val touchEnds = actions.count { it.event == "touch_end" }
            val controlUnknownEnds = actions.count { it.event == "touch_end" && it.detail == "control_unknown" }
            val safeLogs = logs.map { entry ->
                ReportRedactor.redactLogEntry(entry.rawBlock)
            }
            val errors = recording.entries.count { it.level == DiagnosticsLogLevel.ERROR }
            val marker = actions.lastOrNull { it.event == "problem_marker" }
            val knownPages = actions.map { it.page }.filterNot { it == "unknown_page" }
            val lastPage = marker?.page?.takeIf { it != "unknown_page" } ?: knownPages.lastOrNull()
            val timeline = mutableListOf<String>()
            val focus = sortedSetOf<Int>()
            var actionIndex = 0
            var logIndex = 0
            recording.entries.forEachIndexed { index, entry ->
                val fields = entry.fields
                val prefix = "#${fields["seq"] ?: index + 1} +${fields["elapsedMillis"] ?: "?"}ms"
                val summary = when {
                    ReportActionTrail.isAction(entry) -> {
                        val action = actions[actionIndex++]
                        if (action.event in setOf("problem_marker", "data_gap", "frame_stall", "uncaught_exception") ||
                            action.result == "failed" || action.result == "unknown" || action.result in setOf("timeout", "cancelled")) {
                            focus.addAll(maxOf(0, index - 6)..minOf(recording.entries.lastIndex, index + 4))
                        }
                        listOfNotNull(action.page, action.operation?.let { "op=$it" }, action.event,
                            action.gesture.takeUnless { it == "unknown" }, action.result, action.detail).joinToString(" ")
                    }
                    else -> safeLogs[logIndex++].replace('\n', ' ')
                }
                if (entry.level == DiagnosticsLogLevel.ERROR) focus.addAll(maxOf(0, index - 6)..minOf(recording.entries.lastIndex, index + 4))
                timeline.add("$prefix $summary")
            }
            val partial = recording.scenes?.incomplete == true || actions.isEmpty() || recording.droppedCount > 0 || recording.truncatedCount > 0 ||
                !recording.complete || recording.corruptCount > 0 ||
                unfinished.isNotEmpty() || controlUnknownEnds < touchEnds || recording.stopReason != "manual"
            val overview = buildString {
                appendLine("stop=${recording.stopReason} dropped=${recording.droppedCount} truncated=${recording.truncatedCount} corrupt=${recording.corruptCount}")
                appendLine("Window dispatch does not prove a control responded. Missing results are unknown.")
                val failedCount = actions.count { it.result == "failed" || it.event == "uncaught_exception" }
                val stallCount = actions.sumOf { action ->
                    when {
                        action.event == "frame_stall" -> 1
                        action.event == "lifecycle" && action.result == "main_unresponsive_1500ms" -> 1
                        action.event == "action_window" && action.gesture == "frame_stall_summary" ->
                            action.result.removePrefix("count_").toIntOrNull() ?: 0
                        else -> 0
                    }
                }
                val pausedCount = actions.count { it.event == "data_gap" && it.result == "sensitive_paused" }
                appendLine("summary: failed=$failedCount stalls=$stallCount sensitivePauseCount=$pausedCount unfinishedTouches=${unfinished.size}")
                if (focus.isNotEmpty()) {
                    appendLine("--- Markers, errors and gaps ---")
                    focus.forEach { appendLine(timeline[it]) }
                }
                appendLine("--- Timeline ---")
                timeline.forEach { appendLine(it) }
            }
            val perfReportText = recording.scenes?.perfReportText ?: livePerfReportText?.let(ReportRedactor::redact)
            val hasPerfReport = !perfReportText.isNullOrBlank()
            val files = buildList {
                add(ReportFile("report.json", InfraJson.encode(linkedMapOf(
                    "version" to safeEnvironment.version,
                    "buildType" to safeEnvironment.buildType,
                    "model" to safeEnvironment.model,
                    "androidSdk" to safeEnvironment.sdk,
                    "fromMillis" to recording.fromMillis,
                    "toMillis" to recording.toMillis,
                    "stopReason" to recording.stopReason,
                    "logEntries" to logs.size,
                    "totalEntries" to recording.entries.size,
                    "errorEntries" to errors,
                    "screenshotCount" to screenshots.size,
                    "hasPerfReport" to hasPerfReport,
                    "lastPage" to lastPage,
                    "timelineEntries" to timeline.size,
                    "actionEntries" to actions.size,
                    "markerSeq" to marker?.sequence,
                    "unfinishedTouches" to unfinished.size,
                    "windowDispatchOnly" to controlUnknownEnds,
                    "corruptEntries" to recording.corruptCount,
                    "dataObservation" to if (partial) "partial" else "observed",
                    "recordingDropped" to recording.droppedCount,
                    "recordingTruncated" to recording.truncatedCount,
                ))))
                add(ReportFile("timeline.txt", ReportRedactor.redact(overview)))
                add(ReportFile("settings.json", InfraJson.encode(settingsMap + recording.scenes?.settings.orEmpty())))
                addAll(recording.scenes?.environment.orEmpty())
                add(ReportFile("recording.log", safeLogs.joinToString("\n\n")))
                add(ReportFile("actions.json", InfraJson.encode(actions.map {
                    linkedMapOf(
                        "timeMillis" to it.timeMillis,
                        "event" to it.event,
                        "page" to it.page,
                        "result" to it.result,
                        "gesture" to it.gesture,
                        "detail" to it.detail,
                        "seq" to it.sequence,
                        "elapsedMillis" to it.elapsedMillis,
                        "thread" to it.thread,
                        "operation" to it.operation,
                    )
                })))
                if (!perfReportText.isNullOrBlank()) {
                    add(ReportFile("perf-report.txt", perfReportText))
                }
            }
            return ProblemReportBundle(
                safeEnvironment, recording.fromMillis, recording.toMillis, recording.stopReason,
                recording.entries.size, errors, lastPage, files,
                attachments = screenshots.map { (name, bytes) -> ReportAttachment(name, bytes, isImage = true) },
                scenes = recording.scenes,
            )
        }
    }
}
