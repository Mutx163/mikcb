package com.mutx163.qingyu.pages.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.R
import com.mutx163.qingyu.app.SettingsActionDispatcher
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuLoadingInline
import com.mutx163.qingyu.components.QingyuLoadingSlot
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.infra.ReportActionTrail as Trail
import com.mutx163.qingyu.pages.timetable.TimetableStrings
import com.mutx163.qingyu.theme.QingyuFixedTokens
import com.mutx163.qingyu.theme.QingyuIconColors
import com.mutx163.qingyu.theme.QingyuShapes
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Next
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

@Composable
internal fun SettingsRowView(
    row: SettingsRow,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
) {
    val click: (() -> Unit)? = row.action?.let { action ->
        {
            Trail.action("setting", phase = "click", result = action.name.lowercase())
            onAction(action, row.actionTarget, row.id)
        }
    }
    val icon = row.icon
    val navigationSource = rememberSettingsNavigationSource(row, click)
    val currentDetail = row.actionTarget != null && row.actionTarget == LocalSelectedSettingsRoute.current
    when (row.component) {
        MiuixRowComponent.SWITCH -> SwitchPreference(
            checked = row.switchValue ?: false,
            onCheckedChange = {
                Trail.action("switch", phase = "request", result = if (it) "enable" else "disable", detail = safeRowToken(row.id))
                onAction(row.action ?: SettingsAction.WRITE_SETTING, row.actionTarget, row.id)
            },
            title = row.title,
            summary = row.subtitle,
            enabled = row.enabled,
            startAction = if (icon != null) {
                { SettingsLeadingBadge(icon) }
            } else {
                null
            },
        )

        MiuixRowComponent.ARROW -> when {
            // 上下两行（高级页的更新日志：时刻在上、正文在下，Flutter `:750-781`）。
            row.stacked -> StackedRow(row = row)
            // 长按行（自定义假期的长按删除，Flutter `:568-570`）。
            row.longPressAction != null -> LongPressArrowRow(
                row = row,
                icon = icon,
                click = click,
                onAction = onAction,
            )
            else -> ArrowPreference(
                modifier = navigationSource.modifier.then(if (currentDetail) Modifier.semantics { selected = true } else Modifier),
                title = row.title,
                titleColor = titleColors(row, currentDetail),
                summary = row.subtitle,
                onClick = navigationSource.onClick,
                enabled = row.enabled,
                startAction = if (icon != null) {
                    { SettingsLeadingBadge(icon) }
                } else {
                    null
                },
                endActions = {
                    TrailingText(SettingsRowRenderTable.trailingText(row))
                    // 行尾进行中（发布版 `_MiuixSettingsPreference(endActions: [SizedBox(16,16,
                    // CircularProgressIndicator(strokeWidth: 2))])`，`settings_weather.dart:71-78`）。
                    // 走共享件（评审 P6-1）：按钮档 16dp / 2dp 线宽、取主题主色，与发布版同值；
                    // 默认 false ⇒ 既有行零变化。
                    if (row.trailingSpinner) {
                        QingyuLoadingInline(slot = QingyuLoadingSlot.Button)
                    }
                    row.trailingAction?.let { TrailingActionHint(it) }
                },
            )
        }

        MiuixRowComponent.SLIDER -> SliderRow(row = row, onAction = onAction)

        MiuixRowComponent.DROPDOWN -> {
            val items = row.options.map { it.label }
            val selected = row.options.indexOfFirst { it.id == row.selectedOptionId }
            val leading: (@Composable () -> Unit)? = icon?.let { badge ->
                { SettingsLeadingBadge(badge) }
            }
            val select: (Int) -> Unit = { index ->
                val option = row.options.getOrNull(index)
                Trail.action("dropdown", phase = "select", result = "selected", detail = safeRowToken(option?.id ?: row.id))
                onAction(
                    row.action ?: SettingsAction.WRITE_SETTING,
                    option?.id ?: row.actionTarget,
                    row.id,
                )
            }
            // 切换缩放档会同时改变导航裁剪和退出方向行，让菜单在独立窗口退场，避免反复采样变化中的页面。
            if (row.id == SettingsGeneralPage.ROW_BACK_ANIMATION) {
                WindowDropdownPreference(
                    items = items,
                    selectedIndex = selected,
                    title = row.title,
                    summary = row.subtitle,
                    enabled = row.enabled,
                    startAction = leading,
                    onSelectedIndexChange = select,
                )
                return
            }
            GlassDropdownPreference(
                backdrop = LocalQingyuPageBackdrop.current,
                items = items,
                selectedIndex = selected,
                title = row.title,
                summary = row.subtitle,
                enabled = row.enabled,
                startAction = leading,
                onSelectedIndexChange = select,
            )
        }

        // 单选项有两种形态，靠 `options` 的条数区分：
        // * 一条 = 本仓设置族的常规写法「一选项一行」（`SettingsAppearancePage` 那批），
        //   行本身就是那颗单选钮；
        // * 多条 = **一行里横排全部分段**（材质面板的「默认材质 / 首页顶栏玻璃 /
        //   卡片外观」三处，Dart 是 `_MaterialSegmented`，即官方 `TabRow` 的轮廓轨道 +
        //   连续滑动指示器）。上一版只读 `selectedOptionId`、不画 `options`，
        //   于是这三处在屏上是「一行单选、选项既看不见也点不到」。
        MiuixRowComponent.RADIO -> if (row.options.size > 1) {
            SegmentedRow(row = row, onAction = onAction)
        } else {
            // 行首色点（发布版 `HyperosChoiceTile(prefix: HyperosColorDot(...))`）：
            // 主题预设 11 档取 `options[0].seedHex`；已存主题没有 seedHex，取
            // `previewColors.first()`（发布版 `savedThemeSeedHex` 的兜底就是它，
            // `theme_manage_sheets.dart:320-325`）。
            val dotHex = row.options.firstOrNull()?.seedHex ?: row.previewColors.firstOrNull()
            RadioButtonPreference(
                title = row.title,
                selected = row.selectedOptionId != null,
                onClick = click ?: {},
                summary = row.subtitle,
                enabled = row.enabled,
                startAction = if (dotHex != null) {
                    { ColorDot(hex = dotHex) }
                } else {
                    null
                },
                endActions = {
                    row.trailingAction?.let { label ->
                        val kind = row.trailingActionKind
                        if (kind == null) {
                            TrailingActionHint(label)
                            return@let
                        }
                        SettingsThemeMenuButton(label) {
                            onAction(kind, trailingTargetOf(row), row.id)
                        }
                    }
                },
                // 已存主题的四枚预览色点（发布版 `subtitle: ThemePreviewDots(previewColors)`）。
                // 官方行的 `summary` 只收文本，所以走同一个组件的 `bottomAction` —— 它就是
                // 标题/摘要下方那一行（`BasicComponent` 里 8dp 间隔后渲染），位置与摘要一致。
                bottomAction = if (row.previewColors.isNotEmpty()) {
                    { ThemePreviewDots(colors = row.previewColors) }
                } else {
                    null
                },
            )
        }

        MiuixRowComponent.CHECKBOX -> CheckboxPreference(
            title = row.title,
            checked = row.switchValue ?: false,
            onCheckedChange = {
                Trail.action("switch", phase = "request", result = if (it) "enable" else "disable", detail = safeRowToken(row.id))
                onAction(row.action ?: SettingsAction.WRITE_SETTING, row.actionTarget, row.id)
            },
            summary = row.subtitle,
            enabled = row.enabled,
        )

        MiuixRowComponent.COLOR_SWATCH -> ArrowPreference(
            title = row.title,
            titleColor = titleColors(row),
            onClick = click,
            enabled = row.enabled,
            endActions = { ColorSwatch(hex = row.value) },
        )
    }
}

