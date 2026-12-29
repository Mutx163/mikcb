package com.mutx163.qingyu

/// Centralized Chinese log messages for native diagnostic logging.
/// Categories remain English snake_case for level inference and grep.
object DiagnosticLogMessages {
    const val LIVE_DIAGNOSTICS_ENABLED = "应用日志记录已开启"
    const val EXPORT_BEFORE_EVENTS = "导出时尚无显式诊断事件，已写入引导记录"
    const val DIAGNOSTICS_CLEARED = "应用日志已清空"

    const val LIVE_UPDATE_SNAPSHOT_SETTINGS = "已同步超级岛设置值"
    const val LIVE_UPDATE_SNAPSHOT_SYNCED = "超级岛课表快照已同步"
    const val LIVE_UPDATE_SNAPSHOT_CLEARED = "超级岛课表快照已清空"
    const val LIVE_UPDATE_ALARM_TRIGGERED = "闹钟触发超级岛重调度"
    const val LIVE_UPDATE_SCHEDULER_RESUME = "超级岛停止后调度器已恢复"
    const val LIVE_UPDATE_RESCHEDULE_HOLIDAY = "因节假日覆盖跳过超级岛重调度"
    const val LIVE_UPDATE_RESCHEDULE_ACTIVE = "重调度发现活跃课程并立即启动"
    const val LIVE_UPDATE_RESCHEDULE_SCHEDULED = "已调度下一次超级岛触发"

    fun liveUpdateWeek(snapshotWeek: Int, adoptedWeek: Int, semesterWeekCount: Int, semesterStartMillis: Long?): String {
        val source = if (semesterStartMillis == null) "snapshot" else "semester_start"
        return "调度周次 snapshotWeek=$snapshotWeek adoptedWeek=$adoptedWeek " +
            "weekSource=$source semesterWeekCount=$semesterWeekCount semesterStartMillis=$semesterStartMillis"
    }

    const val LIVE_UPDATE_SEMESTER_START_MISSING = "未设置学期开始日期，后台闹钟不会触发超级岛"
    const val LIVE_UPDATE_STOPPED_NO_ACTIVE_SELECTION = "当前无应显示课程，已停止超级岛服务"
    const val LIVE_UPDATE_SNAPSHOT_PARSE_FAILED = "解析超级岛课表快照失败"
    const val LIVE_UPDATE_SNAPSHOT_INVALIDATED = "应用版本变更后已作废过期快照"
    const val LIVE_UPDATE_SNAPSHOT_SALVAGED = "应用版本变更后快照解析通过，已保留"
    const val LIVE_UPDATE_PAYLOAD_SELECTED = "调度器已为原生服务选定超级岛负载"
    const val LIVE_UPDATE_SCHEDULER_START_FAILED = "调度器启动超级岛服务失败"
    const val LIVE_UPDATE_FGS_RETRY_SCHEDULED = "前台服务启动被拒，已排退避重试"
    const val LIVE_UPDATE_FGS_START_GAVE_UP = "前台服务重试耗尽，已降级为普通通知"

    const val LIVE_UPDATE_START_REQUESTED = "Flutter 请求启动超级岛"
    const val LIVE_UPDATE_START_FAILED_CHANNEL = "通过 Flutter 方法通道启动超级岛服务失败"
    const val LIVE_UPDATE_START_ACK_TIMEOUT = "等待超级岛通知交出的回执超时，已按原路径返回"
    const val LIVE_UPDATE_STOP_REQUESTED = "Flutter 请求停止超级岛"
    const val LIVE_UPDATE_SERVICE_MISSING_PAYLOAD = "超级岛服务重启时缺少完整负载"
    const val LIVE_UPDATE_SERVICE_STARTED = "超级岛服务已启动"
    const val LIVE_UPDATE_SERVICE_START_FAILED = "初始化超级岛服务负载或通知失败"
    const val LIVE_UPDATE_SERVICE_FGS_START_DENIED = "服务内 startForeground 调用被系统拒绝"
    const val LIVE_UPDATE_TASK_REMOVED = "超级岛服务活跃时任务被移除"
    const val LIVE_UPDATE_TASK_REMOVED_RESUMED = "任务被移除但当前超级岛已立即恢复"
    const val LIVE_UPDATE_ISLAND_BACKGROUND_REFRESH = "应用转后台，已补发超级岛通知以立即浮出"
    const val LIVE_UPDATE_BEFORE_CLASS_QUICK_ACTION = "课前快捷操作已触发"
    const val LIVE_UPDATE_BEFORE_CLASS_QUICK_ACTION_RESTORED = "课前快捷操作已恢复系统铃声/勿扰"
    const val LIVE_UPDATE_STATUS_BAR_DISMISSED = "用户关闭了课中状态栏通知"
    const val LIVE_UPDATE_NOT_PROMOTED = "超级岛通知已构建但未提升"
    const val LIVE_UPDATE_PROMOTED_NOT_SHOWN = "超级岛未能按预期提升显示"
    const val LIVE_UPDATE_SERVICE_STOPPED = "超级岛服务已停止并移除通知"

    const val KEEP_ALIVE_ACCESSIBILITY_CONNECTED = "无障碍保活服务已连接"

