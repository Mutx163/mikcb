package com.mutx163.qingyu.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuCardDefaults
import com.mutx163.qingyu.components.QingyuSheet
import com.mutx163.qingyu.pages.timetable.TimetableStrings
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Months
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.icon.symbol.Weeks
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 八宫格「添加」共用当前浏览周，只有新建课程需要重置编辑意图。 */
@Composable
internal fun AddCourseActionSheet(
    wiring: ShellWiring,
    week: Int,
    show: Boolean,
    onDismiss: () -> Unit,
    onNavigate: (String) -> Unit,
) {
    QingyuSheet(
        show = show,
        onDismissRequest = onDismiss,
        title = TimetableStrings.addCourseSheetTitle.text,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AddSheetTile(
                icon = MiuixIcons.Symbol.Weeks.toImageVector(),
                label = TimetableStrings.addCourseTitle.text,
                modifier = Modifier.weight(1f),
                onClick = {
                    onDismiss()
                    wiring.seedAddCourseFromMenu(week)
                    onNavigate("d1.addCourse")
                },
            )
            AddSheetTile(
                icon = MiuixIcons.Symbol.Months.toImageVector(),
                label = TimetableStrings.addScheduleAction.text,
                modifier = Modifier.weight(1f),
                onClick = {
                    onDismiss()
                    onNavigate("d2.addSchedule")
                },
            )
            AddSheetTile(
                icon = MiuixIcons.Symbol.Notes.toImageVector(),
                label = TimetableStrings.addExam.text,
                modifier = Modifier.weight(1f),
                onClick = {
                    onDismiss()
                    onNavigate("d3.addExam")
                },
            )
        }
    }
}

/**
 * 三选弹层里的一格：图标井 + 文案，视觉与八宫格瓷贴同族
 * （`TimetableTopBar` 的 `TimetableMenuTile`：46dp 井 / 圆角 14 / 强调色 12% 底 / 图标 24）。
 * 井与文字的间距 7dp、文字居中最多两行，均与瓷贴同一口径。
 */
@Composable
private fun AddSheetTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val accent = MiuixTheme.colorScheme.primary
    QingyuCard(
        modifier = modifier,
        cornerRadius = QingyuCardDefaults.SettingsGroupCorner,
        insideMargin = PaddingValues(horizontal = 7.dp, vertical = 13.dp),
        onClick = onClick,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = accent,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(modifier = Modifier.height(7.dp))
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}
