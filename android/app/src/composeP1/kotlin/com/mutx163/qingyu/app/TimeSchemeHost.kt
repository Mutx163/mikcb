package com.mutx163.qingyu.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.calendar.ScheduleDateRuleLogic
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.pages.schedule.ScheduleDateRuleAutoApplyHost
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeImpactSheet
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeReview
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeSavedDialog
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeScope
import com.mutx163.qingyu.core.minutesToClock
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeAction
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeDeleteCheck
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeEditorModel
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeManagementModel
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeManagementStrings
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeMenuState
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeNameSheet
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeDeleteBlockedSheet
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeDeleteSheet
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeEditorPage
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeMenuPopup
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeQuickGenerateSheet
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeServiceMessages
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeSheet
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeUsageIndex
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeUsageIndexFactory
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeUsageSheet
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeUsageView
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeSectionEdit
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeShareSheet
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeShareSheetDialog
import com.mutx163.qingyu.pages.time_scheme.tryParseClockMinutes
import com.mutx163.qingyu.pages.transfer.DataTransferPackageLogic
import com.mutx163.qingyu.pages.transfer.QrTransferSendSession
import com.mutx163.qingyu.pages.transfer.TransferPackageRequest
import com.mutx163.qingyu.pages.transfer.TransferPackageResult
import com.mutx163.qingyu.pages.transfer.TransferServiceMessages
import com.mutx163.qingyu.pages.transfer.TransferShellBridge
import com.mutx163.qingyu.platform.AndroidTransferShareAdapter
import com.mutx163.qingyu.share.TransferChannel
import com.mutx163.qingyu.share.TransferEnvelope
import com.mutx163.qingyu.share.TransferScope
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 「时间模板」族（`d3.timeSchemes` 列表页 + `d3.timeSchemeEditor` 编辑节次页）的**真宿主**。
 *
 * ## 为什么要有这个文件（审核缺口 P0-①）
 *
 * 壳里原来的写法是 `TimeSchemeManagementPage(model = TimeSchemeManagementModel(), 七个空回调)`：
 * 模型空构造 ⇒ **永远空列表**；回调全是 `{}` ⇒ 新建、更多菜单、应用、编辑一个都不通。
 * 用户打开这一页看到的是「请先创建一套时间模板」，而且**永远**是这句（`timeSchemeManagementScreen.dart`
 * 1 888 行的功能，实际连一个动作都执行不了）。
 *
 * 本宿主补上三件事：
 *
 * 1. **真数据**：订阅 [TimetableRepository] 快照，喂模板清单 / 当前模板 / 地点分组数 /
 *    日期规则数与「今天是否落在某条日期规则里」；引用关系用 [TimeSchemeUsageIndexFactory]
 *    从同一份快照现算（快照不可变，所以不存在 Dart `_syncUsageSnapshot` 那套缓存失效问题）。
 * 2. **真动作**：新建 / 重命名 / 复制 / 删除 / 应用 / 查看使用情况 / 编辑节次，全部落到
 *    [TimetableRepository] 的写入口（写入口语义逐条对 `timetable_time_scheme_service.dart`：
 *    先落盘、成功才改内存并在失败时上抛，因此宿主只需 catch 后提示，不自己写回滚）。
 * 3. **真弹层**：新建/重命名（文本输入）、删除确认、删除被拦（占用清单）、使用情况详情——
 *    由本文件的 `TimeSchemeDialog` 状态机驱动，渲染层只负责摆像素。
 *
 * ## 与 Dart 的三处**有意差异**（诚实清单，别当漏抄）
 *
 * | 差异 | Dart | 本层 | 原因 |
 * |---|---|---|---|
 * | 分享（系统文件 / 二维码） | 打包成只含该模板的 `.mikcb` 再走 `SharePlus` / `QrTransferSendScreen` | **已接上**（2026-11-10）：打包复用 `pages/transfer/DataTransferPackageLogic` 的 `TIME_TEMPLATE` 分支（只带被点名的模板），系统分享复用 `platform/AndroidTransferShareAdapter`（写缓存 → FileProvider → 选择器），二维码复用 `TransferShellBridge` + 现成的 `g3.qrSend`。壳没给 `onRequestQrSend` 时**二维码那一项不显示**——宁可少一项，也不摆一个点了没反应的按钮 |
 * | 地点作息匹配 / 日期作息规则两页 | 各自是完整实现 | **只保证入口点得动**（跳 `d3.locationMatch` / `d2.dateRule`） | 那两页属 `P35-B2` 与 `ScheduleDateRuleHost` 各自的批次 |
 * | 编辑节次的「是否有未保存改动」 | 无（返回即丢弃） | 同样无 | 与 Dart 一致，不新增行为 |
 *
 * ## 时间选择为什么在宿主里
 *
 * 渲染层是纯函数（`onPickSectionTime(index)` 只上报「点了第几节」），两个滚轮弹层与
 * 「开始 → 结束」两跳的串联都在本文件：这一段是有状态的流程（中间要暂存已选开始时间），
 * 放进页面会让渲染层持有业务时序。
 */

