package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.DiagnosticsLogEntry

internal object ReportActionTrail {
    private const val CATEGORY = "report_action"
    private const val MAX_ACTIONS = 200
    private val pages = setOf(
        "b.settingsHome", "b.semester", "b.general", "b.diagnostics", "b.live", "b.liveSelfCheck",
        "c1.week", "c1.profiles", "c2.month", "c3.day", "d1.addCourse", "d1.overview",
        "d2.scheduleList", "d2.taskList", "g1.importEntry", "g1.icsImport", "g1.spreadsheetImport",
        "g2.warehouseImport", "j.live", "j.reminderTiming", "j.keepAlive",
    )

    fun pageOpened(pageId: String) {
        if (pageId !in pages || !AppLogStore.isReportRecordingActive()) return
        val now = System.currentTimeMillis()
        AppLogStore.appendReportRecordingPayload(
            "time=$now\nlevel=info\ncategory=$CATEGORY\npage=$pageId\n\n",
        )
    }

    fun isAction(entry: DiagnosticsLogEntry): Boolean = entry.category == CATEGORY

    fun collect(entries: List<DiagnosticsLogEntry>): List<ReportAction> = entries.asSequence()
        .filter(::isAction)
        .mapNotNull { entry ->
            entry.fields["page"]?.takeIf { it in pages }?.let { ReportAction(entry.timeMillis, it) }
        }.toList().takeLast(MAX_ACTIONS)
}

internal data class ReportAction(val timeMillis: Long, val page: String)
