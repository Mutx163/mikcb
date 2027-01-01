package com.mutx163.qingyu.pages.time_scheme

import androidx.compose.animation.Crossfade
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.blur.Backdrop
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import top.yukonga.miuix.kmp.basic.IconButtonDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuGlassIconButton
import com.mutx163.qingyu.components.QingyuLoadingCenter
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuSectionGap
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.core.parseClockMinutesOrNull
import com.mutx163.qingyu.theme.QingyuIconColors
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Location
import top.yukonga.miuix.kmp.icon.symbol.Months
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 时间模板管理页（列表页）的渲染层。
 *
 * 视觉与行为的唯一基准是 Flutter `lib/screens/time_scheme_management_screen.dart`：
 * 骨架对 `build`（:120-176），
 * 单张模板卡对 `_buildSchemeCard`（:450-560）。本层是**纯渲染**：所有取值来自
 * [TimeSchemeManagementModel]，所有点击只**上报**（`onCreate` / `onOpenMenu` /
 * `onApply` / `onEditSections` / 两个入口回调），写盘与弹层显隐在宿主
 * （`app/TimeSchemeHost.kt`）。
 *
 * 入口先展示当前课表的节次和编辑入口，随后是模板库、地点和日期规则。
 *
 * ## 与 Dart 的已知差异（诚实清单）
 *
 * - **入口行图标**：地点用官方 `Location`（= Dart `place_outlined`）；日期规则用官方
 *   `Months`（月历），因为 miuix 没有 `event_available`（带勾选的日历）那一款。
 * - **图标与标题的间距**：官方 `ArrowPreference` 的 `startAction` 与文字固定 8dp，
 *   Dart 的 `settingsIconGap` 是 12dp，所以入口行徽标外包了 4dp 的 `padding(end)` 补足。
 */

/**
 * @param model 已算好的页面模型（空态判据、入口行行尾、卡片行、使用中判据）
 * @param onBack 返回
 * @param onCreate 顶栏「新建模板」
 * @param onOpenMenu 卡片右上「更多」→ 宿主弹**锚点菜单**；`anchor` 是该按钮的窗口矩形
 *   （渲染层现量、宿主据此定位，贴发布版 `HyperosAnchorMenuPopup`）
 * @param onApply 卡片底部「应用到当前课表」
 * @param onEditSections 卡片底部「编辑节次」
 * @param onOpenLocationEntry 进「地点作息匹配」
 * @param onOpenDateRules 进「日期作息规则」
 */