/**
 * 列表页宿主（`d3.timeSchemes`）。
 *
 * @param repository 课表仓储（与设置页、首页同一个实例）。
 * @param onBack 返回。
 * @param onOpenEditor 打开某套模板的编辑节次页（壳负责推 `d3.timeSchemeEditor` 并带上 id）。
 * @param onOpenLocationEntry 进「地点作息匹配」。
 * @param onOpenDateRules 进「日期作息规则」。
 * @param onRequestQrSend 打开壳的二维码发送页（`g3.qrSend`）。载荷由本宿主先写进
 *   [TransferShellBridge] 再调它；**为 null 表示壳还没接这条路**（路由表那一行归 Lead），
 *   此时分享弹层里不显示「二维码分享」，避免点上去没反应。
 */
@Composable
fun TimeSchemeManagementHost(
    repository: TimetableRepository,
    onBack: () -> Unit,
    onOpenEditor: (schemeId: String) -> Unit,
    onOpenLocationEntry: () -> Unit,
    onOpenDateRules: () -> Unit,
    onRequestQrSend: (() -> Unit)? = null,
) {
    val appSnackbar = LocalAppSnackbar.current

    // 2026-11-10（A2/A3）：**不再有加载门**。三处改动一起把「进页转圈」拆掉：
    // 1. 首帧直接用内存快照（`repository.snapshot` 是纯内存 getter，不读盘）——
    //    原先还 `withContext(Dispatchers.IO)` 绕一圈去读它，纯属多一次主线程挂起（A3）；
    // 2. 首帧同步装配**轻模型**：模板清单 / 当前模板 / 入口计数都在快照里，
    //    只有「引用索引」需要扫描全部档案的课程（A2），先给 `TimeSchemeUsageIndex.EMPTY`，
    //    卡片上的用量数字后台补齐；
    // 3. 索引仍在后台算，算完只换模型、**不**再遮页面。
    // 发布版同样没有这个门：`time_scheme_management_screen.dart` 的 `_syncUsageSnapshot`
    // 注释写明「按卡片首次 build 才填，让路由首帧不扫描每份档案」。
    var snapshot by remember(repository) { mutableStateOf(repository.snapshot) }
    var model by remember(repository) {
        mutableStateOf(buildManagementModel(repository.snapshot, TimeSchemeUsageIndex.EMPTY))
    }
    DisposableEffect(repository) {
        val subscription = repository.observe { updated -> snapshot = updated }
        onDispose { subscription.close() }
    }

    LaunchedEffect(snapshot) {
        val current = snapshot
        val next = withContext(Dispatchers.Default) {
            val usage = TimeSchemeUsageIndexFactory.build(
                schemes = current.timeSchemes,
                profiles = current.profiles,
                locationGroups = current.locationTimeGroups,
                dateRules = repository.timeSchemeRuleReferences(current.scheduleDateRules),
            )
            buildManagementModel(current, usage)
        }
        model = next
    }

    val context = LocalContext.current
    val currentModel = model
    val coroutineScope = rememberCoroutineScope()
    val shareAdapter = remember(context) { AndroidTransferShareAdapter(context) }
    // 分享是「打包 + 写缓存 + 拉面板」一整串，连点两次会各拉一次面板；一个进行中的标记就够。
    var isSharing by remember { mutableStateOf(false) }

    var dialog by remember { mutableStateOf<TimeSchemeDialog>(TimeSchemeDialog.None) }
    var switching by remember { mutableStateOf<TimeSchemeEditorModel?>(null) }

    fun toast(message: String) {
        appSnackbar.show(message)
    }

    /** 打包 / 分享失败 → 提示。码经 [TransferServiceMessages] 翻成人话（与数据备份页同口径）。 */
    fun showShareFailure(code: String) {
        toast(
            currentModel.sendFailedMessage(
                TransferServiceMessages.localize("transfer_send_${code.lowercase()}"),
            ),
        )
    }

    /** 单套模板的打包请求：scope 固定 TIME_TEMPLATE + 只点名这一套（Dart 同名参数）。 */
    fun shareRequest(schemeId: String, channel: TransferChannel): TransferPackageRequest =
        TransferPackageRequest(
            scope = TransferScope.TIME_TEMPLATE,
            channel = channel,
            packageId = TransferEnvelope.newPackageId(),
            now = LocalDateTime.now(),
            selectedTimeSchemeIds = setOf(schemeId),
        )

    /**
     * 系统分享单套模板（Dart `_shareTimeSchemeAsFile:896-940`）。
     *
     * 分享正文/主题取**本页自己的** ARB（`timeSchemeShareText(name)` /
     * `timeSchemeShareSubject`），不是数据备份页那两句：发布版这里就是模板页的文案，
     * 拼包结果 [TransferPackageResult.Success.shareText] 只服务备份页。
     */
    fun shareAsFile(schemeId: String) {
        val sheet = currentModel.shareSheet(schemeId) ?: return
        if (isSharing) return
        isSharing = true
        val snap = snapshot ?: repository.snapshot
        coroutineScope.launch {
            val failure = withContext(Dispatchers.IO) {
                when (
                    val built = DataTransferPackageLogic.build(
                        snapshot = snap,
                        request = shareRequest(schemeId, TransferChannel.FILE),
                    )
                ) {
                    is TransferPackageResult.Failure -> built.code
                    is TransferPackageResult.Success -> when (
                        val outcome = shareAdapter.share(
                            fileName = built.fileName,
                            content = built.json,
                            shareText = sheet.shareText,
                            shareSubject = sheet.shareSubject,
                        )
                    ) {
                        is AndroidTransferShareAdapter.Outcome.Launched -> null
                        is AndroidTransferShareAdapter.Outcome.Failed -> outcome.failure.name
                    }
                }
            }
            isSharing = false
            failure?.let(::showShareFailure)
        }
    }

    /**
     * 二维码分享单套模板（Dart `_shareTimeSchemeAsQr:943-989`）。
     *
     * 与数据备份页的二维码发送同一条路：打包 → `QrTransferSendSession.prepare` 预检资源上限
     * → 字节与标题写进 [TransferShellBridge] → 让壳跳 `g3.qrSend`。超限时**不跳页**，
     * 原地提示（Dart 同样是 preflight 抛 `QrTransferLimitException` 后只弹 toast）。
     */
    fun shareAsQr(schemeId: String) {
        val sheet = currentModel.shareSheet(schemeId) ?: return
        val requestQr = onRequestQrSend ?: return
        if (isSharing) return
        isSharing = true
        val snap = snapshot ?: repository.snapshot
        coroutineScope.launch {
            val result = withContext(Dispatchers.IO) {
                when (
                    val built = DataTransferPackageLogic.build(
                        snapshot = snap,
                        request = shareRequest(schemeId, TransferChannel.QR),
                    )
                ) {
                    is TransferPackageResult.Failure -> QrShareResult.Failure(built.code)
                    is TransferPackageResult.Success -> {
                        val bytes = built.json.toByteArray(Charsets.UTF_8)
                        if (QrTransferSendSession.prepare(bytes).overResourceLimit) {
                            QrShareResult.OverLimit
                        } else {
                            QrShareResult.Ready(bytes)
                        }
                    }
                }
            }
            isSharing = false
            when (result) {
                is QrShareResult.Failure -> showShareFailure(result.code)
                QrShareResult.OverLimit -> toast(currentModel.qrResourceLimitMessage)
                is QrShareResult.Ready -> {
                    TransferShellBridge.publishOutbound(result.bytes, sheet.title)
                    requestQr()
                }
            }
        }
    }

    // 锚点菜单的会话：条目 + 触发按钮的窗口矩形（退场期两者都要留着）。
    // 发布版 `_schemeMenuSession` 同口径（见 `time_scheme_management_screen.dart` 注释）。
    var menuSession by remember { mutableStateOf<MenuSession?>(null) }
    var shareMenuAnchor by remember { mutableStateOf(Rect.Zero) }
    val initialMenuAnchor = rememberGlassPopupAnchor()
    var menuAnchor by remember { mutableStateOf(initialMenuAnchor) }
    var menuBackdrop by remember { mutableStateOf<Backdrop?>(null) }
    var menuContent by remember { mutableStateOf<@Composable () -> Unit>({}) }
    val shareBackdrop = rememberLayerBackdrop()
    var recordShareBackdrop by remember { mutableStateOf(false) }
    var primaryMenuWidth by remember { mutableStateOf(GlassPopupDefaults.MinWidth) }

    fun openMenu(
        schemeId: String,
        anchor: GlassPopupAnchor,
        backdrop: Backdrop?,
        icon: @Composable () -> Unit,
    ) {
        // 2026-11-10：分享项不再被过滤掉（打包器与分享适配器都已就绪，见文件头差异表）。
        val items = currentModel.menu(schemeId)
        if (items.isEmpty()) return
        val name = currentModel.row(schemeId)?.title.orEmpty()
        menuAnchor = anchor
        menuBackdrop = backdrop
        menuContent = icon
        menuSession = MenuSession(
            anchor = anchor,
            state = TimeSchemeMenuState(schemeId = schemeId, schemeName = name, items = items),
        )
    }

    fun dispatch(schemeId: String, action: TimeSchemeAction) {
        dialog = TimeSchemeDialog.None
        when (action) {
            TimeSchemeAction.VIEW_USAGE -> {
                currentModel.usageView(schemeId)?.let { dialog = TimeSchemeDialog.Usage(it) }
            }

            TimeSchemeAction.EDIT_SECTIONS -> onOpenEditor(schemeId)

            TimeSchemeAction.RENAME ->
                currentModel.renameSheet(schemeId)?.let {
                    dialog = TimeSchemeDialog.Name(
                        sheet = it,
                        schemeId = schemeId,
                    )
                }

            TimeSchemeAction.DUPLICATE -> {
                val name = currentModel.copyName(currentModel.row(schemeId)?.title.orEmpty())
                val result = runCatching { repository.duplicateTimeScheme(schemeId, name) }
                result.onSuccess { copied ->
                    if (copied == null) {
                        toast(TimeSchemeManagementStrings.saveFailed.text)
                    } else {
                        toast(TimeSchemeManagementStrings.copiedTimeSchemeMessage.text)
                    }
                }.onFailure { toast(TimeSchemeManagementStrings.saveFailed.text) }
            }

            TimeSchemeAction.APPLY_TO_CURRENT -> {
                switching = TimeSchemeEditorModel.from(
                    snapshot.timeSchemes, snapshot.activeTimeSchemeId, currentModel.usage, schemeId,
                )
            }

            TimeSchemeAction.DELETE -> {
                val check = currentModel.deleteCheck(schemeId) ?: return
                dialog = if (check.canDelete) {
                    TimeSchemeDialog.Delete(check)
                } else {
                    TimeSchemeDialog.DeleteBlocked(check)
                }
            }

            // 分享：先弹三选一（取消 / 二维码 / 系统文件），选定后才真打包
            // （Dart `_shareTimeScheme:851-893`；2026-11-10 接上，之前菜单里把这项剪掉了）。
            TimeSchemeAction.SHARE -> {
                currentModel.shareSheet(schemeId)?.let { sheet ->
                    recordShareBackdrop = true
                    dialog = TimeSchemeDialog.Share(sheet)
                }
            }
        }
    }

    Box(
        modifier = when (recordShareBackdrop) {
            true -> Modifier.fillMaxSize().layerBackdrop(shareBackdrop)
            false -> Modifier.fillMaxSize()
        },
    ) {
        TimeSchemeManagementPageHost(
            model = currentModel,
            // A2（2026-11-10）：门拆了——首帧就有轻模型，页面不再有「进页转圈」这一段。
            // `isLoading` 参数保留给预览档与将来的真慢加载点，真实路径恒 false。
            isLoading = false,
            onBack = onBack,
            onCreate = { onOpenEditor("") },
            onOpenMenu = { schemeId, anchor, backdrop, icon -> openMenu(schemeId, anchor, backdrop, icon) },
            onApply = { schemeId -> dispatch(schemeId, TimeSchemeAction.APPLY_TO_CURRENT) },
            onEditSections = { schemeId -> onOpenEditor(schemeId) },
            onOpenLocationEntry = onOpenLocationEntry,
            onOpenDateRules = onOpenDateRules,
        )

        // ---- 五个弹层全部常驻组合（2026-11-02 弹层债 #1）：原来的 `when (dialog)` 条件挂载，
        // 父级一翻 false 整棵弹层就离开组合，官方 260ms 退场动画一次都播不出来。
        // 可见性只交给各弹层内部的 `show`；退场期间的标题/正文由各弹层用 remember 保留的
        // 最后一份非空状态渲染，不会闪成空板（同 settings 弹窗常驻组合配方）。----
        val menuScope = coroutineScope
        TimeSchemeMenuPopup(
            state = menuSession?.state,
            anchor = menuAnchor,
            backdrop = menuBackdrop,
            anchorContent = menuContent,
            stacked = recordShareBackdrop,
            onMenuWidthChanged = { primaryMenuWidth = it },
            onShareAnchorChanged = { if (!recordShareBackdrop) shareMenuAnchor = it },
            onDismiss = { menuSession = null },
            onAction = { action ->
                val schemeId = menuSession?.state?.schemeId
                if (action == TimeSchemeAction.SHARE) {
                    if (schemeId != null) dispatch(schemeId, action)
                    return@TimeSchemeMenuPopup
                }
                // 先收起面板，隔 240ms 再动作：发布版 `_kCollapseBudget = 240ms`——
                // 点条目就立即推页/弹框会把退场动画切在中间（发布版真机踩过这个坑）。
                menuSession = null
                if (schemeId != null) {
                    menuScope.launch {
                        delay(240)
                        dispatch(schemeId, action)
                    }
                }
            },
        )
    }

    TimeSchemeReviewDialog(
        repository = repository,
        draft = switching,
        switchOnly = true,
        onClose = { switching = null },
        onApplied = {
            switching?.let { toast(currentModel.appliedMessage(it.schemeId)) }
            switching = null
        },
    )

    val nameDialog = dialog as? TimeSchemeDialog.Name
    TimeSchemeNameSheet(
        sheet = nameDialog?.sheet,
        onDismiss = { dialog = TimeSchemeDialog.None },
        onConfirm = { raw ->
            val state = nameDialog ?: return@TimeSchemeNameSheet
            dialog = TimeSchemeDialog.None
            val name = raw.trim()
            val error = currentModel.validateName(name)
            if (error != null) {
                toast(error)
                return@TimeSchemeNameSheet
            }
            if (name == state.sheet.initialName) return@TimeSchemeNameSheet
            val renamed = runCatching { repository.renameTimeScheme(state.schemeId, name) }.getOrNull()
            if (renamed == null) {
                toast(TimeSchemeManagementStrings.saveFailed.text)
                return@TimeSchemeNameSheet
            }
            toast(currentModel.renamedMessage(name))
        },
    )

    val deleteDialog = dialog as? TimeSchemeDialog.Delete
    TimeSchemeDeleteSheet(
        check = deleteDialog?.check,
        onCancel = { dialog = TimeSchemeDialog.None },
        onConfirm = {
            val check = deleteDialog?.check ?: return@TimeSchemeDeleteSheet
            dialog = TimeSchemeDialog.None
            val result = runCatching { repository.deleteTimeScheme(check.schemeId) }
            result.onSuccess { deleted ->
                val name = currentModel.row(check.schemeId)?.title.orEmpty()
                toast(
                    if (deleted) {
                        TimeSchemeManagementStrings.deletedTimeSchemeMessage.filled("name", name)
                    } else {
                        TimeSchemeManagementStrings.timeSchemeInUseMessage.text
                    },
                )
            }.onFailure { toast(TimeSchemeManagementStrings.deleteFailed.text) }
        },
        onViewUsage = {
            deleteDialog?.check?.let { chk ->
                currentModel.usageView(chk.schemeId)?.let { dialog = TimeSchemeDialog.Usage(it) }
            }
        },
    )

    val blockedDialog = dialog as? TimeSchemeDialog.DeleteBlocked
    TimeSchemeDeleteBlockedSheet(
        check = blockedDialog?.check,
        onCancel = { dialog = TimeSchemeDialog.None },
        onViewUsage = {
            blockedDialog?.check?.let { chk ->
                currentModel.usageView(chk.schemeId)?.let { dialog = TimeSchemeDialog.Usage(it) }
            }
        },
    )

    val usageDialog = dialog as? TimeSchemeDialog.Usage
    TimeSchemeUsageSheet(
        view = usageDialog?.view,
        onClose = { dialog = TimeSchemeDialog.None },
    )

    val shareDialog = dialog as? TimeSchemeDialog.Share
    TimeSchemeShareSheetDialog(
        sheet = shareDialog?.sheet,
        anchor = shareMenuAnchor,
        materialAnchor = menuAnchor,
        minWidth = primaryMenuWidth,
        backdrop = shareBackdrop,
        onDismissFinished = { recordShareBackdrop = false },
        // 壳没给 `onRequestQrSend`（路由表那一行属 Lead）时，二维码入口不出现；
        // 系统分享那条走本文件 + 现成适配器，壳零改动就能用。
        qrEnabled = onRequestQrSend != null,
        onDismiss = { dialog = TimeSchemeDialog.None },
        onShareSystem = {
            val schemeId = shareDialog?.sheet?.schemeId ?: return@TimeSchemeShareSheetDialog
            dialog = TimeSchemeDialog.None
            menuSession = null
            shareAsFile(schemeId)
        },
        onShareQr = {
            val schemeId = shareDialog?.sheet?.schemeId ?: return@TimeSchemeShareSheetDialog
            dialog = TimeSchemeDialog.None
            menuSession = null
            shareAsQr(schemeId)
        },
    )
}

