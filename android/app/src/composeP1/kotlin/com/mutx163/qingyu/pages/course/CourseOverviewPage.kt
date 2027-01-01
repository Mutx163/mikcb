package com.mutx163.qingyu.pages.course

import androidx.compose.foundation.background
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.blur.Backdrop
import com.mutx163.qingyu.components.LocalQingyuBackButtonGlass
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuEmptyState
import com.mutx163.qingyu.components.QingyuGlassIconButton
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.theme.QingyuIconColors
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircle
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Sort
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 课程总览与编辑页 · Compose 渲染层（Phase 3 · P3-D1）。
 *
 * 对应 Flutter `lib/screens/course_overview_screen.dart`（324 行）：
 * 顶栏（返回 / 排序 / 添加）＋ 冲突详情入口（有冲突时）＋ 同名课程聚合行
 * ＋ 空态；「排序」是常驻挂载、按 `sortPopupOpen` 切显示的选择弹层。
 *
 * ## 本页不做任何业务计算
 *
 * 排序、同名聚合、冲突标记、行标题/副标题拼装、弹层三项与选中态**全部**在
 * 模型层 [CourseOverviewLogic.buildViewState] 里算好，本文件只做三件事：
 * 1. 把 [CourseOverviewViewState] 的字段摆上屏；
 * 2. 持有**纯 UI 状态** `sortPopupOpen` 与排序图标的屏幕坐标（Dart 侧同样放在 State 里，
 *    不是业务状态：`_sortPopupOpen` / `_sortAnchorRect`）；
 * 3. 把点击回调按语义转给壳层（onOpenGroup 带整组，onOpenConflictDetail 不带参数）。
 *
 * ## 视觉对齐 Flutter 原页（2026-10-28 逐项核对）
 *
 * - **同名课程行是「一整张卡片里的多行」**，不是一行一张卡：Dart 用
 *   `HyperosListView > HyperosListGroup(children = [for group in sorted _CourseGroupTile])`，
 *   一张 `HyperosAdaptiveCard` 里竖排全部课程行（无行间分割线）。本页照此把全部课程行放进
 *   **同一个** [QingyuCard]，行内边距 16/13、两行行高下限 72dp（对齐
 *   `HyperosTokens.chevronRowPadding` / `listRowTwoLineMinHeight`）。
 * - **冲突入口单独一张卡**：Dart 是独立的单行 `HyperosListGroup`，其后再接
 *   `HyperosSectionGap`（12dp）到课程卡，与 [QingyuPageList] 的 `spacedBy(12.dp)` 同值。
 * - **字号**对齐 Dart `HyperosTypography`：标题 17sp（`textStyles.main`）/ 副标题与课程性质
 *   14sp（`textStyles.body2`）/ 冲突标签 11sp（`textStyles.footnote2`）；标题↔副标题间距 3dp
 *   （`titleCaptionGap`）。
 * - **空态**对齐 Dart `_buildEmptyState`：居中 56dp 图标 + 提示句 + 主按钮（图标见差异说明）。
 *
 * ## 与 Dart 的渲染层差异（都记在这里，不进别的文件）
 *
 * - **排序弹层**：Dart 用 `HyperosSelectPopup`（常驻挂载 + 锚定矩形 + 切 show）。
 *   Compose 侧用官方 [OverlayListPopup] + [ListPopupColumn] + [DropdownImpl]（遮罩、
 *   进出场、返回键与点空白关闭都是官方组件自带；2026-11-03 弹窗审计收尾，弃裸
 *   `androidx.compose.ui.window.Popup` + [QingyuCard] 手拼）。**锚点位置按排序图标实测的
 *   屏幕矩形动态计算**（`onGloballyPositioned` 取 `boundsInWindow()`，经官方
 *   [PopupPositionProvider] 扩展点右对齐、贴图标下方 4dp），不再写死「状态栏 + 60dp」
 *   ——大标题折叠态下也贴得住。
 * - **冲突入口图标**：Dart 用 `Icons.warning_amber_rounded` + `HyperosIconColors.orange`
 *   （`0xFFFF6B00`）。Miuix 0.9.4 的 extended 图标里**没有**警告类字形，取最接近的官方
 *   [MiuixIcons.Symbol.Info.toImageVector()]，颜色沿用 Dart 的橙色（语义由橙色 + 行内标题承载，不靠字形）。
 * - **空态图标**：Dart 用 `Icons.school_outlined`，Miuix 无学校字形，取官方
 *   [MiuixIcons.Symbol.ContactsCircle.toImageVector()]（全站「课程」语义已用它，见任务页「查看课程」按钮），
 *   尺寸 / 颜色与 Dart 同（56dp / secondaryText）。
 *
 * @param viewState 整页视图状态（模型层产出，见 [CourseOverviewViewState]）
 * @param onBack 返回（Dart `onBack: Navigator.pop`）
 * @param onAddCourse 顶栏「+」与空态按钮（Dart 两处都进 `/course/create`）
 * @param onOpenGroup 点课程组行进**组编辑**页（Dart `AddCourseScreen(courseGroup: group)`）
 * @param onOpenConflictDetail 冲突详情入口（Dart 进 `/course/conflicts`）
 * @param onSortModeSelected 弹层选中一档（Dart `_onSortSelected`：改档 + 关弹层，
 *   两件事都由壳/模型侧完成，本页只上报选择）
 */
