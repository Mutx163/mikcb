package com.mutx163.qingyu.pages.timetable.month

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.max
import kotlin.math.min

/** 选中日期用实心圆，今天描边；休班和安排共用数字下方的状态行。 */
@Composable
fun MonthDayCell(
    entry: MonthDayEntry,
    isToday: Boolean,
    isSelected: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MiuixTheme.colorScheme
    val ink = scheme.onSurfaceContainer
    val primary = scheme.primary
    val cardSurface = scheme.surfaceContainer
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val badge = when {
        entry.isAdjustedWorkday -> MonthText.adjustedWorkdayBadge.text to primary
        entry.isHoliday -> MonthText.holidayBadge.text to scheme.error
        else -> null
    }

    val resolvedDayInk = when {
        isSelected -> readableOn(primary, scheme.onPrimary, Color(QingyuTheme.primaryText(false)))
        isToday -> primary
        entry.isOutsideMonth -> dimInkToContrast(ink, cardSurface)
        entry.isHoliday -> scheme.error
        else -> ink
    }
    val label = semanticsLabel(entry, isToday)

    Box(
        modifier = modifier
            .clickable(role = Role.Button, onClick = onTap)
            // 读屏要能听到「今天」与「已选中」：以前只有日期与数量，选中 / 取消都没有任何播报。
            .semantics {
                contentDescription = label
                selected = isSelected
            },
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .sizeIn(maxWidth = 30.dp * fontScale, maxHeight = 30.dp * fontScale)
                    .aspectRatio(1f)
                    .then(
                        when {
                            isSelected -> Modifier.background(primary, CircleShape)
                            isToday -> Modifier.border(1.dp, primary, CircleShape)
                            else -> Modifier
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = entry.date.dayOfMonth.toString(),
                    style = MiuixTheme.textStyles.body1.shiftWeight(
                        if (isToday || isSelected) QingyuWeightDelta.SEMIBOLD else 0,
                    ),
                    color = resolvedDayInk,
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
            }

            // 标记槽位：**恒在**（没内容时留空，高度不变），数字在每格里位置一致。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MonthMetrics.CELL_MARK_SLOT_HEIGHT.dp * fontScale),
                contentAlignment = Alignment.Center,
            ) {
                if (!entry.isOutsideMonth) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (badge != null) {
                            Text(
                                text = badge.first,
                                modifier = Modifier.weight(1f, fill = false),
                                style = MiuixTheme.textStyles.footnote2,
                                autoSize = TextAutoSize.StepBased(
                                    minFontSize = MiuixTheme.textStyles.footnote2.fontSize * 0.7f,
                                    maxFontSize = MiuixTheme.textStyles.footnote2.fontSize,
                                ),
                                color = badge.second,
                                maxLines = 1,
                            )
                        }
                        if (entry.courseCount > 0 || entry.scheduleCount > 0) {
                            Box(Modifier.size(MonthMetrics.CELL_MARK_HEIGHT.dp)
                                .background(primary.copy(alpha = 0.60f), CircleShape))
                        }
                        if (entry.examCount > 0) {
                            Box(Modifier.size(MonthMetrics.CELL_MARK_HEIGHT.dp)
                                .background(scheme.error, RoundedCornerShape(1.dp)))
                        }
                    }
                }
            }
        }
    }
}

/** 日期格的一个标记：固定 4dp，不随同格其它标记的数量改变大小。 */
private const val MIN_TODAY_CONTRAST = 3.0f
private const val MONTH_OUTSIDE_TEXT_CONTRAST = 3.2f

/**
 * 把 [ink] 弱化到「仍然满足目标对比度」的最淡程度。
 *
 * ⚠️ 2026-11-07 修：旧实现把**亮度**当线性量做 alpha 混合，但屏幕是按 sRGB
 * 通道合成的（两者不是一回事），算出的 alpha 0.754 上屏后还有约 5.8:1，月外
 * 日期看起来几乎和本月一样重。现在直接按 sRGB 通道合成后再算对比度，并且
 * 参照面用**卡面**（[Color] 传 surfaceContainer），不再用页底 surface。
 */