/**
 * 上下两行的行（[SettingsRow.stacked]）：第一行 [SettingsRow.title] 用次要色小字，
 * 第二行 [SettingsRow.subtitle] 用正文字色——逐字对齐 Flutter 高级页的更新日志条目
 * （`settings_holiday.dart:750-781`：时刻 `listDetail` + tabular 数字，正文 `listDetail`
 * + `primaryText` 色）。
 *
 * 用官方 `BasicComponent` 的 content 槽承载，不自绘行容器；`enabled = false` 让它不响应点击
 * （原版日志条目本来就不可点）。tabular 数字（`tnum`）在 Dart 侧是
 * `FontFeature.tabularFigures()`，Compose 的同义写法是 `fontFeatureSettings = "tnum"`。
 *
 * 行内边距按 [SettingsRow.compact] 分两档（2026-11-10，Chief 批 B）：默认仍是官方
 * `BasicComponentDefaults.InsideMargin`（16dp 四边），紧凑档见 [CompactStackedInsideMargin]。
 */
@Composable
private fun StackedRow(row: SettingsRow) {
    if (row.compact) {
        // 紧凑档（评审 三-09）：**不走 `BasicComponent`**。
        // 官方 `BasicComponent` 内部写死 `.heightIn(min = 56.dp)`
        // （`miuix 0.9.5 官方 basic/Component.kt:161`），行高永远压不到发布版那条
        // 「一卡多条目」的节奏（更新日志一条约 36dp = 两行 14sp + 2dp 缝）。
        // 发布版这里本来就不是「一行 preference」，而是卡内一组 Text 列
        // （`settings_holiday.dart:736-767`），所以直接照它排：左右 16dp、上下 0，
        // 纵向节奏由卡层的 `spacedBy(6.dp)` + 卡内 12dp 承担。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp),
        ) {
            Text(
                text = row.title,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                style = MiuixTheme.textStyles.body2.copy(fontFeatureSettings = "tnum"),
            )
            if (!row.subtitle.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = row.subtitle!!,
                    color = MiuixTheme.colorScheme.onBackground,
                    style = MiuixTheme.textStyles.body2,
                )
            }
        }
        return
    }
    BasicComponent(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = BasicComponentDefaults.InsideMargin,
        enabled = row.enabled,
    ) {
        Text(
            text = row.title,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            style = MiuixTheme.textStyles.body2.copy(fontFeatureSettings = "tnum"),
        )
        if (!row.subtitle.isNullOrEmpty()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = row.subtitle!!,
                color = MiuixTheme.colorScheme.onBackground,
                style = MiuixTheme.textStyles.body2,
            )
        }
    }
}

