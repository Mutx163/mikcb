package com.mutx163.qingyu.pages.import

import com.mutx163.qingyu.infra.ReportActionTrail as Trail

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.pages.ShellExternalEntryHub
import com.mutx163.qingyu.pages.import.warehouse.ImportCompletionCounter
import com.mutx163.qingyu.pages.shell.ShellExternalEntry
import com.mutx163.qingyu.pages.time_scheme.TimeSchemePreview
import com.mutx163.qingyu.pages.timetable.TimetableProfileDraft
import com.mutx163.qingyu.platform.AndroidImportDocumentReader
import com.mutx163.qingyu.platform.AndroidImportTemplateSharer
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog

/**
 * 导入三页（`g1.importEntry` / `g1.icsImport` / `g1.spreadsheetImport`）的**真宿主**。
 *
 * ## 壳里原来是什么
 *
 * | 路由 | 原挂法 | 用户看到 |
 * |---|---|---|
 * | `g1.importEntry` | `ImportEntryViewState()` 默认值 + 三个 `{}` | 随机配色开关点了不动、四个导入方式点了不动 |
 * | `g1.icsImport` | `IcsImportViewState()` + `onChooseFile = {}` | 「选择 .ics 文件」点了没反应 |
 * | `g1.spreadsheetImport` | `SpreadsheetImportViewState()` + 两个 `{}` | 「下载模板」「选择表格文件」都没反应 |
 *
 * ## 每个交互的落点
 *
 * | 控件 | 真落点 |
 * |---|---|
 * | 随机配色开关 / 配色组 | [ImportRandomColorStore]（键名与 Dart 的三个 prefs 键逐字一致） |
 * | 四个导入方式导航行 | 壳的 `onOpenPage`（IES→`g1.icsImport`、表格→`g1.spreadsheetImport`、识图→`g2.aiImageImport`、教务→`g2.schoolAdapters`） |
 * | 选择 .ics / 表格文件 | SAF `OpenDocument`（MIME 候选见 [ImportFlowModel]）→ **限长读**（20 MB，超限报「文件太大」） |
 * | 解析 | ICS→[IcsImportModel]；表格 csv→[SpreadsheetImportModel.parseBytes]、xlsx→[XlsxSheetDecoder] + [SpreadsheetImportModel.parseRows] |
 * | 核对与写入 | [ImportReviewPage] 核对校历与节次，[ImportConfirmation] 一次提交到选定档案 |
 * | 下载模板 | [ImportTemplateModel] 正文 → `cacheDir/transfer-share/` → FileProvider → 系统分享面板 |
 *
 * ## 为什么写在 Compose 层而不是模型层
 *
 * 要 `Context`（SAF / 分享 / Toast）与 `rememberLauncherForActivityResult`，进不了 JVM 单测。
 * 「覆盖还是合并写成什么样」「节次要补几节」「配色要不要重排」「哪句文案」这些判断
 * 全部在 [ImportFlowModel] / [ImportServiceMessages] / [ImportSharedModel] 里，有单测。
 *
 * ## 线程约定（与 `DataTransferHost` / `WeatherSettingsHost` 一致）
 *
 * 读文件、解析、落盘一律 `Dispatchers.IO`；Toast 与导航回主线程。
 *
 * ## 诚实边界（未对照真机，也不假装）
 *
 * 1. 系统选择器是否真能列出 `.ics` / `.xlsx`、分享面板是否真弹出，只能真机验收；
 * 2. `.xlsx` 走的是本仓最小的 zip+XML 解码器（[XlsxSheetDecoder]），**日期型单元格**
 *    只会读到 Excel 序列号——本模板的必填列（课程名/星期/节次/周次）都不是日期型，
 *    所以不影响导入，但「把日期列当必填列用」的第三方模板可能读不出可读日期；
 * 3. `.ics` 只认 WakeUp 风格（DESCRIPTION 里有「第 X-Y 节」），这是 Dart 侧同一个口径。
 */
