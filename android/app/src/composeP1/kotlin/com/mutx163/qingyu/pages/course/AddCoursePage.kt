package com.mutx163.qingyu.pages.course

import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.TextFieldLineLimits

import com.mutx163.qingyu.components.LocalAppSnackbar
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import com.mutx163.qingyu.components.LocalQingyuBackButtonGlass
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuColorPickerDialog
import com.mutx163.qingyu.components.QingyuGlassIconButton
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.components.rememberSheetMaxHeight
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.CourseNature
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.pages.import.ImportConfirmation
import com.mutx163.qingyu.pages.import.ImportReviewDraft
import com.mutx163.qingyu.pages.import.ImportReviewPage
import com.mutx163.qingyu.pages.import.ImportStrings
import com.mutx163.qingyu.pages.import.ImportWeekAlignment
import com.mutx163.qingyu.pages.import.ImportWeekAlignment.SemesterStart
import com.mutx163.qingyu.app.TimeSchemePreview
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** 颜色选择盘（与 AddScheduleItemPage 同一套十色盘；Dart 侧走共享的 course_palette_sheet）。 */
private val kCourseColorPalette = listOf(
    "#6366F1", "#0EA5E9", "#2196F3", "#8B5CF6", "#D946EF",
    "#F97316", "#22C55E", "#14B8A6", "#EF4444", "#F59E0B",
)

/** 返回、切课和侧栏导航共用当前表单的放弃确认。 */
class CourseDraftState(val reloadEditor: () -> Unit = {}) {
    var dirty by mutableStateOf(false)
    var pendingAction by mutableStateOf<(() -> Unit)?>(null)
        private set

    fun requestLeave(action: () -> Unit) {
        if (!dirty) return action()
        pendingAction = action
    }

    fun cancel() {
        pendingAction = null
    }

    fun discard() {
        val action = pendingAction ?: return
        pendingAction = null
        dirty = false
        action()
    }
}

/**
 * 添加 / 编辑课程页 · Compose 渲染层（Phase 3 · P3-D1）。
 *
 * 对应 Flutter `lib/screens/add_course_screen.dart`（2239 行）：
 * - 顶栏：返回（改过内容先问「放弃修改？」）、保存、编辑态整课删除菜单
 * - 课程信息：课名、简称和默认教师、地点直接输入，其余设置折叠在「更多信息」
 * - 上课安排：先展示各条摘要，展开后编辑，添加入口放在分组标题旁
 * - 周选择弹层：连续周（起止周 + 单双周）/ 自定义周（网格 + 全选/单周/双周）
 *
 * **构造参数镜像 Dart `AddCourseScreen` 的两参语义，互不顶替**
 * （`TimetableFormPagesCatalog.courseForm` 按这组名字接线）：
 * - [initialCourse] + [courseGroup] 都为空 → 新建；
 * - 只给 [initialCourse] → 编辑那门课（Dart `widget.course` 的单课编辑入口）；
 * - 给 [courseGroup]（可再带 [initialCourse] 指定被点的课排第一）→ 组编辑
 *   （Dart `widget.courseGroup` + `widget.initialCourse`）。
 *
 * **不做业务计算**：周次集合运算、校验、默认值、保存载荷全部来自
 * [AddCourseFormLogic] / [AddCourseWeekDraftLogic]，本文件只把状态摊到屏上。
 *
 * 与 Dart 的已知差异（真机对照前先读）：
 * - 教师/教室：默认值可直接输入，历史候选和单条安排走共享 [CourseFieldPickerSheet]（发布版 `showCourseFieldPickerSheet`，
 *   候选由壳用 `CourseFieldSuggestionLogic` 从课程 + 日程算好注入）；星期用行内下拉，节次用双列滚轮，周次用网格弹层。
 * - 「沿用已有课程」（2026-11-10 已建）与「时间模板」行（同一批补上）：两者都需要
 *   provider 数据，现由壳经 [courseTemplates] / [timeSchemes] 注入；条目上的
 *   `timeSchemeIdOverride` 由模型层原样穿透，本页只负责选择与回写。
 * - 校验失败在 Dart 是 toast；这里用页内错误条（同一份文案键）。
 * - 钟点解析必须由壳层经 [clockResolver] 注入（Dart `_resolveEntryTimeScheme` →
 *   `CourseDomain.editCourseClock`），页面不猜时间。
 */
