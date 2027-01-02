package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.infra.DiagnosticsLogLevel

/**
 * 诊断 / 日志模块用到的 ARB 文案（`lib/l10n/app_zh.arb`，模板语言 zh）。
 *
 * **逐字抄录，不许改写**：每一条都在 [DiagnosticsStringsParityTest] 里与 ARB
 * 机械比对，键缺失或值被改写都会红。要改界面文字，先改 ARB（六份同步）+
 * 重新生成 `gen-l10n`，再同步这里。
 *
 * 命名与 ARB 键逐字一致（`appLogsExportAction` 等），便于 `grep` 双向核对。
 */
typealias ArbText = com.mutx163.qingyu.app.ArbText

object DiagnosticsStrings {

    val problemReportTokenChecking = ArbText("problemReportTokenChecking", "正在验证…")
    val problemReportFormTitle = ArbText("problemReportFormTitle", "问题标题")
    val problemReportFormActual = ArbText("problemReportFormActual", "实际发生了什么")
    val problemReportFormSteps = ArbText("problemReportFormSteps", "复现步骤")
    val problemReportFormExpected = ArbText("problemReportFormExpected", "期望行为")
    val problemReportFormNotice = ArbText("problemReportFormNotice", "确认后，任何人都能在 GitHub Issue 查看你填写的内容，并通过链接查看脱敏日志、设置和性能数据。截图需手动添加。")
    val problemReportFormSubmit = ArbText("problemReportFormSubmit", "确认提交")
    val problemReportGroupTitle = ArbText("problemReportGroupTitle", "问题报告")
    val problemReportGroupRecording = ArbText("problemReportGroupRecording", "问题出现时点小旗。")
    val problemReportGroupHint = ArbText("problemReportGroupHint", "录制会在本机保存操作、日志、设备设置和脱敏课表。导出时可选择是否附带课表。")
    val problemReportIncludeTimetable = ArbText("problemReportIncludeTimetable", "附带脱敏课表")
    val problemReportTimetableCount = ArbText("problemReportTimetableCount", "{profiles} 张课表，{courses} 条课程")
    val problemReportTimetableDetails = ArbText("problemReportTimetableDetails", "含全部课表的上课日期、节次、提醒和变更记录。已替换名称并移除教师、教室和备注。")
    val problemReportScenePartial = ArbText("problemReportScenePartial", "部分现场数据缺失，详情见报告摘要。")
    val problemReportTimetablePublic = ArbText("problemReportTimetablePublic", "提交后，任何人都能通过 GitHub 问题链接查看所附课表。")
    val problemReportStarted = ArbText("problemReportStarted", "已开始录制。左边截图，问题出现时点中间的小旗，右边结束录制。")
    val problemReportStartFailed = ArbText("problemReportStartFailed", "无法开始录制")
    val problemReportReadFailed = ArbText("problemReportReadFailed", "无法生成报告")
    val problemReportPreview = ArbText("problemReportPreview", "报告预览")
    val problemReportMark = ArbText("problemReportMark", "标记问题时刻")
    val problemReportMarkHint = ArbText("problemReportMarkHint", "录制中，点按标记问题发生的时间")
    val problemReportMarked = ArbText("problemReportMarked", "问题发生的时刻已记入报告")
    val problemReportStop = ArbText("problemReportStop", "结束录制")
    val problemReportContinueRecording = ArbText("problemReportContinueRecording", "继续录制")
    val problemReportStopAndCreateReport = ArbText("problemReportStopAndCreateReport", "结束并生成报告")
    val problemReportShotButton = ArbText("problemReportShotButton", "截图")
    val problemReportShotBlocked = ArbText("problemReportShotBlocked", "敏感页面不支持截图")
    val problemReportShotSaved = ArbText("problemReportShotSaved", "截图已加入报告")
    val problemReportShotFailed = ArbText("problemReportShotFailed", "截图失败，请重试")
    val problemReportShotLimit = ArbText("problemReportShotLimit", "已达 {count} 张截图上限")
    val problemReportExitSource = ArbText("problemReportExitSource", "系统异常退出记录已读取并脱敏。")
    val problemReportExitPromptTitle = ArbText("problemReportExitPromptTitle", "上次运行异常退出")
    val problemReportExitPromptBody = ArbText("problemReportExitPromptBody", "你已开启记录应用日志。可先查看脱敏报告，再决定是否反馈。")
    val problemReportExitPromptTime = ArbText("problemReportExitPromptTime", "发生时间：{time}")
    val problemReportExitPromptDismiss = ArbText("problemReportExitPromptDismiss", "暂不反馈")
    val problemReportExitPromptReview = ArbText("problemReportExitPromptReview", "查看并反馈")
    val problemReportExitPromptPreparing = ArbText("problemReportExitPromptPreparing", "正在生成…")
    val problemReportIssueShots = ArbText("problemReportIssueShots", "，截图 {shots} 张")
    val problemReportIssueDuration = ArbText("problemReportIssueDuration", "录制 {seconds} 秒")
    val problemReportLogTimeRange = ArbText("problemReportLogTimeRange", "日志时间范围：{from} 至 {to}")
    val problemReportGitHubBind = ArbText("problemReportGitHubBind", "绑定 GitHub 账号")
    val problemReportGitHubUnbound = ArbText("problemReportGitHubUnbound", "网页填写（不上传报告）")
    val problemReportTokenDialogTitle = ArbText("problemReportTokenDialogTitle", "绑定 GitHub 账号")
    val problemReportTokenHint = ArbText("problemReportTokenHint", "粘贴你的 GitHub Token（只需公开仓库和 Gist 权限）")
    val problemReportTokenCreate = ArbText("problemReportTokenCreate", "去 GitHub 生成 Token")
    val problemReportTokenSave = ArbText("problemReportTokenSave", "保存授权")
    val problemReportTokenCancel = ArbText("problemReportTokenCancel", "取消")
    val problemReportTokenInvalid = ArbText("problemReportTokenInvalid", "Token 无效或已过期，请重新生成")
    val problemReportTokenSaveFailed = ArbText("problemReportTokenSaveFailed", "Token 保存失败，请检查手机存储空间后重试。")
    val problemReportTokenPrivacyNote = ArbText("problemReportTokenPrivacyNote", "Token 只保存在本机，用于以你的名义上传报告和创建 Issue。")
    val problemReportSubmitting = ArbText("problemReportSubmitting", "正在上传报告并创建 Issue…")
    val problemReportSubmitDone = ArbText("problemReportSubmitDone", "Issue 已创建")
    val problemReportOpenCreated = ArbText("problemReportOpenCreated", "打开 Issue 页面")
    val problemReportSubmitFailedAuth = ArbText("problemReportSubmitFailedAuth", "GitHub 授权已失效，请重新绑定 Token")
    val problemReportSubmitFailedNet = ArbText("problemReportSubmitFailedNet", "上传失败，请检查网络后重试")
    val problemReportIssuePending = ArbText("problemReportIssuePending", "报告已上传，尚未确认 Issue 是否创建。请先在 GitHub 查看，避免重复提交。")
    val problemReportIssueAutoSummaryTitle = ArbText("problemReportIssueAutoSummaryTitle", "诊断线索")
    val problemReportIssueScreenshotsLocalNote = ArbText("problemReportIssueScreenshotsLocalNote", "截图附件未包含在自动上传中；如需提供请在下方补充或手动上传报告 ZIP。")
    val problemReportNoShotHint = ArbText("problemReportNoShotHint", "未包含截图：如反馈闪动、黑角或错位，建议补截图或录屏。")
    val problemReportSummaryLine = ArbText("problemReportSummaryLine", "时长 {seconds} 秒，截图 {shots} 张，异常 {errors} 条")
    val problemReportExitNone = ArbText("problemReportExitNone", "没有检测到可导出的系统异常退出记录。")
    val problemReportStopped = ArbText("problemReportStopped", "录制已停止，可在诊断页查看")
    val problemReportWriteFailed = ArbText("problemReportWriteFailed", "录制写入失败，请检查存储空间")
    val problemReportNone = ArbText("problemReportNone", "请先录制复现步骤")
    val problemReportSaveCancelled = ArbText("problemReportSaveCancelled", "已取消保存")
    val problemReportShareUnknown = ArbText("problemReportShareUnknown", "未确认分享，可能已取消")
    val problemReportRecorded = ArbText("problemReportRecordSource", "录制已完成，报告已脱敏。")
    val problemReportShareZip = ArbText("problemReportShareZip", "分享报告")
    val problemReportSaveZip = ArbText("problemReportSaveZip", "保存到设备")
    val problemReportSaved = ArbText("problemReportSaved", "已保存到设备")
    val problemReportExportFailed = ArbText("problemReportExportFailed", "无法导出报告 ZIP")
    val problemReportOpenIssue = ArbText("problemReportOpenIssue", "提交到 GitHub")
    val problemReportIssueHint = ArbText("problemReportIssueHint", "先填写问题，再确认提交。")
    val problemReportIssueOpenFailed = ArbText("problemReportIssueOpenFailed", "无法打开 GitHub 报告表单")
    val problemReportIssueSummary = ArbText("problemReportIssueSummary", "共 {count} 条日志，其中 {errors} 条错误。")
    val problemReportIssueLastPage = ArbText("problemReportIssueLastPage", "问题附近的页面：{page}")

