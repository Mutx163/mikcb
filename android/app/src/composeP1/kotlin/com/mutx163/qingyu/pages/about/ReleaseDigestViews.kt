package com.mutx163.qingyu.pages.about

import androidx.compose.foundation.background
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.QingyuSectionTitle
import com.mutx163.qingyu.components.shiftWeight
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Alarm
import top.yukonga.miuix.kmp.icon.symbol.Image
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.HomeFill
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.MessagesFill
import top.yukonga.miuix.kmp.icon.symbol.Months
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Promotions
import top.yukonga.miuix.kmp.icon.symbol.Report
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Stopwatch
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import top.yukonga.miuix.kmp.icon.symbol.Weeks
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 分类胶囊左栏的最小宽度：11sp 两个汉字（22dp）+ 6dp×2 横向内边距 = 34dp。
 * 没标签的行靠它占住同一栏，保证所有重点行的标题从同一条竖线开始。
 */
private val LabelChipMinWidth = 34.dp

internal val ReleaseNotesModuleColumnWidth = 76.dp
internal val ReleaseNotesModuleColumnGap = 6.dp

/**
 * 发布说明摘要的**共享渲染件**（2026-11-03 版面收口）。
 *
 * 「更新日志页」（[ChangelogPage]）与「版本更新页」（[AboutUpdatePage]）此前各写一套
 * 几乎相同的私有实现（HighlightRow / GroupedEntries / ExpandToggle / kindColor）——
 * 行距、圆点、分类色、展开文案各自漂移。本文件收成唯一一套，两页共用：
 *
 * - [ReleaseNotesHighlightRow]：一条「更新重点」（分类色点 + 分类标签 + 短标题）；
 * - [ReleaseNotesGroupedEntries]：展开区按分类分组的完整条目；
 * - [ReleaseNotesExpandToggle]：展开/收起入口（文案复用 [ChangelogStrings] 既有 ARB 键，零新增）；
 * - [releaseNotesKindColor]：分类色语义（新增=主题色 / 移除=错误色 / 其余次级墨色）。
 *
 * 字号一律走 [MiuixTheme.textStyles]（[shiftWeight] 只做增量），颜色全部来自主题
 * ——本文件不出现写死字号与裸色值。
 */

/** 条目分组的固定顺序（与挑选重点的优先级一致，Dart `_groupOrder`）。 */
internal val releaseNotesGroupOrder = listOf(
    ReleaseChangeKind.ADDED,
    ReleaseChangeKind.IMPROVED,
    ReleaseChangeKind.REMOVED,
    ReleaseChangeKind.FIXED,
    ReleaseChangeKind.OTHER,
)

/** 分类色：新增用主题色（一版里最希望被看到的就是它），移除用错误色，其余次级墨色。 */
internal fun releaseNotesKindColor(kind: ReleaseChangeKind, colors: Colors): Color = when (kind) {
    ReleaseChangeKind.ADDED -> colors.primary
    ReleaseChangeKind.REMOVED -> colors.error
    ReleaseChangeKind.IMPROVED, ReleaseChangeKind.FIXED -> colors.onSurfaceSecondary
    ReleaseChangeKind.OTHER -> colors.onSurfaceVariantSummary
}

/**
 * 一条「更新重点」：分类标签（可选）+ 短标题（最多两行）。
 *
 * @param useLabelChip 分类标签是否做成**淡色胶囊**（分类色 12% 底 + 分类色字），
 *   默认 `false` 保持「圆点 + 彩色文字」的克制形态。更新页只展示一版内容、条目少，
 *   胶囊能把「新增 / 优化」这两种语义分开；更新日志页一屏十几版，胶囊会变成噪声，
 *   所以由调用页自己选，不统一改。
 */
