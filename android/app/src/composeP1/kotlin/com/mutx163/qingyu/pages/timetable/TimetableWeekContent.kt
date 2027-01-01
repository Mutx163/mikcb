package com.mutx163.qingyu.pages.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.QingyuCard
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.components.shiftWeight
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.pages.time_scheme.TimeSchemeManagementStrings
import com.mutx163.qingyu.pages.settings.HomeMaterialRenderSpec
import com.mutx163.qingyu.pages.timetable.day.DAY_VIEW_TOP_SEAM_DP
import com.mutx163.qingyu.core.Exam
import com.mutx163.qingyu.core.ScheduleItem
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.widgetdata.CoupleOverlay
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import java.time.LocalDate
import java.time.LocalDateTime

@Composable
internal fun EmptyTimetableActions(
    profileName: String,
    onEmptyAction: (String) -> Unit,
    onTimeSchemes: () -> Unit,
) {
    QingyuCard(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        insideMargin = PaddingValues(16.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.GridView.toImageVector(),
                contentDescription = null,
                modifier = Modifier.size(40.dp),
                tint = MiuixTheme.colorScheme.primary,
            )
            Text(
                text = TimetableStrings.dayViewEmptyTitle.text,
                style = MiuixTheme.textStyles.main.shiftWeight(QingyuWeightDelta.SEMIBOLD),
            )
            if (profileName.isNotBlank()) {
                Text(
                    text = profileName,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                )
            }
            Button(
                onClick = { onEmptyAction("importCourses") },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(TimetableStrings.importTimetableTitle.text)
            }
            Button(onClick = { onEmptyAction("addCourse:course") }, modifier = Modifier.fillMaxWidth()) {
                Text(TimetableStrings.timetableManual.text)
            }
            Button(
                onClick = onTimeSchemes,
                colors = ButtonDefaults.buttonColors(
                    color = Color.Transparent,
                    contentColor = MiuixTheme.colorScheme.primary,
                ),
            ) {
                Text(TimeSchemeManagementStrings.liveExpandedDetailFieldTime.text)
            }
        }
    }
}

/**
 * pager 里的一周：可纵向滚动的时间列 + 网格。
 *
 * 星期栏已经提到共享玻璃带里（见 [TimetableWeekPage]），这里不再画栏、也不占栏高。
 * 节高在这里定：`weekSectionHeight` 要拿到实际可用高度才能算「自动充满」。
 */
