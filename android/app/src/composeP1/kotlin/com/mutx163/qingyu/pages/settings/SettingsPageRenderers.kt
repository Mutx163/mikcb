package com.mutx163.qingyu.pages.settings

import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.components.QingyuGlassIconButton
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.blur.Backdrop
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardItem
import com.mutx163.qingyu.components.QingyuGroupedCardItems
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.settingsPaneWidth
import com.mutx163.qingyu.core.QingyuAdaptiveRules
import com.mutx163.qingyu.theme.QingyuShapes
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「已过去」的行降到的透明度（Flutter `Opacity(opacity: 0.55)`，`settings_holiday.dart:613-614`）。
 * 55% 是 Dart 侧写死的值，不是随手挑的——见 [SettingsRow.dimmed]。
 */
private const val ROW_DIMMED_ALPHA = 0.55f

/**
 * 顶栏动作行的 rowId：`SettingsTopAction` 没有「行」，但宿主仍需要一个稳定的
 * rowId 来区分「这个 NAVIGATE 是顶栏发出来的」。壳侧按它做分支即可。
 */
const val TOP_ACTION_ROW_ID = "topAction"

internal val LocalSelectedSettingsRoute = compositionLocalOf<String?> { null }

/** 行尾按钮把位置与页面采样源交给弹层宿主，菜单不进入页面自己的采样层。 */
internal val LocalSettingsMenuAnchor = compositionLocalOf<(GlassPopupAnchor, Backdrop?, @Composable () -> Unit) -> Unit> { { _, _, _ -> } }

@Composable
internal fun SettingsThemeMenuButton(label: String, onClick: () -> Unit) {
    val onMenuAnchor = LocalSettingsMenuAnchor.current
    val menuBackdrop = LocalQingyuPageBackdrop.current
    val menuAnchor = rememberGlassPopupAnchor()
    val menuIcon: @Composable () -> Unit = {
        Icon(
            imageVector = MiuixIcons.Symbol.More.toImageVector(),
            contentDescription = null,
        )
    }
    QingyuGlassIconButton(
        modifier = Modifier.glassPopupAnchor(
            menuAnchor,
            cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
        ),
        contentDescription = label,
        icon = MiuixIcons.Symbol.More.toImageVector(),
        content = { Box(Modifier.glassPopupAnchorContent(menuAnchor)) { menuIcon() } },
        onClick = {
            onMenuAnchor(menuAnchor, menuBackdrop, menuIcon)
            onClick()
        },
    )
}

/**
 * 设置族三页的**渲染层**：把模型层的 [SettingsPageSpec] 喂给官方 Miuix 组件。
 *
 * 只放在 `composeP1` 源集：官方 Miuix 只挂在这个变体的 classpath 上
 * （`android/app/build.gradle:253-257`），main 源集全变体编译、不能 import 它。
 *
 * ## 组件落点（详见 [SettingsRowRenderTable]）
 *
 * 0.8.8 的设置行整套在 `top.yukonga.miuix.kmp.extra` 的 `Super*` 家族里，
 * 直接 import 使用，没有一处自绘控件：
 *
 * | 模型 | 组件 |
 * |---|---|
 * | [MiuixRowComponent.ARROW] | `extra.SuperArrow` |
 * | [MiuixRowComponent.SWITCH] | `extra.SuperSwitch` |
 * | [MiuixRowComponent.DROPDOWN] | `extra.SuperDropdown` |
 * | [MiuixRowComponent.RADIO] | `extra.SuperRadioButton` |
 * | [MiuixRowComponent.CHECKBOX] | `extra.SuperCheckbox` |
 * | [MiuixRowComponent.SLIDER] | `basic.BasicComponent` + `basic.Slider`（0.8.8 无 SuperSlider） |
 * | [MiuixRowComponent.COLOR_SWATCH] | `extra.SuperArrow` + 行尾 36dp 色块（官方无颜色行） |
 *
 * ## 颜色与尺寸一律走 theme/ 桥
 *
 * 页面底色/卡片/文字色全部取 `MiuixTheme.colorScheme`——由接线层（shell）按
 * `docs/plans/2026-10-26-compose-phase3-prep.md` §2.1 的对照表把 Flutter 色板填进
 * `lightColorScheme()/darkColorScheme()`，本文件不硬编码任何品牌色；
 * 官方没有的语义槽（危险色）取 [QingyuFixedTokens.DESTRUCTIVE]；
 * 字号/圆角/行内边距取 [QingyuTypography] / [QingyuShapes]。
 *
 * ## 本层不做的三件事（都在宿主接线层）
 *
 * 1. **下拉/选色/确认弹层的弹开**：行点击只回调 [onAction]，弹层由宿主接
 *    （官方 Overlay 系需要 Scaffold 内置 `MiuixPopupHost`，见选型文档 :44）；
 * 2. **课卡页顶部周预览**：官方无对应物（自绘白名单第 ② 项），由 [preview] 槽位注入；
 * 3. **设置写回与失败回滚**：模型只标 [SettingsAction]，行为在仓库既有 provider 层。
 */