/** 列表页模型装配（首帧用 EMPTY 引用索引，后台算完再换一份，见 [TimeSchemeManagementHost]）。 */
private fun buildManagementModel(
    snapshot: TimetableSnapshot,
    usage: TimeSchemeUsageIndex,
): TimeSchemeManagementModel = TimeSchemeManagementModel(
    schemes = snapshot.timeSchemes,
    usage = usage,
    activeSchemeId = snapshot.activeTimeSchemeId,
    profileName = snapshot.profiles.firstOrNull { it.id == snapshot.activeProfileId }?.name
        ?: TimetableRepository.DEFAULT_PROFILE_NAME,
    profileSections = snapshot.settings.sections,
    locationGroupCount = snapshot.locationTimeGroups.size,
    dateRuleCount = snapshot.scheduleDateRules.size,
    // Dart 每次 build 都拿 `DateTime.now()` 去 match（`:127-128`），这里也现算，
    // 「今天在区间内」那句话本来就该随日期变。
    hasActiveDateRule = ScheduleDateRuleLogic.match(
        LocalDateTime.now(),
        // P1-11：仓储里的规则就是 calendar 逻辑的入参（typealias 同一类型），无需转换。
        snapshot.scheduleDateRules,
    ) != null,
)

/** 列表页宿主的渲染转接：把 `TimeSchemeManagementPage` 的入参一次性摊开，避免宿主里出现长参数块。 */
@Composable
private fun TimeSchemeManagementPageHost(
    model: TimeSchemeManagementModel,
    isLoading: Boolean,
    onBack: () -> Unit,
    onCreate: () -> Unit,
    onOpenMenu: (String, GlassPopupAnchor, Backdrop?, @Composable () -> Unit) -> Unit,
    onApply: (String) -> Unit,
    onEditSections: (String) -> Unit,
    onOpenLocationEntry: () -> Unit,
    onOpenDateRules: () -> Unit,
) {
    com.mutx163.qingyu.pages.time_scheme.TimeSchemeManagementPage(
        model = model,
        isLoading = isLoading,
        onBack = onBack,
        onCreate = onCreate,
        onOpenMenu = onOpenMenu,
        onApply = onApply,
        onEditSections = onEditSections,
        onOpenLocationEntry = onOpenLocationEntry,
        onOpenDateRules = onOpenDateRules,
    )
}

