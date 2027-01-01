package com.mutx163.qingyu.pages.transfer

import com.mutx163.qingyu.infra.ReportActionTrail as Trail

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.app.AppGlobalSettingsStore
import com.mutx163.qingyu.app.TimetableHostLogic
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.pages.ShellExternalEntryHub
import com.mutx163.qingyu.pages.import.warehouse.ShellOutboundSlot
import com.mutx163.qingyu.pages.shell.ShellExternalEntry
import com.mutx163.qingyu.platform.AndroidTransferDocumentAdapter
import com.mutx163.qingyu.platform.AndroidTransferShareAdapter
import com.mutx163.qingyu.share.TransferApplyMode
import com.mutx163.qingyu.share.TransferChannel
import com.mutx163.qingyu.share.TransferEnvelope
import com.mutx163.qingyu.share.TransferScope
import com.mutx163.qingyu.share.TransferShareContract
import com.mutx163.qingyu.share.carriesSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.util.UUID

/**
 * 「数据备份与迁移」页的**宿主**：把页面回调接到真实能力上。
 *
 * | 回调 | 落点 |
 * |---|---|
 * | 导出三条 | `DataTransferPackageLogic.build` 拼包 → `AndroidTransferShareAdapter.share`（写缓存 → FileProvider → 系统分享面板） |
 * | 选择文件并导入 | SAF 选文件 → `AndroidTransferDocumentAdapter.readText`（20MB 限长）→ 校验/解析 → 预览弹窗 → 落盘 |
 * | 二维码发送 | 拼**真**传输包 → 资源上限预检 → 交壳跳发送页（载荷经 [TransferShellBridge] 暂存） |
 * | 扫码接收 | 扫码页把收齐的字节写进 [TransferShellBridge]，回本页后走**同一条**导入链路 |
 * | 撤销 | 落盘前抓仓储现场 → 提示里的「撤销」整份写回 |
 *
 * ## 为什么写在 Compose 层（而不是模型层）
 *
 * 它要 `Context`（分享 / 选文件 / 提示）与 `rememberLauncherForActivityResult`，进不了 JVM 单测。
 * 所以**所有判断都下沉**到模型层（`DataTransferPackageLogic` / `DataTransferImportLogic` /
 * `DataTransferApplyLogic` / `TransferServiceMessages`），这里只做「调用顺序 + 线程 + 提示」。
 *
 * ## 线程约定（与 `WeatherSettingsHost` 一致）
 *
 * 打包 / 写盘 / 读文件 / 落盘一律 `Dispatchers.IO`；导航、弹层、提示回主线程。
 */