    // ── 日志查看器：顶栏动作与提示 ──
    val appLogsCopyFailed = ArbText("appLogsCopyFailed", "复制日志失败，请重试")
    val appLogsExportFailed = ArbText("appLogsExportFailed", "导出日志失败，请重试")
    val appLogsExportAction = ArbText("appLogsExportAction", "导出日志")
    val appLogsClearAction = ArbText("appLogsClearAction", "清空日志")
    val appLogsCleared = ArbText("appLogsCleared", "已清空应用日志")
    val appLogsClearFailed = ArbText("appLogsClearFailed", "清空应用日志失败")

    /** 顶栏返回按钮的无障碍标签（Dart 走 `HyperosSubpage` 的默认返回语义）。 */
    val closeAction = ArbText("closeAction", "关闭")

    /** 清空确认弹层的两个按钮（`app_zh.arb:492-493`，与全站同一套文案）。 */
    val cancelAction = ArbText("cancelAction", "取消")
    val confirmAction = ArbText("confirmAction", "确认")

    // ── 日志查看器：来源与等级 ──
    val appLogsSourceApp = ArbText("appLogsSourceApp", "应用")
    val appLogsSourceNative = ArbText("appLogsSourceNative", "超级岛")
    val diagnosticsLevelLabel = ArbText("diagnosticsLevelLabel", "等级")
    val diagnosticsLevelAll = ArbText("diagnosticsLevelAll", "全部")
    val diagnosticsLevelError = ArbText("diagnosticsLevelError", "错误")
    val diagnosticsLevelWarn = ArbText("diagnosticsLevelWarn", "警告")
    val diagnosticsLevelInfo = ArbText("diagnosticsLevelInfo", "信息")
    val diagnosticsLevelDebug = ArbText("diagnosticsLevelDebug", "调试")
    val diagnosticsLevelVerbose = ArbText("diagnosticsLevelVerbose", "详细")
    val diagnosticsLevelInferred = ArbText("diagnosticsLevelInferred", "推断等级")