/** 列表页当前打开的弹层。`None` 与「弹层自己关掉」区分开，避免渲染层拿 null 猜语义。 */
/**
 * 锚点菜单会话：条目 + 触发按钮的窗口矩形。
 *
 * 两个字段在退场期都要保留（宿主先置空 → 面板还要播完退场动画）：发布版
 * `_schemeMenuSession` 的注释写明「现算会随 provider 通知变化」，这里冻结一份。
 */
private data class MenuSession(
    val state: TimeSchemeMenuState,
    val anchor: GlassPopupAnchor,
)

private sealed interface TimeSchemeDialog {
    data object None : TimeSchemeDialog
    data class Name(
        val sheet: TimeSchemeSheet,
        val schemeId: String,
    ) : TimeSchemeDialog

    data class Delete(val check: TimeSchemeDeleteCheck) : TimeSchemeDialog
    data class DeleteBlocked(val check: TimeSchemeDeleteCheck) : TimeSchemeDialog
    data class Usage(val view: TimeSchemeUsageView) : TimeSchemeDialog

    /** 分享三选一（取消 / 二维码 / 系统文件）。 */
    data class Share(val sheet: TimeSchemeShareSheet) : TimeSchemeDialog
}

/** 二维码分享的预检结果（超限时不动页面，原地提示）。 */
private sealed interface QrShareResult {
    data class Ready(val bytes: ByteArray) : QrShareResult
    data object OverLimit : QrShareResult
    data class Failure(val code: String) : QrShareResult
}