@Composable
fun ImportEntryHost(
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    newProfile: TimetableProfileDraft? = null,
    onNewProfile: (() -> Unit)? = null,
) {
    val appSnackbar = LocalAppSnackbar.current

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { ImportRandomColorStore(PrefsKeyValueStore(context)) }
    // null = 偏好还没读完：页面据此把两行置灰（Dart `_loaded == false` 时 onChanged 传 null）。
    var prefs by remember { mutableStateOf<ImportRandomColorPrefs?>(null) }
    var showGroupPicker by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        prefs = withContext(Dispatchers.IO) { store.snapshot() }
    }
    // 子页导入成功 → 与 Dart 的 `Navigator.pop(true)` 同义：**由入口页自己弹自己**。
    //
    // 2026-11-10 第二波：桥从「每个路由条目一份」改成进程级单例（见 ImportShellBridge），
    // 且信号从布尔改成**代数**（`importGeneration`）：
    // - 入口页被一个子页盖住时仍留在组合里（miuix-nav opaqueDepth=1 保留下层一层），
    //   `LaunchedEffect(Unit)` 不会重跑 —— 布尔标记永远等不到消费者；
    // - 进程级单例下布尔标记会跨次残留，代数只认「挂载之后增长的那几次」。
    //
    // 2026-11-10 J11（评审一方案二 / 评审六逐环复核）：外部「打开方式」分享 `.ics` 进来时，
    // 壳（noHistory 跳板 + singleTop）会 `pushPage` 把导入页**压在入口页之上**；导入成功后
    // 导入页先 `markImported()` 再在同协程 `onBack()` 弹自己，入口页若也跟着 `onBack()`
    // 就是**多弹一层**（用户被送回首页）。发布版 `pop(true)` 的返回值无人消费，停在入口页。
    // 判定走纯函数三态（[ImportEntrySignalLogic.decide]，JVM 单测直接钉三态）：
    //   · 自己的子页回来了且本页 RESUMED → **Consume**（推进基线 + onBack）；
    //   · 自己的子页还盖在上面（`awaitingMyChild && !pageResumed`）→ **Wait**：
    //     **不推进基线**，回前台再判 —— 正常流程的自关全靠这条；
    //   · 其余（外部「打开方式」推来的子页，`awaitingMyChild=false`）→ **Ignore**：
    //     推进基线、不消费 —— 外部那页的结果属于它自己的会话，免得回到前台拿旧增长补触发。
    // 先例：`AppearanceEditorHost.kt:762` 同样用 `LocalLifecycleOwner` 取导航条目级生命周期。
    val entryLifecycle = LocalLifecycleOwner.current
    var pageResumed by remember(entryLifecycle) {
        mutableStateOf(entryLifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(entryLifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            pageResumed = entryLifecycle.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        entryLifecycle.lifecycle.addObserver(observer)
        onDispose { entryLifecycle.lifecycle.removeObserver(observer) }
    }
    var importGenerationAtMount by remember {
        mutableIntStateOf(ImportShellBridge.importGeneration)
    }
    // J11：本页是否自己 push 过导入子页。外部「打开方式」推来的子页不经过
    // `onOpenDestination`，所以这里天然为 false —— 三态判据靠它区分「谁推的子页」。
    var awaitingMyChild by remember { mutableStateOf(false) }
    LaunchedEffect(ImportShellBridge.importGeneration, pageResumed) {
        val decision = ImportEntrySignalLogic.decide(
            awaitingMyChild = awaitingMyChild,
            pageResumed = pageResumed,
            importGeneration = ImportShellBridge.importGeneration,
            importGenerationAtMount = importGenerationAtMount,
        )
        // 基线推进口径也收在纯函数里：Wait 不推进（回前台再判），其余推进。
        importGenerationAtMount = ImportEntrySignalLogic.baselineAfter(
            decision = decision,
            importGeneration = ImportShellBridge.importGeneration,
            importGenerationAtMount = importGenerationAtMount,
        )
        if (decision != ImportEntrySignalLogic.Decision.Wait) awaitingMyChild = false
        if (decision == ImportEntrySignalLogic.Decision.Consume) onBack()
    }
    // 外部「打开方式 / 分享」带进来但 provider 自报超限的文件（R1 补口 2026-11-02）：
    // 跳板读完声明尺寸就 post 过来，这里弹与 SAF 路径同一句的「文件过大」——超限
    // 必须告诉用户，不能像收到一个打不开的文件一样毫无反应。
    LaunchedEffect(Unit) {
        val payload = ShellExternalEntryHub.consumeImport(ShellExternalEntry.IMPORT_KIND_TOO_LARGE)
        if (payload is ShellExternalEntry.ImportPayload.TooLarge) {
            appSnackbar.show(
                ImportStrings.importFileTooLarge.filled(
                    "size",
                    ImportFlowModel.formatSizeLimit(payload.maxBytes.toInt()),
                ),
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ImportEntryPage(
            targetName = newProfile?.name,
            onNewProfile = onNewProfile.takeIf { newProfile == null },
            viewState = ImportEntryViewState(
                randomColorsEnabled = prefs?.enabled ?: false,
                randomColorGroupId = prefs?.groupId ?: ImportRandomColorStore.DEFAULT_GROUP_ID,
                preferencesLoaded = prefs != null,
            ),
            onBack = onBack,
            onToggleRandomColors = { enabled ->
                // 先改界面再落盘：Dart 也是 setState 后 await 写（写失败用户下次进来会看到真值）。
                prefs = prefs?.copy(enabled = enabled)
                scope.launch { withContext(Dispatchers.IO) { store.setEnabled(enabled) } }
            },
            onPickColorGroup = { if (prefs?.enabled == true) showGroupPicker = true },
            onOpenDestination = { destination ->
                // J11：从这里推出去的子页才是「本页的会话」；外部「打开方式」不经过这行。
                awaitingMyChild = true
                when (destination) {
                    ImportEntryDestination.ICS -> onOpenPage("g1.icsImport")
                    ImportEntryDestination.SPREADSHEET -> onOpenPage("g1.spreadsheetImport")
                    ImportEntryDestination.AI -> onOpenPage("g2.aiImageImport")
                    ImportEntryDestination.WAREHOUSE -> onOpenPage("g2.schoolAdapters")
                }
            },
        )
        ImportColorGroupSheet(
            show = showGroupPicker,
            selectedGroupId = prefs?.groupId ?: ImportRandomColorStore.DEFAULT_GROUP_ID,
            onSelect = { groupId ->
                showGroupPicker = false
                prefs = prefs?.copy(groupId = groupId)
                scope.launch { withContext(Dispatchers.IO) { store.setGroupId(groupId) } }
            },
            onDismiss = { showGroupPicker = false },
        )
    }
}

/**
 * 跨路由暂存：**进程级单例**（2026-11-10 第二波修桥）。
 *
 * ## 为什么必须是 object
 *
 * 原先它是 `ShellPageContent` 里的 `remember { ImportShellBridge() }`，而 `ShellPageContent`
 * 由 `entry<ShellRoute.Page>` **每个路由条目各组合一次** ⇒ 入口页与子页各拿一份，
 * 子页写的 `completedImport` 入口页永远读不到（「导入成功后入口页不自关」的根因）。
 * 跨路由的一次性交接件在本仓已有先例：`WarehouseImportHandoff` 也是 object。
 *
 * ## 为什么是「代数」而不是布尔
 *
 * 发布版是 `Navigator.pop(true)` 的**返回值**，天然只对当前入口页生效、不会跨次残留。
 * 进程级单例没有返回值，于是改用代数 + **三态判定**（[ImportEntrySignalLogic.decide]）：
 * 入口页按三态 decide 判定 —— **自己推的子页**（`awaitingMyChild`）且 RESUMED 才 Consume（自关）；
 * **外部推来的子页** `awaitingMyChild=false` → Ignore，推进基线、不消费，代数增长不会
 * 传染给下一次进入的入口页（详见 `ImportCompletionCounter` 与 [ImportEntrySignalLogic]）。
 */
object ImportShellBridge {

    private val counter = ImportCompletionCounter()

    /**
     * 「子页导入成功」代数（只增不减）。
     *
     * 用 Compose 状态承载：入口页在组合里读它，代数一变就重组、由
     * `LaunchedEffect` 消费并自关（被盖住时也在组合里，不会漏）。
     */
    var importGeneration by mutableStateOf(0)
        private set

    /** 子页成功导入并已落盘：通知入口页可以关了（子页自己也会 `onBack`）。 */
    fun markImported() {
        counter.markImported()
        importGeneration = counter.snapshot()
    }
}

@Composable
fun IcsImportHost(
    repository: TimetableRepository,
    onBack: () -> Unit,
    confirmation: ImportConfirmation? = null,
    onImported: (String) -> Unit = {
        ImportShellBridge.markImported()
        onBack()
    },
) {
    FileImportHost(repository, confirmation, isIcs = true, onBack = onBack, onImported = onImported)
}

@Composable
fun SpreadsheetImportHost(
    repository: TimetableRepository,
    onBack: () -> Unit,
    confirmation: ImportConfirmation? = null,
    onImported: (String) -> Unit = {
        ImportShellBridge.markImported()
        onBack()
    },
) {
    FileImportHost(repository, confirmation, isIcs = false, onBack = onBack, onImported = onImported)
}

@Composable
private fun FileImportHost(
    repository: TimetableRepository,
    confirmation: ImportConfirmation?,
    isIcs: Boolean,
    onBack: () -> Unit,
    onImported: (String) -> Unit,
) {
    val session = remember(repository, confirmation) {
        confirmation ?: ImportConfirmation(
            repository, repository.snapshot.activeProfileId ?: TimetableRepository.DEFAULT_PROFILE_ID,
        )
    }
    val snackbar = LocalAppSnackbar.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reader = remember(context) { AndroidImportDocumentReader(context) }
    var busy by remember(session) { mutableStateOf(false) }
    var review by remember(session) { mutableStateOf<FileImportReview?>(null) }
    val target = session.target
    if (target == null) {
        LaunchedEffect(session) {
            snackbar.show(ImportStrings.importFileTargetChanged.text)
            session.cancel()
            onBack()
        }
        return
    }
    val times = remember(session) { TimeSchemePreview(session.baseline) }
    val kind = when (isIcs) {
        true -> "ics"
        false -> "spreadsheet"
    }
    val limit = when (isIcs) {
        true -> IcsImportModel.MAX_FILE_BYTES
        false -> SpreadsheetImportModel.MAX_FILE_BYTES
    }

    suspend fun open(parse: () -> FileImportReview) {
        busy = true
        val result = withContext(Dispatchers.IO) { runCatching(parse) }
        busy = false
        val file = result.getOrElse { error ->
            snackbar.show(ImportServiceMessages.localize(error.message))
            return
        }
        if (file.draft.calendar.originalCourses.isEmpty()) {
            snackbar.show(ImportStrings.importNoCoursesRecognized.text)
            return
        }
        review = file
    }

    fun calendar(text: String): FileImportReview {
        val parsed = IcsImportModel.parseWakeUpSchedule(text)
        return FileImportReview(target, times, parsed.courses, parsed.semesterStart)
    }
    fun spreadsheet(bytes: ByteArray, name: String): FileImportReview {
        val settings = target.settings
        val sections = TimeSchemeLogic.getSchemeById(
            session.baseline.timeSchemes, settings.activeTimeSchemeId,
        )?.sections ?: settings.sections
        val parsed = parseSpreadsheet(bytes, name, settings.copy(sections = sections))
        return FileImportReview(target, times, parsed.courses, warnings = parsed.warnings)
    }
    LaunchedEffect(session) {
        val payload = ShellExternalEntryHub.consumeImport(kind)
        if (payload is ShellExternalEntry.ImportPayload.Ics) open { calendar(payload.text) }
        if (payload is ShellExternalEntry.ImportPayload.Spreadsheet) open { spreadsheet(payload.bytes, payload.fileName) }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            Trail.action("import_picker", phase = "result", result = "cancelled")
            return@rememberLauncherForActivityResult
        }
        Trail.action("import_picker", phase = "result", result = "selected")
        busy = true
        scope.launch {
            val read = withContext(Dispatchers.IO) { reader.read(uri, limit.toLong()) }
            busy = false
            when (read) {
                is AndroidImportDocumentReader.Result.TooLarge -> snackbar.show(
                    ImportStrings.importFileTooLarge.filled("size", ImportFlowModel.formatSizeLimit(limit)),
                )
                is AndroidImportDocumentReader.Result.ReadFailed -> snackbar.show(ImportStrings.importFileReadFailed.text)
                is AndroidImportDocumentReader.Result.Bytes -> open {
                    when (isIcs) {
                        true -> calendar(String(read.bytes, Charsets.UTF_8))
                        false -> spreadsheet(read.bytes, read.fileName.orEmpty())
                    }
                }
            }
        }
    }
    val file = review
    if (file != null) {
        FileReviewHost(file, session, onBack = { review = null }, onImported = onImported)
        return
    }
    fun leave() {
        session.cancel()
        onBack()
    }
    BackHandler(onBack = ::leave)
    if (isIcs) {
        IcsImportPage(
            viewState = IcsImportViewState(busy, target.name),
            onBack = ::leave,
            onChooseFile = { launcher.launch(ImportFlowModel.ICS_MIME_TYPES.toTypedArray()) },
        )
        return
    }
    val sharer = remember(context) { AndroidImportTemplateSharer(context) }
    var sharing by remember { mutableStateOf(false) }
    SpreadsheetImportPage(
        viewState = SpreadsheetImportViewState(busy, sharing, target.name),
        onBack = ::leave,
        onDownloadTemplate = {
            sharing = true
            scope.launch {
                val outcome = withContext(Dispatchers.IO) {
                    sharer.shareTemplate(ImportStrings.downloadSpreadsheetTemplateAction.text)
                }
                sharing = false
                if (outcome is AndroidImportTemplateSharer.Outcome.Failed) snackbar.show(ImportStrings.saveFailed.text)
            }
        },
        onChooseFile = { launcher.launch(ImportFlowModel.SPREADSHEET_MIME_TYPES.toTypedArray()) },
    )
}

@Composable
private fun FileReviewHost(
    file: FileImportReview,
    session: ImportConfirmation,
    onBack: () -> Unit,
    onImported: (String) -> Unit,
) {
    val snackbar = LocalAppSnackbar.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember(file) { mutableStateOf(file.draft) }
    var warnings by remember(file) { mutableStateOf(file.warnings.isNotEmpty()) }
    var choosing by remember(file) { mutableStateOf(file.differences.isNotEmpty()) }
    var capacity by remember { mutableStateOf<ImportReviewConfirmation?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun save(event: ImportReviewConfirmation) {
        if (saving) return
        saving = true
        val op = Trail.currentOperation() ?: Trail.nextOperation()
        Trail.action("import", phase = "start", result = "observed", operation = op)
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val prefs = ImportRandomColorStore(PrefsKeyValueStore(context)).snapshot()
                val colored = ImportFlowModel.coursesWithOptionalRandomColors(event.courses, prefs)
                Trail.during(op) { session.confirm(event.copy(courses = colored), prefs.enabled) }
            }
            saving = false
            val outcome = when (result) {
                is ImportConfirmation.Result.Applied -> "empty".takeIf { result.importedCount == 0 } ?: "applied"
                is ImportConfirmation.Result.Rejected, is ImportConfirmation.Result.Failed -> "failed"
                ImportConfirmation.Result.Unavailable -> "already_running"
            }
            Trail.action("import", phase = "result", result = outcome, operation = op)
            when (result) {
                is ImportConfirmation.Result.Applied -> {
                    snackbar.show(ImportSharedModel.buildImportResultMessage(
                        result.importedCount, event.mode == ImportReviewMode.Replace, file.warnings.size,
                    ))
                    onImported(result.profileId)
                }
                is ImportConfirmation.Result.Rejected -> snackbar.show(ImportStrings.importFileTargetChanged.text)
                is ImportConfirmation.Result.Failed -> snackbar.show(ImportStrings.saveFailed.text)
                ImportConfirmation.Result.Unavailable -> Unit
            }
        }
    }

    ImportReviewPage(
        draft = draft,
        onDraftChange = { draft = it },
        onBack = {
            if (saving) return@ImportReviewPage
            if (file.differences.isEmpty() || choosing) return@ImportReviewPage onBack()
            choosing = true
        },
        onConfirm = { event ->
            when (ImportFlowModel.needsSectionExpansion(draft.sections, draft.requiredMaxSection)) {
                true -> capacity = event
                false -> save(event)
            }
        },
    )
    ImportSpreadsheetWarningsDialog(
        show = warnings,
        warnings = remember(file) { file.warnings.map(ImportServiceMessages::localize) },
        onContinue = { warnings = false },
        onDismiss = onBack,
    )
    file.differences.firstOrNull()?.let { difference ->
        fun choose(keep: Boolean) {
            draft = file.chooseTime(draft, keep)
            choosing = false
        }
        GlassDialog(
            backdrop = LocalQingyuPageBackdrop.current,
            insideMargin = DpSize(16.dp, 16.dp),
            show = choosing && !warnings,
            title = ImportStrings.importFileMismatch.filled("count", file.differences.size),
            onDismissRequest = onBack,
        ) {
            val course = difference.course
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(course.name)
                ImportActionButton(
                    ImportStrings.importKeepFileTime.text + " · " + SectionTime(course.startTime, course.endTime).displayText,
                    onClick = { choose(true) },
                )
                val scheduled = difference.scheduled?.displayText ?: ImportStrings.importReviewEstimated.text
                ImportActionButton(
                    ImportStrings.importFollowTimetable.text + " · " + scheduled,
                    onClick = { choose(false) },
                    secondary = true,
                )
            }
        }
    }
    ImportCapacityDialog(
        show = capacity != null,
        currentSectionCount = draft.sections.size,
        requiredSectionCount = draft.requiredMaxSection,
        onCancel = { capacity = null },
        onAutoFill = {
            capacity?.let(::save)
            capacity = null
        },
    )
}

/** csv 走模型自带的编码探测；xlsx 先解容器再走同一条 `parseRows`。 */
private fun parseSpreadsheet(
    bytes: ByteArray,
    fileName: String,
    settings: TimetableSettings,
): SpreadsheetImportResult {
    if (ImportFlowModel.isXlsxFile(fileName)) {
        return SpreadsheetImportModel.parseRows(
            rows = XlsxSheetDecoder.decodeFirstSheet(bytes),
            fileName = fileName,
            settings = settings,
        )
    }
    return SpreadsheetImportModel.parseBytes(bytes, fileName, settings)
}