/**
 * 支持长按的行（[SettingsRow.longPressAction]）：外观与官方 `ArrowPreference` 一致
 * （标题 / 摘要 / 行首徽章 / 行尾文本 + 右箭头），但点击与长按都挂在我们自己的
 * `Modifier.combinedClickable` 上。
 *
 * 为什么要重画这一行：官方 `ArrowPreference` **没有长按回调**（0.9.4 `ArrowPreference.kt:49-62`
 * 的形参表里只有 `onClick`），而 Flutter 侧的自定义假期行有 `onLongPress`（`:568-570`）。
 * `BasicComponent` 只在 `onClick != null` 时才自己挂 `clickable`（`Component.kt:146-158`），
 * 所以这里传 `onClick = null`、由外层 `combinedClickable` 同时接管点击与长按——
 * 仍然是官方组件 + 官方指示（`LocalIndication`），没有自研控件。
 */
@Composable
private fun LongPressArrowRow(
    row: SettingsRow,
    icon: SettingsRowIcon?,
    click: (() -> Unit)?,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val longPress = row.longPressAction ?: return
    BasicComponent(
        modifier = Modifier.combinedClickable(
            interactionSource = interaction,
            indication = LocalIndication.current,
            enabled = row.enabled,
            onLongClick = { onAction(longPress, row.longPressTarget, row.id) },
            onClick = { click?.invoke() },
        ),
        title = row.title,
        titleColor = titleColors(row),
        summary = row.subtitle,
        startAction = if (icon != null) {
            { SettingsLeadingBadge(icon) }
        } else {
            null
        },
        endActions = {
            // 与官方 ArrowPreference 同一套排布：行尾读数（有的话）在前、右箭头在后。
            val trailing = SettingsRowRenderTable.trailingText(row)
            if (!trailing.isNullOrEmpty()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .padding(end = 8.dp),
                ) {
                    TrailingText(trailing)
                }
            }
            ArrowEndAction(enabled = row.enabled)
        },
        enabled = row.enabled,
        interactionSource = interaction,
    )
}