@Composable
private fun TimeSchemeReviewDialog(
    repository: TimetableRepository,
    draft: TimeSchemeEditorModel?,
    switchOnly: Boolean,
    onClose: () -> Unit,
    onApplied: () -> Unit,
    onSaved: (TimeScheme) -> Unit = { onApplied() },
) {
    val snackbar = LocalAppSnackbar.current
    var review by remember(draft) { mutableStateOf<TimeSchemeReview?>(null) }
    LaunchedEffect(draft) {
        if (draft == null) return@LaunchedEffect
        val snapshot = repository.snapshot
        if (switchOnly && snapshot.timeSchemes.firstOrNull { it.id == draft.schemeId }?.sections != draft.sections) {
            onClose()
            snackbar.show(TimeSchemeManagementStrings.schemeRecheck.text)
            return@LaunchedEffect
        }
        review = withContext(Dispatchers.Default) {
            val before = TimeSchemePreview(
                snapshot,
                lastAppliedSignature = repository.rawStoredJson(ScheduleDateRuleAutoApplyHost.KEY_LAST_APPLIED_SIGNATURE),
                importedRuleIds = repository.rawStoredJson(TimetableStore.KEY_WAREHOUSE_COMBO_RULE_IDS)?.split(',').orEmpty(),
                comboBaseSchemeId = repository.rawStoredJson(TimetableStore.KEY_WAREHOUSE_COMBO_BASE_SCHEME_ID),
            )
            TimeSchemeReview(before, draft, switchOnly, repository.timeSchemeRuleReferences(snapshot.scheduleDateRules))
        }
    }
    TimeSchemeImpactSheet(review, onClose) { scope ->
        val current = review ?: return@TimeSchemeImpactSheet
        val error = runCatching { current.save(repository, scope, onSaved) }.getOrElse {
            snackbar.show(TimeSchemeManagementStrings.saveFailed.text)
            return@TimeSchemeImpactSheet
        }
        if (error == "time_scheme_usage_changed") {
            onClose()
            snackbar.show(TimeSchemeManagementStrings.schemeRecheck.text)
            return@TimeSchemeImpactSheet
        }
        if (error != null) {
            snackbar.show(TimeSchemeServiceMessages.localize(error))
            return@TimeSchemeImpactSheet
        }
        if (scope != TimeSchemeScope.TEMPLATE) onApplied()
    }
}