@Composable
internal fun ReleaseNotesHighlightRow(
    entry: ReleaseChangeEntry,
    useLabelChip: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    val accent = releaseNotesKindColor(entry.kind, colors)
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (useLabelChip) {
            // 固定最小宽度：没有分类标签的行（老格式，或声明的重点对不上正文）也占住同一栏，
            // 否则左缘会排成「胶囊 / 圆点 / 胶囊」三档，整张卡看着像没对齐。
            Row(modifier = Modifier.widthIn(min = LabelChipMinWidth)) {
                if (entry.label.isNotEmpty()) {
                    Text(
                        text = entry.label,
                        style = MiuixTheme.textStyles.footnote2.shiftWeight(QingyuWeightDelta.MEDIUM),
                        color = accent,
                        maxLines = 1,
                        modifier = Modifier
                            .background(accent.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
        } else {
            Spacer(
                modifier = Modifier
                    .padding(top = 7.dp)
                    .size(5.dp)
                    .background(accent, CircleShape),
            )
            Spacer(Modifier.width(8.dp))
            if (entry.label.isNotEmpty()) {
                Text(
                    text = entry.label,
                    style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.SEMIBOLD),
                    color = accent,
                )
                Spacer(Modifier.width(8.dp))
            }
        }
        Text(
            text = entry.headline,
            style = MiuixTheme.textStyles.body2,
            color = colors.onBackground,
            lineHeight = 19.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** 展开区按分类分组：标题形如「新增 · 12」，条目本身不再重复分类词。 */
@Composable
internal fun ReleaseNotesGroupedEntries(digest: ReleaseNotesDigest) {
    var isFirstGroup = true

    for (kind in releaseNotesGroupOrder) {
        val group = digest.entries.filter { it.kind == kind }
        if (group.isEmpty()) continue
        if (!isFirstGroup) Spacer(Modifier.height(12.dp))
        isFirstGroup = false

        val label = group.firstOrNull { it.label.isNotEmpty() }?.label
        if (label != null) {
            QingyuSectionTitle(
                text = "$label · ${group.size}",
                insideMargin = PaddingValues(vertical = 8.dp),
            )
            Spacer(Modifier.height(6.dp))
        }
        var previousModule: ReleaseNotesModule? = null
        for (entry in group) {
            val module = splitReleaseNotesModuleEntry(entry.text)?.module
            ReleaseNotesEntryRow(entry, showModule = module != previousModule)
            previousModule = module
        }
    }
}

/** 展开后的一条完整条目（说明文字弱色、完整折行）。 */
@Composable
internal fun ReleaseNotesEntryRow(entry: ReleaseChangeEntry, showModule: Boolean = true) {
    val moduleEntry = splitReleaseNotesModuleEntry(entry.text)
    if (moduleEntry != null) {
        ReleaseNotesModuleRow(moduleEntry, showModule)
        return
    }
    val colors = MiuixTheme.colorScheme
    Text(
        text = entry.text,
        style = MiuixTheme.textStyles.footnote1,
        color = colors.onSurfaceSecondary,
        lineHeight = 20.sp,
        modifier = Modifier.padding(bottom = 10.dp),
    )
}

/** 图标与字重属于应用展示，发布正文仍是可直接阅读的普通文字。 */
@Composable
internal fun ReleaseNotesModuleRow(
    entry: ReleaseNotesModuleEntry,
    showModule: Boolean,
    moduleColumn: Boolean = false,
) {
    val colors = MiuixTheme.colorScheme
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = colors.onSurface).shiftWeight(QingyuWeightDelta.SEMIBOLD)) {
            append(entry.title)
        }
        if (entry.description.isNotEmpty()) {
            append(" ")
            append(entry.description)
        }
    }
    if (moduleColumn) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(modifier = Modifier.width(ReleaseNotesModuleColumnWidth), contentAlignment = Alignment.TopStart) {
                if (showModule) ReleaseNotesModuleLabel(entry.module, compact = true)
            }
            Spacer(Modifier.width(ReleaseNotesModuleColumnGap))
            Text(
                text = text,
                modifier = Modifier.weight(1f),
                style = MiuixTheme.textStyles.footnote1,
                color = colors.onSurfaceSecondary,
                lineHeight = 20.sp,
            )
        }
        return
    }
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        if (showModule) {
            ReleaseNotesModuleLabel(entry.module)
            Spacer(Modifier.height(4.dp))
        }
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            color = colors.onSurfaceSecondary,
            lineHeight = 22.sp,
        )
    }
}