    // ── 日志查看器：视图与排序 ──
    val diagnosticsDisplayOptionsTitle = ArbText("diagnosticsDisplayOptionsTitle", "查看与排序")
    val diagnosticsStructuredTab = ArbText("diagnosticsStructuredTab", "结构化")
    val diagnosticsRawTab = ArbText("diagnosticsRawTab", "原文")
    val diagnosticsTimeSortAscending = ArbText("diagnosticsTimeSortAscending", "从旧到新")
    val diagnosticsTimeSortDescending = ArbText("diagnosticsTimeSortDescending", "从新到旧")

    // ── 日志查看器：状态与分页 ──
    val diagnosticsAllLogs = ArbText("diagnosticsAllLogs", "全部日志")
    val diagnosticsNetworkOnly = ArbText("diagnosticsNetworkOnly", "仅网络日志")
    val diagnosticsNetworkLevel = ArbText("diagnosticsNetworkLevel", "{level} · 仅网络")
    val diagnosticsFilterTitle = ArbText("diagnosticsFilterTitle", "筛选日志")
    val diagnosticsResetFilter = ArbText("diagnosticsResetFilter", "重置筛选")
    val diagnosticsMatchCount = ArbText("diagnosticsMatchCount", "{count} 条")
    val diagnosticsCopyAll = ArbText("diagnosticsCopyAll", "复制全部日志")
    val diagnosticsCopyFiltered = ArbText("diagnosticsCopyFiltered", "复制筛选结果")
    val diagnosticsCopiedCount = ArbText("diagnosticsCopiedCount", "已复制 {count} 条日志")
    val diagnosticsClearAll = ArbText("diagnosticsClearAll", "清空全部日志")
    val diagnosticsClearTitle = ArbText("diagnosticsClearTitle", "清空全部日志？")
    val diagnosticsClearMergedBody = ArbText("diagnosticsClearMergedBody", "将删除应用与超级岛的全部日志，不受当前筛选限制，无法撤销。")
    val diagnosticsClearBody = ArbText("diagnosticsClearBody", "将删除此来源的全部日志，不受当前筛选限制，无法撤销。")
    val diagnosticsClearConfirm = ArbText("diagnosticsClearConfirm", "清空")
    val diagnosticsRecordingOff = ArbText("diagnosticsRecordingOff", "应用日志记录已关闭")
    val diagnosticsOpenSettings = ArbText("diagnosticsOpenSettings", "前往设置")
    val diagnosticsEmptyHint = ArbText("diagnosticsEmptyHint", "操作应用后可返回查看")
    val diagnosticsRecordingOffHint = ArbText("diagnosticsRecordingOffHint", "开启后可记录复现过程")
    val diagnosticsRefreshFailed = ArbText("diagnosticsRefreshFailed", "刷新失败，当前显示已加载日志")
    val diagnosticsRetry = ArbText("diagnosticsRetry", "重试")
    val diagnosticsReturnLatest = ArbText("diagnosticsReturnLatest", "回到最新")
    val diagnosticsViewMode = ArbText("diagnosticsViewMode", "显示方式")
    val diagnosticsTimeOrder = ArbText("diagnosticsTimeOrder", "时间顺序")
    val diagnosticsExportFiltered = ArbText("diagnosticsExportFiltered", "当前筛选")
    val diagnosticsExportConfirm = ArbText("diagnosticsExportConfirm", "导出")
    val diagnosticsDone = ArbText("diagnosticsDone", "完成")
    val diagnosticsMore = ArbText("diagnosticsMore", "更多操作")