@Composable
fun AddCoursePage(
    initialCourse: Course? = null,
    courseGroup: CourseGroup? = null,
    initialWeek: Int? = null,
    initialDayOfWeek: Int? = null,
    initialStartSection: Int? = null,
    initialEndSection: Int? = null,
    /** 可选周次表（Dart `settings.availableWeeks`，1..学期周数）。 */
    availableWeeks: List<Int> = (1..20).toList(),
    /** 全局作息节数（Dart `settings.sectionCount`）。 */
    globalSectionCount: Int = 12,
    /** 条目自身解析出的作息模板节数（Dart `_resolveEntryTimeScheme(...)?.sections.length`）。 */
    entrySchemeSectionCount: (entry: AddCourseScheduleEntryData, location: String) -> Int? = { _, _ -> null },
    /** 时间模板生效解析（发布版 `_resolveEntryTimeScheme`）：行内钟点 + 弹层来源副题 + 候选节数。 */
    entryTimeSchemeInfo: (entry: AddCourseScheduleEntryData, location: String) -> AddCourseEntryTimeSchemeInfo? = { _, _ -> null },
    /** 课表里已有的课程：新建态「沿用已有课程」的候选（发布版 `provider.courseGroups` 的拍平视图）。 */
    courseTemplates: List<Course> = emptyList(),
    /** 教师候选（发布版 `provider.uniqueTeachers` 的对位；壳用 CourseFieldSuggestionLogic 算）。 */
    teacherSuggestions: List<String> = emptyList(),
    /** 地点候选（发布版 `provider.uniqueLocations` 的对位，含日程地点）。 */
    locationSuggestions: List<String> = emptyList(),
    /** 时间模板候选（发布版 `provider.timeSchemes`）；首项「跟随当前课表」写回 null。 */
    timeSchemes: List<TimeScheme> = emptyList(),
    /** 当前生效模板名（`跟随当前课表 · <name>` 里的 name；null = 未知，只显示「跟随当前课表」）。 */
    activeTimeSchemeName: String? = null,
    /** 条目钟点解析（含 `hasCustomTime` 权威钟点回传），保存时逐条调用。 */
    clockResolver: (AddCourseScheduleEntryData) -> AddCourseEntryClock,
    onBack: () -> Unit = {},
    /** 保存载荷交给壳层落盘（provider.addCourse / updateCourseGroup 由壳层按 mode 分派）。 */
    onSave: (AddCourseSavePayload) -> Boolean = { false },
    /** 编辑态删除（组名/单课名由壳层按入口上下文决定）。 */
    onDelete: () -> Unit = {},
    draft: CourseDraftState = remember { CourseDraftState() },
    /** 仅首启、空表续填和新建课表由入口传入同一次确认。 */
    manualConfirmation: ImportConfirmation? = null,
    onManualSaved: (String) -> Unit = { onBack() },
) {
    val appSnackbar = LocalAppSnackbar.current

    val dark = isSystemInDarkTheme()
    val groupData = courseGroup?.let { AddCourseGroupData(name = it.name, courses = it.courses) }
    val isEditing = !AddCourseFormLogic.isCreatingNewCourse(initialCourse, groupData)
    val manual = manualConfirmation.takeUnless { isEditing }
    var review by remember(manual) { mutableStateOf<ImportReviewDraft?>(null) }
    var reviewing by remember(manual) { mutableStateOf(false) }
    val initialState = remember(manual, initialCourse, courseGroup, initialWeek, initialDayOfWeek, initialStartSection, initialEndSection) {
        AddCourseFormLogic.buildInitialState(
            initialWeek = initialWeek ?: 1,
            initialDayOfWeek = initialDayOfWeek ?: 1,
            initialStartSection = initialStartSection ?: 1,
            initialEndSection = initialEndSection,
            initialCourse = initialCourse,
            courseGroup = groupData,
        )
    }

    // ── 表单草稿态（UI 态；业务计算全部在模型层）──
    var moreInfo by remember(initialState) { mutableStateOf(false) }
    var expandedEntryIds by remember(initialState) { mutableStateOf(emptySet<String>()) }
    var latestEntryId by remember(initialState) { mutableStateOf<String?>(null) }
    var pendingRemoval by remember(initialState) { mutableStateOf<ScheduleRemoval?>(null) }
    val listState = rememberLazyListState()
    var sharedName by remember(initialState) { mutableStateOf(initialState.sharedName) }
    var sharedShortName by remember(initialState) { mutableStateOf(initialState.sharedShortName) }
    var sharedTeacher by remember(initialState) { mutableStateOf(initialState.sharedTeacher) }
    var sharedLocation by remember(initialState) { mutableStateOf(initialState.sharedLocation) }
    var sharedDescription by remember(initialState) { mutableStateOf(initialState.sharedDescription) }
    var courseNature by remember(initialState) { mutableStateOf(initialState.courseNature) }
    var selectedColor by remember(initialState) { mutableStateOf(initialState.color) }
    var entries by remember(initialState) { mutableStateOf(initialState.entries) }
    var nameError by remember(initialState) { mutableStateOf<String?>(null) }
    var entryError by remember(initialState) { mutableStateOf<String?>(null) }
    var weekDraftEntryId by remember(initialState) { mutableStateOf<String?>(null) }
    var weekDraft by remember(initialState) { mutableStateOf<AddCourseWeekDraft?>(null) }
    val confirmDiscard = draft.pendingAction != null
    var confirmDelete by remember { mutableStateOf(false) }
    var courseMenuOpen by remember(initialState) { mutableStateOf(false) }
    val courseMenuAnchor = rememberGlassPopupAnchor()
    var courseMenuBackdrop by remember { mutableStateOf<Backdrop?>(null) }
    val courseMenuIcon: @Composable () -> Unit = {
        Icon(
            imageVector = MiuixIcons.Symbol.More.toImageVector(),
            contentDescription = null,
            tint = Color(QingyuTheme.actionIcon(dark)),
        )
    }
    // 「课程颜色」选择行点开的官方取色弹窗；常驻组合，显隐只由它驱动（2026-11-10 十色点阵退役）。
    var colorPickerOpen by remember { mutableStateOf(false) }
    // 「沿用已有课程」候选（按课名分组、名称升序）与选择弹层开关。
    val templateGroups = remember(courseTemplates) { AddCourseTemplateLogic.groups(courseTemplates) }
    var templatePickerOpen by remember { mutableStateOf(false) }
    // 「已有教师 / 地点」选择弹层：目标是默认值输入框或某条排课记录。
    var fieldPickerTarget by remember { mutableStateOf<CourseFieldPickerTarget?>(null) }
    // 「时间模板」选择弹层当前作用于哪条排课记录（null = 关）。
    var timeSchemePickerEntryId by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    fun markDirty() {
        draft.dirty = true
    }

    fun updateEntry(index: Int, update: (AddCourseScheduleEntryData) -> AddCourseScheduleEntryData) {
        entries = entries.mapIndexed { i, entry -> if (i == index) update(entry) else entry }
        markDirty()
    }

    fun updateSharedTeacher(teacher: String) {
        sharedTeacher = teacher
        entries = AddCourseFormLogic.withSharedTeacher(entries, teacher)
        markDirty()
    }

    fun updateSharedLocation(location: String) {
        sharedLocation = location
        entries = AddCourseFormLogic.withSharedLocation(entries, location)
        markDirty()
    }

    /**
     * 沿用已有课程：六字段回填 + 每条排课记录的教师/地点同步；**不搬排课时间表**
     * （发布版 `_applyCourseTemplate`：只改共享信息与条目教师/地点，星期/节次/周次原样）。
     */
    fun applyTemplate(course: Course) {
        val fill = AddCourseTemplateLogic.fillFor(course)
        sharedName = fill.name
        sharedShortName = fill.shortName
        sharedTeacher = fill.teacher
        sharedLocation = fill.location
        sharedDescription = fill.description
        courseNature = fill.courseNature
        selectedColor = fill.color
        entries = AddCourseTemplateLogic.fillEntries(entries, course)
        nameError = null
        markDirty()
    }

    fun save() {
        val nameIssue = AddCourseFormLogic.validateCourseName(sharedName)
        if (nameIssue != null) {
            nameError = nameIssue
            entryError = null
            return
        }
        nameError = null
        entries.forEachIndexed { index, entry ->
            if (AddCourseFormLogic.validateEntry(entry) != null) {
                entryError = AddCourseFormLogic.entryWeeksErrorMessage(index)
                return
            }
        }
        entryError = null
        val payload = AddCourseFormLogic.buildSavePayload(
            initialCourse = initialCourse,
            courseGroup = courseGroup?.let { AddCourseGroupData(name = it.name, courses = it.courses) },
            name = sharedName,
            shortName = sharedShortName,
            description = sharedDescription,
            color = selectedColor,
            courseNature = courseNature,
            entries = entries,
            clockResolver = clockResolver,
        )
        if (manual == null) {
            if (onSave(payload)) draft.dirty = false
            return
        }
        val target = manual.target ?: return appSnackbar.show(AddCourseStrings.saveFailed.text)
        val previous = review
        review = previous?.copy(
            calendar = previous.calendar.copy(originalCourses = payload.courses),
            editingCalendar = false,
        )
            ?: ImportReviewDraft(
                target = target,
                calendar = ImportWeekAlignment.Draft(
                    originalCourses = payload.courses,
                    semesterStart = target.settings.semesterStartDate?.let(SemesterStart::UserConfirmed)
                        ?: SemesterStart.Missing,
                    semesterWeekCount = target.settings.semesterWeekCount,
                ),
                times = TimeSchemePreview(manual.baseline),
                manual = true,
            )
        reviewing = true
    }

    fun requestBack() {
        draft.requestLeave {
            manual?.cancel()
            onBack()
        }
    }

    if (reviewing && manual != null && !confirmDiscard) {
        ImportReviewPage(
            draft = requireNotNull(review),
            onDraftChange = { review = it },
            onBack = { reviewing = false },
            onConfirm = { event ->
                when (val result = manual.confirm(event)) {
                    is ImportConfirmation.Result.Applied -> {
                        draft.dirty = false
                        onManualSaved(result.profileId)
                    }
                    is ImportConfirmation.Result.Rejected,
                    is ImportConfirmation.Result.Failed -> appSnackbar.show(AddCourseStrings.saveFailed.text)
                    ImportConfirmation.Result.Unavailable -> Unit
                }
            },
        )
        return
    }

    // 系统返回手势与顶栏返回键同一判据：改过内容先问一句（Dart PopScope）。
    BackHandler(enabled = (draft.dirty || manual != null) && weekDraft == null && pendingRemoval == null) {
        requestBack()
    }

    val weekCount = review?.calendar?.semesterWeekCount ?: manual?.target?.settings?.semesterWeekCount
    val formWeeks = remember(weekCount, availableWeeks) { weekCount?.let { (1..it).toList() } ?: availableWeeks }
    val pageTitle = if (isEditing) AddCourseStrings.editCourseTitle.text else AddCourseStrings.addCourseTitle.text

    // 页面骨架走共享件（R1）：折叠大标题、顶栏玻璃、返回键与动作键的玻璃圆底、
    // 动作键间距全由骨架统一注入；本页只保留业务动作，不再手拼 Scaffold + TopAppBar。
    QingyuPageScaffold(
        title = pageTitle,
        onBack = ::requestBack,
        actions = {
            QingyuGlassIconButton(
                onClick = ::save,
                contentDescription = AddCourseStrings.saveAction.text,
                icon = MiuixIcons.Symbol.Ok.toImageVector(),
                tint = Color(QingyuTheme.actionIcon(dark)),
            )
            if (isEditing) {
                val menuBackdrop = LocalQingyuPageBackdrop.current
                QingyuGlassIconButton(
                    onClick = {
                        courseMenuBackdrop = menuBackdrop
                        courseMenuOpen = true
                    },
                    contentDescription = AddCourseStrings.moreActionsTooltip.text,
                    icon = MiuixIcons.Symbol.More.toImageVector(),
                    modifier = Modifier.glassPopupAnchor(
                        anchor = courseMenuAnchor,
                        cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                        floating = LocalQingyuBackButtonGlass.current,
                    ),
                    content = {
                        Box(Modifier.glassPopupAnchorContent(courseMenuAnchor)) { courseMenuIcon() }
                    },
                )
            }
        },
    ) {
        // 主滚动统一走共享套件（R2）；横向留白按配方由每个块自己带 12dp，
        // 不放进 contentPadding（否则滚动条内缩、也偏离 28dp 文字轴线）。
        QingyuPageList(
            innerPadding = innerPadding,
            state = listState,
            modifier = Modifier.imePadding(),
            scrollBehavior = scrollBehavior,
            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ── 校验错误横幅：名称错误已经在字段下方就地提示，顶部只承接
            // 可能滚出屏幕的「排课条目」错误（两条都挂会让同一句话出现两遍）──
            val pageError = entryError
            if (!pageError.isNullOrEmpty()) {
                item(key = "error") {
                    QingyuCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = QingyuPageCardMargin),
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Info.toImageVector(),
                                contentDescription = null,
                                tint = Color(QingyuTheme.error(dark)),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = pageError,
                                style = MiuixTheme.textStyles.body2,
                                color = Color(QingyuTheme.error(dark)),
                            )
                        }
                    }
                }
            }

            item(key = "shared_info") {
                QingyuCard(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin),
                    insideMargin = QingyuCardDefaults.ContentInsideMargin,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CourseNameField(
                            value = sharedName,
                            onValueChange = {
                                sharedName = it
                                nameError = null
                                markDirty()
                            },
                            label = AddCourseStrings.courseNameLabel.text,
                            helper = AddCourseStrings.courseNameHelper.text,
                            error = nameError,
                            actionLabel = AddCourseStrings.reuseExistingCourseLabel.text,
                            showAction = !isEditing,
                            onAction = {
                                if (templateGroups.isEmpty()) {
                                    appSnackbar.show(AddCourseStrings.noTemplateCoursesHint.text)
                                    return@CourseNameField
                                }
                                templatePickerOpen = true
                            },
                        )
                        CourseNameField(
                            value = sharedShortName,
                            onValueChange = {
                                sharedShortName = it
                                markDirty()
                            },
                            label = AddCourseStrings.courseShortNameOptional.text,
                            helper = AddCourseStrings.courseShortNameHelper.text,
                            actionLabel = AddCourseStrings.courseShortNameAutoFillAction.text,
                            onAction = {
                                val auto = AddCourseFormLogic.autofillShortName(sharedName)
                                if (auto.isEmpty()) return@CourseNameField
                                sharedShortName = auto
                                markDirty()
                            },
                        )
                        val sharedTeacherInputState = rememberTextFieldState(sharedTeacher)
                        val sharedTeacherInputStateValue by rememberUpdatedState(sharedTeacher)
                        val sharedTeacherInputStateChange by rememberUpdatedState<(String) -> Unit>(::updateSharedTeacher)
                        LaunchedEffect(sharedTeacher) {
                            if (sharedTeacher != sharedTeacherInputState.text.toString()) sharedTeacherInputState.setTextAndPlaceCursorAtEnd(sharedTeacher)
                        }
                        LaunchedEffect(sharedTeacherInputState) {
                            snapshotFlow { sharedTeacherInputState.text.toString() }.collect {
                                if (it != sharedTeacherInputStateValue) sharedTeacherInputStateChange(it)
                            }
                        }
                        TextField(
                            lineLimits = TextFieldLineLimits.SingleLine,
                            state = sharedTeacherInputState,
                            label = AddCourseStrings.courseDefaultTeacher.text,
                            modifier = Modifier.fillMaxWidth(),
                            trailingIcon = {
                                IconButton(
                                    onClick = { fieldPickerTarget = CourseFieldPickerTarget.Shared(teacher = true) },
                                    modifier = Modifier.semantics {
                                        contentDescription = AddCourseStrings.selectTeacherTitle.text
                                    },
                                ) {
                                    CourseFormExpandIcon(expanded = false)
                                }
                            },
                        )
                        val sharedLocationInputState = rememberTextFieldState(sharedLocation)
                        val sharedLocationInputStateValue by rememberUpdatedState(sharedLocation)
                        val sharedLocationInputStateChange by rememberUpdatedState<(String) -> Unit>(::updateSharedLocation)
                        LaunchedEffect(sharedLocation) {
                            if (sharedLocation != sharedLocationInputState.text.toString()) sharedLocationInputState.setTextAndPlaceCursorAtEnd(sharedLocation)
                        }
                        LaunchedEffect(sharedLocationInputState) {
                            snapshotFlow { sharedLocationInputState.text.toString() }.collect {
                                if (it != sharedLocationInputStateValue) sharedLocationInputStateChange(it)
                            }
                        }
                        TextField(
                            lineLimits = TextFieldLineLimits.SingleLine,
                            state = sharedLocationInputState,
                            label = AddCourseStrings.courseDefaultLocation.text,
                            modifier = Modifier.fillMaxWidth(),
                            trailingIcon = {
                                IconButton(
                                    onClick = { fieldPickerTarget = CourseFieldPickerTarget.Shared(teacher = false) },
                                    modifier = Modifier.semantics {
                                        contentDescription = AddCourseStrings.selectLocationTitle.text
                                    },
                                ) {
                                    CourseFormExpandIcon(expanded = false)
                                }
                            },
                        )
                    }
                }
            }

            item(key = "course_details") {
                QingyuCard(modifier = Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    BasicComponent(
                        title = AddCourseStrings.courseMoreInfo.text,
                        summary = if (moreInfo) null else AddCourseStrings.courseMoreInfoSummary.text,
                        endActions = { CourseFormExpandIcon(moreInfo) },
                        role = Role.Button,
                        onClick = { moreInfo = !moreInfo },
                    )
                    if (moreInfo) {
                        val natureOptions = listOf(
                            CourseNature.REQUIRED to AddCourseStrings.courseNatureRequired.text,
                            CourseNature.ELECTIVE to AddCourseStrings.courseNatureElective.text,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassDropdownPreference(
                                backdrop = LocalQingyuPageBackdrop.current,
                                modifier = Modifier.weight(1f),
                                items = natureOptions.map { it.second },
                                selectedIndex = natureOptions.indexOfFirst { it.first == courseNature },
                                title = AddCourseStrings.courseNatureLabel.text,
                                onSelectedIndexChange = { index ->
                                    natureOptions.getOrNull(index)?.let { (nature, _) ->
                                        courseNature = nature
                                        markDirty()
                                    }
                                },
                            )
                            BasicComponent(
                                modifier = Modifier.weight(1f),
                                title = AddCourseStrings.courseColorTitle.text,
                                endActions = {
                                    Box(
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(parseCourseColor(selectedColor, MiuixTheme.colorScheme.primary))
                                            .border(1.dp, Color(QingyuTheme.outline(dark)), RoundedCornerShape(5.dp)),
                                    )
                                },
                                onClick = { colorPickerOpen = true },
                            )
                        }
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            val sharedDescriptionInputState = rememberTextFieldState(sharedDescription)
                            val sharedDescriptionInputStateValue by rememberUpdatedState(sharedDescription)
                            val sharedDescriptionInputStateChange by rememberUpdatedState<(String) -> Unit>({
                                sharedDescription = it
                                markDirty()
                            })
                            LaunchedEffect(sharedDescription) {
                                if (sharedDescription != sharedDescriptionInputState.text.toString()) sharedDescriptionInputState.setTextAndPlaceCursorAtEnd(sharedDescription)
                            }
                            LaunchedEffect(sharedDescriptionInputState) {
                                snapshotFlow { sharedDescriptionInputState.text.toString() }.collect {
                                    if (it != sharedDescriptionInputStateValue) sharedDescriptionInputStateChange(it)
                                }
                            }
                            TextField(
                                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 4),
                                state = sharedDescriptionInputState,
                                label = AddCourseStrings.courseDescriptionOptional.text,
                                useLabelAsPlaceholder = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            item(key = "schedule_section_title") {
                Row(
                    modifier = Modifier.padding(end = QingyuPageCardMargin),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    QingyuSectionTitle(AddCourseStrings.scheduleEntrySingleTitle.text, Modifier.weight(1f))
                    TextButton(
                        text = AddCourseStrings.addScheduleEntryAction.text,
                        colors = ButtonDefaults.textButtonColors(
                            color = Color.Transparent,
                            textColor = MiuixTheme.colorScheme.primary,
                        ),
                        onClick = {
                            val entry = AddCourseFormLogic.nextEntryAfter(entries.lastOrNull(), sharedTeacher, sharedLocation)
                            entries = entries + entry
                            expandedEntryIds = expandedEntryIds + entry.id
                            latestEntryId = entry.id
                            val label = AddCourseStrings.scheduleEntryIndexTitle(entries.size)
                            appSnackbar.show("+ $label · ${entry.timeLabel()}")
                            // 新条目索引要计入上方三项和可选的错误横幅。
                            val headerCount = if (entryError.isNullOrEmpty()) 3 else 4
                            listState.requestScrollToItem(headerCount + entries.lastIndex)
                            markDirty()
                        },
                    )
                }
            }
            entries.forEachIndexed { index, entry ->
                item(key = "schedule_entry_${entry.id}") {
                    val label = AddCourseStrings.scheduleEntryIndexTitle(index + 1)
                    AddCourseEntryFields(
                        entry = entry,
                        newEntryLabel = label.takeIf { entry.id == latestEntryId },
                        expanded = entry.id in expandedEntryIds,
                        onToggle = {
                            if (entry.id == latestEntryId) latestEntryId = null
                            expandedEntryIds = if (entry.id in expandedEntryIds) {
                                expandedEntryIds - entry.id
                            } else {
                                expandedEntryIds + entry.id
                            }
                        },
                        modifier = Modifier.padding(horizontal = QingyuPageCardMargin),
                        availableWeeks = formWeeks,
                        globalSectionCount = review?.sections?.size ?: globalSectionCount,
                        entrySchemeSectionCount = entrySchemeSectionCount,
                        clockResolver = clockResolver,
                        onDayOfWeekChange = { day -> updateEntry(index) { it.copy(dayOfWeek = day) } },
                        onSectionsChange = { draft -> updateEntry(index) { draft } },
                        onOpenTeacherPicker = {
                            fieldPickerTarget = CourseFieldPickerTarget.Entry(index = index, teacher = true)
                        },
                        onOpenLocationPicker = {
                            fieldPickerTarget = CourseFieldPickerTarget.Entry(index = index, teacher = false)
                        },
                        timeSchemeValue = entryTimeSchemeValue(
                            info = entryTimeSchemeInfo(entry, entry.location),
                            activeTimeSchemeName = activeTimeSchemeName,
                        ),
                        onOpenTimeSchemePicker = { timeSchemePickerEntryId = entry.id },
                        onOpenWeekPicker = {
                            weekDraftEntryId = entry.id
                            weekDraft = AddCourseWeekDraftLogic.fromEntry(entry)
                        },
                        canRemove = entries.size > 1,
                        onRemoveEntry = { time, summary ->
                            pendingRemoval = ScheduleRemoval(entry.id, "$label · $time", summary)
                        },
                    )
                }
            }
        }
    }

    val removal = rememberLastNonNull(pendingRemoval)
    CourseDeleteConfirmSheet(
        show = pendingRemoval != null,
        title = AddCourseStrings.courseRemoveScheduleEntry.text,
        message = removal?.let { "${it.title}\n${it.summary}" }.orEmpty(),
        onDismiss = { pendingRemoval = null },
        onConfirm = {
            val target = pendingRemoval ?: return@CourseDeleteConfirmSheet
            pendingRemoval = null
            entries = entries.filterNot { it.id == target.id }
            expandedEntryIds = expandedEntryIds - target.id
            if (latestEntryId == target.id) latestEntryId = null
            entryError = null
            markDirty()
            appSnackbar.show(AddCourseStrings.deletedCourseMessage.filled("name", target.title))
        },
    )

    // ── 周选择弹层（草稿状态机在 AddCourseWeekDraftLogic）──
    // 常驻组合：显隐只由 `show` 驱动，不靠 `weekDraft` 是否为空来挂载；
    // 退场动画期间的草稿内容由弹层内部的 `rememberLastNonNull` 钉住。
    AddCourseWeekPickerDialog(
        draftOrNull = weekDraft,
        show = weekDraft != null && weekDraftEntryId != null,
        availableWeeks = formWeeks,
        dark = dark,
        onDraftChange = { weekDraft = it },
        onDismiss = {
            weekDraft = null
            weekDraftEntryId = null
        },
        onConfirm = { confirmed ->
            val entryIndex = weekDraftEntryId?.let { id -> entries.indexOfFirst { it.id == id } } ?: -1
            if (entryIndex >= 0) {
                updateEntry(entryIndex) { AddCourseWeekDraftLogic.applyToEntry(it, confirmed) }
            }
            weekDraft = null
            weekDraftEntryId = null
        },
    )

    // 常驻组合（2026-11-04 弹层债收口）：显隐只由 `show` 驱动。原先 `if (confirmDiscard)`
    // 在状态置 false 的同一帧把整棵 OverlayDialog 摘出组合，官方退场动画
    // （miuix 0.9.4 `DialogLayout` 的 fadeOut + scaleOut + slideOut）一次都播不出来。
    Box(Modifier.fillMaxSize()) {
        GlassTransformPopup(
            show = courseMenuOpen,
            anchor = courseMenuAnchor,
            anchorContent = courseMenuIcon,
            backdrop = courseMenuBackdrop,
            onDismissRequest = { courseMenuOpen = false },
        ) {
            GlassPopupItem(
                text = AddCourseStrings.deleteCourseTitle.text,
                contentColor = MiuixTheme.colorScheme.error,
                enabled = courseMenuOpen,
                onClick = {
                    courseMenuOpen = false
                    confirmDelete = true
                },
            )
        }
    }

    // 标题/正文均为常量文案，退场期间没有会被清空的数据，无需 `rememberLastNonNull`。
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        insideMargin = DpSize(16.dp, 16.dp),
        show = confirmDiscard,
        title = AddCourseStrings.courseFormDiscardTitle.text,
        summary = AddCourseStrings.courseFormDiscardMessage.text,
        onDismissRequest = draft::cancel,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            // 12dp：发布版 HyperosDialog 的动作行间距（`hyperos_dialog.dart` 两颗按钮之间）。
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            top.yukonga.miuix.kmp.basic.Button(
                onClick = draft::cancel,
                modifier = Modifier.weight(1f),
            ) {
                Text(text = AddCourseStrings.cancelAction.text)
            }
            top.yukonga.miuix.kmp.basic.Button(
                onClick = draft::discard,
                modifier = Modifier.weight(1f),
                colors = top.yukonga.miuix.kmp.basic.ButtonDefaults.buttonColors(
                    color = Color(QingyuTheme.error(dark)),
                    contentColor = Color(QingyuTheme.onError(dark)),
                ),
            ) {
                Text(text = AddCourseStrings.courseFormDiscardAction.text)
            }
        }
    }

    // 删除确认弹层常驻组合（`show` 由实时状态驱动，关闭不再整棵摘出组合）。
    // 材质走官方 GlassDialog：与顶栏共用页面录像带，无采样源时官方自动退回底色面板。
    val deleteTargetName = courseGroup?.name ?: initialCourse?.name.orEmpty()
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        show = confirmDelete && isEditing,
        onDismissRequest = { confirmDelete = false },
        title = AddCourseStrings.deleteCourseTitle.text,
        summary = AddCourseStrings.confirmDeleteCourseMessage.filled("name", deleteTargetName),
        insideMargin = DpSize(16.dp, 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            // 12dp：与放弃修改框 / 发布版 HyperosDialog 的动作行同一间距。
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            top.yukonga.miuix.kmp.basic.Button(
                onClick = { confirmDelete = false },
                modifier = Modifier.weight(1f),
            ) {
                Text(text = AddCourseStrings.cancelAction.text)
            }
            top.yukonga.miuix.kmp.basic.Button(
                onClick = {
                    confirmDelete = false
                    onDelete()
                },
                modifier = Modifier.weight(1f),
                colors = top.yukonga.miuix.kmp.basic.ButtonDefaults.buttonColors(
                    color = Color(QingyuTheme.error(dark)),
                    contentColor = Color(QingyuTheme.onError(dark)),
                ),
            ) {
                Text(text = AddCourseStrings.deleteAction.text)
            }
        }
    }

    // 沿用已有课程弹层：常驻组合、显隐只由 `show` 驱动（与全仓弹层口径一致）。
    AddCourseTemplatePickerSheet(
        show = templatePickerOpen,
        groups = templateGroups,
        dark = dark,
        onPick = { group ->
            templatePickerOpen = false
            applyTemplate(group.course)
        },
        onDismiss = { templatePickerOpen = false },
    )

    // 「已有教师 / 地点」弹层：常驻组合、显隐只由 `fieldPickerTarget` 驱动。
    // 候选由壳用 `CourseFieldSuggestionLogic` 从课程 + 日程算好传进来；空表时就是纯手输，
    // 不伪造历史（发布版有一份持久记录表，本仓没有——已登记的已知差异）。
    val pickerTarget = rememberLastNonNull(fieldPickerTarget)
    val pickerIsTeacher = when (val target = pickerTarget) {
        is CourseFieldPickerTarget.Shared -> target.teacher
        is CourseFieldPickerTarget.Entry -> target.teacher
        null -> true
    }
    val pickerInitialValue = when (val target = pickerTarget) {
        null -> ""
        is CourseFieldPickerTarget.Shared -> if (target.teacher) sharedTeacher else sharedLocation
        is CourseFieldPickerTarget.Entry -> entries.getOrNull(target.index)?.let { entry ->
            if (target.teacher) entry.teacher else entry.location
        } ?: ""
    }
    CourseFieldPickerSheet(
        show = fieldPickerTarget != null,
        title = if (pickerIsTeacher) {
            AddCourseStrings.selectTeacherTitle.text
        } else {
            AddCourseStrings.selectLocationTitle.text
        },
        label = AddCourseStrings.manualInputLabel.text,
        value = pickerInitialValue,
        suggestions = if (pickerIsTeacher) teacherSuggestions else locationSuggestions,
        confirmLabel = AddCourseStrings.confirmAction.text,
        cancelLabel = AddCourseStrings.cancelAction.text,
        onDismiss = { fieldPickerTarget = null },
        onConfirm = { picked ->
            when (val target = fieldPickerTarget) {
                is CourseFieldPickerTarget.Shared -> {
                    if (target.teacher) updateSharedTeacher(picked) else updateSharedLocation(picked)
                }
                is CourseFieldPickerTarget.Entry -> {
                    updateEntry(target.index) { entry ->
                        if (target.teacher) {
                            entry.copy(teacher = picked, followsSharedTeacher = picked == sharedTeacher)
                        } else {
                            entry.copy(location = picked, followsSharedLocation = picked == sharedLocation)
                        }
                    }
                }
                null -> {}
            }
            fieldPickerTarget = null
        },
    )

    // 「时间模板」弹层：常驻组合、显隐由 `timeSchemePickerEntryId` 驱动。
    // 候选 = 「跟随当前课表」（写回 null）+ `timeSchemes`；不自造模板。
    val timeSchemeEntry = rememberLastNonNull(entries.firstOrNull { it.id == timeSchemePickerEntryId })
    AddCourseTimeSchemeSheet(
        show = timeSchemePickerEntryId != null,
        activeName = activeTimeSchemeName,
        autoSubtitle = timeSchemeEntry?.let { entry ->
            entryTimeSchemeSubtitle(entryTimeSchemeInfo(entry, entry.location))
        },
        schemes = timeSchemes,
        selectedId = timeSchemeEntry?.timeSchemeIdOverride,
        onDismiss = { timeSchemePickerEntryId = null },
        onPick = { schemeId ->
            val targetId = timeSchemePickerEntryId
            val targetIndex = entries.indexOfFirst { it.id == targetId }
            if (targetIndex >= 0) {
                updateEntry(targetIndex) { it.copy(timeSchemeIdOverride = schemeId) }
            }
            timeSchemePickerEntryId = null
        },
    )

    // 十色点阵退役（2026-11-10）：发布版没有点阵，只有一行「课程颜色」选择行；
    // 选色走官方 ColorPicker 弹窗。常驻组合、显隐只由 `show` 驱动（退场动画才播得出来）。
    QingyuColorPickerDialog(
        show = colorPickerOpen,
        initialHex = selectedColor,
        title = AddCourseStrings.courseColorTitle.text,
        cancelLabel = AddCourseStrings.cancelAction.text,
        confirmLabel = AddCourseStrings.confirmAction.text,
        dark = dark,
        onDismiss = { colorPickerOpen = false },
        onConfirm = { hex ->
            selectedColor = hex
            markDirty()
            colorPickerOpen = false
        },
    )
}