@Composable
fun SettingsPageScreen(
    spec: SettingsPageSpec,
    preview: (@Composable () -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit = { _, _, _ -> },
    /**
     * 滑杆**一次改动结束**（松手 / 点轨道 / 数值弹窗确认）的回调，参数是那一行的 rowId。
     *
     * 默认空实现：宿主不关心（或本来就没有逐帧的全局副作用）时什么都不用做。关心的是
     * `SettingsHost`——它把拖动期间压着的全局换肤在这里补广播一次。
     */
    onSliderEditFinished: (rowId: String) -> Unit = {},
    /**
     * 内联预览卡（`InlineKind.PREVIEW_CARD`）的**宿主注入槽**：node id → 真组件内容。
     *
     * 命中时由宿主画真内容（现用于首页导航页的「首页标题」预览：真壁纸样例 + 真玻璃带 +
     * 真标题行，见 `HomeTitlePreviewCard`）；**没命中时仍走通用样张色块**，所以主题 /
     * 字体 / 瓷贴那三处预览与本改动零关系。
     *
     * 默认空表：20 页设置里只有「要求看得出真实效果」的那一处才传（与 `preview` 槽同一思路）。
     * 槽位按 **node id** 取，不按页面 id：同一种卡片在别的页复用同一份模型节点时不串味。
     */
    inlineSlots: Map<String, @Composable () -> Unit> = emptyMap(),
) {
    // 顶栏 + 折叠行为 + 返回键统一交给共享骨架（规则 R1）：
    // 骨架内部自己持有一个 ScrollBehavior，并通过 content 槽把它交给下面的 QingyuPageList，
    // 于是「大标题跟着滚动收起」这条要求只需要在这里声明，不需要本页再手接一遍。
    //
    // 两个变体与 Dart 侧一一对应（`collapsibleLargeTitle`）：
    //   true  → 官方可折叠大标题（smallTopBar = false，与 HyperosSubpage 默认一致）；
    //   false → 官方 SmallTopAppBar（单行小标题，settings_course_card.dart:81 等本来就是它）。
    //
    // onBack 为 null 时骨架仍会画出返回键（套件的返回键是恒定存在的），这里退化成空实现：
    // 20 页的真实宿主（SettingsHost / ShellPageIndex）**都**传了 onBack，null 只出现在
    // 未接线的预览调用里，不构成「看得见却按不动」的线上路径。
    // 顶栏右侧动作（Flutter `HyperosSubpage(suffixes: [FHeaderAction(...)])`）与固定底栏
    // （Flutter `Column` 的最后一个子项）都在这里接——两件事都属「壳的能力」，不属单页：
    // 顶栏 action 槽由 [QingyuPageScaffold] 的 `actions` 承载，底栏由它的 `bottomBar` 承载。
    // 见 `settings_holiday.dart:466-478`（齿轮进高级页）与 `:792-812`（固定的检查更新按钮）。
    val dark = isSystemInDarkTheme()
    // 导航栏高度：**只给固定底栏自己垫**，不要再加进列表底距（2026-11-10 修双算）。
    //
    // 为什么不能再补进列表：`Scaffold` 的 `innerPadding.bottom` 本来就等于「底栏高度」
    // 或「导航栏高度」（M3 `ScaffoldLayout`：`bottom = bottomBarHeight ?: insets.bottom`），
    // 列表底距只需补发布版 `HyperosTokens.listPadding` 的 24dp。此前这里再加一次
    // `navBottom`，滚到底就多出「24 + 导航栏」一截空白（手势条约 24dp、三键约 48dp）。
    //
    // 历史账（别再纠结）：2026-11-07 那次「最后一行被导航栏盖住半行」补 `navBottom`
    // **当时是对的**——旧底栏是 `ControlCard`，自身不含导航栏内边距，底栏高度里没有 nav。
    // A1 换成 `FooterBar` 后（该函数自己 `bottom = 12.dp + navBottom`），底栏高度已含 nav，
    // 同一行就变成纯多算：A1 不是引入者，但它是触发者。
    // 守卫 `SettingsListBottomInsetGuardTest` 钉住「两处 contentPadding 不许再出现 navBottom」。
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topAction = spec.topBarAction
    val footer = spec.footerNode
    val footerSlot: (@Composable () -> Unit)? = if (footer == null) {
        null
    } else if (footer is SettingsInline && footer.kind == InlineKind.CONTROL_CARD) {
        // 固定底栏是「栏」，不是「卡」（2026-11-10 A1，Chief 批）。
        // 发布版把「检查更新」写成 `Column` 的最后一个子项：实心栏 + 顶部 0.5dp 细线 +
        // 16/12 内边距 + 整宽主色按钮，**没有标题、没有圆角卡**（`settings_holiday.dart:777-798`）。
        // 旧写法把 footer 交给通用节点渲染，走的正是 CONTROL_CARD 那张「卡头 + 按钮」——
        // 于是屏上出现「大标题『检查更新』+ 灰色按钮『检查更新』」两遍，且不是栏。
        // 这里把 footer 分支收成栏：**只有 footerNode 走这条**（全仓 grep 仅节假日高级页），
        // nodes 里的 CONTROL_CARD（假期「添加假期」/主题卡/小组件「去授权」）行为完全不变。
        { FooterBar(node = footer, navBottom = navBottom, onAction = onAction) }
    } else {
        { SettingsNodeView(node = footer, onAction = onAction) }
    }
    val controlsWidth = if (preview != null) settingsPaneWidth() else null
    QingyuPageScaffold(
        title = spec.title,
        maxContentWidth = controlsWidth?.plus(QingyuAdaptiveRules.DEFAULT_MAX_CONTENT_WIDTH_DP.dp),
        onBack = onBack ?: {},
        smallTopBar = !spec.collapsibleLargeTitle,
        actions = {
            if (topAction != null) {
                IconButton(
                    onClick = {
                        onAction(SettingsAction.NAVIGATE, topAction.route, TOP_ACTION_ROW_ID)
                    },
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Tune.toImageVector(),
                        contentDescription = topAction.semanticsLabel,
                        tint = Color(QingyuTheme.actionIcon(dark)),
                    )
                }
            }
        },
        bottomBar = footerSlot,
    ) {
        // 两个槽位在窗口缩放时保持原位，保留预览里的日视图和设置列表滚动位置。
        val previewSlot = preview
        val previewFlex = spec.previewFlex
        val contentFlex = spec.contentFlex
        if (previewSlot != null && previewFlex != null && contentFlex != null) {
            val previewFraction = previewFlex.toFloat() / (previewFlex + contentFlex)
            Box(modifier = Modifier.fillMaxSize().then(
                if (controlsWidth == null) Modifier.padding(innerPadding) else Modifier,
            )) {
                val previewArea = when (controlsWidth) {
                    null -> Modifier.fillMaxWidth().fillMaxHeight(previewFraction)
                    else -> Modifier.fillMaxSize().padding(end = controlsWidth)
                }
                Box(modifier = previewArea.then(
                    if (controlsWidth != null) Modifier.padding(innerPadding) else Modifier,
                )) {
                    previewSlot()
                }
                QingyuPageList(
                    innerPadding = if (controlsWidth != null) innerPadding else PaddingValues(0.dp),
                    modifier = when (controlsWidth) {
                        null -> Modifier.align(Alignment.BottomCenter).fillMaxHeight(1f - previewFraction).fillMaxWidth()
                        else -> Modifier.align(Alignment.CenterEnd).width(controlsWidth).fillMaxHeight()
                    },
                    // 上下分栏的列表不经过顶栏；并排布局的列表下穿顶栏并驱动玻璃。
                    scrollBehavior = scrollBehavior.takeIf { controlsWidth != null },
                    // 顶部同样补 4dp：这两页（课程卡片 / 课表页面）虽然上面有预览区，
                    // 列表本身仍按发布版 `HyperosTokens.listPadding = (16, 4, 16, 24)`
                    // 起排（评审 三-13；无预览那一支见下方同名注释）。
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                ) {
                    items(items = spec.nodes, key = { it.id }) { node ->
                        SliderEditFinishedScope(onSliderEditFinished) {
                            SettingsNodeView(node = node, onAction = onAction, inlineSlots = inlineSlots)
                        }
                    }
                }
            }
        } else {
            // 无预览的页面：列表直接做 Scaffold 的内容根、自己吃 innerPadding——
            // 与全站其它列表页（CourseOverviewPage 等）同一套配方。QingyuPageList 内部是
            // Box + LazyColumn(fillMaxSize)，只有把 innerPadding 交给它、让它贴着 Scaffold
            // 的内容区，才能拿到完整可视高度并正常滚动（旧写法把列表塞进一个 Column 再让它
            // fillMaxSize，长内容会被截断且滑不动）。
            QingyuPageList(
                innerPadding = innerPadding,
                scrollBehavior = scrollBehavior,
                // 顶部 4dp：发布版 `HyperosTokens.listPadding = (16, 4, 16, 24)`
                // （`hyperos_miuix_spec.dart:88`）——每个设置页的首个小标题/白卡都从
                // 顶栏下沿留 4dp 起排。此前这里只给了 bottom，页面全都贴着顶栏起排，
                // 观感上「第一块顶着标题栏」。（2026-11-10 B4，Chief 批；已 grep 确认
                // 没有任何页自己补过 top padding，不会双重补偿。预览分栏那支另计，
                // 因为它上面还有一块预览区，4dp 由谁来给要单看那两页。）
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            ) {
                items(items = spec.nodes, key = { it.id }) { node ->
                    SliderEditFinishedScope(onSliderEditFinished) {
                        SettingsNodeView(node = node, onAction = onAction, inlineSlots = inlineSlots)
                    }
                }
            }
        }
    }
}