@Composable
fun TimeSchemeManagementPage(
    model: TimeSchemeManagementModel,
    onBack: () -> Unit,
    onCreate: () -> Unit,
    onOpenMenu: (schemeId: String, anchor: GlassPopupAnchor, backdrop: Backdrop?, icon: @Composable () -> Unit) -> Unit,
    onApply: (schemeId: String) -> Unit,
    onEditSections: (schemeId: String) -> Unit,
    onOpenLocationEntry: () -> Unit,
    onOpenDateRules: () -> Unit,
    /**
     * 数据首装载中（宿主在后台线程读仓储快照 + 算引用索引）。
     * 为 true 时页面先画一帧**转圈**，别让用户对着空页等（旧实现同步算在主线程上，
     * 首帧被阻塞数秒、数据回来才一次性渲染）。
     */
    isLoading: Boolean = false,
) {
    val dark = isSystemInDarkTheme()

    QingyuPageScaffold(
        title = model.title,
        onBack = onBack,
        // 右上动作键与左上返回键同一套外观：共享玻璃圆底 + 细边 + 小外浮影。
        actions = {
            // Dart `FHeaderAction(icon: Icons.add_rounded, semanticsLabel: newSchemeTooltip)`
            QingyuGlassIconButton(
                onClick = onCreate,
                contentDescription = model.newSchemeTooltip,
                icon = MiuixIcons.Symbol.Add.toImageVector(),
                tint = Color(QingyuTheme.actionIcon(dark)),
            )
        },
    ) {
        // 加载态 → 内容用 180ms 交叉淡入：不再「空页停几秒、内容猛一下弹出来」。
        Crossfade(
            targetState = isLoading,
            animationSpec = tween(durationMillis = 180),
            label = "timeSchemeLoading",
        ) { loading ->
            QingyuPageList(
                innerPadding = innerPadding,
                scrollBehavior = scrollBehavior,
                horizontalPadding = QingyuPageCardMargin,
                verticalArrangement = Arrangement.spacedBy(QingyuSectionGap),
            ) {
                if (loading) {
                    item(key = "timeSchemeLoading") {
                        TimeSchemeLoadingState()
                    }
                } else {
                    val rows = model.rows
                    val otherSchemes = rows.filterNot { it.isActive }
                    item(key = "currentSchedule") {
                        CurrentSchedule(model, rows.firstOrNull { it.isActive }, onOpenMenu, onEditSections)
                    }
                    if (model.isEmpty || otherSchemes.isNotEmpty()) {
                        item(key = "timeSchemeSectionTitle") {
                            val title = TimeSchemeManagementStrings.timeSchemeEntryTitle.takeIf { model.isEmpty }
                                ?: TimeSchemeManagementStrings.schemeOthers
                            QingyuSectionTitle(text = title.text, insideMargin = PaddingValues(horizontal = 16.dp))
                        }
                    }
                    if (model.isEmpty) {
                        item(key = "timeSchemeEmptyState") {
                            QingyuCard(modifier = Modifier.fillMaxWidth()) {
                                ArrowPreference(title = model.newSchemeTooltip, onClick = onCreate)
                            }
                        }
                    }
                    items(items = otherSchemes, key = { row -> row.scheme.id }) { row ->
                        SchemeCard(
                            row = row,
                            onOpenMenu = { anchor, backdrop, icon -> onOpenMenu(row.scheme.id, anchor, backdrop, icon) },
                            onApply = { onApply(row.scheme.id) },
                            onEditSections = { onEditSections(row.scheme.id) },
                        )
                    }
                    item(key = "timeSchemeRuleTitle") {
                        QingyuSectionTitle(
                            text = TimeSchemeManagementStrings.schemeAutoSwitch.text,
                            insideMargin = PaddingValues(horizontal = 16.dp),
                        )
                    }
                    item(key = "timeSchemeEntries") {
                        EntryCard(model, onOpenLocationEntry, onOpenDateRules)
                    }
                }
            }
        }
    }
}

@Composable
private fun CurrentSchedule(
    model: TimeSchemeManagementModel,
    active: TimeSchemeRow?,
    onOpenMenu: (String, GlassPopupAnchor, Backdrop?, @Composable () -> Unit) -> Unit,
    onEditSections: (String) -> Unit,
) {
    val strings = TimeSchemeManagementStrings
    val sections = model.currentSections
    var expanded by remember(sections) { mutableStateOf(false) }
    val summary = remember(sections) {
        // 保留前两节，按开课钟点补齐各时段，节号始终取原下标。
        val boundaries = listOf(12 * 60, 18 * 60)
        val periods = mutableSetOf<Int>()
        sections.indices.filter { index ->
            val start = parseClockMinutesOrNull(sections[index].startTime) ?: return@filter index < 2
            val period = boundaries.count { start >= it }
            periods.add(period) || index < 2
        }
    }
    QingyuCard(Modifier.fillMaxWidth(), insideMargin = QingyuCardDefaults.ContentInsideMargin) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(model.profileName, style = MiuixTheme.textStyles.title2)
                Text(
                    "${strings.usingNow.text} · ${model.currentName}",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
            if (active != null) SchemeMenuButton { anchor, backdrop, icon -> onOpenMenu(active.scheme.id, anchor, backdrop, icon) }
        }
        if (active != null) {
            Text(
                active.summary,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColorsPrimary(),
            onClick = { onEditSections(model.current?.id.orEmpty()) },
        ) {
            Text("${strings.editSectionsAction.text} · ${strings.quickGenerateAction.text}", textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(8.dp))
        sections.forEachIndexed { index, section ->
            if (!expanded && index !in summary) return@forEachIndexed
            val row = model.sectionRow(index, section)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(row.label, modifier = Modifier.weight(1f), style = MiuixTheme.textStyles.body2)
                val clockStyle = MiuixTheme.textStyles.title2.takeIf { index == 0 } ?: MiuixTheme.textStyles.title4
                Text(row.rangeText, style = clockStyle)
            }
        }
        if (sections.size > summary.size) {
            val label = strings.schemeCollapse.takeIf { expanded } ?: strings.schemeAllSections
            TextButton(text = label.text, modifier = Modifier.fillMaxWidth(), onClick = { expanded = !expanded })
        }
    }
}