@Composable
private fun ReleaseNotesModuleLabel(module: ReleaseNotesModule, compact: Boolean = false) {
    val colors = MiuixTheme.colorScheme
    val symbol = when (module) {
        ReleaseNotesModule.GENERAL, ReleaseNotesModule.SETTINGS,
        ReleaseNotesModule.BACK_GESTURE, ReleaseNotesModule.BACKGROUND -> MiuixIcons.Symbol.Settings
        ReleaseNotesModule.COURSE_CARD, ReleaseNotesModule.COURSE_EDITOR,
        ReleaseNotesModule.COURSE_DETAIL, ReleaseNotesModule.DAY,
        ReleaseNotesModule.SCHEDULE, ReleaseNotesModule.EVENT -> MiuixIcons.Symbol.Notes
        ReleaseNotesModule.IMPORT -> MiuixIcons.Symbol.Import
        ReleaseNotesModule.REPORT, ReleaseNotesModule.PERFORMANCE -> MiuixIcons.Symbol.Report
        ReleaseNotesModule.STATISTICS -> MiuixIcons.Symbol.Promotions
        ReleaseNotesModule.MONTH, ReleaseNotesModule.HOLIDAY -> MiuixIcons.Symbol.Months
        ReleaseNotesModule.HOME, ReleaseNotesModule.WELCOME,
        ReleaseNotesModule.STARTUP -> MiuixIcons.Symbol.HomeFill
        ReleaseNotesModule.SEMESTER, ReleaseNotesModule.TIMETABLE -> MiuixIcons.Symbol.Weeks
        ReleaseNotesModule.ISLAND, ReleaseNotesModule.NOTIFICATIONS -> MiuixIcons.Symbol.MessagesFill
        ReleaseNotesModule.BACKUP, ReleaseNotesModule.CLOUD_BACKUP -> MiuixIcons.Symbol.UploadCloud
        ReleaseNotesModule.UPDATE -> MiuixIcons.Symbol.Update
        ReleaseNotesModule.SCHOOL_TIME, ReleaseNotesModule.TIME -> MiuixIcons.Symbol.Stopwatch
        ReleaseNotesModule.SCHOOL_WEB, ReleaseNotesModule.LAN -> MiuixIcons.Symbol.Link
        ReleaseNotesModule.CALENDAR_EXPORT -> MiuixIcons.Symbol.File
        ReleaseNotesModule.SCAN, ReleaseNotesModule.WIDGETS, ReleaseNotesModule.UI -> MiuixIcons.Symbol.GridView
        ReleaseNotesModule.PERMISSION, ReleaseNotesModule.PRIVACY -> MiuixIcons.Symbol.Info
        ReleaseNotesModule.WALLPAPER, ReleaseNotesModule.WEATHER -> MiuixIcons.Symbol.Image
        ReleaseNotesModule.LANGUAGE, ReleaseNotesModule.APPEARANCE -> MiuixIcons.Symbol.Theme
        ReleaseNotesModule.EXAM -> MiuixIcons.Symbol.Alarm
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = symbol.toImageVector(),
            contentDescription = null,
            tint = colors.onSurfaceSecondary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(if (compact) 4.dp else 6.dp))
        Text(
            text = module.label,
            style = if (compact) MiuixTheme.textStyles.footnote2 else MiuixTheme.textStyles.footnote1,
            color = colors.onSurfaceSecondary,
        )
    }
}

/**
 * 展开/收起入口：纯文字动作 + 箭头。文案复用更新日志页同一组 ARB 键——
 * 「收起 / 查看全部 N 项 / 查看完整说明」的判据两页必须一字不差。
 */
@Composable
internal fun ReleaseNotesExpandToggle(
    expanded: Boolean,
    revealsHiddenEntries: Boolean,
    total: Int,
    onToggle: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    val label = when {
        expanded -> ChangelogStrings.collapseAction
        revealsHiddenEntries -> ChangelogStrings.viewAllAction(total)
        else -> ChangelogStrings.viewFullAction
    }

    Row(
        // 视觉高度不变，靠 40dp 最小高度把热区补到可点尺度（原 26dp 手指按不准）。
        modifier = Modifier.clickable { onToggle() }.heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1.shiftWeight(QingyuWeightDelta.SEMIBOLD),
            color = colors.primary,
        )
        Spacer(Modifier.width(2.dp))
        // 用真正的箭头（旋转 90°）：官方 `ExpandMore` 是一枚「方角展开」图标，
        // 16dp 下看着像个空方框，会让人以为字形没加载出来。
        Icon(
            imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(14.dp).rotate(if (expanded) -90f else 90f),
        )
    }
}

/**
 * 给重点行补上分类标签：同分类的第一条带 label、其余为空串，直接渲染就变成
 * 「胶囊 / 圆点 / 胶囊」的错位。这里按 kind 把同组的标签借过来——标签本来就取自正文
 * 的分组标题（见 `ReleaseChangeEntry.label` 的注释），同一组共用同一个词是准确的，
 * 不是另造文案。找不到标签的 kind（老版本无分组标题）继续走圆点回退。
 */
internal fun highlightsWithLabels(digest: ReleaseNotesDigest): List<ReleaseChangeEntry> {
    val labelByKind = digest.entries
        .filter { it.label.isNotEmpty() }
        .associate { it.kind to it.label }
    return digest.highlights.map { entry ->
        if (entry.label.isNotEmpty()) entry else entry.copy(label = labelByKind[entry.kind].orEmpty())
    }
}