/**
 * 单个节点 → 官方 Miuix 组件。
 *
 * 可见性从 `private` 放宽到 `internal`（2026-10-29）：外观编辑页的两个底部面板是
 * **根覆盖层自插条目**，面板正文只能内联渲染，而它们的内容与设置列表同源
 * （同一批 [SettingsNode]）—— 面板那两页因此直接复用这里的行部件，不另写一套
 * 「长得像」的控件（两套方言迟早分叉：字号、圆角、按压反馈各走各的）。
 */
@Composable
internal fun SettingsNodeView(
    node: SettingsNode,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
    /**
     * 分组白卡的左右内缩；`null` = 用设置列表的默认轴线
     * （卡片 12 + 行 16 = 文字左缘 28，见 `docs/reference/compose-page-style-rules.md`）。
     *
     * 只有「嵌在底部弹层里」的那两处需要改它：弹层自己在官方 `insideMargin` 里已经给到
     * 16，卡片再垫 12 就成了 44，而行部件内部还有 16 ⇒ 比 Dart 面板多出整整 12。
     * 传 `0.dp` 后行左缘 = 弹层 16 + 行 16 = 32，与 Dart 面板一致。
     */
    rowInset: Dp? = null,
    /** 内联预览卡的宿主注入槽（见 [SettingsPageScreen] 的同名参数）；默认空 = 全走通用样张。 */
    inlineSlots: Map<String, @Composable () -> Unit> = emptyMap(),
) {
    when (node) {
        is SettingsLabel -> SectionLabel(text = node.text)
        is SettingsDescription -> SectionDescription(text = node.text)
        is SettingsGap -> Spacer(modifier = Modifier.height(node.heightDp.dp))
        is SettingsGroup -> SettingsGroupCard(group = node, onAction = onAction, rowInset = rowInset)
        is SettingsInline -> SettingsInlineView(node = node, onAction = onAction, inlineSlots = inlineSlots)
        is SettingsRow ->
            // 「已过去」的行整行降到 55% 透明度（Flutter `Opacity(0.55)`，settings_holiday.dart:613-614）。
            // 包在行外面而不是改组件内部颜色：卡片/背景/描边一起变淡才与原版一致，
            // 也不影响点击热区与禁用态语义（那两件事各有自己的字段）。
            Box(
                modifier = if (node.dimmed) {
                    Modifier.alpha(ROW_DIMMED_ALPHA)
                } else {
                    Modifier
                },
            ) {
                if (node.standaloneSummaryCard) {
                    SummaryCardRow(row = node, onAction = onAction)
                } else {
                    SettingsRowView(row = node, onAction = onAction)
                }
            }
    }
}

