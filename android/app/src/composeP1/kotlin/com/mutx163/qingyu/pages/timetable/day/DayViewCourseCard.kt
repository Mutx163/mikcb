package com.mutx163.qingyu.pages.timetable.day

import androidx.compose.animation.core.LinearOutSlowInEasing
import top.yukonga.miuix.kmp.symbol.toImageVector
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mutx163.qingyu.components.QingyuLoadingInline
import com.mutx163.qingyu.components.QingyuLoadingProgressBar
import com.mutx163.qingyu.components.QingyuLoadingSlot
import com.mutx163.qingyu.components.QingyuWeightDelta
import com.mutx163.qingyu.pages.settings.HomeMaterialRenderSpec
import com.mutx163.qingyu.pages.timetable.CourseCardInk
import com.mutx163.qingyu.pages.timetable.WeatherCardSlotState
import com.mutx163.qingyu.pages.timetable.weatherCardSlotState
import com.mutx163.qingyu.pages.timetable.WeekGridCourseMapping
import com.mutx163.qingyu.theme.QingyuTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Alarm
import top.yukonga.miuix.kmp.icon.symbol.Background
import top.yukonga.miuix.kmp.icon.symbol.ContactsCircleFill
import top.yukonga.miuix.kmp.icon.symbol.Location
import top.yukonga.miuix.kmp.icon.symbol.Notes
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 日视图课程议程卡 · Compose 渲染层。
 *
 * 对应 Flutter `lib/widgets/timetable/day_view/day_view_course_agenda_card.dart`
 * 与 `day_view_course_agenda_card_variants.dart`：
 * - 未上/普通课程：标准展示卡片（节次、时间、课名、教师、地点、单周备注、状态徽标）；
 * - 进行中课程：带有 600ms 动态进度填充层与「剩余 N 分钟 / 快下课了」胶囊；
 * - 交互入口：右上角记备注、记作业胶囊，点击卡片展开详情与编辑。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DayViewCourseCard(
    entry: DayAgendaEntry.CourseEntry,
    week: Int,
    progress: DayAgendaProgress? = null,
    // 能力型：null ⇒ 该入口不渲染（壳未接线时不画死按钮）
    onTap: (() -> Unit)? = null,
    onOpenNotes: (() -> Unit)? = null,
    onOpenTask: (() -> Unit)? = null,
    hasTask: Boolean = false,
    weatherInfo: String? = null,
    /**
     * 天气预报「该有、但还没到」（`WeatherProvider.isLoadingWeather`）：天气那一行画
     * 10dp 加载小圈（共享件 `QingyuLoadingSlot.WeatherCard`），行高与真文字行一致。
     *
     * 2026-11-15 改口径：原先这里是一行**不可见**占位、数据到了才淡入；用户要求
     * 「等的时候给个很小的圈」，于是占位变成小圈。不加这一项时卡片会在数据到达那一刻
     * 突然长高一行，下方卡片跟着往下跳 —— 用户读到的就是「突然冒出一个天气字段」。
     * 三态判据与周卡共用 `weatherCardSlotState`。
     */
    weatherAwaiting: Boolean = false,
    /** 「课卡显示冲突角标」开关（Dart `showConflictBadgeOnTimetable`）。关掉只藏角标，边框仍在。 */
    showConflictBadge: Boolean = true,
    /** 课卡是否显示作业圆点（设置 `courseCardShowIndicators`，默认显示）。 */
    showCardIndicators: Boolean = true,
    /**
     * 是否按课程颜色上色（设置 `dayViewUseCourseColor`，默认开）。
     *
     * 关掉后卡面改用主题卡片底色（与顶部摘要卡同一种 `surface`），不再随
     * `course.color` 变色；停课 / 冲突 / 非本周的压淡与徽标仍照旧。
     */
    useCourseColor: Boolean = true,
    /**
     * 冲突课程卡面透明度（设置 `timetableConflictCourseOpacity`，默认 0.70）。
     *
     * Dart 的卡面透明度由 `courseDisplayOpacity`（`day_course_display_logic.dart:54-63`）
     * 统一给出：非本周恒 0.62（优先）、本周冲突跟这个设置、其余 1.0。
     * 2026-11-07 之前这里只写死了非本周那档，**设置里的冲突透明度没读**。
     */
    conflictCourseOpacity: Float = 0.70f,
    radius: Dp = 16.dp,
    /**
     * 材质快照（`SettingsMaterialModel.renderSpecOf` 的唯一出口）。null = 老行为
     * （卡面恒为实体课色）。
     */
    material: HomeMaterialRenderSpec? = null,
    /**
     * 液态档的**整页共享**背景采样源（`DayViewPage` 建好后整页共用）。
     * 非空且生效档为液态时才真采样，否则退回卡色填充（见 [dayAgendaSurface]）。
     */
    glassBackdrop: Backdrop? = null,
    /**
     * 这张卡背后壁纸的**正文带**亮度（`DayViewPage` 一次采好逐卡下传）。
     * 玻璃 / 半透明档拿它算卡面有效亮度来定墨色；null = 没壁纸 / 还没采到 ⇒ 主题口径。
     */
    wallpaperLuminance: Double? = null,
    /**
     * 壁纸亮度未知时的**页底**亮度（无壁纸时卡实际压着的底色）：半透明档按
     * 「卡色 × 真实 α + 页底 × (1−α)」合成判墨，避免按不透明卡色反判。
     */
    pageBackgroundLuminance: Double? = null,
    modifier: Modifier = Modifier,
) {
    val dark = isSystemInDarkTheme()
    val rawColor = parseHexColorOrFallback(entry.course.color, fallback = Color(0xFF2196F3))
    val isSuspended = entry.course.isSuspendedInWeek(week)
    // 非本周灰改用域内唯一 token（Dart `kNonCurrentWeekCourseColorHex`），不再写第二份字面量。
    // 关掉课程颜色后，本周卡改用主题卡片底色（与摘要卡同一份 `surface`）；
    // 非本周灰是「周次状态」而不是课程颜色，仍优先保留。
    val baseCardColor = when {
        !entry.isCurrentWeekCourse ->
            parseHexColorOrFallback(WeekGridCourseMapping.NON_CURRENT_WEEK_COLOR_HEX)
        useCourseColor -> rawColor
        // 主题卡底用 `surfaceContainer`（亮色 #FFFFFF / 暗色 #2D2D2D），不是页底色
        // `surface`（亮色 #F2F2F2）——后者会让卡片和页底同色、卡界直接消失。
        else -> MiuixTheme.colorScheme.surfaceContainer
    }
    val cardAlpha = if (isSuspended) {
        // Dart `effectiveOpacity = isSuspended ? 0.84 : item.opacity`：停课压淡盖过
        // 非本周 / 冲突两档。
        0.84f
    } else {
        // 与周视图**同一份**判据（不另写一套数值）：非本周 0.62 优先，本周冲突读设置。
        WeekGridCourseMapping.courseDisplayOpacity(
            isCurrentWeek = entry.isCurrentWeekCourse,
            isConflicting = entry.isConflicting,
            conflictOpacity = conflictCourseOpacity,
        )
    }
    // 卡面档位（实体 / 高斯降级 / 液态染色）与周网格课卡同一条口径，见 [dayAgendaSurfaceAlpha]。
    val cardColor = baseCardColor.copy(
        alpha = dayAgendaSurfaceAlpha(material, cardAlpha).coerceIn(0.08f, 1f),
    )
    val glass = dayAgendaGlassBackdrop(material, glassBackdrop)
    // 墨色（2026-11-07）：玻璃 / 半透明档按**卡面实际呈现的亮度**翻黑白
    // （卡色 × 染色强度 + 背后壁纸 × 其余），参考历史实现的 `dayAgendaAutoInk`；
    // 实色档 / 亮度未知时按卡色自身的 WCAG 亮度择优（[CourseCardInk.bestContrastInk]）。
    // 旧实现在任何档位都只按**不透明卡色**判 —— 深树壁纸上的近透明卡因此拿到深字。
    val ink = Color(
        CourseCardInk.resolveCardInkOverWallpaper(
            fillArgb = baseCardColor.toArgb(),
            fillAlpha = cardColor.alpha,
            wallpaperLuminance = wallpaperLuminance,
            pageBackgroundLuminance = pageBackgroundLuminance,
            showsWallpaper = glass != null || cardColor.alpha < 1f,
            // 实心档（不露壁纸）：按**卡色自身的 WCAG 亮度**在白 / 近黑里择优，
            // 不再走 calculateCardInk 那套 gamma 0.55 阈值（#808080 会判成白字）。
            // 关掉课程颜色后卡面是主题 surface，墨色跟主题前景走（与摘要卡一致）；
            // 非本周灰仍按灰底自身亮度择优，避免深色主题下白字压浅灰。
            fallbackArgb = if (!useCourseColor && entry.isCurrentWeekCourse) {
                MiuixTheme.colorScheme.onSurfaceContainer.toArgb()
            } else {
                CourseCardInk.bestContrastInk(baseCardColor.toArgb())
            },
        ),
    )

    val shape = RoundedCornerShape(radius)
    val borderModifier = if (entry.isConflicting) {
        Modifier.border(1.5.dp, Color(QingyuTheme.error(dark)).copy(alpha = 0.4f), shape)
    } else {
        Modifier
    }

    // 2141 简单面板：不再有逐卡飞行；保留空修饰器占位，避免大改每行文字调用点。
    @Suppress("UNUSED_PARAMETER")
    fun flightAnchor(
        lineId: String,
        text: String,
        fontSizeSp: Float,
        weight: FontWeight,
        anchorInk: Color,
        maxLines: Int = 1,
        lineHeightSp: Float = 0f,
    ): Modifier = Modifier
    val nameFontSize = MiuixTheme.textStyles.main.fontSize.value
    val infoFontSize = MiuixTheme.textStyles.footnote1.fontSize.value
    val chipFontSize = MiuixTheme.textStyles.footnote2.fontSize.value

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .dayAgendaSurface(
                glassBackdrop = glass,
                shape = shape,
                fill = cardColor,
                material = material,
            )
            .then(borderModifier)
            .then(if (onTap != null) Modifier.clickable(onClick = onTap) else Modifier),
    ) {
        // 进行中：官方线性进度条，叠在卡片底边（不再自绘整块填充）。
        if (progress != null) {
            val animatedProgress by animateFloatAsState(
                targetValue = progress.quantizedProgress.toFloat().coerceIn(0f, 1f),
                animationSpec = tween(durationMillis = 600, easing = LinearOutSlowInEasing),
                label = "CourseCardProgress",
            )
            QingyuLoadingProgressBar(
                progress = animatedProgress,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
        ) {
            // 顶栏：时间胶囊 + 状态徽标 + 右侧操作按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // 左侧胶囊与徽标组
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // 时间胶囊
                    Box(
                        modifier = Modifier
                            .background(dayAgendaInkWash(ink, 0.18f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = MiuixIcons.Symbol.Alarm.toImageVector(),
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = ink,
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            val timeLabel = "${entry.course.startTime} - ${entry.course.endTime}"
                            Text(
                                text = timeLabel,
                                style = MiuixTheme.textStyles.footnote2,
                                color = ink,
                                modifier = flightAnchor(
                                    "time",
                                    timeLabel,
                                    chipFontSize,
                                    FontWeight.Normal,
                                    ink,
                                ),
                            )
                        }
                    }

                    // 进行中状态徽标
                    if (entry.isCurrentCourse || progress != null) {
                        val statusText = if (progress != null) {
                            if (progress.isEndingSoon) {
                                DayViewStrings.dayAgendaEndingSoonStatus(progress.remainingMinutes)
                            } else {
                                DayViewStrings.dayAgendaInProgressStatus(progress.remainingMinutes)
                            }
                        } else {
                            DayViewStrings.ongoingCourseBadge.text
                        }
                        DayAgendaBadge(
                            text = statusText,
                            textColor = ink,
                            backgroundColor = Color.White.copy(alpha = 0.22f),
                            weightDelta = QingyuWeightDelta.MEDIUM,
                        )
                    }

                    // 冲突徽标（Dart `buildDayCourseDisplayItems` 的 `showConflictBadge` 开关；
                    // 关掉只藏角标，冲突边框仍保留）
                    if (entry.isConflicting && showConflictBadge) {
                        DayAgendaBadge(
                            text = DayViewStrings.conflictLabel.text,
                            textColor = Color.White,
                            backgroundColor = Color(QingyuTheme.error(dark)),
                        )
                    }

                    // 对方课程（情侣）徽标
                    if (entry.isPartnerCourse) {
                        DayAgendaBadge(
                            text = DayViewStrings.coupleTimetableLegendPartner.text,
                            textColor = Color.White,
                            backgroundColor = Color(0xFFE91E63),
                        )
                    }

                    // 非本周徽标
                    if (!entry.isCurrentWeekCourse) {
                        DayAgendaBadge(
                            text = DayViewStrings.nonCurrentWeekLabel.text,
                            textColor = ink,
                            backgroundColor = Color.White.copy(alpha = 0.14f),
                        )
                    }

                    // 停课徽标
                    if (isSuspended) {
                        DayAgendaBadge(
                            text = DayViewStrings.suspendedBadgeLabel.text,
                            textColor = Color.White,
                            backgroundColor = Color(0xFFD32F2F),
                        )
                    }

                    // 本周有作业指示红点
                    if (entry.course.hasHomeworkInWeek(week) && showCardIndicators) {
                        DayAgendaHomeworkDot()
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                // 右侧操作：记作业与备注。
                // 壳没接线（回调为 null）时**整块不渲染**——审核 P0-1 就是这两个胶囊
                // 画在屏上、点下去什么都不发生。
                if (onOpenTask != null || onOpenNotes != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (onOpenTask != null) {
                            DayAgendaTaskAction(
                                ink = ink,
                                onPressed = onOpenTask,
                                hasTask = hasTask,
                            )
                        }
                        if (onOpenTask != null && onOpenNotes != null) {
                            Spacer(modifier = Modifier.width(5.dp))
                        }
                        if (onOpenNotes != null) {
                            DayAgendaNoteAction(
                                ink = ink,
                                onPressed = onOpenNotes,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 课程名称
            Text(
                text = entry.course.name,
                style = MiuixTheme.textStyles.main,
                color = ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 22.sp,
                modifier = flightAnchor(
                    "name",
                    entry.course.name,
                    nameFontSize,
                    MiuixTheme.textStyles.main.fontWeight ?: FontWeight.Normal,
                    ink,
                    maxLines = 2,
                    lineHeightSp = 22f,
                ),
            )

            Spacer(modifier = Modifier.height(8.dp))

            // 教师与节次
            val teacher = entry.course.teacher.trim().ifEmpty { DayViewStrings.unknownTeacher.text }
            val section = DayViewStrings.sectionRangeLabel(entry.course.startSection, entry.course.endSection)
            val teacherLabel = "${DayViewStrings.teacherPrefix(teacher)} · $section"
            DayAgendaInfoRow(
                icon = MiuixIcons.Symbol.ContactsCircleFill.toImageVector(),
                text = teacherLabel,
                ink = ink,
                textModifier = flightAnchor(
                    "teacher",
                    teacherLabel,
                    infoFontSize,
                    FontWeight.Normal,
                    ink.copy(alpha = 0.85f),
                ),
            )

            // 地点
            val location = entry.course.location.trim().ifEmpty { DayViewStrings.unknownLocation.text }
            val locationLabel = DayViewStrings.locationPrefix(location)
            Spacer(modifier = Modifier.height(4.dp))
            DayAgendaInfoRow(
                icon = MiuixIcons.Symbol.Location.toImageVector(),
                text = locationLabel,
                ink = ink,
                textModifier = flightAnchor(
                    "location",
                    locationLabel,
                    infoFontSize,
                    FontWeight.Normal,
                    ink.copy(alpha = 0.85f),
                ),
                // 地点带「地点：」前缀、校区名可能很长：允许折 2 行，别用省略号砍掉教室号。
                maxLines = 2,
            )

            // 天气
            // 三态（判据与周卡共用纯函数 `weatherCardSlotState`）：
            //  · 有文字 → 淡入文字行（原行为）；
            //  · 没文字、正在取数 → 行首图标位换成 10dp 小圈，行高与真文字行一致，
            //    不跳版、也不会硬生生弹出一行字；
            //  · 都没有（开关关 / 没城市 / 失败）→ 整行不画。
            val weatherText = weatherInfo?.takeIf { it.isNotBlank() }
            when (weatherCardSlotState(weatherText, weatherAwaiting)) {
                WeatherCardSlotState.TEXT -> {
                    Spacer(modifier = Modifier.height(4.dp))
                    DayAgendaInfoRow(
                        icon = MiuixIcons.Symbol.Background.toImageVector(),
                        text = weatherText.orEmpty(),
                        ink = ink,
                        textModifier = flightAnchor(
                            "weather",
                            weatherText.orEmpty(),
                            infoFontSize,
                            FontWeight.Normal,
                            ink.copy(alpha = 0.85f),
                        ),
                        // 「现象 · 温度 · 概率」三段拼接，单行会被截断成「小雨 · 23° · 6…」。
                        maxLines = 2,
                    )
                }

                WeatherCardSlotState.LOADING -> {
                    Spacer(modifier = Modifier.height(4.dp))
                    DayAgendaInfoRow(
                        icon = MiuixIcons.Symbol.Background.toImageVector(),
                        // 空串：整行高度由图标位与字号决定，与真文字行一致。
                        text = "",
                        ink = ink,
                        leading = {
                            QingyuLoadingInline(slot = QingyuLoadingSlot.WeatherCard)
                        },
                    )
                }

                WeatherCardSlotState.HIDDEN -> Unit
            }

            // 单周备注预览
            val sessionNote = entry.course.sessionNoteForWeek(week)?.trimmedText
            if (!sessionNote.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                DayAgendaInfoRow(
                    icon = MiuixIcons.Symbol.Notes.toImageVector(),
                    text = sessionNote,
                    ink = ink,
                    textModifier = flightAnchor(
                        "note",
                        sessionNote,
                        infoFontSize,
                        FontWeight.Normal,
                        ink.copy(alpha = 0.85f),
                    ),
                )
            }
        }
    }
}
