package com.mutx163.qingyu

import android.appwidget.AppWidgetManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import com.mutx163.qingyu.TodayWidgetSnapshots.FLUTTER_PREFS_NAME
import com.mutx163.qingyu.TodayWidgetSnapshots.parseSnapshot
import com.mutx163.qingyu.TodayWidgetSnapshots.sanitizeNullableField
import com.mutx163.qingyu.TodayWidgetAgenda.buildCourseDateTimeMillis

object TodayWidgetSupport {
    /** TA 绑定（周偏移 + 情侣三色），与 Dart partner_timetable_binding 同源。 */
    private const val KEY_PARTNER_BINDING = "flutter.partner_timetable_binding"

    /** 无档案可读时的外观兜底，必须与 TimetableSettings 默认值一致。 */
    const val DEFAULT_CORNER_RADIUS_DP = 22
    const val DEFAULT_HEIGHT_ADJUSTMENT_DP = -11

    /** 当天本地零点 millis：缓存 key 的一部分，保证快照跨天必然失配。 */
    fun dayStartMillis(): Long = Calendar.getInstance().apply {
        timeInMillis = System.currentTimeMillis()
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    const val EXTRA_WIDGET_LAUNCH = "widget_launch"
    const val EXTRA_WIDGET_LAUNCH_APP_WIDGET_ID = "widget_launch_app_widget_id"

    /**
     * 「跟随当前课表」的快照：先实时算，算不出来才用 Flutter 同步过来的静态快照。
     *
     * 预览会话里实时算这一步会读到宿主给的设置覆盖（[WidgetPreviewSession.mergedSettings]），
     * 所以设置页出图时不需要先落盘同步 profile——这正是 F20-B 要让预览「改了立刻见」的地方。
     */
    fun readSnapshot(context: Context): TodayWidgetSnapshotInfo? {
        // Prefer real-time computed snapshot (state reflects current time).
        // The stored snapshot from Flutter has a stale `state` that doesn't
        // update when a class ends, causing the widget to show "上课中"
        // after the countdown reaches zero.
        val computed = buildSnapshotFromFlutterState(context)
        if (computed != null) {
            return computed
        }
        // Fallback: stored snapshot from Flutter sync.
        val payload = HomeWidgetStorage.getSnapshotJson(context)
        if (payload != null) {
            try {
                return parseSnapshot(context, JSONObject(payload))
            } catch (_: Exception) {
                // fall through
            }
        }
        return null
    }

    /**
     * 按卡片读取快照：先看该卡片的绑定档案——绑定的课表按它自己的数据实时计算
     * （回退 Flutter 为它同步的专属快照）；未登记或绑定的课表已不存在
     * （删除/TA 解绑）时回落「跟随当前课表」。统计/考试卡片不走这里，恒跟当前课表。
     */
    fun readSnapshotForWidget(context: Context, appWidgetId: Int): TodayWidgetSnapshotInfo? {
        // 预览会话（设置页「效果预览」，id 恒为 [WidgetPreviewSession.PREVIEW_APP_WIDGET_ID]）：
        // 它没有绑定、也不该去读「某张卡的专属快照」——那条路在预览里是空的（id 0 没人
        // 同步过），于是预览会一路掉到静态快照上，永远显示同一份旧数据。这里直接把
        // 「按宿主给的设置实时算」放到最前面，算不出来才回落 [readSnapshot]。
        if (appWidgetId == WidgetPreviewSession.PREVIEW_APP_WIDGET_ID &&
            WidgetPreviewSession.isActive
        ) {
            buildSnapshotFromFlutterState(context)?.let { return it }
            return readSnapshot(context)
        }
        val boundProfileId = WidgetBindingStore.getBoundProfileId(context, appWidgetId)
        if (boundProfileId != null) {
            if (boundProfileId == WidgetBindingStore.COUPLE_MERGED_BINDING_ID) {
                // 情侣课表（合并视图）：按「我的当前课表 + TA 课表（按周偏移平移、
                // 去重同行程、三色着色）」实时计算，与 TA 课表绑定同级的实时性；
                // TA 解绑/无数据时回落 Flutter 为该卡片推送的专属快照，再回落
                // 「跟随当前课表」。
                val couple = buildCoupleMergedSnapshotFromFlutterState(context)
                if (couple != null) {
                    return couple
                }
                if (readActiveProfileJson(context)?.has("dayMoves") == true) return readSnapshot(context)
                val couplePayload = HomeWidgetStorage.getWidgetSnapshotJson(context, appWidgetId)
                if (couplePayload != null) {
                    try {
                        return parseSnapshot(context, JSONObject(couplePayload))
                    } catch (_: Exception) {
                        // fall through
                    }
                }
                return readSnapshot(context)
            }
            val profileJson = readProfileJsonById(context, boundProfileId)
            if (profileJson != null) {
                val computed = buildSnapshotFromFlutterState(context, profileJson = profileJson)
                if (computed != null) {
                    return computed
                }
                // 实时计算失败时用 Flutter 为该卡片同步的专属快照兜底。
                val payload = HomeWidgetStorage.getWidgetSnapshotJson(context, appWidgetId)
                if (payload != null) {
                    try {
                        return parseSnapshot(context, JSONObject(payload))
                    } catch (_: Exception) {
                        // fall through
                    }
                }
            }
            // 绑定的课表已不存在：继续走跟随当前课表，绑定记录保留
            // （重新导入 TA / 同 id 课表重现时自动恢复）。
        }
        return readSnapshot(context)
    }

    fun updateAll(context: Context) {
        TodayCompactWidgetProvider.updateAll(context)
        TodayMiniListWidgetProvider.updateAll(context)
        TodayMediumWidgetProvider.updateAll(context)
        TodayLargeWidgetProvider.updateAll(context)
        TodayStripWidgetProvider.updateAll(context)
        ExamCountdownWidgetProvider.updateAll(context)
        TodayWideWidgetProvider.updateAll(context)
    }

    fun buildSnapshotFromFlutterState(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        profileJson: JSONObject? = null,
    ): TodayWidgetSnapshotInfo? =
        TodayWidgetAgenda.buildSnapshotFromFlutterState(context, nowMillis, profileJson)

    // —— 情侣课表（合并视图）绑定卡片的实时计算 ——

    /** 情侣合并视图数据源：我的当前课表 + 合并后的课程全集（我的周次坐标）。 */
    internal data class CoupleMergedSource(
        val myProfileJson: JSONObject,
        val mergedCourses: List<WidgetSourceCourse>,
    )

    /**
     * 读取 TA 绑定（weekOffset + 情侣三色），与 Dart PartnerTimetableBinding.fromJson
     * 同字段同默认值；未导入 TA（无绑定 JSON）时返回 null。
     */
    internal fun readPartnerBinding(context: Context): WidgetPartnerBindingInfo? {
        val raw = context.getSharedPreferences(FLUTTER_PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PARTNER_BINDING, null) ?: return null
        return try {
            val json = JSONObject(raw)
            WidgetPartnerBindingInfo(
                weekOffset = WidgetCoupleMergeLogic.clampWeekOffset(json.optInt("weekOffset", 0)),
                colors = WidgetCoupleMergeLogic.CoupleColors(
                    mine = sanitizeNullableField(json.optString("mineColorHex"))
                        ?: WidgetCoupleMergeLogic.MINE_COLOR_DEFAULT,
                    partner = sanitizeNullableField(json.optString("partnerColorHex"))
                        ?: WidgetCoupleMergeLogic.PARTNER_COLOR_DEFAULT,
                    together = sanitizeNullableField(json.optString("togetherColorHex"))
                        ?: WidgetCoupleMergeLogic.TOGETHER_COLOR_DEFAULT,
                ),
            )
        } catch (_: Exception) {
            null
        }
    }

    internal fun buildCoupleMergedSource(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
    ): CoupleMergedSource? =
        TodayWidgetAgenda.buildCoupleMergedSource(context, nowMillis)

    fun buildCoupleMergedSnapshotFromFlutterState(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
    ): TodayWidgetSnapshotInfo? =
        TodayWidgetAgenda.buildCoupleMergedSnapshotFromFlutterState(context, nowMillis)

    internal fun widgetScheduleWeekForFiltering(
        semesterStartMillis: Long?,
        fallbackWeek: Int,
        semesterWeekCount: Int,
        scheduleWeek: Int,
    ): Int? =
        TodayWidgetAgenda.widgetScheduleWeekForFiltering(
            semesterStartMillis,
            fallbackWeek,
            semesterWeekCount,
            scheduleWeek,
        )

    internal fun findNextRefreshAtMillis(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        profileJson: JSONObject? = null,
        coursesOverride: List<WidgetSourceCourse>? = null,
        snapshotOverride: TodayWidgetSnapshotInfo? = null,
    ): Long? =
        TodayWidgetAgenda.findNextRefreshAtMillis(context, nowMillis, profileJson, coursesOverride, snapshotOverride)

    fun sizeProfile(
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
    ): TodayWidgetSizeProfile =
        TodayWidgetAppearance.sizeProfile(appWidgetManager, appWidgetId)

    fun applyAdaptiveVerticalPadding(
        views: RemoteViews,
        rootId: Int,
        profile: TodayWidgetSizeProfile,
        baseVerticalDp: Int,
        heightAdjustmentDp: Int,
        targetAspect: Float = 1f,
        maxAdaptiveInsetDp: Int = 18,
    ) =
        TodayWidgetAppearance.applyAdaptiveVerticalPadding(
            views,
            rootId,
            profile,
            baseVerticalDp,
            heightAdjustmentDp,
            targetAspect,
            maxAdaptiveInsetDp,
        )

    fun adaptiveVerticalPaddingValue(
        profile: TodayWidgetSizeProfile,
        baseVerticalDp: Int,
        heightAdjustmentDp: Int,
        targetAspect: Float = 1f,
        maxAdaptiveInsetDp: Int = 18,
    ): Int =
        TodayWidgetAppearance.adaptiveVerticalPaddingValue(
            profile,
            baseVerticalDp,
            heightAdjustmentDp,
            targetAspect,
            maxAdaptiveInsetDp,
        )

    fun statsCompactDetailRowCount(
        profile: TodayWidgetSizeProfile,
        heightAdjustmentDp: Int,
    ): Int =
        TodayWidgetAppearance.statsCompactDetailRowCount(profile, heightAdjustmentDp)

    fun setTextSizeSp(views: RemoteViews, viewId: Int, sizeSp: Float) =
        TodayWidgetAppearance.setTextSizeSp(views, viewId, sizeSp)

    /**
     * 主课名左侧色条在横向占掉的宽度（dp）：条 3dp + 与课名的间距 6dp。
     *
     * 与各卡布局里 `*_accent` 的 `layout_width` / `layout_marginEnd` 同源
     * （如 `widget_today_compact.xml` 的 `widget_course_name_accent`），
     * 布局里改这两个值必须同步改这里，否则同一列文字又会错开
     * （`HeroAccentGutterLayoutTest` 会盯着这组数字）。
     */
    internal const val HERO_ACCENT_GUTTER_DP = 9

    internal fun applyHeroTextGutter(
        views: RemoteViews,
        viewId: Int,
        accentBarVisible: Boolean,
        context: Context,
        gutterDp: Int = HERO_ACCENT_GUTTER_DP,
    ) =
        TodayWidgetAppearance.applyHeroTextGutter(views, viewId, accentBarVisible, context, gutterDp)

    internal fun dpToPx(context: Context, dp: Int): Int =
        TodayWidgetAppearance.dpToPx(context, dp)

    fun miniListVisibleRows(profile: TodayWidgetSizeProfile): Int =
        TodayWidgetAppearance.miniListVisibleRows(profile)

    fun miniListShouldListCourse(endTime: String?, nowMinutes: Int): Boolean =
        TodayWidgetAppearance.miniListShouldListCourse(endTime, nowMinutes)

    fun miniListLayout(
        courses: List<TodayWidgetCourseInfo>,
        highlighted: TodayWidgetCourseInfo?,
        nowMinutes: Int,
        maxRows: Int,
    ): Pair<List<TodayWidgetCourseInfo>, Int> =
        TodayWidgetAppearance.miniListLayout(courses, highlighted, nowMinutes, maxRows)

    fun mediumVisibleRows(profile: TodayWidgetSizeProfile): Int =
        TodayWidgetAppearance.mediumVisibleRows(profile)

    fun largeVisibleRows(profile: TodayWidgetSizeProfile): Int =
        TodayWidgetAppearance.largeVisibleRows(profile)

    fun backgroundRes(style: String, cornerRadius: Int): Int =
        TodayWidgetAppearance.backgroundRes(style, cornerRadius)

    fun isDarkMode(context: Context): Boolean =
        TodayWidgetAppearance.isDarkMode(context)

    fun primaryTextColor(style: String, context: Context? = null): Int =
        TodayWidgetAppearance.primaryTextColor(style, context)

    fun secondaryTextColor(style: String, context: Context? = null): Int =
        TodayWidgetAppearance.secondaryTextColor(style, context)

    fun statusChipTextColor(state: String, style: String, context: Context? = null): Int =
        TodayWidgetAppearance.statusChipTextColor(state, style, context)

    fun chipTextColor(strong: Boolean, style: String, context: Context? = null): Int =
        TodayWidgetAppearance.chipTextColor(strong, style, context)

    fun inkFallback(role: WidgetInk, style: String, context: Context? = null): Int =
        TodayWidgetAppearance.inkFallback(role, style, context)

    fun isStrongChipState(state: String): Boolean =
        TodayWidgetAppearance.isStrongChipState(state)

    internal fun accentBar(
        snapshot: TodayWidgetSnapshotInfo?,
        course: TodayWidgetCourseInfo?,
        style: String,
        context: Context,
    ): Int? =
        TodayWidgetAppearance.accentBar(snapshot, course, style, context)

    internal fun accentText(
        snapshot: TodayWidgetSnapshotInfo?,
        course: TodayWidgetCourseInfo?,
        style: String,
        context: Context,
    ): Int? =
        TodayWidgetAppearance.accentText(snapshot, course, style, context)

    internal fun applyAccentBar(
        views: RemoteViews,
        barId: Int,
        color: Int?,
    ) =
        TodayWidgetAppearance.applyAccentBar(views, barId, color)

    fun statusText(context: Context, state: String): String {
        return when (state) {
            "ongoing" -> context.getString(R.string.widget_status_ongoing)
            "upcoming" -> context.getString(R.string.widget_status_upcoming)
            "completed" -> context.getString(R.string.widget_status_completed)
            "holiday" -> context.getString(R.string.widget_status_holiday)
            else -> context.getString(R.string.widget_status_no_course)
        }
    }

    /**
     * Course [state] alone can be "completed" while an exam is still in progress.
     * When the next exam is live, elevate chrome to exam-first so chips don't say "今日已结束".
     */
    enum class ExamWidgetPhase {
        NONE,
        FUTURE_DAYS,
        TODAY_BEFORE,
        ONGOING,
        ENDED_TODAY,
    }

    fun resolveExamPhase(
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): ExamWidgetPhase {
        if (snapshot.nextExamName.isNullOrBlank()) {
            return ExamWidgetPhase.NONE
        }
        val daysUntil = snapshot.nextExamDaysUntil ?: return ExamWidgetPhase.NONE
        if (daysUntil < 0) {
            return ExamWidgetPhase.NONE
        }
        if (daysUntil > 0) {
            return ExamWidgetPhase.FUTURE_DAYS
        }

        val startMillis = snapshot.nextExamStartTime
            ?.takeIf { it.isNotBlank() }
            ?.let { buildCourseDateTimeMillis(nowMillis, it) }
        val endMillis = snapshot.nextExamEndTime
            ?.takeIf { it.isNotBlank() }
            ?.let { buildCourseDateTimeMillis(nowMillis, it) }

        return when {
            startMillis != null && endMillis != null &&
                nowMillis >= startMillis && nowMillis < endMillis -> ExamWidgetPhase.ONGOING
            endMillis != null && nowMillis >= endMillis -> ExamWidgetPhase.ENDED_TODAY
            startMillis != null && nowMillis < startMillis -> ExamWidgetPhase.TODAY_BEFORE
            // Missing end time but already past start: treat as ongoing until day rolls.
            startMillis != null && nowMillis >= startMillis -> ExamWidgetPhase.ONGOING
            else -> ExamWidgetPhase.TODAY_BEFORE
        }
    }

    fun isExamOngoing(
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean = resolveExamPhase(snapshot, nowMillis) == ExamWidgetPhase.ONGOING

    fun examDisplayName(snapshot: TodayWidgetSnapshotInfo): String? {
        return snapshot.nextExamName?.takeIf { it.isNotBlank() }
    }

    fun examOngoingMetaText(
        context: Context,
        snapshot: TodayWidgetSnapshotInfo,
    ): String {
        val endTimeText = snapshot.nextExamEndTime.orEmpty()
        val rawLocation = snapshot.nextExamLocation.orEmpty()
        val location = if (rawLocation.isNotBlank() && !rawLocation.equals("null", ignoreCase = true)) {
            " · $rawLocation"
        } else {
            ""
        }
        return if (endTimeText.isNotBlank()) {
            context.getString(R.string.widget_exam_until, endTimeText) + location
        } else {
            context.getString(R.string.widget_status_exam_ongoing) + location
        }
    }

    /** Status chip / label text, exam-first when an exam is in progress. */
    fun displayStatusText(
        context: Context,
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        if (isExamOngoing(snapshot, nowMillis)) {
            return context.getString(R.string.widget_status_exam_ongoing)
        }
        if (isShowingTomorrowCourses(snapshot, nowMillis)) {
            return context.getString(R.string.widget_tomorrow_courses)
        }
        if (isDayOff(snapshot)) {
            return dayOffStatusText(context, snapshot)
        }
        return statusText(context, snapshot.state)
    }

    /** Chip visual state; map live exam to "ongoing" styling. */
    fun displayStatusState(
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        if (isExamOngoing(snapshot, nowMillis)) {
            return "ongoing"
        }
        // 周末两档复用放假态的强调底色 / 胶囊配色：这个值只驱动样式（
        // statusBackgroundRes / chipInkRole），不参与任何逻辑判断。
        if (snapshot.state == "holiday" || snapshot.weekendMood != WidgetWeekendMood.NONE) {
            return "holiday"
        }
        return snapshot.state
    }

    /**
     * 「明天课程」这份数据要不要算进快照。
     *
     * 与下面的展示门禁 `isShowingTomorrowCourses` 是**两条**规则：那条决定卡片整体
     * 切到明天（只在今天上完/今天没课时成立），这条只决定快照里带不带明天的列表。
     * 分开是因为长条高卡 `TodayStripWidgetProvider.kt:227-230` 在"今天还在上课"时
     * 也要读这份数据放"明日首课预告"。
     */
    private val tomorrowCourseDataStates = setOf(
        "completed",
        "no_course",
        // 修 2026-10-06：长条高卡（`TodayStripWidgetProvider.kt:227-230`）在"今天还在
        // 上课"时也要放明日首课预告，而原先这条门禁与展示门禁是同一条，这两个状态
        // 下 `tomorrowCourses` 恒为空 → 那一行永远空白。
        "ongoing",
        "upcoming",
    )

    internal fun shouldBuildTomorrowCourses(
        state: String,
        isHoliday: Boolean,
        settingEnabled: Boolean,
    ): Boolean = state in tomorrowCourseDataStates && !isHoliday && settingEnabled

    /** Returns true when today is done or has no courses AND tomorrow has courses to show. */
    fun isShowingTomorrowCourses(
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): Boolean {
        // Don't demote a live exam in favor of tomorrow's course preview.
        if (isExamOngoing(snapshot, nowMillis)) {
            return false
        }
        // 周末文案优先于「明日课程」预告：切到明天会把整屏换成明天的列表，
        // 周末没课的那张卡应该说的是「周末愉快」，不是「明天 3 节课」。
        // 规则必须落在这里——它是唯一正源（有架构测试盯着 provider 不许内联）。
        if (snapshot.weekendMood != WidgetWeekendMood.NONE) {
            return false
        }
        return (snapshot.state == "completed" || snapshot.state == "no_course")
            && snapshot.tomorrowCourses.isNotEmpty()
    }

    /**
     * 「休息 / 放假」的统一谓词：假期态与周末两档共用同一套空态样式与文案。
     *
     * 原生侧原先散着二十余处 `state == "holiday"` 字面量比较；换成这个谓词后，
     * 新增休息态只要改这里一处，六张卡片自动跟着走。
     */
    enum class DayOffKind { NONE, HOLIDAY, WEEKEND, WEEKEND_AHEAD }

    fun dayOffKind(snapshot: TodayWidgetSnapshotInfo?): DayOffKind {
        if (snapshot == null) {
            return DayOffKind.NONE
        }
        if (snapshot.state == "holiday") {
            return DayOffKind.HOLIDAY
        }
        return when (snapshot.weekendMood) {
            WidgetWeekendMood.REST -> DayOffKind.WEEKEND
            WidgetWeekendMood.AHEAD -> DayOffKind.WEEKEND_AHEAD
            WidgetWeekendMood.NONE -> DayOffKind.NONE
        }
    }

    /** 今天整体切到「没课」的空态（假期 / 周末 / 即将周末）。 */
    fun isDayOff(snapshot: TodayWidgetSnapshotInfo?): Boolean =
        dayOffKind(snapshot) != DayOffKind.NONE

    /** 休息态胶囊文案：今日假期 / 周末 / 即将周末。 */
    fun dayOffStatusText(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        return when (dayOffKind(snapshot)) {
            DayOffKind.HOLIDAY -> context.getString(R.string.widget_status_holiday)
            DayOffKind.WEEKEND -> context.getString(R.string.widget_status_weekend)
            DayOffKind.WEEKEND_AHEAD -> context.getString(R.string.widget_status_weekend_ahead)
            DayOffKind.NONE -> statusText(context, snapshot.state)
        }
    }

    /** 休息态大字：假期名 / 周末愉快 / 周末要开始了。 */
    fun dayOffHeadline(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        return when (dayOffKind(snapshot)) {
            DayOffKind.HOLIDAY ->
                snapshot.holidayName ?: context.getString(R.string.widget_on_holiday)
            DayOffKind.WEEKEND -> context.getString(R.string.widget_weekend_headline)
            DayOffKind.WEEKEND_AHEAD -> context.getString(R.string.widget_weekend_ahead_headline)
            DayOffKind.NONE -> heroCourseName(context, snapshot)
        }
    }

    /** 休息态副文案：好好休息 / 明天就是周末了。 */
    fun dayOffSubline(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        return when (dayOffKind(snapshot)) {
            DayOffKind.WEEKEND_AHEAD -> context.getString(R.string.widget_weekend_ahead_meta)
            else -> context.getString(R.string.widget_rest_well)
        }
    }

    fun headingText(
        context: Context,
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        if (isExamOngoing(snapshot, nowMillis)) {
            return context.getString(R.string.widget_status_exam_ongoing)
        }
        // 大卡的胶囊与其它卡型的胶囊必须同一句文案，否则同一时刻两张卡对不上。
        if (isDayOff(snapshot)) {
            return dayOffStatusText(context, snapshot)
        }
        return if (isShowingTomorrowCourses(snapshot, nowMillis)) {
            context.getString(R.string.widget_tomorrow_courses)
        } else {
            context.getString(R.string.widget_today_courses)
        }
    }

    fun statusBackgroundRes(state: String, style: String): Int =
        TodayWidgetAppearance.statusBackgroundRes(state, style)

    fun heroCourseName(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        if (isDayOff(snapshot)) {
            return dayOffHeadline(context, snapshot)
        }
        return when {
            snapshot.highlightedCourse != null -> snapshot.highlightedCourse.name
            isShowingTomorrowCourses(snapshot) ->
                snapshot.tomorrowCourses.first().name
            snapshot.state == "completed" -> context.getString(R.string.widget_today_ended)
            else -> context.getString(R.string.widget_no_courses_today)
        }
    }

    fun heroTimeText(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        if (isDayOff(snapshot)) {
            return dayOffSubline(context, snapshot)
        }
        val highlighted = snapshot.highlightedCourse
        return when {
            highlighted != null &&
                highlighted.startTime.isNotBlank() &&
                highlighted.endTime.isNotBlank() -> {
                "${highlighted.startTime} - ${highlighted.endTime}"
            }
            isShowingTomorrowCourses(snapshot) -> {
                val first = snapshot.tomorrowCourses.first()
                "${first.startTime} - ${first.endTime}"
            }
            snapshot.state == "completed" -> context.getString(R.string.widget_no_more_courses)
            else -> context.getString(R.string.widget_take_a_break)
        }
    }

    fun heroMetaText(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        if (snapshot.state == "holiday") {
            return context.getString(R.string.widget_week_number, snapshot.currentWeek)
        }
        if (isShowingTomorrowCourses(snapshot)) {
            val first = snapshot.tomorrowCourses.first()
            return if (snapshot.showLocation && first.location.isNotBlank()) {
                first.location
            } else {
                context.getString(R.string.widget_week_number, snapshot.tomorrowWeek)
            }
        }
        val highlighted = snapshot.highlightedCourse
        return when {
            !snapshot.showLocation -> context.getString(R.string.widget_week_number, snapshot.currentWeek)
            highlighted != null && highlighted.location.isNotBlank() -> highlighted.location
            snapshot.totalTodayCourseCount > 0 ->
                context.getString(
                    R.string.widget_week_with_count,
                    snapshot.currentWeek,
                    snapshot.totalTodayCourseCount,
                )
            else -> context.getString(R.string.widget_week_number, snapshot.currentWeek)
        }
    }

    fun compactMetaText(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        if (isDayOff(snapshot)) {
            return dayOffSubline(context, snapshot)
        }
        val highlighted = snapshot.highlightedCourse
        return when {
            highlighted == null -> heroTimeText(context, snapshot)
            snapshot.showLocation && highlighted.location.isNotBlank() ->
                "${heroTimeText(context, snapshot)}\n${highlighted.location}"
            else -> heroTimeText(context, snapshot)
        }
    }

    fun countdownText(
        context: Context,
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): String? {
        if (!snapshot.showCountdown) return null
        val course = snapshot.highlightedCourse ?: return null
        val style = snapshot.countdownTextStyle
        return when (snapshot.state) {
            "ongoing" -> {
                val endMillis = buildCourseDateTimeMillis(nowMillis, course.endTime) ?: return null
                val durationMillis = endMillis - nowMillis
                if (durationMillis <= 0) return null
                context.getString(
                    R.string.widget_countdown_until_end,
                    formatCountdownWithLocalizedUnits(context, durationMillis, style),
                )
            }
            "upcoming" -> {
                val startMillis = buildCourseDateTimeMillis(nowMillis, course.startTime) ?: return null
                val durationMillis = startMillis - nowMillis
                if (durationMillis <= 0) return null
                context.getString(
                    R.string.widget_countdown_until_start,
                    formatCountdownWithLocalizedUnits(context, durationMillis, style),
                )
            }
            else -> null
        }
    }

    fun examCountdownText(
        context: Context,
        snapshot: TodayWidgetSnapshotInfo,
        nowMillis: Long = System.currentTimeMillis(),
    ): String? {
        val name = snapshot.nextExamName?.takeIf { it.isNotBlank() } ?: return null
        val phase = resolveExamPhase(snapshot, nowMillis)
        if (phase == ExamWidgetPhase.NONE || phase == ExamWidgetPhase.ENDED_TODAY) {
            return null
        }

        val timeRange = if (!snapshot.nextExamStartTime.isNullOrBlank() && !snapshot.nextExamEndTime.isNullOrBlank()) {
            " ${snapshot.nextExamStartTime}-${snapshot.nextExamEndTime}"
        } else if (!snapshot.nextExamStartTime.isNullOrBlank()) {
            " ${snapshot.nextExamStartTime}"
        } else {
            ""
        }
        val rawLocation = snapshot.nextExamLocation.orEmpty()
        val location = if (rawLocation.isNotBlank() && !rawLocation.equals("null", ignoreCase = true)) {
            " $rawLocation"
        } else {
            ""
        }

        return when (phase) {
            ExamWidgetPhase.FUTURE_DAYS -> {
                val daysUntil = snapshot.nextExamDaysUntil ?: return null
                context.getString(
                    R.string.widget_exam_countdown,
                    name,
                    daysUntil,
                    timeRange,
                    location,
                )
            }
            ExamWidgetPhase.ONGOING -> {
                val endTimeText = snapshot.nextExamEndTime.orEmpty()
                context.getString(
                    R.string.widget_exam_ongoing,
                    name,
                    endTimeText,
                    location,
                )
            }
            ExamWidgetPhase.TODAY_BEFORE -> {
                context.getString(R.string.widget_exam_today, name, timeRange, location)
            }
            ExamWidgetPhase.NONE, ExamWidgetPhase.ENDED_TODAY -> null
        }
    }

    fun rightInfoText(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        val cal = Calendar.getInstance()
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val dayNames = arrayOf(
            context.getString(R.string.widget_day_sun),
            context.getString(R.string.widget_day_mon),
            context.getString(R.string.widget_day_tue),
            context.getString(R.string.widget_day_wed),
            context.getString(R.string.widget_day_thu),
            context.getString(R.string.widget_day_fri),
            context.getString(R.string.widget_day_sat),
        )
        val dow = dayNames[cal.get(Calendar.DAY_OF_WEEK) - 1]
        val datePart = "${month}/${day} $dow"

        val isShowingTomorrow = isShowingTomorrowCourses(snapshot)
        val week = if (isShowingTomorrow) snapshot.tomorrowWeek else snapshot.currentWeek

        return when {
            snapshot.state == "holiday" ->
                context.getString(R.string.widget_week_holiday, week)
            isShowingTomorrow ->
                context.getString(R.string.widget_week_tomorrow_count, week, snapshot.tomorrowCourses.size)
            snapshot.totalTodayCourseCount == 0 ->
                context.getString(R.string.widget_week_date, week, datePart)
            snapshot.state == "completed" ->
                context.getString(R.string.widget_week_date, week, datePart)
            else ->
                context.getString(
                    R.string.widget_week_date_count,
                    week,
                    datePart,
                    snapshot.totalTodayCourseCount,
                )
        }
    }

    fun footerText(context: Context, snapshot: TodayWidgetSnapshotInfo): String {
        return when {
            snapshot.state == "holiday" ->
                context.getString(
                    R.string.widget_footer_holiday,
                    snapshot.profileName,
                    snapshot.holidayName ?: context.getString(R.string.widget_on_holiday),
                )
            isShowingTomorrowCourses(snapshot) ->
                context.getString(
                    R.string.widget_footer_tomorrow,
                    snapshot.profileName,
                    snapshot.tomorrowCourses.size,
                )
            snapshot.totalTodayCourseCount > 0 ->
                context.getString(
                    R.string.widget_footer_today,
                    snapshot.profileName,
                    snapshot.totalTodayCourseCount,
                )
            else ->
                context.getString(
                    R.string.widget_footer_week,
                    snapshot.profileName,
                    snapshot.currentWeek,
                )
        }
    }

    fun secondaryCourses(snapshot: TodayWidgetSnapshotInfo, limit: Int): List<TodayWidgetCourseInfo> {
        if (isShowingTomorrowCourses(snapshot)) {
            // 明日课程：第一个作为 hero，其余作为 secondary
            return snapshot.tomorrowCourses.drop(1).take(limit)
        }
        val highlightedId = snapshot.highlightedCourse?.id
        val courses = if (highlightedId == null) {
            snapshot.visibleTodayCourses
        } else {
            snapshot.visibleTodayCourses.filterNot { it.id == highlightedId }
        }
        return courses.take(limit)
    }

    /**
     * 卡片点击的启动 Intent：目标由 [NotificationLaunchTarget] 解析（正式包 / dev / perf
     * 落到 Compose 壳，itest 落到 Flutter 宿主），并携带 appWidgetId。
     *
     * Flutter 宿主收到这两个 extra 后按卡片的绑定档案分流（切普通课表 / 开情侣覆盖层 /
     * 未绑定=普通打开）；**Compose 壳当前不读这组 extra**，只按默认主屏打开
     *（周视图或月视图，见 [NotificationLaunchTarget] 的落点说明）。extras 保留原协议，
     * 不因目标切换而丢失——itest 变体仍按原行为分流。
     *
     * requestCode 恒等于 appWidgetId：它跨全部卡型全局唯一，可避免不同卡型
     * 间 requestCode 撞车导致 PendingIntent 被 extras 互相覆盖。
     */
    fun buildLaunchPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val intent = NotificationLaunchTarget.intent(context).apply {
            putExtra(EXTRA_WIDGET_LAUNCH, true)
            putExtra(EXTRA_WIDGET_LAUNCH_APP_WIDGET_ID, appWidgetId)
        }
        return PendingIntent.getActivity(
            context,
            appWidgetId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * 课程色字段归一：只接受 #RRGGBB / RRGGBB，其余（空、"null"、长度不符）
     * 一律空串。渲染侧约定空串 = 无课程色，色条不画、文字回落中性色，
     * 老快照与第三方数据源缺色时天然安全。
     */
    internal fun sanitizeColorField(value: String?): String {
        val raw = value?.trim().orEmpty()
        if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) return ""
        val hex = if (raw.startsWith("#")) raw.substring(1) else raw
        if (hex.length != 6) return ""
        return try {
            Integer.parseInt(hex, 16)
            "#${hex.uppercase()}"
        } catch (_: NumberFormatException) {
            ""
        }
    }

    fun readActiveProfileRawJson(context: Context): String? =
        TodayWidgetSnapshots.readActiveProfileRawJson(context)

    fun readActiveProfileJson(context: Context): JSONObject? =
        TodayWidgetSnapshots.readActiveProfileJson(context)

    fun readProfileJsonById(context: Context, profileId: String): JSONObject? =
        TodayWidgetSnapshots.readProfileJsonById(context, profileId)

    internal fun widgetProfile(context: Context, raw: String): JSONObject =
        TodayWidgetSnapshots.widgetProfile(context, raw)

    internal fun parseSourceCourses(json: JSONArray?): List<WidgetSourceCourse> =
        TodayWidgetSnapshots.parseSourceCourses(json)

}