@Composable
fun CourseOverviewPage(
    viewState: CourseOverviewViewState,
    onBack: () -> Unit,
    onAddCourse: () -> Unit,
    onOpenGroup: (CourseGroup) -> Unit,
    onOpenConflictDetail: () -> Unit,
    onSortModeSelected: (CourseOverviewSortMode) -> Unit,
) {
    val dark = isSystemInDarkTheme()

    // 「排序」弹层的显示开关与锚点：**纯 UI 状态**（Dart `_sortPopupOpen` /
    // `_sortAnchorRect` 的对应物）。锚点在排序图标 `onGloballyPositioned` 时实测。
    var sortPopupOpen by remember { mutableStateOf(false) }
    val sortAnchor = rememberGlassPopupAnchor()
    var sortBackdrop by remember { mutableStateOf<Backdrop?>(null) }
    val sortIcon: @Composable () -> Unit = {
        Icon(
            imageVector = MiuixIcons.Symbol.Sort.toImageVector(),
            contentDescription = null,
            tint = Color(QingyuTheme.actionIcon(dark)),
        )
    }

    // 共享骨架（2026-11-05 B 组迁移）：官方顶栏 + 标准返回键 + 顶栏毛玻璃 + actions 槽。
    // 返回键的显隐（根页不画）与玻璃圆底的出没门控都由骨架注入；大标题仍可折叠
    //（Dart `course_overview_screen.dart:46` 走 HyperosSubpage 默认参数）。
    // 外层 Box 保留：排序弹层（`OverlayListPopup`）挂在 Scaffold 的 content 末尾，
    // 官方 Overlay 系弹层的宿主由 Scaffold 注入，这里只维持原来的根容器层级。
    Box(modifier = Modifier.fillMaxSize()) {
        QingyuPageScaffold(
            title = CourseOverviewStrings.courseOverviewTitle.text,
            onBack = onBack,
            // Dart 侧两个后缀都是 FHeaderAction 图标按钮：排序 + 添加。
            // 右上动作键与左上返回键同一套外观：共享玻璃圆底 + 细边 + 小外浮影。
            actions = {
                val menuBackdrop = LocalQingyuPageBackdrop.current
                QingyuGlassIconButton(
                    onClick = {
                        sortBackdrop = menuBackdrop
                        sortPopupOpen = true
                    },
                    contentDescription = CourseOverviewStrings.sortAction.text,
                    icon = MiuixIcons.Symbol.Sort.toImageVector(),
                    modifier = Modifier.glassPopupAnchor(
                        sortAnchor,
                        cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                        floating = LocalQingyuBackButtonGlass.current,
                    ),
                    content = { Box(Modifier.glassPopupAnchorContent(sortAnchor)) { sortIcon() } },
                )
                QingyuGlassIconButton(
                    onClick = onAddCourse,
                    contentDescription = CourseOverviewStrings.addNewCourseTooltip.text,
                    icon = MiuixIcons.Symbol.Add.toImageVector(),
                    tint = Color(QingyuTheme.actionIcon(dark)),
                )
            },
        ) {
            if (viewState.isEmpty) {
                // 方案 C05：几何收进共享件。发布版这页**无标题**（`course_overview_screen.dart:171-197`
                // 是 56dp 图标 + 12dp + 一行 listDetail 14sp + 20dp + 按钮），所以 title 传 null、
                // 只给 iconSize/iconTitleGap 两个发布版钉住的例外参数。
                QingyuEmptyState(
                    icon = MiuixIcons.Symbol.ContactsCircle.toImageVector(),
                    title = null,
                    description = viewState.emptyHint,
                    iconSize = 56.dp,
                    iconTitleGap = 12.dp,
                    action = {
                        CourseOverviewActionButton(
                            text = viewState.addCourseAction,
                            onClick = onAddCourse,
                        )
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            } else {
                // 主滚动统一走共享套件：内含官方三件套（末端轻震 + 过度滚动 + 顶栏联动）
                // 与右侧滚动条。横向留白按配方由每个块自己带 12dp，**不**放进
                // contentPadding —— 放进去滚动条会跟着内缩、也偏离 28dp 轴线。
                QingyuPageList(
                    innerPadding = innerPadding,
                    scrollBehavior = scrollBehavior,
                    contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 冲突入口：只有一条，详情在独立页（对齐 Dart「单入口」注释）。
                    // 它是**独立的单行卡片**，与课程卡之间由 spacedBy(12dp) 隔开
                    // （= Dart 的 HyperosSectionGap）。
                    if (viewState.conflictCount > 0) {
                        item(key = "conflict_entry") {
                            CourseConflictEntryCard(
                                title = viewState.conflictEntryTitle,
                                detail = viewState.conflictEntryDetail,
                                dark = dark,
                                modifier = Modifier.padding(horizontal = QingyuPageCardMargin),
                                onClick = onOpenConflictDetail,
                            )
                        }
                    }
                    // 同名课程聚合行：**全部行放进同一张卡片**（Dart 的一个 HyperosListGroup）。
                    item(key = "course_list") {
                        CourseGroupListCard(
                            rows = viewState.rows,
                            dark = dark,
                            modifier = Modifier.padding(horizontal = QingyuPageCardMargin),
                            onOpenGroup = onOpenGroup,
                        )
                    }
                }
            }
        }
        CourseOverviewSortPopup(
            show = sortPopupOpen,
            options = viewState.sortOptions,
            anchor = sortAnchor,
            backdrop = sortBackdrop,
            anchorContent = sortIcon,
            onSelect = { option ->
                onSortModeSelected(option.mode)
                sortPopupOpen = false
            },
            onDismiss = { sortPopupOpen = false },
        )
    }
}

/**
 * 冲突详情入口行（Dart `HyperosListTile` 单入口）：橙色信息图标 + 标题 + 冲突节数 + 箭头。
 */
@Composable
private fun CourseConflictEntryCard(
    title: String,
    detail: String,
    dark: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    QingyuCard(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(0.dp),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 72.dp)
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Dart `HyperosListTile(icon: warning_amber, iconAccent: orange)` 走的是
            // `HyperosIconBadge`：26dp 实色圆角方块 + 14dp 白色字形（tiles.dart:155-164）。
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .background(COURSE_OVERVIEW_WARNING_ORANGE, RoundedCornerShape(7.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Info.toImageVector(),
                    // Dart 侧该图标是装饰性的（行内有标题），不带语义标签。
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM),
                    color = Color(QingyuTheme.primaryText(dark)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = detail,
                    style = MiuixTheme.textStyles.body2,
                    color = Color(QingyuTheme.secondaryText(dark)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
                contentDescription = null,
                tint = Color(QingyuTheme.actionIcon(dark)),
            )
        }
    }
}

/**
 * 同名课程聚合卡：**一整张卡片里竖排全部课程行**（Dart 的一个 `HyperosListGroup`）。
 *
 * 行内点击进组编辑页；行间没有分割线（Dart 原页即如此，靠 26dp 纵向留白 + 两行内容分隔）。
 */
@Composable
private fun CourseGroupListCard(
    rows: List<CourseGroupRow>,
    dark: Boolean,
    modifier: Modifier = Modifier,
    onOpenGroup: (CourseGroup) -> Unit,
) {
    QingyuCard(
        modifier = modifier.fillMaxWidth(),
        // 行自己带 16/13 内边距，卡片不再额外给内边距（对齐 Dart HyperosListGroup）。
        insideMargin = PaddingValues(0.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            rows.forEach { row ->
                CourseGroupRow(
                    row = row,
                    dark = dark,
                    onClick = { onOpenGroup(row.group) },
                )
            }
        }
    }
}

/**
 * 单条课程组行（Dart `_CourseGroupTile`）：
 * - 第一行：显示名（名称 /「名称 (短名)」）+ 冲突标签；
 * - 第二行：教师 · 课表摘要（多时段点号分隔）；
 * - 尾部：课程性质（必修/选修）+ 右箭头。
 *
 * 全部字符串由模型层 [CourseGroupRow] 提供，本函数不拼串（对齐「渲染层不做计算」）。
 */
@Composable
private fun CourseGroupRow(
    row: CourseGroupRow,
    dark: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            // 两行行高下限 72dp（Dart HyperosTokens.listRowTwoLineMinHeight）；
            // heightIn 在 padding 之前 → 约束的是「内容 + 内边距」的总高。
            .heightIn(min = 72.dp)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = row.displayName,
                    // Dart listTitle = 17sp（textStyles.main）。
                    style = MiuixTheme.textStyles.main.shiftWeight(QingyuWeightDelta.MEDIUM),
                    color = Color(QingyuTheme.primaryText(dark)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (row.hasConflict) {
                    Spacer(modifier = Modifier.width(6.dp))
                    // Dart HyperosTag：destructive 12% 底色 + 11sp w500。
                    Text(
                        text = CourseOverviewStrings.conflictLabel.text,
                        style = MiuixTheme.textStyles.footnote2.shiftWeight(QingyuWeightDelta.MEDIUM),
                        color = Color(QingyuTheme.destructive()),
                        modifier = Modifier
                            .background(
                                Color(QingyuTheme.destructive()).copy(alpha = 0.12f),
                                RoundedCornerShape(4.dp),
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            // Dart titleCaptionGap = 3dp。
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = row.subtitle,
                // Dart listDetail = 14sp（textStyles.body2）。
                style = MiuixTheme.textStyles.body2,
                color = Color(QingyuTheme.secondaryText(dark)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = row.natureLabel,
            style = MiuixTheme.textStyles.body2,
            color = Color(QingyuTheme.secondaryText(dark)),
        )
        Icon(
            imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
            contentDescription = null,
            tint = Color(QingyuTheme.actionIcon(dark)),
        )
    }
}

/** 排序菜单使用官方玻璃弹出框，位置与选中状态由页面传入。 */
@Composable
private fun BoxScope.CourseOverviewSortPopup(
    show: Boolean,
    options: List<CourseSortOption>,
    anchor: GlassPopupAnchor,
    backdrop: Backdrop?,
    anchorContent: @Composable () -> Unit,
    onSelect: (CourseSortOption) -> Unit,
    onDismiss: () -> Unit,
) {
    GlassTransformPopup(
        show = show,
        anchor = anchor,
        anchorContent = anchorContent,
        backdrop = backdrop,
        onDismissRequest = onDismiss,
    ) {
        options.forEach { option ->
            GlassPopupItem(
                text = option.label,
                selected = option.isSelected,
                enabled = show,
                onClick = { onSelect(option) },
            )
        }
    }
}

/**
 * 主行动胶囊按钮（miuix 0.9.4 的 `Button` 只收 `content: @Composable RowScope.() -> Unit`，
 * 不认 `text`；这里包一层保持「只给文案」的调用形状，与 ScheduleListPage 的
 * `MiuixActionButton` 同款，避免每处按钮正文都重写一遍）。
 */
@Composable
private fun CourseOverviewActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(onClick = onClick, modifier = modifier, enabled = enabled, colors = ButtonDefaults.buttonColorsPrimary()) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM),
        )
    }
}

/** 冲突入口图标色：走 `HyperosIconColors.orange` 的 Compose 端口（0xFFFF6B00，与 Dart 同值）。 */
private val COURSE_OVERVIEW_WARNING_ORANGE = Color(QingyuIconColors.ORANGE)

// ============================================================================
// 表单页目录的渲染侧接线（`lib/screens/timetable_form_pages_impl.dart` 的 Compose 形态）
// ============================================================================
//
// Catalog 本体（[TimetableFormPagesCatalog]）在 main 源集、是纯数据：每种表单页 =
// 类型标识 + 载荷 + 软校验，六个具名参数逐个透传、不做「取默认值」的简化。
// 落到渲染侧还差最后一步：**壳层拿到载荷之后，怎么变成一次页面展示**。
// Dart 侧这一步是 `kTimetableFormPages`：widgets 层声明 `TimetableFormPages` 接口，
// screens 层注入六个 builder，builder 里 new 出真正的页面。Kotlin/Compose 侧不需要
// register/get 与 StateError（页面可被壳直接引用），但**接口 + 注入**这层语义仍然
// 需要保留，理由有两条：
//
// 1. **本文件（course 域）不该 import 别的域的表单页**。考试页在 exam 域、日程/作业页在
//    各自的域、作息与更新详情页在别的批次——直接引用等于把本页的编译期绑到四条泳道
//    的在途进度上：对方签名一改、文件一挪，本页就编不过，挂载后还会把共享的 L1
//    （`compileComposeUiDebugKotlin`）一起拖红。那是台账 §7.2 明令要避免的局面。
// 2. 对齐 Dart 原始设计的依赖方向：页面构造由**上层**（screens/壳）持有，
//    widgets 层只认「载荷进来、页面出去」的接口。
//
// 所以这里用**组合函数参数注入**表达同一个契约：请求是六种载荷的一一对应联合，
// 页面本体由壳层按域接进来。课程表单（本域同批交付的 `AddCoursePage`）的接线就是
// `courseForm = { payload -> AddCoursePage(initialCourse = payload.initialCourse, …) }`
// ——六个字段与 [CourseFormPayload] 一一对应，逐字段透传（对照 Dart `_buildCourseForm`）。

/**
 * 表单页目录的渲染侧请求：与 [TimetableFormPageType] 的六种类型一一对应，
 * 每种携带各自的载荷（载荷字段由 Catalog 的契约测试钉死，这里原样装包）。
 */
sealed interface TimetableFormPageRequest {
    data class CourseForm(val payload: CourseFormPayload) : TimetableFormPageRequest

    data class ExamForm(val payload: ExamFormPayload) : TimetableFormPageRequest

    data class ScheduleItemForm(val payload: ScheduleItemFormPayload) : TimetableFormPageRequest

    data class TaskForm(val payload: TaskFormPayload) : TimetableFormPageRequest

    data class TimeSchemeManagement(val payload: TimeSchemeManagementPayload) : TimetableFormPageRequest

    data class AboutUpdate(val payload: AboutUpdatePayload) : TimetableFormPageRequest

    companion object {
        /**
         * 载荷 → 请求。目录外扩出的新类型返回 null（壳层按「不认识就不导航」处理），
         * 不在这里做任何字段改写。
         */
        fun fromPayload(payload: Any?): TimetableFormPageRequest? = when (payload) {
            is CourseFormPayload -> CourseForm(payload)
            is ExamFormPayload -> ExamForm(payload)
            is ScheduleItemFormPayload -> ScheduleItemForm(payload)
            is TaskFormPayload -> TaskForm(payload)
            is TimeSchemeManagementPayload -> TimeSchemeManagement(payload)
            is AboutUpdatePayload -> AboutUpdate(payload)
            else -> null
        }
    }
}

// ── 预览 ──────────────────────────────────────────────────────────────────────
// 分组、排序、冲突标记全部由真模型函数算：课程是普通 [com.mutx163.qingyu.core.Course]，
// 装配走 `CourseOverviewLogic.buildViewState(...)`（内部再走 `CourseGroup.buildFrom`），
// 预览里不手写一份假的组行。
//
// `Course` / `CourseNature` 用全限定名：本文件的 import 块按预览约定只允许动三行
// （`Preview` / `QingyuPageTheme` / 总览布局件），不为预览扩大 import 面。

/** 预览用课表：三门课（高数两个时段 + 物理 + 艺术）。 */
private val previewOverviewCourses = listOf(
    previewOverviewCourse("高等数学", "张明", "示例大学 A101", 1, 1, 2, "08:00", "09:40"),
    previewOverviewCourse("高等数学", "张明", "示例大学 A101", 3, 3, 4, "10:00", "11:40"),
    previewOverviewCourse("大学物理", "李海", "示例大学 B203", 2, 3, 4, "10:00", "11:40"),
    previewOverviewCourse(
        id = "course-art",
        name = "艺术鉴赏",
        teacher = "陈静",
        location = "艺术楼 201",
        dayOfWeek = 5,
        startSection = 7,
        endSection = 8,
        startTime = "16:00",
        endTime = "17:40",
        elective = true,
    ),
)

private fun previewOverviewCourse(
    name: String,
    teacher: String,
    location: String,
    dayOfWeek: Int,
    startSection: Int,
    endSection: Int,
    startTime: String,
    endTime: String,
    id: String = "course-$name-$dayOfWeek-$startSection",
    elective: Boolean = false,
) = com.mutx163.qingyu.core.Course(
    id = id,
    name = name,
    teacher = teacher,
    location = location,
    dayOfWeek = dayOfWeek,
    startSection = startSection,
    endSection = endSection,
    startTime = startTime,
    endTime = endTime,
    endWeek = 20,
    courseNature = if (elective) {
        com.mutx163.qingyu.core.CourseNature.ELECTIVE
    } else {
        com.mutx163.qingyu.core.CourseNature.REQUIRED
    },
)

private fun previewOverviewState(name: String): CourseOverviewViewState = when (name) {
    "空课表" -> CourseOverviewLogic.buildViewState(courses = emptyList(), conflictMap = emptyMap())
    "有冲突" -> CourseOverviewLogic.buildViewState(
        courses = previewOverviewCourses,
        conflictMap = mapOf("course-高等数学-1-1" to listOf(previewOverviewCourses[0])),
        sortMode = CourseOverviewSortMode.NAME,
    )
    else -> CourseOverviewLogic.buildViewState(
        courses = previewOverviewCourses,
        conflictMap = emptyMap(),
        sortMode = CourseOverviewSortMode.ADDED,
    )
}

/** 一档预览的公共身体：视图状态 + 外观档位。 */
@Composable
private fun PreviewOverviewBody(
    state: CourseOverviewViewState,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        CourseOverviewPage(
            viewState = state,
            onBack = {},
            onAddCourse = {},
            onOpenGroup = {},
            onOpenConflictDetail = {},
            onSortModeSelected = {},
        )
    }
}