/**
 * 行尾右箭头：逐字对齐官方 `ArrowPreference` 的 `ArrowPreferenceEndAction`
 * （`MiuixIcons.Symbol.Next` + `SymbolWeights.Light`、布局盒 10×16dp + 无界绘制 12×32dp、
 * `onSurfaceVariantActions` / 禁用 `disabledOnSecondaryVariant`）。
 * 此前用 `ChevronForward` 硬塞进 10×16dp 会明显偏小。
 */
@Composable
private fun RowScope.ArrowEndAction(enabled: Boolean) {
    val tint = if (enabled) {
        MiuixTheme.colorScheme.onSurfaceVariantActions
    } else {
        MiuixTheme.colorScheme.disabledOnSecondaryVariant
    }
    val tintFilter = remember(tint) { ColorFilter.tint(tint) }
    val flipModifier = if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
        Modifier.graphicsLayer { scaleX = -1f }
    } else {
        Modifier
    }
    Image(
        modifier = Modifier
            .size(width = 10.dp, height = 16.dp)
            .align(Alignment.CenterVertically)
            .wrapContentSize(unbounded = true)
            .size(width = 12.dp, height = 32.dp)
            .then(flipModifier),
        painter = rememberSymbolPainter(MiuixIcons.Symbol.Next, weight = SymbolWeights.Light),
        contentDescription = null,
        colorFilter = tintFilter,
    )
}