// ── 课程名片 / 颜色 / 单条排课卡片 ──────────────────────────────────────────

/** 把课程色解析成 Compose 颜色；用户数据里的坏值回落主题主色，不让整页崩。 */
private fun parseCourseColor(hex: String, fallback: Color): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)

private fun AddCourseScheduleEntryData.timeLabel(): String =
    AddCourseStrings.weekdayName(dayOfWeek) + " · " + AddCourseStrings.sectionRangeText(startSection, endSection)

private data class ScheduleRemoval(val id: String, val title: String, val summary: String)

/** 单条排课记录的输入区（星期 / 起止节次 / 哪些周上 / 条目教师教室 / 删除）。 */
@Composable
private fun AddCourseEntryFields(
    entry: AddCourseScheduleEntryData,
    newEntryLabel: String?,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    availableWeeks: List<Int>,
    globalSectionCount: Int,
    entrySchemeSectionCount: (AddCourseScheduleEntryData, String) -> Int?,
    clockResolver: (AddCourseScheduleEntryData) -> AddCourseEntryClock,
    onDayOfWeekChange: (Int) -> Unit,
    onSectionsChange: (AddCourseScheduleEntryData) -> Unit,
    /** 点「教师」行：由页面统一开「已有教师」弹层（弹层状态在页级，不为此拆第二份）。 */
    onOpenTeacherPicker: () -> Unit,
    onOpenLocationPicker: () -> Unit,
    /** 时间模板行的显示值（含保存后真正会用的钟点；由页面按生效解析算好）。 */
    timeSchemeValue: String,
    /** 点「时间模板」行：由页面统一开模板弹层。 */
    onOpenTimeSchemePicker: () -> Unit,
    onOpenWeekPicker: () -> Unit,
    canRemove: Boolean,
    onRemoveEntry: (time: String, summary: String) -> Unit,
) {
    val weekSummary = AddCourseFormLogic.selectedWeeksSummaryText(
        selectedWeeks = AddCourseFormLogic.selectedWeeksFor(entry),
        availableWeeks = availableWeeks,
        startWeek = entry.startWeek,
        endWeek = entry.endWeek,
        isOddWeek = entry.isOddWeek,
        isEvenWeek = entry.isEvenWeek,
        mode = entry.weekSelectionMode,
    )
    val summary = listOfNotNull(
        weekSummary.takeIf { it.isNotBlank() },
        entry.location.takeIf { it.isNotBlank() },
        entry.teacher.takeIf { !entry.followsSharedTeacher && it.isNotBlank() },
    ).joinToString(" · ")
    val time = entry.timeLabel()
    QingyuCard(modifier = modifier.fillMaxWidth()) {
        BasicComponent(
            title = time,
            titleColor = BasicComponentDefaults.titleColor(
                color = newEntryLabel?.let { MiuixTheme.colorScheme.primary } ?: MiuixTheme.colorScheme.onBackground,
            ),
            summary = newEntryLabel?.let { "+ $it · $summary" } ?: summary,
            endActions = { CourseFormExpandIcon(expanded) },
            role = Role.Button,
            onClick = onToggle,
        )
        if (expanded) {
            val sectionNumbers = AddCourseFormLogic.editableSectionNumbers(
                globalSectionCount = globalSectionCount,
                courseSchemeSectionCount = entrySchemeSectionCount(entry, entry.location),
                currentStartSection = entry.startSection,
                currentEndSection = entry.endSection,
            )
            AddCourseWeekdayField(entry.dayOfWeek, onDayOfWeekChange)
            AddCourseSectionField(entry, sectionNumbers, clockResolver, onSectionsChange)
            // 「哪些周上」行：官方 ArrowPreference，摘要仍走保存校验同一口径。
            ArrowPreference(
                title = AddCourseStrings.scheduleEntryWeeksSectionTitle.text,
                summary = weekSummary,
                onClick = onOpenWeekPicker,
            )
            BasicComponent(
                title = AddCourseStrings.teacherLabel.text,
                endActions = {
                    Text(
                        text = entry.teacher.ifBlank { AddCourseStrings.manualInputLabel.text },
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    )
                },
                onClick = onOpenTeacherPicker,
            )
            BasicComponent(
                title = AddCourseStrings.locationLabel.text,
                endActions = {
                    Text(
                        text = entry.location.ifBlank { AddCourseStrings.manualInputLabel.text },
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                    )
                },
                onClick = onOpenLocationPicker,
            )
            // 时间模板（Dart `_buildEntryTimeSchemeField`）：null = 跟随当前课表，否则覆盖这一条。
            BasicComponent(
                title = AddCourseStrings.timeSchemeLabel.text,
                endActions = {
                    Text(
                        text = timeSchemeValue,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                onClick = onOpenTimeSchemePicker,
            )
            if (canRemove) {
                BasicComponent(
                    title = AddCourseStrings.courseRemoveScheduleEntry.text,
                    titleColor = BasicComponentDefaults.titleColor(
                        color = MiuixTheme.colorScheme.error,
                    ),
                    role = Role.Button,
                    onClick = { onRemoveEntry(time, summary) },
                )
            }
        }
    }
}

@Composable
internal fun AddCourseWeekdayField(dayOfWeek: Int, onDayOfWeekChange: (Int) -> Unit) {
    val weekdayNames = AddCourseStrings.weekdayNames()
    GlassDropdownPreference(
        backdrop = LocalQingyuPageBackdrop.current,
        items = weekdayNames,
        selectedIndex = (dayOfWeek - 1).coerceIn(weekdayNames.indices),
        title = AddCourseStrings.weekdayLabel.text,
        onSelectedIndexChange = { position ->
            (position + 1).takeIf { it in 1..7 }?.let(onDayOfWeekChange)
        },
    )
}

@Composable
internal fun AddCourseSectionField(
    entry: AddCourseScheduleEntryData,
    sectionNumbers: List<Int>,
    clockResolver: (AddCourseScheduleEntryData) -> AddCourseEntryClock,
    onConfirm: (AddCourseScheduleEntryData) -> Unit,
    inlineRange: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    var draft by remember(entry) { mutableStateOf(entry) }
    val range = AddCourseStrings.sectionRangeText(entry.startSection, entry.endSection)
    ArrowPreference(
        title = AddCourseStrings.editSectionsAction.text,
        summary = range.takeUnless { inlineRange },
        endActions = { if (inlineRange) CourseScheduleValue(range) },
        onClick = {
            draft = entry
            open = true
        },
    )
    AddCourseWheelSheet(
        show = open,
        title = AddCourseStrings.editSectionsAction.text,
        summary = entry.originalCourse?.takeIf { open && it.hasCustomTime }?.let { original ->
            val fixed = "${ImportStrings.importReviewFixed.text} · ${original.startTime}-${original.endTime}"
            val proposed = clockResolver(draft)
            if (proposed.hasCustomTime) return@let fixed
            "$fixed\n→ ${AddCourseStrings.timeSchemeLabel.text} · ${proposed.startTime}-${proposed.endTime}"
        },
        onDismiss = { open = false },
        onConfirm = {
            open = false
            if (draft != entry) onConfirm(draft)
        },
    ) {
        SectionWheel(AddCourseStrings.startSectionLabel.text, sectionNumbers, draft.startSection) { section ->
            draft = AddCourseFormLogic.withStartSection(draft, section)
        }
        key(draft.startSection) {
            val endSections = AddCourseFormLogic.endSectionChoices(sectionNumbers, draft.startSection)
            SectionWheel(AddCourseStrings.endSectionLabel.text, endSections, draft.endSection) { section ->
                draft = draft.copy(endSection = section)
            }
        }
    }
}

@Composable
internal fun CourseScheduleValue(value: String) {
    Text(
        text = value,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun RowScope.SectionWheel(
    title: String,
    sections: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = title, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantActions)
        NumberPicker(
            value = sections.indexOf(selected),
            range = sections.indices,
            onValueChange = { onSelect(sections[it]) },
            label = { AddCourseStrings.sectionLabel.filled("section", sections[it]) },
            textStyle = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.SEMIBOLD),
            modifier = Modifier.fillMaxWidth().height(220.dp),
        )
    }
}

@Composable
private fun CourseNameField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    helper: String,
    actionLabel: String,
    onAction: () -> Unit,
    showAction: Boolean = true,
    error: String? = null,
) {
    val action: @Composable () -> Unit = {
        TextButton(
            text = actionLabel,
            onClick = onAction,
            colors = ButtonDefaults.textButtonColors(
                color = Color.Transparent,
                textColor = MiuixTheme.colorScheme.primary,
            ),
            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            textStyle = MiuixTheme.textStyles.footnote1,
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val valueInputState = rememberTextFieldState(value)
        val valueInputStateValue by rememberUpdatedState(value)
        val valueInputStateChange by rememberUpdatedState<(String) -> Unit>(onValueChange)
        LaunchedEffect(value) {
            if (value != valueInputState.text.toString()) valueInputState.setTextAndPlaceCursorAtEnd(value)
        }
        LaunchedEffect(valueInputState) {
            snapshotFlow { valueInputState.text.toString() }.collect {
                if (it != valueInputStateValue) valueInputStateChange(it)
            }
        }
        TextField(
            lineLimits = TextFieldLineLimits.SingleLine,
            state = valueInputState,
            label = label,
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = action.takeIf { showAction },
        )
        Text(
            text = error ?: helper,
            modifier = Modifier.padding(horizontal = 16.dp),
            style = MiuixTheme.textStyles.footnote1,
            color = if (error == null) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.error,
        )
    }
}

@Composable
internal fun CourseFormExpandIcon(expanded: Boolean) {
    Icon(
        imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
        contentDescription = null,
        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
        modifier = Modifier.size(18.dp).rotate(if (expanded) -90f else 90f),
    )
}

/**
 * 「哪些周上」弹层（Dart `_showEntryWeekPickerDialog` 的 Compose 形态）：
 * 模式组 + （范围：起止周 + 单双周组 | 自定义：周网格 + 全选/单周/双周）+ 摘要 + 确认。
 * 确认键按 [AddCourseWeekDraftLogic.canConfirm] 启用——最终周次为空集不许确认。
 *
 * 2026-11-10 按发布版 v2.1.4.1（`add_course_screen.dart:1713-1960`）对齐三处：
 * - 起止周不再走行内下拉，改成**单列滚轮弹层**（Dart `_pickFromNumberWheelSheet` →
 *   `showMiuixNumberPickerSheet`：220dp、title3 w600、「第 N 周」文案、取消 + 确认）；
 *   止周滚轮的下界是当前起周（发布版 `minValue: tempStartWeek`）。
 * - 取消 / 确认钉在滚动区**外面**（Dart 的底部动作行在 ListView 之外）：发布版是全屏子页，
 *   这里收成对话框（正文限高 + 可滚），周次多（53 周 / 大字号）时不必滚到底才能确认。
 * - 动作行间距 12dp、确认主色 / 取消灰底，与发布版 HyperosDialog 同一口径。
 */
@Composable
internal fun AddCourseWeekPickerDialog(
    draftOrNull: AddCourseWeekDraft?,
    show: Boolean,
    availableWeeks: List<Int>,
    dark: Boolean,
    onDraftChange: (AddCourseWeekDraft) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (AddCourseWeekDraft) -> Unit,
) {
    // 退场期快照：`show` 转 false 后宿主把 weekDraft 置空，正文仍要按最后一份草稿渲染。
    val currentDraft = rememberLastNonNull(draftOrNull)
    // 正文 + 动作行的总限高：动作行固定在滚动区外，所以整卡一起限（不是只限列表）。
    val maxCardHeight = rememberSheetMaxHeight(0.72f)
    // 正在滚的「起 / 止」周；null = 滚轮弹层收起。
    var pickingWeekEndpoint by remember { mutableStateOf<AddCourseWeekEndpoint?>(null) }
    val wheelEndpoint = rememberLastNonNull(pickingWeekEndpoint)
    val wheelDraft = currentDraft
    // 止周滚轮的下界是当前起周（发布版 `_pickFromNumberWheelSheet(minValue: tempStartWeek)`），
    // 这样滚轮里根本滚不出「止周 < 起周」；回写时模型层还会再夹一次。
    val wheelWeeks = when (wheelEndpoint) {
        AddCourseWeekEndpoint.END -> {
            availableWeeks.filter { it >= (wheelDraft?.startWeek ?: availableWeeks.first()) }
        }
        else -> availableWeeks
    }.ifEmpty { availableWeeks }

    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        insideMargin = DpSize(16.dp, 16.dp),
        show = show,
        title = AddCourseStrings.weekPickerTitle.text,
        onDismissRequest = onDismiss,
    ) {
        val draft = currentDraft ?: return@GlassDialog
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxCardHeight),
        ) {
            val popupListState = rememberLazyListState()
            val canScrollPopup = popupListState.canScrollBackward || popupListState.canScrollForward
            LazyColumn(
                state = popupListState,
                userScrollEnabled = canScrollPopup,
                modifier = Modifier
                    .fillMaxWidth()
                    // fill = false：内容短时列表只占自身高度，不把对话框撑成空白大板。
                    .weight(1f, fill = false)
                    .scrollEndHaptic()
                    .overScrollVertical(isEnabled = { canScrollPopup }),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AddCourseWeekModeTileGroup(
                            tempMode = draft.mode,
                            dark = dark,
                            onSelect = { nextMode ->
                                onDraftChange(AddCourseWeekDraftLogic.selectMode(draft, nextMode, availableWeeks))
                            },
                        )
                        if (draft.mode == AddCourseWeekSelectionMode.RANGE) {
                            // 起止周 = 发布版 `HyperosPickerField`：行内显示「第 N 周」，点行弹单列滚轮。
                            AddCourseWeekPickerField(
                                label = AddCourseStrings.startWeekLabel.text,
                                value = AddCourseStrings.weekLabel.filled("week", draft.startWeek.toString()),
                                onClick = { pickingWeekEndpoint = AddCourseWeekEndpoint.START },
                            )
                            AddCourseWeekPickerField(
                                label = AddCourseStrings.endWeekLabel.text,
                                value = AddCourseStrings.weekLabel.filled("week", draft.endWeek.toString()),
                                onClick = { pickingWeekEndpoint = AddCourseWeekEndpoint.END },
                            )
                            AddCourseWeekParityTileGroup(
                                isAllWeeks = !draft.isOddWeek && !draft.isEvenWeek,
                                isOddWeek = draft.isOddWeek,
                                isEvenWeek = draft.isEvenWeek,
                                dark = dark,
                                onSelectAll = {
                                    onDraftChange(draft.copy(isOddWeek = false, isEvenWeek = false))
                                },
                                onSelectOdd = {
                                    onDraftChange(draft.copy(isOddWeek = true, isEvenWeek = false))
                                },
                                onSelectEven = {
                                    onDraftChange(draft.copy(isOddWeek = false, isEvenWeek = true))
                                },
                            )
                        } else {
                            // 周网格：每行 5 个（Dart 按宽度 4/5/6 列自适应，先取中档）。
                            availableWeeks.chunked(5).forEach { rowWeeks ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rowWeeks.forEach { week ->
                                        AddCourseWeekGridTile(
                                            week = week,
                                            isSelected = week in draft.customWeeks,
                                            dark = dark,
                                            modifier = Modifier.weight(1f),
                                            onPress = {
                                                onDraftChange(AddCourseWeekDraftLogic.toggleCustomWeek(draft, week))
                                            },
                                        )
                                    }
                                    // 末排不足 5 格时补等宽空位，保持格宽与上面各行一致（Dart GridView 原版行为）。
                                    repeat(5 - rowWeeks.size) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AddCourseChoiceChip(
                                    label = AddCourseStrings.selectAllAction.text,
                                    isSelected = false,
                                    dark = dark,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onDraftChange(AddCourseWeekDraftLogic.selectAllCustom(draft, availableWeeks))
                                    },
                                )
                                AddCourseChoiceChip(
                                    label = AddCourseStrings.selectOddWeeksAction.text,
                                    isSelected = false,
                                    dark = dark,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onDraftChange(AddCourseWeekDraftLogic.selectOddCustom(draft, availableWeeks))
                                    },
                                )
                                AddCourseChoiceChip(
                                    label = AddCourseStrings.selectEvenWeeksAction.text,
                                    isSelected = false,
                                    dark = dark,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        onDraftChange(AddCourseWeekDraftLogic.selectEvenCustom(draft, availableWeeks))
                                    },
                                )
                            }
                        }
                        val selectedWeeks = AddCourseWeekDraftLogic.selectedWeeks(draft)
                        Text(
                            text = AddCourseStrings.selectedWeeksSummary
                                .filled("count", selectedWeeks.size.toString())
                                .filled("weeks", AddCourseFormLogic.formatWeekList(selectedWeeks)),
                            style = MiuixTheme.textStyles.body2,
                            color = Color(QingyuTheme.secondaryText(dark)),
                        )
                    }
                }
            }
            // 动作行钉在滚动区外（发布版底部动作行在 ListView 之外）：周次再多也不用来回滚。
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                top.yukonga.miuix.kmp.basic.Button(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = AddCourseStrings.cancelAction.text)
                }
                top.yukonga.miuix.kmp.basic.Button(
                    onClick = { onConfirm(draft) },
                    // 算出来的周次为空（例如「第 2 周 + 单周」）时不许确认：存进去的课
                    // 任何一周都不出现，却仍计入统计（发布版同一条 `selectedWeeks.isEmpty` 判据）。
                    enabled = AddCourseWeekDraftLogic.canConfirm(draft),
                    modifier = Modifier.weight(1f),
                    colors = top.yukonga.miuix.kmp.basic.ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(text = AddCourseStrings.confirmAction.text)
                }
            }
        }
    }

    // 滚轮弹层在对话框**之后**组合：同一 root scaffold 下后组合者画在上层，
    // 否则会被周次对话框盖住（发布版同样是把 sheet 叠在子页之上）。
    AddCourseWeekWheelSheet(
        show = pickingWeekEndpoint != null,
        title = if (wheelEndpoint == AddCourseWeekEndpoint.END) {
            AddCourseStrings.endWeekLabel.text
        } else {
            AddCourseStrings.startWeekLabel.text
        },
        weeks = wheelWeeks,
        currentWeek = if (wheelEndpoint == AddCourseWeekEndpoint.END) {
            wheelDraft?.endWeek
        } else {
            wheelDraft?.startWeek
        },
        onConfirm = { week ->
            val draft = wheelDraft
            if (draft != null) {
                when (wheelEndpoint) {
                    AddCourseWeekEndpoint.START -> onDraftChange(
                        AddCourseWeekDraftLogic.setStartWeek(draft, week, availableWeeks),
                    )
                    AddCourseWeekEndpoint.END -> onDraftChange(
                        AddCourseWeekDraftLogic.setEndWeek(draft, week, availableWeeks),
                    )
                    null -> Unit
                }
            }
            pickingWeekEndpoint = null
        },
        onDismiss = { pickingWeekEndpoint = null },
    )
}