/**
 * 首装载转圈（D1 加载态统一，档 A2：块内居中）。
 *
 * 原来是「[Box] + `padding(vertical = 120.dp)` + 裸 `CircularProgressIndicator()`」——
 * 留白与圈径都是本页自己拍的（120dp/默认 40dp）。统一后走组件
 * [QingyuLoadingCenter]`(fillPage = false)`：`fillMaxWidth` + `heightIn(min = 120.dp)`、
 * 24dp 圈、2.5dp 线宽，与 `CloudSyncPage` / `WarehouseCourseImportPage` 那几处同一个规格。
 * 这一处仍作为列表项渲染，所以用档 A2 而不是整页档 A1（A1 的 `fillMaxSize` 在 LazyColumn
 * 项里拿不到高度，会退化成 0 高）。
 */
@Composable
private fun TimeSchemeLoadingState() {
    QingyuLoadingCenter(fillPage = false)
}

/** 两个入口行：地点作息匹配 / 日期作息规则（Dart `_buildTimeSchemeListItem` index 0）。 */
@Composable
private fun EntryCard(
    model: TimeSchemeManagementModel,
    onOpenLocationEntry: () -> Unit,
    onOpenDateRules: () -> Unit,
) {
    // 行尾 details：null = 不显示（Dart 里 `details: 空 ? null : '…'`）。
    val locationDetails = model.locationEntryDetails
    val dateRuleDetails = model.dateRuleEntryDetails

    QingyuCard(
        modifier = Modifier.fillMaxWidth(),
        // 与 Flutter `HyperosListGroup` / `HyperosAdaptiveCard` 一致：设置组卡片圆角 24dp。
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
    ) {
        ArrowPreference(
            title = TimeSchemeManagementStrings.locationTimeMatchEntryTitle.text,
            startAction = {
                Box(modifier = Modifier.padding(end = 4.dp)) {
                    LeadingIconBadge(icon = MiuixIcons.Symbol.Location.toImageVector(), accent = Color(QingyuIconColors.ORANGE))
                }
            },
            // 官方的 endActions 是**非空**槽位（`@Composable RowScope.() -> Unit`），
            // 传 null 编译不过；没行尾时给一个什么都不画的槽位即可（与「不显示」等价）。
            endActions = {
                if (locationDetails != null) TrailingDetailText(locationDetails)
            },
            onClick = onOpenLocationEntry,
        )
        // 官方 ArrowSection.kt:44-95：多个 Preference 同卡、中间不加分割线。
        ArrowPreference(
            title = TimeSchemeManagementStrings.scheduleDateRuleSectionTitle.text,
            startAction = {
                Box(modifier = Modifier.padding(end = 4.dp)) {
                    LeadingIconBadge(icon = MiuixIcons.Symbol.Months.toImageVector(), accent = Color(QingyuIconColors.TEAL))
                }
            },
            endActions = {
                if (dateRuleDetails != null) TrailingDetailText(dateRuleDetails)
            },
            onClick = onOpenDateRules,
        )
    }
}