// ────────────────────────────── 编辑节次页 ──────────────────────────────

/**
 * 编辑节次页宿主（`d3.timeSchemeEditor`）。
 *
 * ## 状态分两层，别合并
 *
 * - **name / sections** 是用户在页面上正在编辑的东西，属于本页局部状态（Dart 同样是
 *   `TextEditingController` + `_sections` 两个 State 字段）⇒ 用 `remember` 持有；
 * - **usage / 当前是否生效 / 模板清单** 是仓储派生的东西（Dart 每次 build 从 provider 现算）
 *   ⇒ 快照一变就 `withUsage` 刷进来，**不覆盖**用户正在改的节次。
 *
 * 这两层混在一起会出现「改了一半的节次被一次仓储通知冲掉」或「改完保存后影响提示不更新」，
 * 两种都很难查。
 *
 * @param schemeId 要编辑哪一套（由 `ShellWiring.pendingTimeSchemeEditId` 带过来）。
 */
@Composable
fun TimeSchemeEditorHost(
    repository: TimetableRepository,
    schemeId: String,
    onBack: () -> Unit,
) {
    val appSnackbar = LocalAppSnackbar.current

    var snapshot by remember(repository) { mutableStateOf(repository.snapshot) }
    DisposableEffect(repository) {
        val subscription = repository.observe { updated -> snapshot = updated }
        onDispose { subscription.close() }
    }

    // 左栏删除模板后退出编辑，其他模板变化时保留下方按 ID 记住的草稿。
    val editingProfile = remember(schemeId) { snapshot.activeProfileId }
    val initialModel = remember(schemeId, snapshot.timeSchemes) {
        if (schemeId.isEmpty()) {
            val current = buildManagementModel(snapshot, TimeSchemeUsageIndex.EMPTY)
            return@remember TimeSchemeEditorModel.forSections(current.currentSections).withName(current.profileName)
        }
        TimeSchemeEditorModel.from(
            schemes = snapshot.timeSchemes,
            activeSchemeId = snapshot.activeTimeSchemeId,
            usage = TimeSchemeUsageIndex.EMPTY,
            usageReady = false,
            schemeId = schemeId,
        )
    }
    if (initialModel == null || editingProfile != snapshot.activeProfileId) {
        LaunchedEffect(schemeId) { onBack() }
        return
    }
    var model by remember(schemeId) { mutableStateOf(initialModel) }

    // 引用统计完成后再显示计数，保留等待期间编辑的名称和节次。
    LaunchedEffect(
        schemeId,
        snapshot.activeTimeSchemeId,
        snapshot.timeSchemes,
        snapshot.profiles,
        snapshot.locationTimeGroups,
        snapshot.scheduleDateRules,
    ) {
        val source = snapshot
        val usage = withContext(Dispatchers.Default) {
            TimeSchemeUsageIndexFactory.build(
                schemes = source.timeSchemes,
                profiles = source.profiles,
                locationGroups = source.locationTimeGroups,
                dateRules = repository.timeSchemeRuleReferences(source.scheduleDateRules),
            )
        }
        model = model.withUsage(usage, source.timeSchemes, source.activeTimeSchemeId)
    }

    fun toast(message: String) {
        appSnackbar.show(message)
    }

    var pickPhase by remember(schemeId) { mutableStateOf<SectionPickPhase>(SectionPickPhase.None) }
    var quickGenerateVisible by remember(schemeId) { mutableStateOf(false) }
    // 编辑期的**非阻塞**提示（2026-11-10 用户口径）：重叠不再拦编辑，只在这一行里说清楚；
    // 真正的硬校验在 `onSave` → `validateForSave()`。
    var sectionHint by remember(schemeId) { mutableStateOf(model.overlapHint()) }

    fun updateSections(next: TimeSchemeEditorModel, hint: String? = next.overlapHint()) {
        model = next
        sectionHint = hint
    }

    var pending by remember(schemeId) { mutableStateOf<TimeSchemeEditorModel?>(null) }
    var saved by remember(schemeId) { mutableStateOf<TimeScheme?>(null) }
    TimeSchemeReviewDialog(
        repository = repository,
        draft = pending,
        switchOnly = saved != null,
        onClose = { pending = null },
        onApplied = onBack,
        onSaved = {
            saved = it
            pending = null
        },
    )
    TimeSchemeSavedDialog(
        saved = saved.takeIf { pending == null },
        current = remember(snapshot) { buildManagementModel(snapshot, TimeSchemeUsageIndex.EMPTY) },
        onDismiss = onBack,
        onReturn = onBack,
        onPreview = { id ->
            pending = TimeSchemeEditorModel.from(snapshot.timeSchemes, snapshot.activeTimeSchemeId, model.usage, id)
        },
    )

    TimeSchemeEditorPage(
        model = model,
        actionLabel = TimeSchemeManagementStrings.previewAction.text,
        sectionHint = sectionHint,
        onBack = onBack,
        onNameChange = { value -> model = model.withName(value) },
        onSave = {
            val current = model
            val validation = current.validateForSave(requiredMaxSection = 0)
            if (validation != null) {
                toast(validation)
                return@TimeSchemeEditorPage
            }
            pending = current
        },
        onPickSectionTime = { index ->
            val stored = model.sections.getOrNull(index) ?: return@TimeSchemeEditorPage
            pickPhase = SectionPickPhase.Start(index, stored)
        },
        onAddSection = { updateSections(model.addSection()) },
        onRemoveLastSection = { updateSections(model.removeLastSection()) },
        onResetSections = { updateSections(model.resetSections()) },
        onOpenQuickGenerate = { quickGenerateVisible = true },
    )

    TimeSchemeQuickGenerateSheet(
        visible = quickGenerateVisible,
        initialPreset = model.lastQuickGeneratePreset,
        onDismiss = { quickGenerateVisible = false },
        onConfirm = { preset ->
            quickGenerateVisible = false
            runCatching { preset.toSections() }
                .onSuccess { sections ->
                    updateSections(model.withSections(sections).withQuickGeneratePreset(preset))
                }
                .onFailure { error ->
                    // `buildQuickSectionTimes` 抛的是 DartFormatException（消息就是服务消息码）。
                    toast(TimeSchemeServiceMessages.localize(error.message))
                }
        },
    )

    // ── 单节时间：开始 → 结束 两跳（Dart `_editSectionTime:1400-1450`） ──
    // 两个选择器也常驻组合（2026-11-02 弹层债 #2）：`when (pickPhase)` 条件挂载同样杀退场
    // 动画。`show` 由相位驱动；`initial` 用 [rememberLastNonNull] 钉住最后一份非空相位，
    // 退场期间滚轮不会被重铺成空值。
    val startPick = pickPhase as? SectionPickPhase.Start
    val endPick = pickPhase as? SectionPickPhase.End

    SchemeTimePickerSheet(
        show = startPick != null,
        title = TimeSchemeManagementStrings.selectStartTimeTitle.text,
        initial = rememberLastNonNull(startPick)?.section?.startTime.orEmpty(),
        onDismiss = { pickPhase = SectionPickPhase.None },
        onConfirm = { start ->
            val phase = startPick ?: return@SchemeTimePickerSheet
            pickPhase = SectionPickPhase.End(phase.index, phase.section, start)
        },
    )

    SchemeTimePickerSheet(
        show = endPick != null,
        title = TimeSchemeManagementStrings.selectEndTimeTitle.text,
        initial = rememberLastNonNull(endPick)?.section?.endTime.orEmpty(),
        onDismiss = { pickPhase = SectionPickPhase.None },
        onConfirm = { pickedEnd ->
            val phase = endPick ?: return@SchemeTimePickerSheet
            pickPhase = SectionPickPhase.None
            // Dart `resolveSectionEndTimeEdit`：选择器小时上限 23 表达不了 24:00，
            // 用户没动结束时间时要把这个哨兵认回来，否则「只想改开始时间」会顺手把 24:00 改成 00:00。
            val end = TimeSchemeSectionEdit.resolveEndTimeEdit(
                storedEndTime = phase.section.endTime,
                pickedEndTime = pickedEnd,
            )
            val outcome = model.withSectionTime(phase.index, phase.start, end)
            updateSections(outcome.model, outcome.message)
        },
    )
}