/** 周次滚轮正在选「起 / 止」哪一端。 */
private enum class AddCourseWeekEndpoint { START, END }

/**
 * 起 / 止周选值行（Dart `HyperosPickerField` 的等价物）：标签 + 行尾取值 + 整行可点。
 *
 * 与 `schedule/AddScheduleItemPage.SchedulePickerField`、`SettingsHolidayHost.DatePickerField`
 * 同一先例：官方 `BasicComponent` 承载，自带 16dp 内边距与官方按压反馈。
 */
@Composable
private fun AddCourseWeekPickerField(label: String, value: String, onClick: () -> Unit) {
    BasicComponent(
        title = label,
        endActions = {
            Text(
                text = value,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
        },
        onClick = onClick,
    )
}

/**
 * 起 / 止周滚轮弹层：与发布版 `showMiuixNumberPickerSheet` 同口径——
 * 底部 sheet、单列 `NumberPicker`（0.9.4 没有跨周列表能力，选项即连续周次区间）、
 * 高 220dp、`title3` + w600、行文案「第 N 周」、取消灰底 + 确认主色、间距 12dp。
 *
 * 不循环：周次是一段区间，滚到底就是边界（发布版 `MiuixFlingNumberPicker` 默认不 wrap）。
 */
@Composable
private fun AddCourseWeekWheelSheet(
    show: Boolean,
    title: String,
    weeks: List<Int>,
    currentWeek: Int?,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    if (weeks.isEmpty()) return
    val range = weeks.first()..weeks.last()
    var week by remember {
        mutableIntStateOf((currentWeek ?: weeks.first()).coerceIn(range))
    }
    LaunchedEffect(show) {
        if (show) {
            week = (currentWeek ?: weeks.first()).coerceIn(range)
        }
    }

    AddCourseWheelSheet(show, title, onDismiss, onConfirm = { onConfirm(week) }) {
        NumberPicker(
            value = week,
            onValueChange = { week = it },
            range = range,
            label = { AddCourseStrings.weekLabel.filled("week", it.toString()) },
            textStyle = MiuixTheme.textStyles.title3.shiftWeight(QingyuWeightDelta.SEMIBOLD),
            modifier = Modifier.weight(1f).height(220.dp),
        )
    }
}

@Composable
private fun AddCourseWheelSheet(
    show: Boolean,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    summary: String? = null,
    wheels: @Composable RowScope.() -> Unit,
) {
    QingyuSheet(
        show = show,
        title = title,
        onDismissRequest = onDismiss,
        // 内容根 Column 自带左右 16dp ⇒ 框架侧横向归零，单边仍是 16，不叠成 32。
        contentPadsHorizontally = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            summary?.let { Text(it, style = MiuixTheme.textStyles.body2) }
            Row(modifier = Modifier.fillMaxWidth(), content = wheels)
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                top.yukonga.miuix.kmp.basic.Button(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = AddCourseStrings.cancelAction.text)
                }
                top.yukonga.miuix.kmp.basic.Button(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    colors = top.yukonga.miuix.kmp.basic.ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(text = AddCourseStrings.confirmAction.text)
                }
            }
        }
    }
}