@Composable
private fun SchemeMenuButton(onOpenMenu: (GlassPopupAnchor, Backdrop?, @Composable () -> Unit) -> Unit) {
    val dark = isSystemInDarkTheme()
    val menuAnchor = rememberGlassPopupAnchor()
    val menuBackdrop = LocalQingyuPageBackdrop.current
    val menuIcon: @Composable () -> Unit = {
        Icon(
            imageVector = MiuixIcons.Symbol.More.toImageVector(),
            contentDescription = TimeSchemeManagementStrings.moreActionsTooltip.text,
            tint = Color(QingyuTheme.actionIcon(dark)),
            modifier = Modifier.size(20.dp),
        )
    }
    IconButton(
        modifier = Modifier.glassPopupAnchor(menuAnchor, cornerRadius = IconButtonDefaults.MinHeight / 2),
        onClick = { onOpenMenu(menuAnchor, menuBackdrop, menuIcon) },
    ) {
        Box(Modifier.glassPopupAnchorContent(menuAnchor)) { menuIcon() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SchemeCard(
    row: TimeSchemeRow,
    onOpenMenu: (GlassPopupAnchor, Backdrop?, @Composable () -> Unit) -> Unit,
    onApply: () -> Unit,
    onEditSections: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val primaryText = Color(QingyuTheme.primaryText(dark))
    val secondaryText = Color(QingyuTheme.secondaryText(dark))
    // 首节起止（Dart :516-522）：
    //   0 节 → '-'（占位符，坏数据也能渲染）
    //   1 节 → 该节 displayText
    //   多节 → 「{首节 displayText} 起」
    val firstSection = row.firstSectionText
    val sectionLine = when {
        row.hasNoSections -> NO_SECTION_PLACEHOLDER
        firstSection == null -> NO_SECTION_PLACEHOLDER
        row.sectionCount <= 1 -> firstSection
        else -> TimeSchemeManagementStrings.timeSchemeStartsAt.filled("start", firstSection)
    }

    QingyuCard(
        modifier = Modifier.fillMaxWidth(),
        // 与 Flutter `HyperosControlCard` 一致：设置组圆角 24dp + headerlessBodyPadding(16,16,16,12)。
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
        insideMargin = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LeadingIconBadge(icon = MiuixIcons.Symbol.Timer.toImageVector(), accent = Color(QingyuIconColors.BLUE))
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.title,
                    style = MiuixTheme.textStyles.body1.shiftWeight(QingyuWeightDelta.MEDIUM),
                    color = primaryText,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(sectionLine, style = MiuixTheme.textStyles.title4)
            }
            SchemeMenuButton(onOpenMenu)
        }
        Spacer(Modifier.height(8.dp))
        Text(row.summary, style = MiuixTheme.textStyles.footnote1, color = secondaryText)
        Spacer(Modifier.height(12.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SecondaryButton(
                label = TimeSchemeManagementStrings.applyToCurrentTimetable.text,
                onClick = onApply,
                modifier = Modifier.weight(1f),
            )
            SecondaryButton(
                label = TimeSchemeManagementStrings.editSectionsAction.text,
                onClick = onEditSections,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Dart `HyperosIconBadge`（`indicators.dart:143-166`）的对应物：
 * 26dp 实色圆角方块（圆角 7dp）+ 14dp 白色字形。
 */
@Composable
private fun LeadingIconBadge(icon: ImageVector, accent: Color) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(accent),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(14.dp),
        )
    }
}

/** 行尾 details：官方 `ArrowPreference` 的 endActions 槽位里的一段次要墨色文字。 */
@Composable
private fun TrailingDetailText(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
    )
}

/**
 * Dart `HyperosButtonVariant.secondary` 的对应物：浅底 + 主色文字（与导入页同款取法）。
 */
@Composable
private fun SecondaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        // 对齐 Flutter `HyperosButtonVariant.secondary`（非磨砂面板）：底色 `secondary`、
        // 字色 `onSecondaryVariant`、禁用用各自的 disabled 档。原来自定义的
        // surfaceVariant 底与卡片底太接近，读起来像纯文字、不像按钮。
        colors = ButtonDefaults.buttonColors(
            color = MiuixTheme.colorScheme.secondary,
            disabledColor = MiuixTheme.colorScheme.disabledSecondary,
            contentColor = MiuixTheme.colorScheme.onSecondaryVariant,
            disabledContentColor = MiuixTheme.colorScheme.disabledOnSecondaryVariant,
        ),
    ) {
        Text(text = label, textAlign = TextAlign.Center)
    }
}

/**
 * 「这套模板没有任何节次」时的占位符。
 *
 * 与 Dart 逐字一致的是 `'-'`（`_buildSchemeCard` 的 `switch (scheme.sectionCount) 0 => '-'`）：
 * 它是占位符而不是句子，ARB 里也没有对应键，所以不做本地化。
 */
private const val NO_SECTION_PLACEHOLDER = "-"