// ── 单档：三态 × 亮色 ─────────────────────────────────────────────────────────

@Suppress("unused")
@Preview(name = "1 有课", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewOverviewData() {
    PreviewOverviewBody(previewOverviewState("有课"))
}

@Suppress("unused")
@Preview(name = "2 空课表", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewOverviewEmpty() {
    PreviewOverviewBody(previewOverviewState("空课表"))
}

@Suppress("unused")
@Preview(name = "3 有冲突", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewOverviewConflict() {
    PreviewOverviewBody(previewOverviewState("有冲突"))
}

// ── 单档：外观两档（以「有课」为基准）─────────────────────────────────────

@Suppress("unused")
@Preview(name = "4 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewOverviewDark() {
    PreviewOverviewBody(previewOverviewState("有课"), dark = true)
}

@Suppress("unused")
@Preview(name = "5 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewOverviewLargeText() {
    PreviewOverviewBody(previewOverviewState("有课"), textScale = 1.3f)
}

// ── 总览：三态并排，一屏比结构差异 ───────────────────────────────────────────

/**
 * 一屏总览：三种状态横向并排，用来一眼比结构差异（谁多了 / 少了哪一块）。
 *
 * 3 × 400dp = 1200dp，画布给 1200dp；Studio 等比缩小显示，**缩放后字看不清是正常的**
 * ——要看细节点上面 1~5 的单档标签。
 */
@Suppress("unused")
@Preview(name = "0 总览·三态并排", showBackground = true, widthDp = 1200, heightDp = 900)
@Composable
private fun PreviewOverviewStates() {
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        for (name in listOf("有课", "空课表", "有冲突")) {
            Box(Modifier.width(400.dp).fillMaxHeight()) {
                PreviewOverviewBody(previewOverviewState(name))
            }
        }
    }
}