/** 学期摘要和右侧入口共用整卡点击区域。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SummaryCardRow(
    row: SettingsRow,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
) {
    val click: (() -> Unit)? = row.action?.let { action ->
        {
            Trail.action("setting", phase = "click", result = action.name.lowercase())
            onAction(action, row.actionTarget, row.id)
        }
    }
    val navigationSource = rememberSettingsNavigationSource(row, click, QingyuShapes.SETTINGS_GROUP_RADIUS.dp)
    QingyuCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = QingyuShapes.ROW_PADDING_HORIZONTAL.dp)
            .then(navigationSource.modifier),
        cornerRadius = QingyuShapes.SETTINGS_GROUP_RADIUS.dp,
        // 内边距从卡片挪进内容（2026-11-10 按压热区修复）：miuix `Card` 的 clickable 节点挂在
        // `insideMargin` **外面**，测的就是整卡热区；而把 16dp 留在 `insideMargin`、点击挂在里层
        // `Row` 上时，热区只剩「卡片减去四周 16dp」的中间小长方形（用户真机实报：按压只亮中间一块）。
        insideMargin = PaddingValues(0.dp),
        // 整卡可点（发布版 `HyperosSummaryCard` → `HyperosPressableRow` 铺满整行）。
        onClick = navigationSource.onClick,
        // 只要水洗、不要 Sink 缩放：发布版的按压是 25ms 延迟的整面 alpha 水洗，没有下沉缩放。
        pressFeedbackType = PressFeedbackType.None,
    ) {
        val compact = LocalConfiguration.current.screenWidthDp < 370
        val progress = row.semesterProgress
        val colors = MiuixTheme.colorScheme
        val styles = MiuixTheme.textStyles
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 84.dp)
                .then(if (compact) Modifier.padding(12.dp) else Modifier.padding(16.dp)),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 9.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (row.leadingAppIcon) {
                Image(
                    painter = painterResource(id = R.mipmap.ic_launcher_background),
                    contentDescription = null,
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(13.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = progress?.let { TimetableStrings.formatWeekLabel(it.week) } ?: row.title,
                        modifier = Modifier.alignByBaseline(),
                        style = styles.title3.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                        color = colors.onBackground,
                    )
                    if (progress != null) {
                        Text(
                            text = TimetableStrings.availableWeeks(progress.total),
                            modifier = Modifier.alignByBaseline(),
                            style = styles.footnote1,
                            color = colors.onSurfaceVariantSummary,
                        )
                    }
                }
                row.subtitle?.let { subtitle ->
                    Text(text = subtitle, style = styles.footnote1, color = colors.onSurfaceVariantSummary)
                }
                if (progress != null) {
                    Spacer(Modifier.height(6.dp))
                    val teal = Color(QingyuIconColors.TEAL)
                    Row(
                        modifier = Modifier.widthIn(max = 164.dp).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        for (week in 1..progress.total) {
                            val color = when {
                                week < progress.week -> teal.copy(alpha = 0.42f)
                                week == progress.week -> teal
                                else -> colors.onSurfaceVariantSummary.copy(alpha = 0.18f)
                            }
                            QingyuCard(
                                modifier = Modifier.weight(1f).height(4.dp),
                                cornerRadius = 2.dp,
                                colors = CardDefaults.defaultColors(color = color),
                            ) {}
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val settings = SettingsStringsExt2.settingsSemesterScreenTitle
                val label = if (row.titleKey == settings.key) SettingsStringsExt2.semesterSetup else settings
                Row(modifier = Modifier.padding(end = 8.dp)) {
                    TrailingText(label.text)
                }
                ArrowEndAction(enabled = row.enabled)
            }
        }
    }
}

/**
 * 「一行里横排全部分段」的单选行。
 *
 * ## 它对应 Dart 的哪个控件
 *
 * `_MaterialSegmented`（`settings_appearance_editor.dart:2358-2398`）—— 薄适配层，真正
 * 的控件是全 App 共用的 `HyperosTabRow`，内部即官方 `MiuixTabRowWithContour`
 * （超椭圆轨道 + 一整块连续滑动的指示器 + 选中态自动加粗 + 每格自带
 * 「第几个 / 共几个、是否选中」的读屏语义）。Compose 侧因此直接用它，
 * **不要再手搓灰轨道 + 全圆胶囊**：那一版 2026-09-26 已被否掉（圆角塌成胶囊撞上
 * 本项目的圆角规矩），而且会造出全项目第二个分段方言。
 *
 * ## 为什么要把 min/max 宽度改成 0 / ∞
 *
 * 上游默认按 62~84dp 定宽从左排，格数少时右边空一大块（`calculateTabWidth` 把
 * 理想宽度夹到这个区间）。Dart 的适配层把这一条改掉了（「默认铺满整行」），
 * 这里用同一手法：夹取区间放到两端，于是 `idealWidth = 可用宽 / 格数` 原样生效。
 *
 * ## 为什么这一行不画 `row.title`
 *
 * 材质面板三处（默认材质 / 首页顶栏玻璃 / 卡片外观）在 Dart 里都是
 * 「`HyperosSectionLabel` 分组标题 + 分段」，分段自身没有标题；模型里的
 * `row.title` 只是给文案对照测试用的元数据，画出来会和分组标题重复一遍。
 */