    val diagnosticsEmptyTitle = ArbText("diagnosticsEmptyTitle", "暂无日志")
    val diagnosticsNoMatchingTitle = ArbText("diagnosticsNoMatchingTitle", "当前筛选下没有日志")
    val diagnosticsLoadFailedTitle = ArbText("diagnosticsLoadFailedTitle", "日志加载失败")
    val diagnosticsLogTitleFallback = ArbText("diagnosticsLogTitleFallback", "超级岛诊断日志")
    val diagnosticsLoadEarlierLabel =
        ArbText("diagnosticsLoadEarlierLabel", "加载更早日志 剩余 {count} 条")
    val diagnosticsShowingCount = ArbText("diagnosticsShowingCount", "显示 {shown} / {total} 条日志")
    val liveTestingRefreshAction = ArbText("liveTestingRefreshAction", "刷新诊断")

    // ── 日志查看器：设备与导出信息 ──
    val diagnosticsDeviceInfoTitle = ArbText("diagnosticsDeviceInfoTitle", "设备与导出信息")
    val diagnosticsExportedAt = ArbText("diagnosticsExportedAt", "导出时间")
    val diagnosticsTime = ArbText("diagnosticsTime", "时间")
    val diagnosticsCategory = ArbText("diagnosticsCategory", "类别")
    val diagnosticsMessage = ArbText("diagnosticsMessage", "消息")
    val diagnosticsStackTrace = ArbText("diagnosticsStackTrace", "堆栈")

