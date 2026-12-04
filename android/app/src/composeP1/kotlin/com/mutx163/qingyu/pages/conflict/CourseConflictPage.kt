package com.mutx163.qingyu.pages.conflict

import androidx.compose.foundation.clickable
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuPageCardMargin
import com.mutx163.qingyu.components.QingyuPageList
import com.mutx163.qingyu.components.QingyuPageScaffold
import com.mutx163.qingyu.components.QingyuPageTheme
import com.mutx163.qingyu.components.QingyuSectionTitle
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 冲突详情页 · Compose 渲染层（Phase 3）。
 *
 * 对应 Flutter `lib/screens/course_conflict_screen.dart`：分组小标题（冲突组合 N）
 * + 每对两行课程（课名 / 周几第几节·周次 / 与谁冲突红字）+ 空态一行提示。
 *
 * ## 分层
 *
 * 本文件在 **composeP1** 源集（只有该变体 classpath 有官方 Miuix）；结构、配对、
 * 排序与文案在 main 源集的 `CourseConflictModel.kt`（零 Compose 依赖，可跑常规 JVM 单测）。
 *
 * ## 组件选择（对照 S2-5 组件表）
 *
 * - 页面骨架 / 滚动 / 卡片 / 分组标题走共享套件：`QingyuPageScaffold`（官方 TopAppBar +
 *   标准左箭头）、`QingyuPageList`（官方滚动三件套 + 右侧滚动条）、`QingyuCard`（按压反馈 +
 *   语义圆角）、`QingyuSectionTitle`（官方 SmallTitle，自带 28dp 左缘）；
 * - Text / Icon 用官方 `top.yukonga.miuix.kmp.basic.*`，不自绘；
 * - 行尾箭头用官方图标包 `miuix-icons-android:0.8.8` 的 `MiuixIcons.Symbol.ChevronForward.toImageVector()`
 *   （依赖由用户 2026-10-26 批准新增，仍只挂 composeP1）；
 * - 0.8.8 没有 preference 模块（那套在 0.9.4 且要 Kotlin 2.4），列表用 QingyuCard + Row，
 *   与已合入的开源许可页同口径。
 *
 * ## 接线现状（2026-11-14 核对，早先的「尚未接线」已过期）
 *
 * - 壳入口 `k.conflict`（`ShellPageIndex.kt:2458-2491`）已接**真数据 + 真落点**：视图由
 *   `buildCourseConflictView(snapshot.courses)` 算出，`onOpenCourse` 取到课程后连同
 *   **同名整组**写进 `pendingEditCourse` / `pendingEditGroup`（同时清掉加课种子与来源周次），
 *   再跳 `d1.addCourse`——与 Dart `course_conflict_screen.dart:104-125` 同口径。
 * - 仍未做：`dev` 壳里真机同屏对照（R01 / L4）。那是验收动作，不是代码缺口。
 */