@Composable
private fun SegmentedRow(
    row: SettingsRow,
    onAction: (action: SettingsAction, target: String?, rowId: String) -> Unit,
) {
    val selectedIndex = row.options.indexOfFirst { it.id == row.selectedOptionId }
        .coerceAtLeast(0)
    TabRowWithContour(
        tabs = row.options.map { it.label },
        selectedTabIndex = selectedIndex,
        onTabSelected = { index ->
            val option = row.options.getOrNull(index)
            if (option != null) {
                onAction(row.action ?: SettingsAction.WRITE_SETTING, option.id, row.id)
            }
        },
        minWidth = 0.dp,
        maxWidth = Dp.Infinity,
        // 与行内其它控件同一条左缘轴线（官方 preference 的 `insideMargin` 是 16）。
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** 行尾读数（`HyperosSliderTile.valueLabel` / `HyperosNavTile.details` 同一槽位）。 */
@Composable
private fun RowScope.TrailingText(text: String?) {
    if (text.isNullOrEmpty()) return
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
        style = MiuixTheme.textStyles.body2,
    )
}

@Composable
private fun RowScope.TrailingActionHint(text: String) {
    Text(
        text = text,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        style = MiuixTheme.textStyles.footnote1,
    )
}

/**
 * 行尾动作的 target：`SHEET` 专指「已存主题的更多操作」。
 *
 * 该行的行点击也是 `SHEET`（发布版点行进预览弹层），所以行尾这次必须带一个
 * 能区分的页内 target（[SettingsActionDispatcher.SAVED_THEME_ACTIONS_TARGET]），
 * 否则宿主会把两次点击都当成同一个动作。其余动作（编辑器里的 `DIALOG` /
 * `WRITE_SETTING`）沿用行自己的 `actionTarget`。
 */
private fun trailingTargetOf(row: SettingsRow): String? =
    if (row.trailingActionKind == SettingsAction.SHEET) {
        SettingsActionDispatcher.SAVED_THEME_ACTIONS_TARGET
    } else {
        row.actionTarget
    }

/** 行尾色块（`timetable_text_color_settings.dart:320-334`：36dp、圆角 10、1px 描边）。 */
@Composable
private fun RowScope.ColorSwatch(hex: String?) {
    val argb = SettingsRowRenderTable.colorFromHex(hex)
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(argb))
            .border(
                width = 1.dp,
                color = MiuixTheme.colorScheme.outline,
                shape = RoundedCornerShape(10.dp),
            ),
    )
}

/** 行首色点（`ui/hyperos/widgets/indicators.dart:8-26` 的 `HyperosColorDot`：16dp 实心圆、无描边）。 */
@Composable
private fun ColorDot(hex: String) {
    Box(
        modifier = Modifier
            .size(16.dp)
            .clip(CircleShape)
            .background(Color(SettingsRowRenderTable.colorFromHex(hex))),
    )
}

/**
 * 已存主题的预览色点（`widgets/theme_manage_sheets.dart:238-260` 的 `ThemePreviewDots`）：
 * 最多 4 枚、14dp 圆点、间距 4dp、0.5dp 描边（描边色取 `ThemeColorDot` 同款的界面边框色）。
 */
@Composable
private fun ThemePreviewDots(colors: List<String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        colors.take(4).forEach { hex ->
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Color(SettingsRowRenderTable.colorFromHex(hex)))
                    .border(0.5.dp, MiuixTheme.colorScheme.outline, CircleShape),
            )
        }
    }
}

/** 危险操作行的标题色：官方没有 destructive 槽，取 theme/ 桥的固定 token。 */
@Composable
private fun titleColors(row: SettingsRow, currentDetail: Boolean = false): top.yukonga.miuix.kmp.basic.BasicComponentColors {
    if (!row.destructive) return BasicComponentDefaults.titleColor(
        if (currentDetail) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onBackground,
        MiuixTheme.colorScheme.disabledOnSurface,
    )
    val destructive = Color(QingyuFixedTokens.DESTRUCTIVE)
    return BasicComponentDefaults.titleColor(destructive, destructive.copy(alpha = 0.45f))
}

/** 只放行英文标识符样式的 row id / option id（不含中文标题、不含用户输入）。 */
private fun safeRowToken(raw: String): String =
    raw.takeIf { it.length in 1..60 && it.all { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '.' || ch == '-' } } ?: "item"
