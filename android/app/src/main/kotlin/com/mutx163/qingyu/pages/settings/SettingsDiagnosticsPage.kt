package com.mutx163.qingyu.pages.settings

/** 诊断入口按问题报告、异常退出、日志和性能工具分组。 */
object SettingsDiagnosticsPage {

    const val ID = "settings-diagnostics"

    const val ID_TITLE_KEY = "diagnosticsEntryTitle"

    /** 内存监测页的具名路由（:73-76）。 */
    const val ROUTE_MEMORY_STATS = "/settings/memory-stats"

    /** 应用日志不是路由：走 `openLogViewer`（:118-119），这里只作接线层的逻辑键。 */
    const val ROUTE_APP_LOGS = "app-logs"
    const val GROUP_REPORTS = "diagnostics.group.reports"
    const val ROW_REPORT_RECORDING = "diagnostics.reportRecording"
    const val ROW_MARK_PROBLEM = "diagnostics.markProblem"
    const val ROW_PROBLEM_REPORT = "diagnostics.problemReport"
    const val ROW_EXIT_HISTORY = "diagnostics.exitHistory"

    fun spec(
        state: SettingsPageState,
        data: DiagnosticsPageData = DiagnosticsPageData(),
    ): SettingsPageSpec {
        val s = SettingsStringsExt3
        val reportRows = mutableListOf<SettingsNode>()

        reportRows += settingsRow(
            id = ROW_REPORT_RECORDING,
            component = MiuixRowComponent.ARROW,
            title = if (data.reportRecordingActive) s.problemReportStop else s.problemReportStart,
            subtitle = if (data.reportRecordingActive) s.problemReportRecording else s.problemReportStartHint,
            enabled = data.reportActionsReady,
            action = SettingsAction.RUN_NOW,
        )
        if (data.reportRecordingActive) {
            reportRows += settingsRow(
                id = ROW_MARK_PROBLEM,
                component = MiuixRowComponent.ARROW,
                title = s.problemReportMark,
                enabled = data.reportActionsReady,
                action = SettingsAction.RUN_NOW,
            )
        }
        reportRows += settingsRow(
            id = ROW_PROBLEM_REPORT,
            component = MiuixRowComponent.ARROW,
            title = s.problemReportListTitle,
            enabled = data.reportActionsReady && !data.reportRecordingActive,
            action = SettingsAction.RUN_NOW,
        )
        val nodes = mutableListOf<SettingsNode>(SettingsGroup(GROUP_REPORTS, reportRows))
        if (data.hasExitHistory) {
            nodes += SettingsGap("diagnostics.gap.exit")
            nodes += SettingsLabel("diagnostics.label.exit", s.problemReportExitGroup.key, s.problemReportExitGroup.text)
            val exit = settingsRow(
                id = ROW_EXIT_HISTORY,
                component = MiuixRowComponent.ARROW,
                title = s.problemReportExitHistory,
                subtitle = s.problemReportExitHint,
                enabled = data.reportActionsReady && !data.reportRecordingActive,
                action = SettingsAction.RUN_NOW,
            )
            nodes += SettingsGroup("diagnostics.group.exit", listOf(exit))
        }

        val logRows = mutableListOf<SettingsNode>()
        // :56-60 `HyperosListTile(title: aboutAppLogsTitle, details: aboutAppLogsSubtitle)`
        // 注意：说明在 details（行尾）槽位，不是 subtitle —— Dart 就是这么写的
        logRows += settingsRow(
            id = "diagnostics.appLogs",
            component = MiuixRowComponent.ARROW,
            title = s.aboutAppLogsTitle,
            details = s.aboutAppLogsSubtitle,
            action = SettingsAction.NAVIGATE,
            actionTarget = ROUTE_APP_LOGS,
        )

        // :61-66 `HyperosSwitchTile`
        logRows += settingsRow(
            id = "diagnostics.recordDiagnostics",
            component = MiuixRowComponent.SWITCH,
            title = s.aboutRecordDiagnosticsTitle,
            subtitle = s.aboutRecordDiagnosticsSubtitle,
            switchValue = data.recordingEnabled,
            action = SettingsAction.WRITE_SETTING,
        )

        nodes += SettingsGap("diagnostics.gap.logs")
        nodes += SettingsLabel("diagnostics.label.logs", s.problemReportLogsGroup.key, s.problemReportLogsGroup.text)
        nodes += SettingsGroup("diagnostics.group.logs", logRows)

        // ：67-88 两行同受 `showMemoryStats` 门控；null（Future 未完成）按 false 处理
        if (data.showMemoryStats == true) {
            val perfRows = mutableListOf<SettingsNode>()
            perfRows += settingsRow(
                id = "diagnostics.memoryStats",
                component = MiuixRowComponent.ARROW,
                title = s.memoryStatsEntryTitle,
                action = SettingsAction.NAVIGATE,
                actionTarget = ROUTE_MEMORY_STATS,
            )
            perfRows += settingsRow(
                id = "diagnostics.performanceSnapshot",
                component = MiuixRowComponent.ARROW,
                title = s.performanceSnapshotEntryTitle,
                subtitle = s.performanceSnapshotEntrySubtitle,
                // :100-115 打一条快照并弹 toast，不换页
                action = SettingsAction.RUN_NOW,
            )
            nodes += SettingsGap("diagnostics.gap.performance")
            nodes += SettingsLabel("diagnostics.label.performance", s.problemReportPerformanceGroup.key, s.problemReportPerformanceGroup.text)
            nodes += SettingsGroup("diagnostics.group.performance", perfRows)
        }

        return SettingsPageSpec(
            id = ID,
            titleKey = s.diagnosticsEntryTitle.key,
            title = s.diagnosticsEntryTitle.text,
            nodes = nodes,
        )
    }
}

/**
 * 诊断页的一份输入。
 *
 * [showMemoryStats] 三态的语义与 Dart 一致：
 * - `true` = 当前是诊断构建（与内存监测同一个包名门控）；
 * - `false` = 普通构建；
 * - `null` = `FutureBuilder` 还没拿到值（`snapshot.data == true` 为 false）。
 */
data class DiagnosticsPageData(
    val showMemoryStats: Boolean? = null,
    /** `settings.liveEnableLocalDiagnostics`，默认 false（`timetable_settings.dart:851`）。 */
    val recordingEnabled: Boolean = false,
    val reportRecordingActive: Boolean = false,
    val reportActionsReady: Boolean = true,
    val hasExitHistory: Boolean = false,
)