// ── Android Studio 预览（@Preview）────────────────────────────────────────────
//
// 与 `ContributorsPage` 同一套口径：一个 `Preview<页面>` 承担「模型 + 外观档位」，
// 下面每个 `@Preview` 只选一档。预览不接宿主：回调一律空实现，数据全是中文实义值。
//
// 模板实例走 `TimeScheme.fromJson`（写全限定名是刻意的：预览段只允许新增
// `Preview` / `QingyuPageTheme` 两个 import，不为预览再引 core 的构造工具）。

/** 预览用节次表：按 [count] 截取前几节，全是 45 分钟一节。 */
private fun previewSectionMaps(count: Int): List<Map<String, String>> {
    val template = listOf(
        "08:00" to "08:45",
        "08:55" to "09:40",
        "10:00" to "10:45",
        "10:55" to "11:40",
        "14:00" to "14:45",
        "19:00" to "19:45",
    )
    return template.take(count).map { (start, end) -> mapOf("startTime" to start, "endTime" to end) }
}

/** 预览用模板清单：一套 6 节、一套 4 节、一套没有节次（触发卡片上的「-」占位）。 */
private fun previewManagedSchemes(): List<com.mutx163.qingyu.core.TimeScheme> = listOf(
    com.mutx163.qingyu.core.TimeScheme.fromJson(
        mapOf(
            "id" to "scheme-winter",
            "name" to "秋冬作息",
            "sections" to previewSectionMaps(6),
        ),
    ),
    com.mutx163.qingyu.core.TimeScheme.fromJson(
        mapOf(
            "id" to "scheme-spring",
            "name" to "春夏作息",
            "sections" to previewSectionMaps(4),
        ),
    ),
    com.mutx163.qingyu.core.TimeScheme.fromJson(
        mapOf(
            "id" to "scheme-exam",
            "name" to "考试周作息",
            "sections" to emptyList<Map<String, String>>(),
        ),
    ),
)

/** 预览用模型：[empty] = 一套模板都没有（空态）；否则三套模板 + 使用中标记。 */
private fun previewManagementModel(empty: Boolean = false): TimeSchemeManagementModel =
    TimeSchemeManagementModel(
        profileName = com.mutx163.qingyu.app.TimetableRepository.DEFAULT_PROFILE_NAME,
        schemes = if (empty) emptyList() else previewManagedSchemes(),
        activeSchemeId = if (empty) null else "scheme-winter",
        locationGroupCount = if (empty) 0 else 3,
        dateRuleCount = if (empty) 0 else 2,
        hasActiveDateRule = !empty,
    )

/** 一档预览的公共身体：模型 + 首装载开关 + 外观档位。 */
@Composable
private fun PreviewTimeSchemeManagementPage(
    model: TimeSchemeManagementModel,
    isLoading: Boolean = false,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        TimeSchemeManagementPage(
            model = model,
            onBack = {},
            onCreate = {},
            onOpenMenu = { _, _, _, _ -> },
            onApply = {},
            onEditSections = {},
            onOpenLocationEntry = {},
            onOpenDateRules = {},
            isLoading = isLoading,
        )
    }
}

@Suppress("unused")
@Preview(name = "1 有模板", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun TimeSchemeManagementPagePreviewSchemes() {
    PreviewTimeSchemeManagementPage(model = previewManagementModel())
}

@Suppress("unused")
@Preview(name = "2 空态", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun TimeSchemeManagementPagePreviewEmpty() {
    PreviewTimeSchemeManagementPage(model = previewManagementModel(empty = true))
}

@Suppress("unused")
@Preview(name = "3 首装载中", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun TimeSchemeManagementPagePreviewLoading() {
    PreviewTimeSchemeManagementPage(model = previewManagementModel(), isLoading = true)
}

@Suppress("unused")
@Preview(name = "4 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun TimeSchemeManagementPagePreviewDark() {
    PreviewTimeSchemeManagementPage(model = previewManagementModel(), dark = true)
}

@Suppress("unused")
@Preview(name = "5 窄屏大字号 1.3", showBackground = true, widthDp = 320, heightDp = 900)
@Composable
private fun TimeSchemeManagementPagePreviewLargeText() {
    PreviewTimeSchemeManagementPage(model = previewManagementModel(), textScale = 1.3f)
}