    // Android Log.* (adb logcat)
    const val LOG_PERSIST_DIAGNOSTIC_EVENT_FAILED = "持久化本地诊断事件失败"
    const val LOG_PERSIST_DIAGNOSTIC_LOG_FAILED = "持久化本地诊断日志失败"
    const val LOG_PARSE_SNAPSHOT_FAILED = "解析课表快照失败"
    const val LOG_RESOLVE_APP_VERSION_FAILED = "解析应用版本标识失败"
    const val LOG_START_LIVE_UPDATE_SERVICE_FAILED = "启动超级岛服务失败"
    const val LOG_ISLAND_BACKGROUND_REFRESH_FAILED = "转后台补发超级岛通知失败"
    const val LOG_WIDGET_REFRESH_WORKER_FAILED = "桌面小组件刷新 Worker 失败"
    const val LOG_KEEP_ALIVE_REFRESH_WIDGET_FAILED = "连接时刷新小组件失败"
    const val LOG_INSPECT_ACCESSIBILITY_SERVICES_FAILED = "检查已启用无障碍服务失败"
    const val LOG_READ_ACCESSIBILITY_SWITCH_FAILED = "读取无障碍总开关失败"
    const val LOG_LAN_FOREGROUND_START_DENIED = "局域网编辑前台服务启动被拒绝"
    const val LOG_LAN_FOREGROUND_START_FAILED = "局域网编辑前台服务启动失败"
    const val LOG_RESOLVE_IMPORT_DISPLAY_NAME_FAILED = "解析导入显示名失败"
    const val LOG_READ_IMPORT_BYTES_FAILED = "读取导入 URI 字节失败"
    const val LOG_EXTERNAL_IMPORT_TOO_LARGE = "外部导入文件超过体积上限"
    const val LOG_CACHE_EXTERNAL_IMPORT_FAILED = "缓存外部导入文件失败"
    const val LOG_LOAD_EXTERNAL_IMPORT_FAILED = "后台加载外部导入内容失败"
    const val LOG_OPEN_NOTIFICATION_SETTINGS_FAILED = "打开通知设置失败"
    const val LOG_OPEN_DND_POLICY_SETTINGS_FAILED = "打开勿扰访问权限设置失败"
    const val LOG_OPEN_APP_DETAILS_FAILED = "打开应用详情设置失败"
    const val LOG_INSPECT_PROMOTED_PERMISSION_FAILED = "检查提升通知权限失败"
    const val LOG_UPDATE_RECENTS_VISIBILITY_FAILED = "更新最近任务可见性失败"
    const val LOG_ENABLE_SILENT_MODE_DIRECT_FAILED = "直接启用静音模式失败"
    const val LOG_ENABLE_SILENT_MODE_FAILED = "启用静音模式失败"
    const val LOG_ENABLE_DND_DIRECT_FAILED = "直接启用勿扰模式失败"
    const val LOG_ENABLE_DND_FAILED = "启用勿扰模式失败"
    const val LOG_RESTORE_SILENT_MODE_FAILED = "恢复课前静音前铃声模式失败"
    const val LOG_RESTORE_DND_FAILED = "恢复课前免打扰前状态失败"
    const val LOG_OPEN_SETTINGS_INTENT_FAILED = "打开设置 Intent 失败"
    const val LOG_OPEN_FALLBACK_SETTINGS_FAILED = "打开备用设置失败"
    const val LOG_BUILD_MIUI_FOCUS_PARAM_FAILED = "构建 miui.focus.param 失败"
    const val LOG_BUILD_ROUNDED_LAUNCHER_ICON_FAILED = "构建圆角启动图标失败"
    const val LOG_FGS_START_BLOCKED = "前台服务启动被阻止，回退为仅调度"
    const val LOG_LIVE_UPDATE_REFRESH_WORKER_FAILED = "超级岛刷新 Worker 失败"
    const val LOG_POST_FALLBACK_NOTIFICATION_FAILED = "发送降级普通通知失败"

    // 应用内更新（检查 / 下载 / 验签 / 安装）：只进 logcat 与本地诊断日志，不上屏。
    // 2026-10-29 质量审核从 `composeP1/pages/about/AboutUpdateHost.kt` 搬来——渲染层源集的
    // 中文字面量受 i18n 棘轮计数约束，而这类内部日志本就该集中在当前文件（同 `MainActivity`
    // 引用 `LOG_RESOLVE_IMPORT_DISPLAY_NAME_FAILED` 的惯例）。
    const val LOG_UPDATE_CHECK_FAILED = "检查更新失败：GitHub releases 响应不可用或无法解析"
    const val LOG_UPDATE_DOWNLOAD_ENQUEUE_FAILED = "下载入队失败：系统下载器不可用"
    const val LOG_UPDATE_DOWNLOAD_FAILED = "下载失败：系统下载器报失败状态"
    const val LOG_UPDATE_HASH_MISMATCH = "下载完成但 SHA-256 不一致，已删除安装包并拒绝安装"
    const val LOG_UPDATE_SHA_UNVERIFIED = "下载完成但无法计算 SHA-256，已删除安装包并拒绝安装"
    const val LOG_UPDATE_INSTALLER_FAILED = "安装器未能拉起"
    const val LOG_UPDATE_URL_UNTRUSTED = "更新下载地址不在信任根内，已拒绝应用内下载"

    // 金标联盟公平运行内存
    const val FAIR_MEMORY_EVENT_RECEIVED = "收到公平运行内存广播"
    const val FAIR_MEMORY_HANDLE_FAILED = "处理公平运行内存广播失败"
    const val FAIR_MEMORY_BUSINESS_FAILED = "公平运行内存业务处理失败"
}