    // ── 三份日志入口（log_viewer_entry）──
    val aboutAppLogsTitle = ArbText("aboutAppLogsTitle", "应用日志")
    val aboutNoDiagnosticsExportYet = ArbText("aboutNoDiagnosticsExportYet", "还没有可导出的应用日志")
    val appLogsShareText = ArbText(
        "appLogsShareText",
        "这是轻屿课表导出的应用日志，包含整个软件的本地运行记录，可用于排查更新、导入、通知、页面和崩溃问题",
    )
    val appLogsShareSubject = ArbText("appLogsShareSubject", "轻屿课表 - 应用日志")
    val liveDiagnosticsViewerTitle = ArbText("liveDiagnosticsViewerTitle", "超级岛日志")
    val liveDiagnosticsUnavailable = ArbText("liveDiagnosticsUnavailable", "当前还没有可查看的超级岛日志")
    val liveDiagnosticsNothingToExport =
        ArbText("liveDiagnosticsNothingToExport", "当前没有可导出的日志文件，也没有可导出的状态快照")
    val liveDiagnosticsShareText =
        ArbText("liveDiagnosticsShareText", "轻屿课表超级岛运行日志，用于排查不显示等问题")
    val liveDiagnosticsShareSubject = ArbText("liveDiagnosticsShareSubject", "轻屿课表 - 超级岛日志")
    val warehouseImportExecutionLogTitle =
        ArbText("warehouseImportExecutionLogTitle", "课表导入执行日志")
    val warehouseImportExecutionLogShareText = ArbText(
        "warehouseImportExecutionLogShareText",
        "这是轻屿课表导出的教务导入执行日志，包含脚本注入、桥接消息、超时与导入结果等过程记录，可直接反馈给开发人员排查问题",
    )
    val warehouseImportExecutionLogShareSubject =
        ArbText("warehouseImportExecutionLogShareSubject", "轻屿课表 - 课表导入执行日志")
    /**
     * 本 key 在 `DiagnosticsStrings` 与 `WarehouseStrings` 各声明一份内联默认值；
     * 改 ARB 时必须两处同步（去重复定义待后续）。
     */
    val warehouseImportExecutionLogEmpty =
        ArbText(
            "warehouseImportExecutionLogEmpty",
            "暂无导入执行记录。请先打开教务网页并执行导入脚本，再回来查看。这里只记录本机最近一次导入过程；系统级错误仍需设备日志。",
        )