/**
 * 分组小标题（`HyperosSectionLabel`）。
 *
 * 2026-10-31（F20-B）从 `private` 放宽到 `internal`：桌面小组件的预览轮播有自己的
 * 复合区块（`HomeWidgetPreviewCarousel.WidgetPreviewSection`），顶部要用的正是**同一条**
 * 轴线与字阶。让它自己再抄一份样式，两处迟早会分叉（一处 13sp 一处 12sp、
 * 一处内缩 16 一处 14），所以开放同一个实现，而不是复制。
 */
@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = QingyuShapes.SECTION_LABEL_INSET.dp,
                end = QingyuShapes.SECTION_LABEL_INSET.dp,
                bottom = 8.dp,
            ),
        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
        style = MiuixTheme.textStyles.footnote1,
    )
}

@Composable
private fun SectionDescription(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = QingyuShapes.SECTION_LABEL_INSET.dp,
                end = QingyuShapes.SECTION_LABEL_INSET.dp,
                top = 8.dp,
            ),
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        style = MiuixTheme.textStyles.footnote1,
    )
}

/** 一个白卡分组（`HyperosListGroup`）。分组内**不自动加分隔线**：Flutter 侧也不加。 */
@Composable
private fun SettingsGroupCard(
    group: SettingsGroup,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
    rowInset: Dp? = null,
) {
    if (group.children.any { it is SettingsRow && it.visible != null }) {
        QingyuGroupedCardItems(
            items = group.children.map { child ->
                QingyuCardItem(key = child.id, visible = (child as? SettingsRow)?.visible) {
                    SettingsNodeView(node = child, onAction = onAction, rowInset = rowInset)
                }
            },
            horizontalPadding = rowInset ?: QingyuShapes.ROW_PADDING_HORIZONTAL.dp,
        )
        return
    }
    // 紧凑组（2026-11-10，Chief 批）：整组行都是 `SettingsRow.compact` 时，卡内改成
    // 「上下 12dp 内边距 + 条目间 6dp」，行自己不再带纵向内边距。
    // 出处：节假日高级页的更新日志卡是 `ListView.separated(padding: (16,12,16,12),
    // separator: 6dp)`（`settings_holiday.dart:720-769`）——条目之间本来就没有行高，
    // 只有一条 6dp 缝。普通设置行仍是「每行自带 13dp 纵向内边距」，不受影响。
    val compactGroup = group.children.isNotEmpty() &&
        group.children.all { it is SettingsRow && it.compact }
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = rowInset ?: QingyuShapes.ROW_PADDING_HORIZONTAL.dp),
        cornerRadius = QingyuShapes.SETTINGS_GROUP_RADIUS.dp,
        insideMargin = PaddingValues(0.dp),
    ) {
        if (compactGroup) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                group.children.forEach { child ->
                    SettingsNodeView(node = child, onAction = onAction, rowInset = rowInset)
                }
            }
        } else {
            group.children.forEach { child ->
                SettingsNodeView(node = child, onAction = onAction, rowInset = rowInset)
            }
        }
    }
}