@Composable
internal fun WeekPageContent(
    pageWeek: Int,
    /**
     * 这一周的纵向滚动控制器，由 [TimetableWeekPage] 按周次持有（见 `weekScrollStates`）。
     * pager 离屏后会销毁页内容，控制器必须活在页外，翻走再翻回来才停在同一节。
     */
    scrollState: ScrollState,
    semesterStart: LocalDate?,
    /** 已设单节课提醒键（`courseId|yyyy-MM-dd`），空集 = 真的没设过。 */
    reminderKeys: Set<String> = emptySet(),
    visibleDays: List<Int>,
    courses: List<Course>,
    /** 情侣叠加（非 null 时周网格叠 TA 课，三色优先于统一色）。 */
    coupleOverlay: CoupleOverlay? = null,
    style: WeekViewStyle,
    sectionTimes: List<SectionTime>,
    sectionCount: Int,
    exams: List<Exam>,
    scheduleItems: List<ScheduleItem>,
    now: LocalDateTime,
    bottomInset: Dp,
    holidayOf: (week: Int, dayOfWeek: Int) -> Boolean,
    weatherOf: ((week: Int, dayOfWeek: Int, Course) -> String?)?,
    /** 天气还没到手：转给网格，卡上天气行画小圈（见 [TimetableWeekPage.weatherAwaiting]）。 */
    weatherAwaiting: Boolean = false,
    onCourseClick: (Course) -> Unit,
    onAgendaClick: (WeekAgendaCardModel) -> Unit,
    onLongPressEmptySlot: (dayOfWeek: Int, section: Int) -> Unit,
    onLongPressEmptySlotSpan: ((dayOfWeek: Int, startSection: Int, endSection: Int) -> Unit)? = null,
    material: HomeMaterialRenderSpec? = null,
    /**
     * 课卡液态档的背景采样源（整页共享）。null = 走各卡原有的透明度填充。
     * 非空时它要么是「整屏预糊层」（σ > 0），要么是原壁纸录像层（清澈档 σ = 0），
     * 由 [TimetableWeekPage] 一次性算好，这里只往下透传。
     */
    cardGlassBackdrop: Backdrop? = null,
    /** 时间列那档壁纸亮度；null = 没壁纸（保持设置里的字色）。 */
    wallpaperLuminance: Double? = null,
    /** 底部避让余量；预览里传 0，避免 64dp 坞避让把网格撑出框。 */
    bottomClearanceDp: Dp = 0.dp,
    /**
     * 节高算「自动充满」时的可用高基准（dp）；null = 用自己盒子的高（真页面口径）。
     *
     * 只有设置页预览传值（2026-11-08）：预览窗口只有 4 行高，但行高必须与首页一致，
     * 所以把「首页网格可用高」当基准传进来。真页面的盒子就是首页那个盒子，传 null 即可。
     */
    sectionHeightBasisDp: Dp? = null,
    /**
     * 网格向上顶进玻璃带底下的高度（dp，= 带子高）。
     *
     * 非 0 时，滚动内容顶部补一个等高 `Spacer`，第 1 节仍停在带子下沿；同时节高
     * 「自动充满」的可用高要**减回这一截**——视口被接高了，不减就会把每一节撑高
     * （与座标同错）。预览不传（默认 0）。
     */
    underlapHeightDp: Dp = 0.dp,
    /**
     * 带子下沿与第一节课卡之间的缝（dp）：与日视图首个列表项那道缝**同一个数值**
     * （`DAY_VIEW_TOP_SEAM_DP` = 14dp），由调用方传入，本函数不另写数字。
     *
     * 为什么必须有：玻璃带第二遍玻璃会比带子多录 24dp（`TIMETABLE_BAND_STRIP_MARGIN_DP`）。
     * 第 1 节紧贴带下沿时，那 24dp 正好录到第 1 节课卡（饱和底色 + 文字），于是
     * ① 带子下半截被卡片的颜色染上（切周/日视图时玻璃颜色会变）；
     * ② 卡片被带下沿横切，玻璃里是糊的卡、玻璃底下还透着一份锐利的卡边。
     * 日视图首卡离带下沿 14dp，切割线落在空白上，所以从来没有这个观感。
     *
     * **只加在留白里，不参与 [underlapHeightDp] 的节高基准**（见 `weekGridSectionBasisDp`）。
     * 0 = 不留缝（预览 / 带子不画玻璃时）。
     */
    topSeamDp: Dp = 0.dp,
    emptyContent: (@Composable () -> Unit)? = null,
    /** 内容层外壳（缓存图层挂在这里，见 pager 调用处的说明）。 */
    modifier: Modifier = Modifier,
) {
    val cardsByDay = remember(courses, pageWeek, style, visibleDays, weatherOf, reminderKeys, semesterStart, coupleOverlay) {
        if (coupleOverlay == null) {
            WeekGridCourseMapping.cardsForWeek(
                courses = courses,
                week = pageWeek,
                style = style,
                visibleDays = visibleDays,
                weatherOf = weatherOf,
                reminderKeys = reminderKeys,
                semesterStartDate = semesterStart,
            )
        } else {
            // 情侣叠加（B1 第二阶段）：情侣三色优先于统一卡片颜色，见该函数 KDoc。
            WeekGridCourseMapping.cardsForWeekWithCoupleOverlay(
                courses = courses,
                week = pageWeek,
                style = style,
                overlay = coupleOverlay,
                visibleDays = visibleDays,
                weatherOf = weatherOf,
                reminderKeys = reminderKeys,
                semesterStartDate = semesterStart,
            )
        }
    }
    val agendaByDay = remember(exams, scheduleItems, pageWeek, style, visibleDays, semesterStart) {
        buildAgendaByDay(
            week = pageWeek,
            semesterStart = semesterStart,
            visibleDays = visibleDays,
            sectionTimes = sectionTimes,
            exams = exams,
            scheduleItems = scheduleItems,
            now = now,
            style = style,
        )
    }

    // 星期栏已经提到共享玻璃带里（见 [TimetableWeekPage]），这里只剩网格。
    // `weekdayHeaderHeightDp = 0`：本 Box 的 maxHeight 已经不含星期栏，
    // 再减一次 40 会把节高压扁（旧结构里栏在页内、却又减了一遍栏高）。
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val sectionHeight = weekSectionHeight(
            style = style,
            // 预览：用壳给的首页基准；真页面：就用这个盒子的高。
            // 下穿那一截是**多出来**的视口（在带子底下），不属于可见网格区，减回去。
            // ⚠️ 只减下穿带高，**不减** [topSeamDp] —— 缝是留白里的额外空间，
            // 在这里再减一次会让每节矮 14dp（算式与理由见 `weekGridSectionBasisDp`）。
            availableHeightDp = sectionHeightBasisDp?.value
                ?: weekGridSectionBasisDp(
                    contentHeightDp = maxHeight.value,
                    bandUnderlapDp = underlapHeightDp.value,
                ),
            weekdayHeaderHeightDp = 0f,
            sectionCount = sectionCount,
        ).dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                // 滚动反馈对齐日视图（`DayViewScrollContent.kt:117` 同款顺序）：
                // 滑到顶/底有一档 miuix 拉伸回弹 + 滚动结束触感，周网格与日议程列表手感一致。
                .scrollEndHaptic()
                .overScrollVertical()
                .verticalScroll(scrollState),
        ) {
            // 下穿留白：视口被接到屏幕顶部了，这截把第 1 节顶回带子下沿（可滚走）。
            if (underlapHeightDp > 0.dp) {
                Spacer(modifier = Modifier.height(underlapHeightDp))
                // 带下沿缝（与日视图同口径）：让玻璃第二遍的切割线落在空白上，
                // 而不是横切第 1 节课卡。理由见参数 [topSeamDp] 的 KDoc。
                if (topSeamDp > 0.dp) {
                    Spacer(modifier = Modifier.height(topSeamDp))
                }
            }
            emptyContent?.invoke()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 底部留白 = 手势条高度 + 底坞避让余量（最后一行能滑到坞上方）。
                    // 预览里 bottomClearanceDp = 0，不预留坞避让（否则会把网格撑出预览框）。
                    .padding(bottom = bottomInset + bottomClearanceDp),
            ) {
                TimetableTimeColumn(
                    sectionCount = sectionCount,
                    sectionTimes = sectionTimes,
                    sectionHeight = sectionHeight,
                    timeColumnWidth = style.timeColumnWidthDp.dp,
                    style = style,
                    wallpaperLuminance = wallpaperLuminance,
                )
                TimetableWeekGrid(
                    cardsByDay = cardsByDay,
                    agendaByDay = agendaByDay,
                    visibleDays = visibleDays,
                    sectionCount = sectionCount,
                    sectionHeight = sectionHeight,
                    style = style,
                    // 之前这个参数没人传（恒 { false }），假期压淡与「假」角标永远不出现。
                    holidayForDay = { dayOfWeek -> holidayOf(pageWeek, dayOfWeek) },
                    onCourseClick = onCourseClick,
                    onAgendaClick = onAgendaClick,
                    onLongPressEmptySlot = onLongPressEmptySlot,
                    onLongPressEmptySlotSpan = onLongPressEmptySlotSpan,
                    modifier = Modifier.weight(1f),
                    material = material,
                    cardGlassBackdrop = cardGlassBackdrop,
                    weatherAwaiting = weatherAwaiting,
                )
            }
        }
    }
}
