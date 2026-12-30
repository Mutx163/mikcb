package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.infra.DiagnosticsLogLevel
import com.mutx163.qingyu.infra.InfraJson
import com.mutx163.qingyu.infra.ReportRedactor
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal data class ReportEnvironment(val version: String, val model: String, val sdk: Int)

internal data class ReportFile(val name: String, val text: String)

internal class ProblemReportBundle private constructor(
    val environment: ReportEnvironment,
    val fromMillis: Long,
    val toMillis: Long,
    val stopReason: String?,
    val entryCount: Int,
    val errorCount: Int,
    val lastPage: String?,
    val files: List<ReportFile>,
) {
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

        fun build(
            recording: ReportRecording,
            environment: ReportEnvironment,
            model: TimetableSettingsModel,
            core: TimetableSettings,
        ): ProblemReportBundle {
            val safeEnvironment = environment.copy(
                version = ReportRedactor.redact(environment.version),
                model = ReportRedactor.redact(environment.model),
            )
            val actions = ReportActionTrail.collect(recording.entries)
            val logs = recording.entries.filterNot(ReportActionTrail::isAction)
            val errors = logs.count { it.level == DiagnosticsLogLevel.ERROR }
            val lastPage = actions.lastOrNull { it.page != "b.diagnostics" }?.page
            val files = listOf(
                ReportFile("report.json", InfraJson.encode(linkedMapOf(
                    "version" to safeEnvironment.version,
                    "model" to safeEnvironment.model,
                    "androidSdk" to safeEnvironment.sdk,
                    "fromMillis" to recording.fromMillis,
                    "toMillis" to recording.toMillis,
                    "stopReason" to recording.stopReason,
                    "logEntries" to logs.size,
                    "errorEntries" to errors,
                    "lastPage" to lastPage,
                ))),
                ReportFile("settings.json", InfraJson.encode(linkedMapOf(
                    "semesterWeekCount" to core.semesterWeekCount,
                    "hasSemesterStartDate" to (core.semesterStartDate != null),
                    "sectionCount" to core.sections.size,
                    "classReminderCount" to core.classReminders.size,
                    "hideWeekends" to model.timetableHideWeekends,
                    "localDiagnosticsEnabled" to model.liveEnableLocalDiagnostics,
                ))),
                ReportFile("recording.log", logs.joinToString("\n\n") { ReportRedactor.redact(it.rawBlock) }),
                ReportFile("actions.json", InfraJson.encode(actions.map {
                    linkedMapOf("timeMillis" to it.timeMillis, "event" to "page_opened", "page" to it.page)
                })),
            )
            return ProblemReportBundle(
                safeEnvironment, recording.fromMillis, recording.toMillis, recording.stopReason,
                logs.size, errors, lastPage, files,
            )
        }
    }
}