/**
 * 只渲染节点列表、**不带页面骨架**的入口。
 *
 * 给「外观编辑」页的两个底部面板用（材质 / 壁纸）。面板是**根覆盖层自插条目**：
 * 任何二级路由 / 弹层都会落在它背面被挡住（2026-09-19 真机实锤），所以面板正文
 * 只能是内联的一层——但它的内容与设置列表**同源**（同一批 [SettingsNode]），
 * 于是这里把「列表那半」单独开放出来，行部件继续共用 [SettingsNodeView]。
 *
 * 与 [SettingsPageScreen] 的两处差异（有意）：
 * * 不带顶栏 / 返回键 / 大标题折叠——面板顶上是它自己的翻页胶囊，那才是这一层的标题；
 * * 不由本函数吃 `innerPadding`：面板的左右内缩来自官方弹层的 `insideMargin`，
 *   再垫一层就是 32。调用方按自己的面板几何传 [contentPadding]。
 *
 * @param rowInset 分组白卡的左右内缩；面板里传 `0.dp`（弹层的 `insideMargin` 已经是
 *   Dart 那个 16，卡片再垫 12 会让行左缘比 Dart 多 12）。`null` = 设置列表的默认轴线。
 */
@Composable
fun SettingsNodeList(
    nodes: List<SettingsNode>,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(bottom = 24.dp),
    rowInset: Dp? = null,
) {
    QingyuPageList(
        innerPadding = PaddingValues(0.dp),
        modifier = modifier,
        contentPadding = contentPadding,
    ) {
        items(items = nodes, key = { it.id }) { node ->
            SettingsNodeView(node = node, onAction = onAction, rowInset = rowInset)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（2026-11-08）
//
// 只给实现阶段看效果，不进业务路径。
//
// 这一页是「一个渲染层喂二十份 spec」的通用壳，所以预览按**结构**分档，不按数据状态分档
// （设置页没有加载 / 失败态：spec 由模型层在进入组合之前就算好了）：
//
//   1 常规列表 —— 七种行组件 + 学期摘要卡 + 控制卡 + 整宽说明，一屏看全；
//   2 暗色     —— 同一份 spec，只换外观；
//   3 大字号 1.3 —— 同一份 spec，只换字号；
//   4 分栏 4:6 —— 顶部预览槽 + 下方列表那条结构分支（课程卡片 / 课表页走它），
//                 顺带覆盖「不可折叠小顶栏」「顶栏齿轮」「固定底栏」，以及
//                 危险行 / 变淡 + 长按行 / 上下两行的画法。
//
// 为什么偏偏是这几档：
//   · 七种行组件各有自己的控件与行尾槽（见 SettingsRowRenderTable），改一处最容易只对了一行；
//   · 分栏分支的 padding / weight 与常规列表完全不同，只在滚动这条路上才会暴露
//     「列表被截断、滑不动」；
//   · 暗色 —— 历史上出现过「白字落在白卡片上」（壳用无参 MiuixTheme，页面取色却走
//     isSystemInDarkTheme()）；这一档就是防它复发；
//   · 大字号 —— 行内文案 11 / 17 字的折行点，只在字被放大后才暴露。
//
// 固定写法（与 about/ContributorsPage.kt 尾部那批同口径，照抄，别自己想）：
//   • 主题一律包 QingyuPageTheme(isDark = …)，不要直接 MiuixTheme { }：页面里取色走
//     isSystemInDarkTheme()，只有它会把 LocalConfiguration 的 uiMode 一起改写，预览才和
//     真机同口径；
//   • 字号用 QingyuPageTheme(textScale = …)，不要用 @Preview(fontScale = …)：后者只改
//     基准 density，绕过了应用的 appTextScale 口径；
//   • 宽度按 400dp（本仓折行实测口径），高度给一屏多，避免列表被截断看不清。
// ─────────────────────────────────────────────────────────────────────────────

/**
 * 预览用的一页设置：七种行组件 + 学期摘要卡 + 整宽说明 + 控制卡各来一份。
 *
 * 字面量是**预览假数据**，键一律留 [NON_ARB_TEXT]（与「不来自 ARB 的运行时文案」同一条
 * 约定），不参与 ARB 对照；要核对真实文案请看各页模型。
 */
private fun previewSettingsSpec(): SettingsPageSpec = SettingsPageSpec(
    id = "preview.settings",
    titleKey = NON_ARB_TEXT,
    title = "设置",
    nodes = listOf(
        SettingsRow(
            id = "preview.summary",
            component = MiuixRowComponent.ARROW,
            titleKey = NON_ARB_TEXT,
            title = "第 12 周 · 共 20 周",
            subtitleKey = NON_ARB_TEXT,
            subtitle = "开学日期 2026-09-01",
            standaloneSummaryCard = true,
            leadingAppIcon = true,
            semesterProgress = SemesterProgress(12, 20),
            action = SettingsAction.NAVIGATE,
            actionTarget = "b.semester",
        ),
        SettingsLabel(
            id = "preview.label.general",
            textKey = NON_ARB_TEXT,
            text = "通用",
        ),
        SettingsGroup(
            id = "preview.group.general",
            children = listOf(
                // ARROW：行首徽章 + 行尾读数 + 右箭头。
                SettingsRow(
                    id = "preview.row.arrow",
                    component = MiuixRowComponent.ARROW,
                    titleKey = NON_ARB_TEXT,
                    title = "语言",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "界面语言与课程名翻译",
                    details = "简体中文",
                    icon = SettingsRowIcon(name = "theme"),
                    action = SettingsAction.NAVIGATE,
                    actionTarget = "b.language",
                ),
                // SWITCH：行首徽章 + 开关。
                SettingsRow(
                    id = "preview.row.switch",
                    component = MiuixRowComponent.SWITCH,
                    titleKey = NON_ARB_TEXT,
                    title = "深色模式",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "跟随系统",
                    switchValue = true,
                    icon = SettingsRowIcon(name = "background"),
                    action = SettingsAction.WRITE_SETTING,
                    actionTarget = "themeMode",
                ),
                // SLIDER：行尾读数 + 建议点位（材质面板那几根旋钮靠它好停）。
                SettingsRow(
                    id = "preview.row.slider",
                    component = MiuixRowComponent.SLIDER,
                    titleKey = NON_ARB_TEXT,
                    title = "字号",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "整页文字大小",
                    value = "16sp",
                    sliderValue = 16.0,
                    slider = SettingsSliderSpec(
                        min = 12.0,
                        max = 24.0,
                        divisions = 12,
                        defaultValue = 16.0,
                        showKeyPoints = true,
                        keyPoints = listOf(14.0, 16.0, 18.0),
                        dialogHelper = "可输入 12~24 之间的值",
                    ),
                ),
                // DROPDOWN：行尾当前项。
                SettingsRow(
                    id = "preview.row.dropdown",
                    component = MiuixRowComponent.DROPDOWN,
                    titleKey = NON_ARB_TEXT,
                    title = "每周起始日",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "课表第一列从哪天算",
                    options = listOf(
                        SettingsOption(id = "mon", labelKey = NON_ARB_TEXT, label = "星期一"),
                        SettingsOption(id = "sun", labelKey = NON_ARB_TEXT, label = "星期日"),
                    ),
                    selectedOptionId = "mon",
                    action = SettingsAction.WRITE_SETTING,
                ),
                // CHECKBOX：方框勾选（开关之外的另一形态）。
                SettingsRow(
                    id = "preview.row.checkbox",
                    component = MiuixRowComponent.CHECKBOX,
                    titleKey = NON_ARB_TEXT,
                    title = "显示周末",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "课表里保留周六日两列",
                    switchValue = false,
                    action = SettingsAction.WRITE_SETTING,
                ),
                // COLOR_SWATCH：行尾 36dp 色块（官方没有承载任意色值的行）。
                SettingsRow(
                    id = "preview.row.color",
                    component = MiuixRowComponent.COLOR_SWATCH,
                    titleKey = NON_ARB_TEXT,
                    title = "卡片文字色",
                    value = "#1F1F1F",
                    action = SettingsAction.COLOR_PICKER,
                ),
                // RADIO（多选项）：一行里横排全部分段（材质面板那三处）。
                SettingsRow(
                    id = "preview.row.segmented",
                    component = MiuixRowComponent.RADIO,
                    titleKey = NON_ARB_TEXT,
                    title = "默认材质",
                    options = listOf(
                        SettingsOption(id = "glass", labelKey = NON_ARB_TEXT, label = "玻璃"),
                        SettingsOption(id = "solid", labelKey = NON_ARB_TEXT, label = "实心"),
                        SettingsOption(id = "paper", labelKey = NON_ARB_TEXT, label = "纸张"),
                    ),
                    selectedOptionId = "glass",
                    action = SettingsAction.WRITE_SETTING,
                ),
            ),
        ),
        SettingsGap(id = "preview.gap"),
        // 整宽说明：不在单行 11 / 17 字口径内，本来就该折行。
        SettingsDescription(
            id = "preview.description",
            textKey = NON_ARB_TEXT,
            text = "以上只用于预览排版，数值与文案都不是真实设置。",
        ),
        // 控制卡：标题 + 取值 + 两颗按钮（双按钮走 weight 平分分支）。
        SettingsInline(
            id = "preview.control.theme",
            kind = InlineKind.CONTROL_CARD,
            note = "预览用：官方 preference 族没有「标题 + 取值 + 按钮」的卡头",
            labelKey = NON_ARB_TEXT,
            label = "当前主题",
            value = "基于默认蓝修改",
            texts = listOf(
                // 键必须是 controlCardWiring 认得的，否则按钮画得出、点不动。
                SettingsInlineText(key = "themeResetToPreset", text = "重置"),
                SettingsInlineText(key = "themeSaveCurrent", text = "保存当前主题"),
            ),
        ),
    ),
)

/**
 * 分栏页（预览区 4 : 列表 6）用的 spec：小顶栏 + 顶栏齿轮 + 固定底栏，行只放三种
 * 特殊形态。这是 [SettingsPageScreen] 另一条结构分支的输入。
 */
private fun previewSettingsSplitSpec(): SettingsPageSpec = SettingsPageSpec(
    id = "preview.settings.split",
    titleKey = NON_ARB_TEXT,
    title = "课程卡片",
    // 小顶栏：课程卡片页 / 课表页不折叠大标题，列表也不挂折叠联动。
    collapsibleLargeTitle = false,
    previewFlex = 4,
    contentFlex = 6,
    // 顶栏右侧齿轮（节假日标记页右上角那颗）。
    topBarAction = SettingsTopAction(route = "b.advanced", semanticsLabel = "高级设置"),
    // 固定底栏：不随列表滚动（节假日高级页的「检查更新」就是 Column 的最后一个子项）。
    footerNode = SettingsInline(
        id = "preview.footer",
        kind = InlineKind.CONTROL_CARD,
        note = "预览用：固定底栏，单颗按钮（走 fillMaxWidth 整宽分支）",
        labelKey = NON_ARB_TEXT,
        label = "节假日数据",
        texts = listOf(SettingsInlineText(key = "holidayCheckUpdate", text = "检查更新")),
    ),
    nodes = listOf(
        SettingsLabel(
            id = "preview.label.holiday",
            textKey = NON_ARB_TEXT,
            text = "法定节假日",
        ),
        SettingsGroup(
            id = "preview.group.holiday",
            children = listOf(
                // 危险行：标题取 QingyuFixedTokens.DESTRUCTIVE。
                SettingsRow(
                    id = "preview.row.destructive",
                    component = MiuixRowComponent.ARROW,
                    titleKey = NON_ARB_TEXT,
                    title = "恢复默认设置",
                    destructive = true,
                    action = SettingsAction.RESET_SCOPE,
                ),
                // 变淡行 + 长按：整行 55% 透明度，点击与长按各是一条通路。
                SettingsRow(
                    id = "preview.row.dimmed",
                    component = MiuixRowComponent.ARROW,
                    titleKey = NON_ARB_TEXT,
                    title = "国庆节",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "已过去",
                    dimmed = true,
                    longPressAction = SettingsAction.DIALOG,
                ),
                // 上下两行：时刻在上、正文在下（高级页的日志条目）。
                SettingsRow(
                    id = "preview.row.stacked",
                    component = MiuixRowComponent.ARROW,
                    titleKey = NON_ARB_TEXT,
                    title = "10-08 09:12",
                    subtitleKey = NON_ARB_TEXT,
                    subtitle = "节假日数据已更新",
                    stacked = true,
                ),
            ),
        ),
    ),
)

/** 一档预览的公共身体：一页 spec + 外观档位（分栏页另传预览槽）。 */
@Composable
private fun PreviewSettingsPageScreen(
    spec: SettingsPageSpec,
    preview: (@Composable () -> Unit)? = null,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        SettingsPageScreen(spec = spec, preview = preview)
    }
}

/** 分栏页顶部「预览区」的占位：真实宿主在这里注入课程卡片 / 课表。 */
@Composable
private fun PreviewSettingsSlotPlaceholder() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "预览区",
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

// ── 单档：结构与外观 ───────────────────────────────────────────────────────

@Suppress("unused")
@Preview(name = "1 常规列表", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun SettingsPageScreenPreviewList() {
    PreviewSettingsPageScreen(previewSettingsSpec())
}

@Suppress("unused")
@Preview(name = "2 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun SettingsPageScreenPreviewDark() {
    PreviewSettingsPageScreen(previewSettingsSpec(), dark = true)
}

@Suppress("unused")
@Preview(name = "3 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun SettingsPageScreenPreviewLargeText() {
    PreviewSettingsPageScreen(previewSettingsSpec(), textScale = 1.3f)
}

@Suppress("unused")
@Preview(name = "4 分栏 4:6", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun SettingsPageScreenPreviewSplit() {
    PreviewSettingsPageScreen(
        spec = previewSettingsSplitSpec(),
        preview = { PreviewSettingsSlotPlaceholder() },
    )
}

// ── 整页档：900 一屏会截断，这一档按整页高度渲染（2026-11-10，评审派单：全仓预览系统性截断）

@Suppress("unused")
@Preview(name = "5 整页 1600", showBackground = true, widthDp = 400, heightDp = 1600)
@Composable
private fun SettingsPageScreenPreviewFullPage() {
    PreviewSettingsPageScreen(previewSettingsSpec())
}

@Suppress("unused")
@Preview(name = "6 整页 1600 暗色", showBackground = true, widthDp = 400, heightDp = 1600)
@Composable
private fun SettingsPageScreenPreviewFullPageDark() {
    PreviewSettingsPageScreen(previewSettingsSpec(), dark = true)
}

@Suppress("unused")
@Preview(name = "7 整页 1600 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 1600)
@Composable
private fun SettingsPageScreenPreviewFullPageLargeText() {
    PreviewSettingsPageScreen(previewSettingsSpec(), textScale = 1.3f)
}