/**
 * 退场期保留最后一份非空状态（常驻组合配方的一半，与 `TimeSchemeManagementDialogs.kt` 同口径）。
 *
 * 弹层 `show` 转 false 后宿主通常立刻把数据置空；退场动画期间内容 lambda 仍会被组合，
 * 直接读可空入参会闪成空板，所以用 remember 钉住最后一份非空值。
 */
@Composable
private fun <T : Any> rememberLastNonNull(current: T?): T? {
    var shown by remember { mutableStateOf(current) }
    if (current != null) {
        shown = current
    }
    return shown
}

// ── 预览 ──────────────────────────────────────────────────────────────────────
//
// 新建/编辑两态的初值全部由页面自己的模型层现算：`AddCourseFormLogic.buildInitialState(...)`
// 在页面内部被 remember 调用，预览不另写一份表单状态。
// `clockResolver` 是必传项（壳层注入真实作息），预览里给一个不跑真实时钟的常量实现。
//
// `Course` / `AddCourseEntryClock` 用全限定名/同包名：本文件的 import 块按预览约定
// 只允许动三行（`Preview` / `QingyuPageTheme` / 总览布局件），不为预览扩大 import 面。
//
// 高度口径（2026-11-10 用户点名「预览看不到排课区」）：四档整页预览按**整页高度**给画布
// （1800 / 1800 / 1800 / 2200dp，大字号那档按 1.3 倍放宽），AS 里等比缩小能看全页、
// 切「实际大小」可滚。另加一档 400×900 的「5 排课区 1:1」：只画排课段并按原尺寸显示，
// 用来核对卡内下拉行、「哪些周上」摘要与条目删除键——整页缩放后这些细节看不清。

