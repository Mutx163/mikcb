package com.mutx163.qingyu.infra

import java.util.concurrent.atomic.AtomicLong

internal object ReportActionTrail {
    const val CATEGORY = "report_action"
    private val ids = AtomicLong()
    fun nextOperation(): Long = ids.incrementAndGet()
    private val dispatch = ThreadLocal<Long?>()
    fun currentOperation(): Long? = dispatch.get()

    fun <T> during(operation: Long?, block: () -> T): T {
        val previous = dispatch.get()
        dispatch.set(operation)
        try {
            return block()
        } finally {
            dispatch.set(previous)
        }
    }

    @Volatile private var visiblePage = "unknown_page"

    fun setVisiblePage(pageId: String) { visiblePage = safePageId(pageId) }
    fun visiblePage(): String = visiblePage

    fun pageVisible(pageId: String) {
        visiblePage = safePageId(pageId)
        record("page_visible", page = visiblePage)
    }
    fun pageBackgrounded(pageId: String) = record("page_backgrounded", page = pageId)
    fun navigationPush(pageId: String, result: String = "observed", detail: String? = null) = record("navigation_push", page = pageId, result = result, detail = detail)
    fun navigationPop(pageId: String? = null, result: String = "observed", detail: String? = null) = record("navigation_pop", page = pageId, result = result, detail = detail)
    fun touchStart(pageId: String, operation: Long) = record("touch_start", page = pageId, operation = operation)
    fun touchEnd(pageId: String, gesture: String, consumed: Boolean, operation: Long) = record(
        "touch_end", page = pageId, gesture = gesture, result = if (consumed) "window_handled" else "window_unhandled",
        detail = "control_unknown", operation = operation,
    )
    fun touchCancel(pageId: String, operation: Long) = record("touch_cancel", page = pageId, result = "cancelled", operation = operation)
    fun scroll(pageId: String, phase: String, result: String = "observed") = record("scroll_$phase", page = pageId, result = result)
    fun pager(pageId: String, phase: String, result: String = "observed", operation: Long? = null) = record("pager_$phase", page = pageId, result = result, operation = operation)
    fun popup(pageId: String, phase: String, result: String = "observed") = record("popup_$phase", page = pageId, result = result)
    fun action(name: String, pageId: String? = null, phase: String, result: String, detail: String? = null, operation: Long? = null) = record("action_$phase", pageId, result, name, detail, operation)
    fun lifecycle(state: String): Boolean {
        val recorded = record("lifecycle", result = state)
        if (recorded && state == "foreground") ReportCapture.captureScene("foreground")
        return recorded
    }
    fun frameStall(bucket: String, detail: String? = null) = record("frame_stall", result = bucket, detail = detail)
    fun exception(source: String, result: String = "failed") = record("uncaught_exception", result = result, detail = source)
    fun markProblem(): Boolean {
        val marked = record("problem_marker", page = visiblePage, result = "observed")
        if (marked) ReportCapture.captureScene("marker")
        return marked
    }
    fun dataGap(reason: String, detail: String? = null) = record("data_gap", result = reason, detail = detail)

    fun navigationPreference(result: String) {
        action("nav_back_pref", phase = "change", result = result)
        ReportCapture.captureScene("navigation")
    }