@Composable
fun DataTransferHost(
    repository: TimetableRepository,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    onRequestQrSend: () -> Unit,
    onRequestQrScan: () -> Unit,
    pickFileOnEntry: Boolean = false,
    onRestoreResult: ((BackupRestoreResult) -> Unit)? = null,
) {
    val context = LocalContext.current
    val appSnackbar = LocalAppSnackbar.current
    val coroutineScope = rememberCoroutineScope()
    val dark = isSystemInDarkTheme()

    // 仓储现场：概览行与预览用的 diff 基线都读它，跟随 observe 变化。
    var snapshot by remember(repository) { mutableStateOf(repository.snapshot) }
    DisposableEffect(repository) {
        val subscription = repository.observe { snapshot = it }
        onDispose { subscription.close() }
    }

    var isExporting by remember { mutableStateOf(false) }
    var isImporting by remember { mutableStateOf(false) }

    var previewContent by remember { mutableStateOf<TransferPreviewContent?>(null) }
    var pendingImport by remember { mutableStateOf<PendingImport?>(null) }
    var undoToken by remember { mutableStateOf<TransferUndoToken?>(null) }

    fun showToast(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        appSnackbar.show(message, actionLabel = actionLabel, onAction = onAction)
    }

    val shareAdapter = remember(context) { AndroidTransferShareAdapter(context) }
    val documentAdapter = remember(context) { AndroidTransferDocumentAdapter(context) }

    /** 打包失败 / 分享失败 → 提示（Dart `_showTransferSendError`）。 */
    fun showSendFailure(code: String) {
        // Dart 的设备侧文案来自 `localizeServiceError`，未登记码兜底成「发生未知错误」；
        // 这里用同一条兜底口径，不另造句子。
        showToast(
            TransferStrings.sendFailedWithError.filled(
                "error",
                TransferServiceMessages.localize("transfer_send_${code.lowercase()}"),
            ),
        )
    }

    /** 导入一份包文本（文件 / 二维码 / 外部打开三条入口共用）。 */
    fun openImportPreview(
        text: String,
        channel: TransferChannel,
        entry: ImportEntry = ImportEntry.QR,
    ) {
        val report = onRestoreResult.takeIf { entry == ImportEntry.FILE_PICK }
        // 2026-11-03：旧格式（无信封的单课表备份 / backupType=full 的全量备份）走
        // 兼容解析；信封坏了一律整份拒收，不回退（Dart `parseCompatible`）。
        when (val parsed = DataTransferLegacyBackupLogic.parseCompatible(text, channel)) {
            is TransferImportParseResult.Invalid -> {
                showToast(TransferServiceMessages.localize(parsed.code))
                report?.invoke(BackupRestoreResult.Failed)
            }

            is TransferImportParseResult.Valid -> {
                if (report != null && !parsed.info.scope.carriesSettings) {
                    showToast(TransferStrings.importFailedInvalidFile.text)
                    report(BackupRestoreResult.Failed)
                    return
                }
                // 差异基线 = **仓储真内容**（活动档案的课程/作业/考试/日程/设置/当前周），
                // 不是「按 CURRENT_TIMETABLE 现打一份包再比文本」：后者对全量包会把档案内
                // 实体全判新增、本机顶层实体全判删除（见 DataTransferDiffLogic 类注释）。
                val diffCurrent = TransferDiffCurrent.ofSnapshot(
                    snapshot = snapshot,
                    tasks = repository.tasks,
                    exams = repository.exams,
                )
                // 正文的「合并」段必须和**按钮**同口径（2026-11-06 返工）：
                // - 全量包不支持合并（见 DataTransferApplyLogic.rejectionCode）；
                // - 「外部打开备份」这条入口发布版只有 取消/覆盖/导入为新，**没有合并**，
                //   正文也就不许出现 `merge:` 段（发布版那条弹框正文只有一句 selectImportModeMessage）。
                // 旧实现只看全量包、不看 entry，于是外部打开会出现「按钮没合并、正文却有合并」。
                val canMerge = entry != ImportEntry.EXTERNAL_OPEN &&
                    !DataTransferApplyLogic.isFullBackupPlan(parsed.plan)
                val overwrite = DataTransferDiffLogic
                    .compare(diffCurrent, parsed.plan, parsed.info.scope, TransferApplyMode.OVERWRITE)
                    .toSummaries()
                // 合并那一份**单独算**（Dart `data_transfer_screen.dart:599-605` 两次 preview）：
                // 合并不报删除、覆盖只在非合并语义的 scope 上报删除，不是「把删除清零」。
                val merge = if (canMerge) {
                    DataTransferDiffLogic
                        .compare(diffCurrent, parsed.plan, parsed.info.scope, TransferApplyMode.MERGE)
                        .toSummaries()
                } else {
                    null
                }
                pendingImport = PendingImport(info = parsed.info, plan = parsed.plan, entry = entry)
                previewContent = TransferPreviewContent(
                    title = TransferStrings.selectImportModeTitle.text,
                    message = if (entry == ImportEntry.EXTERNAL_OPEN) {
                        // 发布版「外部打开备份」那条弹框（`_runBackupImportFlow`）正文**只有一句**
                        // `selectImportModeMessage`；channel/scope/transferId/差异摘要都是
                        // 文件选择那套预览弹框（`transfer_preview_dialog.dart`）的正文，这里不带
                        //（2026-11-06 三轮返工：正文与按钮同口径）。
                        TransferStrings.selectImportModeMessage.text
                    } else {
                        DataTransferImportLogic.previewMessage(
                            channel = channel,
                            scope = parsed.info.scope,
                            packageId = parsed.info.packageId,
                            overwrite = overwrite,
                            merge = merge,
                        )
                    },
                )
            }
        }
    }

    fun runExport(scope: TransferScope) {
        if (isExporting) {
            Trail.action("backup_export", phase = "result", result = "already_running")
            return
        }
        Trail.action("backup_export", phase = "start", result = "observed")
        isExporting = true
        coroutineScope.launch {
            val failure = withContext(Dispatchers.IO) {
                when (
                    val built = DataTransferPackageLogic.build(
                        snapshot = snapshot,
                        request = exportRequest(scope),
                        // 盘上完整 settings（含 Dart 侧 250+ 键）：不传就只剩 core 6 键。
                        settingsJson = repository.readRawSettings(),
                        // 全量包的每份档案也要带自己的完整内嵌设置。
                        profileSettingsById = repository.embeddedSettingsById(),
                    )
                ) {
                    is TransferPackageResult.Failure -> built.code
                    is TransferPackageResult.Success -> when (
                        val outcome = shareAdapter.share(
                            fileName = built.fileName,
                            content = built.json,
                            shareText = built.shareText,
                            shareSubject = built.shareSubject,
                        )
                    ) {
                        is AndroidTransferShareAdapter.Outcome.Launched -> null
                        is AndroidTransferShareAdapter.Outcome.Failed -> outcome.failure.name
                    }
                }
            }
            isExporting = false
            Trail.action("backup_export", phase = "result", result = if (failure == null) "chooser_launched" else "failed")
            failure?.let(::showSendFailure)
        }
    }

    /** 二维码发送：拼真包 → 资源上限预检 → 交壳跳发送页。 */
    fun runQrSend(scope: TransferScope, selectedCourseIds: Set<String>, title: String) {
        if (isExporting) {
            Trail.action("backup_export", phase = "result", result = "already_running")
            return
        }
        Trail.action("backup_export", phase = "start", result = "observed")
        isExporting = true
        coroutineScope.launch {
            // 预检（压缩 + 分帧容量）是重活：放 IO，回到主线程再决定导航还是提示。
            val result = withContext(Dispatchers.IO) {
                prepareQrPayload(repository, snapshot, scope, selectedCourseIds, title)
            }
            isExporting = false
            when (result) {
                is QrPayloadResult.Failure -> showSendFailure(result.code)
                is QrPayloadResult.OverLimit -> showToast(TransferStrings.qrTransferResourceLimit.text)
                is QrPayloadResult.Ready -> {
                    // 2026-11-10 第二波：字节与发送范围标题一起写进**进程级**桥的发送槽。
                    // 原先桥是每路由一份，发送页拿到的是另一份空槽 ⇒ session 恒 null、出不了码。
                    TransferShellBridge.publishOutbound(result.bytes, result.title)
                    onRequestQrSend()
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        // Dart：用户取消选文件 → 无提示，直接返回（`data_transfer_screen.dart:391-393`）。
        Trail.action("backup_picker", phase = "result", result = if (uri == null) "cancelled" else "selected")
        if (uri == null) {
            onRestoreResult?.invoke(BackupRestoreResult.Cancelled)
            return@rememberLauncherForActivityResult
        }
        isImporting = true
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) { documentAdapter.readText(uri) }
            isImporting = false
            val message = when (result) {
                is AndroidTransferDocumentAdapter.ReadResult.TooLarge ->
                    TransferStrings.importFileTooLarge.filled("size", "20 MB")

                is AndroidTransferDocumentAdapter.ReadResult.ReadFailed,
                is AndroidTransferDocumentAdapter.ReadResult.EmptyContent -> TransferStrings.importFileReadFailed.text

                is AndroidTransferDocumentAdapter.ReadResult.InvalidEncoding -> TransferStrings.importFailedInvalidFile.text

                is AndroidTransferDocumentAdapter.ReadResult.Success -> {
                    Trail.action("backup_read", phase = "result", result = "read")
                    openImportPreview(result.text, TransferChannel.FILE, ImportEntry.FILE_PICK)
                    return@launch
                }
            }
            Trail.action("backup_read", phase = "result", result = "failed")
            showToast(message)
            onRestoreResult?.invoke(BackupRestoreResult.Failed)
        }
    }

    // 扫码页收齐字节后回填到这里：与文件导入走同一条链路。
    //
    // 不能把 LaunchedEffect 的 key 设成 `TransferShellBridge.inboundBytes`：本协程内部要把该字段清空，
    // key 一变就会把**正在解码的协程本身**取消（重组在下一次 VSync 生效；大备份的
    // UTF-8 解码一旦超过这一帧，后面的预览就永远弹不出来，页面卡在 isImporting=true）。
    // 用 snapshotFlow 消费：协程只随页面销毁而停；清空只会发一个 null 被 filterNotNull 忽略。
    LaunchedEffect(Unit) {
        snapshotFlow { TransferShellBridge.inboundBytes }
            .filterNotNull()
            .collect { bytes ->
                TransferShellBridge.inboundBytes = null
                isImporting = true
                // 严格 UTF-8：畸形字节不落成 U+FFFD 文本，直接走下面的「导入失败」分支。
                val text = withContext(Dispatchers.IO) {
                    DataTransferInboundDecoding.decodeTransferText(bytes)
                }
                isImporting = false
                if (text == null) {
                    // Dart：UTF-8 解码失败统一落到「导入失败，请确认文件有效」（`:551-563`）。
                    showToast(TransferStrings.importFailedInvalidFile.text)
                } else {
                    openImportPreview(text, TransferChannel.QR)
                }
            }
    }

    // 外部打开 .mikcb / .json 备份（R1 补口 2026-11-02 的最后一步）：透明跳板把 payload
    // 备进 `ShellExternalEntryHub`、壳把页面推到本页后，这里把备份文本接进与「选择文件
    // 导入」同一条预览链路——外部打开的本来就是一份文件，通道按 FILE 口径。kind 不符时
    // （ics / spreadsheet / 超限各有自己的落点页）`consumeImport` 不消费，各页面互不抢。
    LaunchedEffect(ShellExternalEntryHub.pendingImport) {
        val payload = ShellExternalEntryHub.consumeImport("backup") ?: return@LaunchedEffect
        if (payload is ShellExternalEntry.ImportPayload.Backup) {
            // 外部打开备份 = 发布版唯一会出现「导入为新课表」那条动作的入口
            // （工作区 `lib/main.dart:1669` / 发布版 v2.1.4.1 `:1569`；弹框本体
            // 工作区 `:1490-1522` / 发布版 `:1401-1422`）。文件选择 / 二维码 / 局域网保持三条。
            openImportPreview(payload.text, TransferChannel.FILE, ImportEntry.EXTERNAL_OPEN)
        }
    }

    var pickerOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(pickFileOnEntry) {
        if (pickFileOnEntry && !pickerOpened) {
            pickerOpened = true
            importLauncher.launch(TransferShareContract.OPEN_MIME_TYPES.toTypedArray())
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        DataTransferPage(
            viewState = buildViewState(snapshot, isExporting, isImporting),
            onBack = onBack,
            onExportCurrent = { runExport(TransferScope.CURRENT_TIMETABLE) },
            onExportAllData = { runExport(TransferScope.ALL_DATA) },
            onExportTimeTemplate = { runExport(TransferScope.TIME_TEMPLATE) },
            onOpenIcsExport = { onOpenPage("g3.icsExport") },
            onChooseFileAndImport = {
                if (!isImporting) {
                    importLauncher.launch(TransferShareContract.OPEN_MIME_TYPES.toTypedArray())
                }
            },
            onQrSend = { scope, courseIds ->
                runQrSend(scope, courseIds, TransferStrings.qrTransferSendCurrent.text)
            },
            onQrSendAll = {
                runQrSend(TransferScope.ALL_DATA, emptySet(), TransferStrings.qrTransferSendAll.text)
            },
            onQrScan = { if (!isImporting) onRequestQrScan() },
        )

        // 预览弹窗（Dart `showTransferPreviewDialog`）：选完动作才落盘。
        TransferPreviewDialog(
            content = previewContent,
            // 合并的两条限制：
            // 1. 全量包不支持合并（见 DataTransferApplyLogic.rejectionCode），不摆点了必然失败的按钮；
            // 2. 「外部打开备份」这条入口发布版只有**三**个动作（取消/覆盖/导入为新，
            //    `_runBackupImportFlow` 的弹框没有「合并」）——「合并」属于文件选择那套弹框。
            canMerge = pendingImport?.let {
                it.entry != ImportEntry.EXTERNAL_OPEN && !DataTransferApplyLogic.isFullBackupPlan(it.plan)
            } ?: true,
            // 「导入为新课表」只在「外部打开备份文件」这条入口出现——发布版里有它的
            // 三动作弹框只挂在 `_runBackupImportFlow`（`main.dart:1490-1522`（工作区；发布版 `:1401-1422`）），而
            // 文件选择 / 二维码 / 局域网用的预览弹框本来就没有这条。全量备份不显示
            // （Dart 会挑一条拒；我们沿用「死按钮先隐藏」的同一总口径）。
            canImportAsNew = pendingImport?.let {
                it.entry == ImportEntry.EXTERNAL_OPEN && !DataTransferApplyLogic.isFullBackupPlan(it.plan)
            } ?: false,
            onChoose = { action ->
                val pending = pendingImport
                val mode = action?.mode
                previewContent = null
                pendingImport = null
                val report = onRestoreResult.takeIf { pending?.entry == ImportEntry.FILE_PICK }
                if (action == null || (!action.importAsNew && mode == null)) {
                    report?.invoke(BackupRestoreResult.Cancelled)
                    return@TransferPreviewDialog
                }
                if (pending != null) {
                    val rejection = if (action.importAsNew) {
                        DataTransferApplyLogic.importAsNewRejectionCode(pending.plan)
                    } else {
                        // 上面的守卫保证非 as-new 时 mode 非空。
                        DataTransferApplyLogic.rejectionCode(pending.plan, mode!!)
                    }
                    if (rejection != null) {
                        Trail.action("backup_apply", phase = "result", result = "rejected")
                        showToast(TransferServiceMessages.localize(rejection))
                        report?.invoke(BackupRestoreResult.Failed)
                    } else {
                        isImporting = true
                        coroutineScope.launch {
                            val outcome = withContext(Dispatchers.IO) {
                                if (action.importAsNew) {
                                    applyImportAsNew(repository, pending)
                                } else {
                                    applyImport(repository, pending, mode!!)
                                }
                            }
                            isImporting = false
                            Trail.action("backup_apply", phase = "result", result = if (outcome is ApplyOutcome.Applied) "applied" else "failed")
                            when (outcome) {
                                is ApplyOutcome.Failed -> {
                                    showToast(TransferServiceMessages.localize(outcome.code))
                                    report?.invoke(BackupRestoreResult.Failed)
                                }

                                is ApplyOutcome.Applied -> {
                                    val notice = if (action.importAsNew) {
                                        // 发布版 as-new 的成功句是「已创建新的课表」+「坏条目已跳过」，
                                        // 不算「超出作息范围」那一段（`main.dart:1584-1593`（工作区））。
                                        DataTransferLogic.createdNotice(droppedCount = pending.info.droppedTotal)
                                    } else {
                                        val after = repository.snapshot
                                        val sectionCount = sectionCountOf(after)
                                        DataTransferLogic.restoredNotice(
                                            beyondSchemeCount = DataTransferApplyLogic.coursesBeyondScheme(
                                                courses = after.courses,
                                                sectionCount = sectionCount,
                                            ),
                                            sectionCount = sectionCount,
                                            // 旧格式文件逐条跳过的坏条目数（Dart
                                            // `lastImportDroppedCounts`）；当前信封恒 0。
                                            droppedCount = pending.info.droppedTotal,
                                        )
                                    }
                                    if (report != null) {
                                        showToast(notice.message)
                                        report(BackupRestoreResult.Success)
                                        return@launch
                                    }
                                    undoToken = outcome.token
                                    if (outcome.token == null) {
                                        showToast(notice.message)
                                    } else {
                                        showToast(
                                            message = notice.message,
                                            actionLabel = TransferStrings.themeUndo.text,
                                            onAction = {
                                                val token = undoToken
                                                if (token != null) {
                                                    undoToken = null
                                                    coroutineScope.launch {
                                                        val ok = withContext(Dispatchers.IO) {
                                                            undoImport(repository, token)
                                                        }
                                                        showToast(
                                                            if (ok) {
                                                                TransferStrings.dataTransferUndoSuccess.text
                                                            } else {
                                                                TransferStrings.dataTransferUndoFailed.text
                                                            },
                                                        )
                                                    }
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
        )

    }
}

/** 二维码载荷预检结果。 */
private sealed interface QrPayloadResult {
    data class Ready(val bytes: ByteArray, val title: String) : QrPayloadResult
    data object OverLimit : QrPayloadResult
    data class Failure(val code: String) : QrPayloadResult
}

private fun exportRequest(scope: TransferScope): TransferPackageRequest =
    TransferPackageRequest(
        scope = scope,
        channel = TransferChannel.FILE,
        packageId = TransferEnvelope.newPackageId(),
        now = LocalDateTime.now(),
    )

private fun prepareQrPayload(
    repository: TimetableRepository,
    snapshot: TimetableSnapshot,
    scope: TransferScope,
    selectedCourseIds: Set<String>,
    title: String,
): QrPayloadResult = when (
    val built = DataTransferPackageLogic.build(
        snapshot = snapshot,
        request = TransferPackageRequest(
            scope = scope,
            channel = TransferChannel.QR,
            packageId = TransferEnvelope.newPackageId(),
            now = LocalDateTime.now(),
            selectedCourseIds = selectedCourseIds,
        ),
        settingsJson = repository.readRawSettings(),
        profileSettingsById = repository.embeddedSettingsById(),
    )
) {
    is TransferPackageResult.Failure -> QrPayloadResult.Failure(built.code)
    is TransferPackageResult.Success -> {
        val bytes = built.json.toByteArray(Charsets.UTF_8)
        // Dart `QrTransferEncoder.preflight`：超资源上限直接提示、不打开送页。
        val session = QrTransferSendSession.prepare(bytes)
        if (session.overResourceLimit) QrPayloadResult.OverLimit else QrPayloadResult.Ready(bytes, title)
    }
}

/** 当前作息的有效节数（`TimetableSettings` 没有 `sectionCount`，取活动模板，再回落设置里的节次表）。 */
private fun sectionCountOf(snapshot: TimetableSnapshot): Int {
    val scheme = TimetableHostLogic.resolveActiveTimeScheme(
        schemes = snapshot.timeSchemes,
        activeTimeSchemeId = snapshot.activeTimeSchemeId,
    )
    return scheme?.sections?.size ?: snapshot.settings.sections.size
}

/** 页面视图状态（概览 / 两个忙碌位 / 选课弹层的科目组）。 */
private fun buildViewState(
    snapshot: TimetableSnapshot,
    isExporting: Boolean,
    isImporting: Boolean,
): DataTransferViewState {
    val activeProfile = snapshot.profiles.firstOrNull { it.id == snapshot.activeProfileId }
        ?: snapshot.profiles.firstOrNull()
    return DataTransferViewState(
        overview = TransferOverviewInput(
            courseCount = snapshot.courses.size,
            activeProfileName = activeProfile?.name,
            profileCount = snapshot.profiles.size,
            // 旧版壳把这里写死成 1：页面上「时间模板：1 套」与实际无关，导出按钮也因此永远可点。
            timeSchemeCount = snapshot.timeSchemes.size,
            currentWeek = snapshot.currentWeek,
            semesterStartDate = snapshot.settings.semesterStartDate?.toLocalDate(),
        ),
        timeSchemeCount = snapshot.timeSchemes.size,
        isExporting = isExporting,
        isImporting = isImporting,
        activeProfileName = activeProfile?.name,
        courseGroups = DataTransferLogic.courseGroups(snapshot.courses),
    )
}

/**
 * 跨路由暂存：**进程级单例**（2026-11-10 第二波修桥）。
 *
 * ## 为什么必须是 object
 *
 * 原先它是 `ShellPageContent` 里的 `remember { TransferShellBridge() }`，而 `ShellPageContent`
 * 由 `entry<ShellRoute.Page>` 每个路由条目各组合一次 ⇒ 数据备份页 / 发送页 / 扫码页
 * 各拿一份**空桥**：发送页 `session` 恒 null（出不了码）、扫码回填的字节本页读不到
 * （点「导入完整备份」没反应）。跨路由交接件照 `WarehouseImportHandoff` 改 object。
 *
 * ## 两半的存放
 *
 * - 发送包 (字节 + 标题) 存在 [ShellOutboundSlot]（纯逻辑、JVM 可直测）；
 * - 扫码回填的字节仍是 Compose 状态：本页用 `snapshotFlow` 消费它（见下方消费段，
 *   **不要**改回以它为 key 的 `LaunchedEffect`——那会把正在解码的协程自己取消）。
 */
object TransferShellBridge {
    private val outbound = ShellOutboundSlot()

    /** 待发送的传输包字节（`g3.qrSend` 读它建会话）。 */
    val outboundPayload: ByteArray? get() = outbound.current()?.payload

    /** 发送页标题（Dart 按 scope 取「二维码发送当前课表」/「二维码发送全部数据」）。 */
    val outboundTitle: String? get() = outbound.current()?.title

    /** 扫码收齐的字节（`g3.qrScan` 写它，回本页后消费）。 */
    var inboundBytes by mutableStateOf<ByteArray?>(null)

    /** 数据备份页打包完成：字节与发送范围标题一起过页（后一次覆盖前一次）。 */
    fun publishOutbound(payload: ByteArray, title: String?) {
        outbound.publish(payload, title)
    }

    /**
     * 清空发送槽（幂等）。**由发送页在页面层调用**（back / stop / 组合销毁）。
     *
     * 不要在组装 `session` 时清：`remember(payload)` 要靠它活到页面销毁；也不要在导航层
     * 顺手清——页面层是唯一知道「这次发送真的结束了」的地方。不清的后果是最后一次发送包
     * （压缩上限 16 MiB / 原始 64 MiB）跟着进程常驻。
     */
    fun clearOutbound() {
        outbound.clear()
    }
}