/** 预览用“已有课程”：高等数学，周一 1~2 节，第 1~16 周，已设自定义钟点。 */
internal val previewAddCourseInitial = com.mutx163.qingyu.core.Course(
    id = "course-math",
    name = "高等数学",
    shortName = "高数",
    teacher = "张明",
    location = "示例大学 A101",
    dayOfWeek = 1,
    startSection = 1,
    endSection = 2,
    startTime = "08:00",
    endTime = "09:40",
    startWeek = 1,
    endWeek = 16,
    description = "微积分与级数基础，期中期末各一次考试。",
)

/** 预览用的钟点解析：取作息模板的第 1~2 节钟点，不随系统时间漂。 */
private fun previewAddCourseClockResolver(entry: AddCourseScheduleEntryData): AddCourseEntryClock {
    val start = if (entry.startSection <= 2) "08:00" else "10:00"
    val end = if (entry.endSection <= 2) "09:40" else "11:40"
    return AddCourseEntryClock(startTime = start, endTime = end)
}

// ── 单档：新建 / 编辑 × 亮色 ────────────────────────────────

@Suppress("unused")
@Preview(name = "1 新建课程", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewAddCourseCreate() {
    PreviewAddCourseBody()
}

@Suppress("unused")
@Preview(name = "2 编辑已有课程", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewAddCourseEdit() {
    PreviewAddCourseBody(initialCourse = previewAddCourseInitial)
}

// ── 单档：外观两档（以「编辑」为基准，它内容最全）─────────────────────

@Suppress("unused")
@Preview(name = "3 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewAddCourseDark() {
    PreviewAddCourseBody(initialCourse = previewAddCourseInitial, dark = true)
}

@Suppress("unused")
@Preview(name = "4 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewAddCourseLargeText() {
    PreviewAddCourseBody(initialCourse = previewAddCourseInitial, textScale = 1.3f)
}

/** 一档预览的公共身体：新建 / 编辑 + 外观档位。 */
@Composable
private fun PreviewAddCourseBody(
    initialCourse: com.mutx163.qingyu.core.Course? = null,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        AddCoursePage(
            initialCourse = initialCourse,
            initialWeek = 8,
            initialDayOfWeek = 1,
            initialStartSection = 1,
            availableWeeks = (1..20).toList(),
            globalSectionCount = 12,
            clockResolver = ::previewAddCourseClockResolver,
            onBack = {},
            onSave = { true },
            onDelete = {},
        )
    }
}

/**
 * 「5 整页」：整页高度档。
 *
 * 900 那几档只画一屏，页面下方的**排课区**（星期 / 起止节次 / 哪些周上 / 条目教师教室）
 * 会被画布裁掉——用户点名「预览看不到排课区」就是这件事。这一档按整页高度给画布
 * （1400dp），AS 里等比缩小能看全页、切「实际大小」可滚。
 *
 * 名字按全仓口径用中文（356 个既有预览名都是中文）；`CjkLiteralGateTest` 把预览名里的中文
 * 计入棘轮，本档新增的 1 条已在 `cjk-literal-baseline.txt` 登记（理由：@Preview 名是 IDE
 * 标签、非屏上文案）。
 */
@Suppress("unused")
@Preview(name = "5 整页 1400", showBackground = true, widthDp = 400, heightDp = 1400)
@Composable
private fun PreviewAddCourseFullPage() {
    PreviewAddCourseBody(initialCourse = previewAddCourseInitial)
}

/**
 * 沿用已有课程：课程模板选择弹层（发布版 `widgets/course_template_picker_sheet.dart`）。
 *
 * 一行的名片信息取该组第一门课（Dart `final representative = group.courses.first`）：
 * 36dp 圆角色块 + 12dp 同色圆点、课名 + 教师副标题；点一行即回填。
 * 标题用 `reuseExistingCourseHelper`（「带入这门课已有的信息」），底部一颗取消——
 * 与发布版的 sheet 结构一致。
 */
@Composable
private fun AddCourseTemplatePickerSheet(
    show: Boolean,
    groups: List<AddCourseTemplateGroup>,
    dark: Boolean,
    onPick: (AddCourseTemplateGroup) -> Unit,
    onDismiss: () -> Unit,
) {
    // 发布版 sheet 口径：**内容滚、按钮钉底**——课程多时也不用滚到最后才能取消。
    // 正文自带 LazyColumn ⇒ `contentScrolls = true`，底部让位垫在固定按钮下面。
    val listMaxHeight = rememberSheetMaxHeight(0.52f) // Dart `maxListHeight = 屏高 × 0.52`
    QingyuSheet(
        show = show,
        title = AddCourseStrings.reuseExistingCourseHelper.text,
        onDismissRequest = onDismiss,
        contentScrolls = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = bottomInset),
        ) {
            val popupListState = rememberLazyListState()
            val canScrollPopup = popupListState.canScrollBackward || popupListState.canScrollForward
            LazyColumn(
                state = popupListState,
                userScrollEnabled = canScrollPopup,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = listMaxHeight)
                    .scrollEndHaptic()
                    .overScrollVertical(isEnabled = { canScrollPopup }),
            ) {
                items(groups, key = { it.name }) { group ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(group) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val groupColor = parseCourseColor(
                            group.color,
                            Color(QingyuTheme.primary(dark = dark)),
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(groupColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(groupColor),
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = group.name,
                                style = MiuixTheme.textStyles.main,
                                color = Color(QingyuTheme.primaryText(dark)),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (group.teacher.isNotBlank()) {
                                Text(
                                    text = group.teacher,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = Color(QingyuTheme.secondaryText(dark)),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                text = AddCourseStrings.cancelAction.text,
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
/**
 * 「已有教师 / 地点」弹层当前作用于哪一处：共享信息卡两行，或第 [Entry.index] 条排课记录。
 */
private sealed class CourseFieldPickerTarget {
    /** 共享信息卡：教师（true）/ 地点（false）。 */
    data class Shared(val teacher: Boolean) : CourseFieldPickerTarget()

    /** 第 [index] 条排课记录：教师（true）/ 地点（false）。 */
    data class Entry(val index: Int, val teacher: Boolean) : CourseFieldPickerTarget()
}

/**
 * 「时间模板」行的显示值：**生效模板名 + 保存后真正会用的钟点**（发布版
 * `_buildEntryTimeSchemeField` 的 `displayValue`，紧凑行把钟点放前面，截断时先吃模板名）。
 *
 * - 显式覆盖：显示覆盖模板名；
 * - 跟随自动 + 地点组命中：`地点匹配 · {scheme}`；
 * - 跟随自动 + 课表默认：`跟随当前课表 {name}`；
 * - 解析不到：`跟随课表 / 地点自动`；钟点由 [AddCourseEntryTimeSchemeInfo.clockHint] 给。
 */
private fun entryTimeSchemeValue(
    info: AddCourseEntryTimeSchemeInfo?,
    activeTimeSchemeName: String?,
): String {
    if (info?.clock?.hasCustomTime == true) return "${info.clockHint} · ${ImportStrings.importReviewFixed.text}"
    val name = if (info == null) {
        AddCourseStrings.followCurrentTimetableWithName
            .filled("name", activeTimeSchemeName.orEmpty())
            .trimEnd()
    } else {
        when (info.autoSource) {
            AddCourseEntryTimeSchemeSource.OVERRIDE ->
                info.effectiveSchemeName ?: AddCourseStrings.followCurrentTimetableWithName
                    .filled("name", activeTimeSchemeName.orEmpty())
                    .trimEnd()
            AddCourseEntryTimeSchemeSource.LOCATION_GROUP ->
                AddCourseStrings.locationTimeMatchedSchemeHint
                    .filled("scheme", info.effectiveSchemeName.orEmpty())
            AddCourseEntryTimeSchemeSource.TIMETABLE ->
                AddCourseStrings.followCurrentTimetableWithName
                    .filled("name", info.effectiveSchemeName.orEmpty())
            AddCourseEntryTimeSchemeSource.NONE -> AddCourseStrings.followLocationAutoTimeScheme.text
        }
    }
    val clock = info?.clockHint
    return if (clock == null) name else "$clock · $name"
}

/**
 * 「时间模板」弹层的来源副题（发布版 `autoResolvedSubtitle`）：
 * 地点组 → `地点组 {group} → {scheme}`；课表默认 → `课表默认 → {scheme}`；显式覆盖 / 解析不到 → null。
 */
private fun entryTimeSchemeSubtitle(info: AddCourseEntryTimeSchemeInfo?): String? {
    if (info == null) return null
    return when (info.autoSource) {
        AddCourseEntryTimeSchemeSource.LOCATION_GROUP ->
            AddCourseStrings.locationTimeAutoResolvedByGroup
                .filled("group", info.autoGroupName.orEmpty())
                .filled("scheme", info.autoSchemeName.orEmpty())
        AddCourseEntryTimeSchemeSource.TIMETABLE ->
            AddCourseStrings.locationTimeAutoResolvedByTimetable
                .filled("scheme", info.autoSchemeName.orEmpty())
        else -> null
    }
}

/**
 * 「时间模板」选择弹层（照 `AddCourseWeekPickerDialog` 的列表形态，不自造控件）。
 *
 * 首项「跟随当前课表」写回 `null`（= 用课表生效模板）；其余项写回模板 id。
 * 与发布版 `_buildEntryTimeSchemeField` 的弹层语义一致。
 */
@Composable
private fun AddCourseTimeSchemeSheet(
    show: Boolean,
    activeName: String?,
    /** 自动模式的来源说明（地点组 / 课表默认）；显式覆盖时 null。 */
    autoSubtitle: String?,
    schemes: List<TimeScheme>,
    selectedId: String?,
    onDismiss: () -> Unit,
    onPick: (String?) -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val primaryText = Color(QingyuTheme.primaryText(dark))
    val accent = MiuixTheme.colorScheme.primary
    val followLabel = AddCourseStrings.followCurrentTimetableWithName
        .filled("name", activeName.orEmpty())
        .trimEnd()
    QingyuSheet(
        show = show,
        title = AddCourseStrings.timeSchemeLabel.text,
        onDismissRequest = onDismiss,
        maxHeightFraction = 0.72f,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (autoSubtitle != null) {
                Text(
                    text = autoSubtitle,
                    style = MiuixTheme.textStyles.footnote2,
                    color = Color(QingyuTheme.secondaryText(dark)),
                )
                Spacer(modifier = Modifier.height(8.dp))
            }
            // 首项：跟随当前课表（id = null）。
            TimeSchemeOptionRow(
                label = followLabel,
                selected = selectedId == null,
                primaryText = primaryText,
                accentColor = accent,
                onClick = { onPick(null) },
            )
            schemes.forEach { scheme ->
                TimeSchemeOptionRow(
                    label = scheme.name,
                    selected = selectedId == scheme.id,
                    primaryText = primaryText,
                    accentColor = accent,
                    onClick = { onPick(scheme.id) },
                )
            }
        }
    }
}

/** 模板弹层里的一行（选中态 = 主色字 + 勾，与同域列表弹层一致）。 */
@Composable
private fun TimeSchemeOptionRow(
    label: String,
    selected: Boolean,
    primaryText: Color,
    accentColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.main,
            color = if (selected) accentColor else primaryText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Icon(
                imageVector = MiuixIcons.Symbol.Ok.toImageVector(),
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