/** 单节时间选择的两跳状态。`End` 里要带着已经选好的开始时间。 */
private sealed interface SectionPickPhase {
    data object None : SectionPickPhase
    data class Start(val index: Int, val section: SectionTime) : SectionPickPhase
    data class End(val index: Int, val section: SectionTime, val start: String) : SectionPickPhase
}

/**
 * 逐分钟保留快捷生成和导入的钟点。滚轮上 24:00 显示为 00:00，确认时由 resolveEndTimeEdit 还原。
 */
@Composable
private fun SchemeTimePickerSheet(
    show: Boolean,
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val initialMinutes = remember(initial) { tryParseClockMinutes(initial) ?: 0 }
    var hour by remember { mutableIntStateOf(initialMinutes / 60) }
    var minute by remember { mutableIntStateOf(initialMinutes % 60) }
    LaunchedEffect(show) {
        if (show) {
            hour = initialMinutes / 60
            minute = initialMinutes % 60
        }
    }

    QingyuSheet(
        show = show,
        title = title,
        onDismissRequest = onDismiss,
        // 横向内边距由框架侧统一给 16dp，与标题行落在同一条竖线上。原来的写法是
        // 「内容自带 16 + 框架侧归零」，标题行跟着归零、长标题会顶到面板边（弹层债 #5 同款）。
        contentPadsHorizontally = false,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NumberPicker(
                    value = hour,
                    onValueChange = { hour = it },
                    range = 0..23,
                    wrapAround = true,
                    // Dart `miuix_time_picker_sheet.dart:91/102` 的 label 就是 `_twoDigits`：
                    // 只显示两位数字，不带「时 / 分」后缀（那两个字在 ARB 里没有键，屏上也不该出现）。
                    label = { it.toString().padStart(2, '0') },
                    // 220dp + title3 SEMIBOLD 与 SettingsHost 的「每天更新时刻」滚轮同款
                    // （Dart 同弹层就是 title3 + w600）；走 shiftWeight 才不会被用户字重盖掉。
                    textStyle = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                    modifier = Modifier.weight(1f),
                )
                NumberPicker(
                    value = minute,
                    onValueChange = { minute = it },
                    range = 0..59,
                    wrapAround = true,
                    label = { it.toString().padStart(2, '0') },
                    textStyle = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    modifier = Modifier.weight(1f),
                    text = TimeSchemeManagementStrings.cancelAction.text,
                    onClick = onDismiss,
                )
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = { onConfirm(minutesToClock(hour * 60 + minute)) },
                    // 弹层的主出口（不是取消）⇒ 强调色；默认 `buttonColors()` 是灰的
                    // `secondaryVariant`，读起来像禁用（Dart 用 primary 变体）。
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    // Dart 同位置（`miuix_time_picker_sheet.dart:124`）用的是 confirmAction
                    //（「确认」），不是 saveAction（「保存」）——弹层债 #4，这里对齐。
                    Text(text = TimeSchemeManagementStrings.confirmAction.text)
                }
            }
        }
    }
}

/**
 * 退场期保留最后一份非空状态：[current] 变 null 后仍返回上一次的非空值。
 *
 * 弹层常驻组合后，`show` 归 false 的退场动画期间内容还会被组合——直接读可空相位
 * 会把滚轮初值重铺成空。这里用 remember 钉住最后一份非空状态（与 settings 弹窗
 * 「常驻组合」笔记同配方）。
 */
@Composable
private fun <T : Any> rememberLastNonNull(current: T?): T? {
    var shown by remember { mutableStateOf(current) }
    if (current != null) {
        shown = current
    }
    return shown
}

/**
 * P1-11（2026-11-11）：原先这里有一条 `core.ScheduleDateRule → calendar.ScheduleDateRule`
 * 的私有桥（字段搬运）。现在 calendar 侧已是指向 core 的 typealias，桥随之删除。
 */