    /** 所有 ARB 文案清单，用于机械化单测逐字对拍。 */
    val allTexts: List<ArbText> by lazy {
        listOf(
            problemReportTokenChecking,
            problemReportFormTitle,
            problemReportFormActual,
            problemReportFormSteps,
            problemReportFormExpected,
            problemReportFormNotice,
            problemReportFormSubmit,
            problemReportGroupTitle,
            problemReportGroupRecording,
            problemReportGroupHint,
            problemReportIncludeTimetable,
            problemReportTimetableCount,
            problemReportTimetableDetails,
            problemReportScenePartial,
            problemReportTimetablePublic,
            problemReportStarted,
            problemReportStartFailed,
            problemReportReadFailed,
            problemReportPreview,
            problemReportMark,
            problemReportMarkHint,
            problemReportMarked,
            problemReportStop,
            problemReportContinueRecording,
            problemReportStopAndCreateReport,
            problemReportShotButton,
            problemReportShotBlocked,
            problemReportShotSaved,
            problemReportShotFailed,
            problemReportShotLimit,
            problemReportIssueShots,
            problemReportIssueDuration,
            problemReportLogTimeRange,
            problemReportGitHubBind,
            problemReportGitHubUnbound,
            problemReportTokenDialogTitle,
            problemReportTokenHint,
            problemReportTokenCreate,
            problemReportTokenSave,
            problemReportTokenCancel,
            problemReportTokenInvalid,
            problemReportTokenSaveFailed,
            problemReportTokenPrivacyNote,
            problemReportSubmitting,
            problemReportSubmitDone,
            problemReportOpenCreated,
            problemReportSubmitFailedAuth,
            problemReportSubmitFailedNet,
            problemReportIssuePending,
            problemReportIssueAutoSummaryTitle,
            problemReportIssueScreenshotsLocalNote,
            problemReportNoShotHint,
            problemReportSummaryLine,
            problemReportExitSource,
            problemReportExitPromptTitle,
            problemReportExitPromptBody,
            problemReportExitPromptTime,
            problemReportExitPromptDismiss,
            problemReportExitPromptReview,
            problemReportExitPromptPreparing,
            problemReportExitNone,
            problemReportStopped,
            problemReportWriteFailed,
            problemReportNone,
            problemReportSaveCancelled,
            problemReportShareUnknown,
            problemReportRecorded,
            problemReportShareZip,
            problemReportSaveZip,
            problemReportSaved,
            problemReportExportFailed,
            problemReportOpenIssue,
            problemReportIssueHint,
            problemReportIssueOpenFailed,
            problemReportIssueSummary,
            problemReportIssueLastPage,
            diagnosticsAllLogs,
            diagnosticsNetworkOnly,
            diagnosticsNetworkLevel,
            diagnosticsFilterTitle,
            diagnosticsResetFilter,
            diagnosticsMatchCount,
            diagnosticsCopyAll,
            diagnosticsCopyFiltered,
            diagnosticsCopiedCount,
            diagnosticsClearAll,
            diagnosticsClearTitle,
            diagnosticsClearMergedBody,
            diagnosticsClearBody,
            diagnosticsClearConfirm,
            diagnosticsRecordingOff,
            diagnosticsOpenSettings,
            diagnosticsEmptyHint,
            diagnosticsRecordingOffHint,
            diagnosticsRefreshFailed,
            diagnosticsRetry,
            diagnosticsReturnLatest,
            diagnosticsViewMode,
            diagnosticsTimeOrder,
            diagnosticsExportFiltered,
            diagnosticsExportConfirm,
            diagnosticsDone,
            diagnosticsMore,
            appLogsCopyFailed,
            appLogsExportFailed,
            appLogsExportAction,
            appLogsClearAction,
            appLogsCleared,
            appLogsClearFailed,
            closeAction,
            cancelAction,
            confirmAction,
            appLogsSourceApp,
            appLogsSourceNative,
            diagnosticsLevelLabel,
            diagnosticsLevelAll,
            diagnosticsLevelError,
            diagnosticsLevelWarn,
            diagnosticsLevelInfo,
            diagnosticsLevelDebug,
            diagnosticsLevelVerbose,
            diagnosticsLevelInferred,
            diagnosticsDisplayOptionsTitle,
            diagnosticsStructuredTab,
            diagnosticsRawTab,
            diagnosticsTimeSortAscending,
            diagnosticsTimeSortDescending,
            diagnosticsEmptyTitle,
            diagnosticsNoMatchingTitle,
            diagnosticsLoadFailedTitle,
            diagnosticsLogTitleFallback,
            diagnosticsLoadEarlierLabel,
            diagnosticsShowingCount,
            liveTestingRefreshAction,
            diagnosticsDeviceInfoTitle,
            diagnosticsExportedAt,
            diagnosticsTime,
            diagnosticsCategory,
            diagnosticsMessage,
            diagnosticsStackTrace,
            aboutAppLogsTitle,
            aboutNoDiagnosticsExportYet,
            appLogsShareText,
            appLogsShareSubject,
            liveDiagnosticsViewerTitle,
            liveDiagnosticsUnavailable,
            liveDiagnosticsNothingToExport,
            liveDiagnosticsShareText,
            liveDiagnosticsShareSubject,
            warehouseImportExecutionLogTitle,
            warehouseImportExecutionLogShareText,
            warehouseImportExecutionLogShareSubject,
            warehouseImportExecutionLogEmpty,
        )
    }

    /** 等级名（Dart `_levelLabel`）。 */
    fun levelLabel(level: DiagnosticsLogLevel): String = when (level) {
        DiagnosticsLogLevel.ALL -> diagnosticsLevelAll.text
        DiagnosticsLogLevel.ERROR -> diagnosticsLevelError.text
        DiagnosticsLogLevel.WARN -> diagnosticsLevelWarn.text
        DiagnosticsLogLevel.INFO -> diagnosticsLevelInfo.text
        DiagnosticsLogLevel.DEBUG -> diagnosticsLevelDebug.text
        DiagnosticsLogLevel.VERBOSE -> diagnosticsLevelVerbose.text
    }
}