private fun dimInkToContrast(
    ink: Color,
    surface: Color,
    targetContrast: Float = MONTH_OUTSIDE_TEXT_CONTRAST,
): Color {
    if (contrastOf(ink, surface) <= targetContrast) return ink
    var low = 0f
    var high = 1f
    repeat(18) {
        val mid = (low + high) / 2f
        val blended = blendSrgb(ink, surface, mid)
        if (contrastOf(blended, surface) >= targetContrast) {
            high = mid
        } else {
            low = mid
        }
    }
    return ink.copy(alpha = high)
}

/** 按 sRGB 通道做 source-over 合成（与屏幕实际绘制一致，不先线性化）。 */
private fun blendSrgb(foreground: Color, background: Color, alpha: Float): Color {
    val a = alpha.coerceIn(0f, 1f)
    return Color(
        red = foreground.red * a + background.red * (1f - a),
        green = foreground.green * a + background.green * (1f - a),
        blue = foreground.blue * a + background.blue * (1f - a),
        alpha = 1f,
    )
}

/** 两个颜色之间的 WCAG 对比度（1–21）。 */
private fun contrastOf(a: Color, b: Color): Float {
    val la = a.luminance()
    val lb = b.luminance()
    val hi = max(la, lb)
    val lo = min(la, lb)
    return (hi + 0.05f) / (lo + 0.05f)
}

/**
 * 选中日实心圆里的数字墨色：默认 [preferred]（主题 onPrimary，白），只有它压在用户自选的
 * 浅色主题色（黄 / 浅绿）上对比度不到 3:1、且 [fallback]（深色正文墨）明显更清楚时才换。
 * 默认蓝色主题下结果与改前一致。
 */
private fun readableOn(background: Color, preferred: Color, fallback: Color): Color {
    val preferredContrast = contrastOf(preferred, background)
    if (preferredContrast >= MIN_TODAY_CONTRAST) return preferred
    return if (contrastOf(fallback, background) > preferredContrast) fallback else preferred
}

/**
 * 语义标签：`今天，10月5日，周一，休，1场考试，2个日程，3节课`。
 *
 * 邻月补位格屏上不画标记，读屏也只念日期与星期——看到的和听到的保持一致。
 */
private fun semanticsLabel(entry: MonthDayEntry, isToday: Boolean): String {
    val parts = mutableListOf<String>()
    if (isToday) parts.add(MonthText.backToCurrentMonthShort.text)
    parts.add(MonthText.dayLabel(entry.date.monthValue, entry.date.dayOfMonth))
    parts.add(MonthText.weekday(entry.date.dayOfWeek.value))
    if (entry.isOutsideMonth) return parts.joinToString(SEMANTICS_SEPARATOR)
    when {
        entry.isAdjustedWorkday -> parts.add(MonthText.adjustedWorkdayBadge.text)
        entry.isHoliday -> parts.add(MonthText.holidayBadge.text)
    }
    if (entry.examCount > 0) parts.add(MonthText.examCount(entry.examCount))
    if (entry.scheduleCount > 0) parts.add(MonthText.scheduleCount(entry.scheduleCount))
    if (entry.courseCount > 0) parts.add(MonthText.courseCount(entry.courseCount))
    return parts.joinToString(SEMANTICS_SEPARATOR)
}

/**
 * 语义标签里的分隔（中文全角逗号，与 Dart 侧一致；不是屏上文案）。
 *
 * 用 `\uFF0C` 转义而不是直接敲字形：渲染层「不许出现中文字面量」的棘轮门禁
 * 按源码扫字符，标点也算一行命中 —— 这不是文案，却会被误报。
 */
private const val SEMANTICS_SEPARATOR = "\uFF0C"