@Composable
fun CourseConflictPage(
    view: CourseConflictView,
    onBack: () -> Unit,
    onOpenCourse: (courseId: String) -> Unit = {},
) {
    val colors = MiuixTheme.colorScheme

    QingyuPageScaffold(title = view.title, onBack = onBack, smallTopBar = true) {
        // 主滚动统一走共享套件：内含官方三件套（末端轻震 + 过度滚动 + 顶栏联动）
        // 与右侧滚动条；`innerPadding` 由套件自己吃掉，不再手写 Column + padding。
        QingyuPageList(
            innerPadding = innerPadding,
            scrollBehavior = scrollBehavior,
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (view.isEmpty) {
                // Dart：Center(Text(courseConflictEmpty, style: listDetail))。
                item(key = "empty") {
                    Box(
                        modifier = Modifier.fillParentMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = view.emptyText,
                            style = MiuixTheme.textStyles.body2,
                            color = colors.onSurfaceVariantSummary,
                        )
                    }
                }
            } else {
                items(items = view.pairs, key = { it.index }) { pair ->
                    Column {
                        // 分组标题走官方 SmallTitle（自带 28dp 左缘），
                        // 与「Card 外边距 12 + 行内边距 16」的轴线对齐。
                        QingyuSectionTitle(pair.sectionLabel)
                        QingyuCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = QingyuPageCardMargin),
                            // 行内边距由行自己给（16/13），与 HyperosListGroup 一致。
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            Column {
                                CourseConflictRowView(
                                    row = pair.rows[0],
                                    onOpenCourse = onOpenCourse,
                                )
                                if (pair.rows.size > 1) {
                                    CourseConflictRowView(
                                        row = pair.rows[1],
                                        onOpenCourse = onOpenCourse,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 一行冲突课程：课名 / 周几第几节·周次 / 与谁冲突（红字）+ 右箭头。
 *
 * 三行都单行省略（Dart `maxLines: 1` + `TextOverflow.ellipsis`）。
 */
@Composable
private fun CourseConflictRowView(
    row: CourseConflictRow,
    onOpenCourse: (String) -> Unit,
) {
    val colors = MiuixTheme.colorScheme

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpenCourse(row.courseId) }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = MiuixTheme.textStyles.main,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = row.scheduleLine,
                style = MiuixTheme.textStyles.body2,
                color = colors.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                text = row.conflictLine,
                style = MiuixTheme.textStyles.body2,
                color = colors.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        androidx.compose.foundation.layout.Spacer(modifier = Modifier.size(12.dp))
        Icon(
            imageVector = MiuixIcons.Symbol.ChevronForward.toImageVector(),
            contentDescription = null,
            tint = colors.onSurfaceVariantActions,
            modifier = Modifier.size(18.dp),
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// IDE 预览（2026-11-08，照抄 about/ContributorsPage.kt 的样板）
//
// 只给实现阶段看效果，不进业务路径。本页只有两种数据形态（有冲突 / 没有冲突），
// 所以铺：非空、空态两条数据档 + 亮色 / 暗色 / 大字号 1.3 三档外观。
//
// 固定写法（与样板一致，别自己改）：
//   • 主题一律包 QingyuPageTheme(isDark = …)，不要直接 MiuixTheme { }：页面取色走
//     isSystemInDarkTheme()，只有它会改写 LocalConfiguration 的 uiMode，预览才和真机同口径；
//   • 字号用 QingyuPageTheme(textScale = …)，不要用 @Preview(fontScale = …)；
//   • 宽度按 400dp（本仓折行实测口径），高度给一屏多，避免列表被截断看不清。
// ─────────────────────────────────────────────────────────────────────────────

/** 预览用假数据：两组冲突，每组两行，撑出「分组标题 + 卡片两行」的完整形态。 */
private fun previewConflictView(): CourseConflictView = CourseConflictView(
    title = CourseConflictStrings.title,
    emptyText = CourseConflictStrings.emptyText,
    pairs = listOf(
        CourseConflictPairView(
            index = 1,
            sectionLabel = CourseConflictStrings.pairLabel(1),
            rows = listOf(
                CourseConflictRow(
                    courseId = "course-gaoshu",
                    title = "高等数学",
                    scheduleLine = "周一 1～2 节 · 第 1 周-16",
                    conflictLine = "与 线性代数 冲突",
                ),
                CourseConflictRow(
                    courseId = "course-xiandai",
                    title = "线性代数",
                    scheduleLine = "周一 2～3 节 · 第 1 周-16",
                    conflictLine = "与 高等数学 冲突",
                ),
            ),
        ),
        CourseConflictPairView(
            index = 2,
            sectionLabel = CourseConflictStrings.pairLabel(2),
            rows = listOf(
                CourseConflictRow(
                    courseId = "course-daxuewuli",
                    title = "大学物理",
                    scheduleLine = "周三 5～6 节 · 第 1 周-8",
                    conflictLine = "与 概率论与数理统计 冲突",
                ),
                CourseConflictRow(
                    courseId = "course-gailvlun",
                    title = "概率论与数理统计",
                    scheduleLine = "周三 6～7 节 · 第 3 周-16",
                    conflictLine = "与 大学物理 冲突",
                ),
            ),
        ),
    ),
)

/** 空态：同一份标题与空态文案，`pairs` 为空即走页面里的居中提示分支。 */
private fun previewConflictEmptyView(): CourseConflictView = CourseConflictView(
    title = CourseConflictStrings.title,
    emptyText = CourseConflictStrings.emptyText,
    pairs = emptyList(),
)

/** 一档预览的公共身体：数据形态 + 外观档位。 */
@Composable
private fun PreviewCourseConflictPage(
    view: CourseConflictView,
    dark: Boolean = false,
    textScale: Float = 1f,
) {
    QingyuPageTheme(isDark = dark, textScale = textScale) {
        CourseConflictPage(
            view = view,
            onBack = {},
            onOpenCourse = {},
        )
    }
}

@Suppress("unused")
@Preview(name = "1 有冲突", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewCourseConflictData() {
    PreviewCourseConflictPage(previewConflictView())
}

@Suppress("unused")
@Preview(name = "2 空态", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewCourseConflictEmpty() {
    PreviewCourseConflictPage(previewConflictEmptyView())
}

@Suppress("unused")
@Preview(name = "3 暗色", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewCourseConflictDark() {
    PreviewCourseConflictPage(previewConflictView(), dark = true)
}

@Suppress("unused")
@Preview(name = "4 大字号 1.3", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun PreviewCourseConflictLargeText() {
    PreviewCourseConflictPage(previewConflictView(), textScale = 1.3f)
}