    // 与 ShellPageCatalog 同步（ReportPageWhitelistGuardTest 对照防漏）+ 壳内页与外部入口 id。
    private val pages: Set<String> = setOf(
        "0.dock", "a.about", "a.changelog", "a.contributors", "a.licenses", "a.support",
        "a.update", "b.appearance", "b.appearanceEditor", "b.backdropFlow", "b.bingGallery", "b.courseCard",
        "b.diagnostics", "b.general", "b.glassDock", "b.glassDockIcon", "b.holiday", "b.holidayAdvanced",
        "b.homeMenuEditor", "b.homeNavigation", "b.homeWidget", "b.live", "b.liveSelfCheck", "b.materialCourseCard",
        "b.materialGeneral", "b.reset", "b.semester", "b.settingsHome", "b.theme", "b.timetablePage",
        "b.wallpaperPosition", "b.weather", "c1.profiles", "c1.week", "c2.month", "c3.day",
        "d1.addCourse", "d1.overview", "d2.addSchedule", "d2.addTask", "d2.dateRule", "d2.scheduleList",
        "d2.taskList", "d3.addExam", "d3.examList", "d3.locationMatch", "d3.timeSchemeEditor", "d3.timeSchemes",
        "e.analysis", "e.session", "e.statistics", "e.statisticsSettings", "f.backupList", "f.cloudSync",
        "f.couple", "g1.icsImport", "g1.importEntry", "g1.spreadsheetImport", "g2.adapterDetail", "g2.aiImageImport",
        "g2.customDebug", "g2.schoolAdapters", "g2.warehouseImport", "g2.webLogin", "g3.dataTransfer", "g3.icsExport",
        "g3.lanEdit", "g3.pickupCodes", "g3.qrScan", "g3.qrSend", "h.fixture", "h.log",
        "h.memory", "h.perfReport", "i.hyperosShowcase", "i.more", "i.moreSearch", "i.startup",
        "i.userGuide", "i2.showcase", "j.displayBefore", "j.displayDuring", "j.keepAlive", "j.live",
        "j.reminderTiming", "j.weatherCity", "k.conflict", "k.feedback", "ai.assistant", "ai.settings",
        "c1.week", "c2.month", "c3.day", "index",
        "external.entry", "external.notification", "external.widget", "g3.restoreFile",
    )

    fun safePageId(page: String): String = page.takeIf { it in pages } ?: "unknown_page"

    private fun record(event: String, page: String? = null, result: String? = null, gesture: String? = null, detail: String? = null, operation: Long? = null): Boolean {
        if (!AppLogStore.isReportRecordingActive()) return false
        val categorySensitive = AppLogStore.isReportSensitivePaused() && event in setOf("touch_start", "touch_end", "touch_cancel")
        if (categorySensitive) return false
        val fields = buildList {
            add("time=${System.currentTimeMillis()}")
            add("level=${if (result == "failed") "error" else "info"}")
            add("category=$CATEGORY")
            add("event=${reportToken(event)}")
            add("page=${safePageId(page ?: visiblePage)}")
            add("result=${reportToken(result ?: "observed")}")
            gesture?.let { add("gesture=${reportToken(it)}") }
            detail?.let { add("detail=${reportToken(it)}") }
            (operation ?: currentOperation())?.let { add("operation=$it") }
        }
        return AppLogStore.appendReportRecordingPayload(fields.joinToString("\n", postfix = "\n\n"), allowWhenPaused = true)
    }


    fun isAction(entry: DiagnosticsLogEntry): Boolean = entry.category == CATEGORY

    fun collect(entries: List<DiagnosticsLogEntry>): List<ReportAction> = entries.asSequence()
        .filter(::isAction)
        .map { entry ->
            ReportAction(
                timeMillis = entry.timeMillis,
                event = entry.fields["event"]?.let(::reportToken) ?: "unknown",
                page = safePageId(entry.fields["page"].orEmpty()),
                result = entry.fields["result"]?.let(::reportToken) ?: "unknown",
                gesture = entry.fields["gesture"]?.let(::reportToken) ?: "unknown",
                detail = entry.fields["detail"]?.let(::reportToken),
                sequence = entry.fields["seq"]?.toLongOrNull(),
                elapsedMillis = entry.fields["elapsedMillis"]?.toLongOrNull(),
                thread = entry.fields["thread"]?.let(::reportToken),
                operation = entry.fields["operation"]?.toLongOrNull(),
            )
        }.toList()
}

internal data class ReportAction(
    val timeMillis: Long,
    val event: String,
    val page: String,
    val result: String,
    val gesture: String,
    val detail: String?,
    val sequence: Long?,
    val elapsedMillis: Long?,
    val thread: String?,
    val operation: Long?,
)
