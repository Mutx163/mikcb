package com.mutx163.qingyu

import android.appwidget.AppWidgetManager
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.mutx163.qingyu.TodayWidgetSupport.HERO_ACCENT_GUTTER_DP

internal object TodayWidgetAppearance {
    /** 统计方卡核心四行（chip+进度行+节数+环比）的内容估高，含行间距。 */
    private const val STATS_CONTENT_CORE_DP = 71
    /** 统计方卡五行（核心四行 + 必修·选修）的内容估高，含行间距。 */
    private const val STATS_CONTENT_CORE_PLUS_NATURE_DP = 95
    /** 默认字体缩放下系统会给 dp 内容额外长出来的高度；大字体超支从这里预留。 */
    private const val STATS_FONT_SCALE_EXTRA_DP = 12

    /**
     * 尺寸画像：优先用启动器回报的格位尺寸；尚未回报时（首次添加、开机恢复的第一帧）
     * 回落到各自 appwidget-provider 声明的 minWidth/minHeight（单位同为 dp），
     * 而不是统一按 110dp 兜底——那会把 4×1 横条当成方卡、把 4×4 列表当成矮卡，
     * 而 isShort / isWide 字号档与自适应内边距都由这两个值决定，首帧就会选错档。
     */
    fun sizeProfile(
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
    ): TodayWidgetSizeProfile {
        // 设置页预览：目标尺寸由预览会话显式给定。预览没有真实 widget id，
        // 去问系统只会拿到一张空 options，进而把每种卡片都判成同一档。
        WidgetPreviewSession.sizeOverride?.let { (widthDp, heightDp) ->
            return TodayWidgetSizeProfile(widthDp = widthDp, heightDp = heightDp)
        }
        val options: Bundle = appWidgetManager.getAppWidgetOptions(appWidgetId)
        var width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        var height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        if (width <= 0 || height <= 0) {
            val info = appWidgetManager.getAppWidgetInfo(appWidgetId)
            if (width <= 0) {
                width = info?.minWidth?.takeIf { it > 0 } ?: 110
            }
            if (height <= 0) {
                height = info?.minHeight?.takeIf { it > 0 } ?: 110
            }
        }
        return TodayWidgetSizeProfile(widthDp = width, heightDp = height)
    }

    /**
     * 只调根视图的垂直内边距（随尺寸画像与「高度微调」变化）。
     * 水平内边距一律由各自 layout 中卡片的静态 padding 提供，此处恒为 0，
     * 避免与卡片静态 padding 叠加。
     */
    fun applyAdaptiveVerticalPadding(
        views: RemoteViews,
        rootId: Int,
        profile: TodayWidgetSizeProfile,
        baseVerticalDp: Int,
        heightAdjustmentDp: Int,
        targetAspect: Float = 1f,
        maxAdaptiveInsetDp: Int = 18,
    ) {
        // 预览里铺满格位：跳过这次内边距，卡片背景就等于格位本身（方卡变正方形）。
        // 桌面路径不受影响——WidgetPreviewSession 只在预览会话期间非空。
        if (WidgetPreviewSession.fillCell) {
            return
        }
        val vertical = adaptiveVerticalPaddingValue(
            profile,
            baseVerticalDp,
            heightAdjustmentDp,
            targetAspect,
            maxAdaptiveInsetDp,
        )
        views.setViewPadding(rootId, 0, vertical, 0, vertical)
    }

    /**
     * [applyAdaptiveVerticalPadding] 的纯计算部分：只算根视图该用的垂直内边距，
     * 不触碰 RemoteViews。供需要在「下发前」先拿边距值做内容适配预算的卡片
     * （如统计方卡按可用高度裁明细行）复用，公式必须与原实现逐位一致。
     */
    fun adaptiveVerticalPaddingValue(
        profile: TodayWidgetSizeProfile,
        baseVerticalDp: Int,
        heightAdjustmentDp: Int,
        targetAspect: Float = 1f,
        maxAdaptiveInsetDp: Int = 18,
    ): Int {
        var vertical = baseVerticalDp

        val targetHeight = profile.widthDp / targetAspect
        if (profile.heightDp > targetHeight) {
            vertical += ((profile.heightDp - targetHeight) / 4f)
                .toInt()
                .coerceIn(0, maxAdaptiveInsetDp)
        } else if (profile.isShort) {
            vertical = (baseVerticalDp - 6).coerceAtLeast(0)
        }
        vertical = (vertical - heightAdjustmentDp).coerceIn(0, baseVerticalDp + maxAdaptiveInsetDp + 24)
        return vertical
    }

    /**
     * 统计方卡（2×2）的「必修·选修」明细行显示判据，返回 0 或 1。
     *
     * 学期进度百分比已并入进度条同一行，不再按整行参与高度预算。剩下的
     * 预算口径是：可用高度 = 格位高 − 双层内边距（根视图自适应边距按
     * [adaptiveVerticalPaddingValue] 现算，与 Provider 实际下发一致；它会随
     * 「格位比方格高多少」增长、并被「高度微调」平移）− 系统字体缩放放大倍数
     * [STATS_FONT_SCALE_EXTRA_DP]（dp 估高对大字体会偏乐观，宁可先收明细行）。
     * 核心四行（chip / 进度行 / 节数 / 环比）按 [STATS_CONTENT_CORE_DP] 估，
     * 加「必修·选修」一行按 [STATS_CONTENT_CORE_PLUS_NATURE_DP] 估；装不下就收起，
     * 也不让最后一行被垂直居中布局裁出卡外。极端字体缩放（>150%）不冒裁切风险，
     * 直接按 150% 兜底。[heightAdjustmentDp] 是用户设置的「高度微调」，同样参与预算。
     */
    fun statsCompactDetailRowCount(
        profile: TodayWidgetSizeProfile,
        heightAdjustmentDp: Int,
    ): Int {
        val baseVerticalDp = 14
        val cardPaddingDp = 14
        val adaptive = adaptiveVerticalPaddingValue(
            profile,
            baseVerticalDp,
            heightAdjustmentDp,
            targetAspect = 1f,
        )
        val available = profile.heightDp -
            2 * (adaptive + cardPaddingDp) -
            STATS_FONT_SCALE_EXTRA_DP
        return if (available >= STATS_CONTENT_CORE_PLUS_NATURE_DP) 1 else 0
    }

    fun setTextSizeSp(views: RemoteViews, viewId: Int, sizeSp: Float) {
        views.setTextViewTextSize(viewId, TypedValue.COMPLEX_UNIT_SP, sizeSp)
    }

    /**
     * 把「主课名那一行」的色条占位补到同列其它文字上。
     *
     * 色条只存在于主课名行：条亮着时课名被顶开 [HERO_ACCENT_GUTTER_DP]，
     * 而同列的时间/教室行没有这份缩进，读起来就是「时间起止字比课名左出
     * 9dp」（顶部状态胶囊里的文字也在同一条参考线上）。这里按色条是否真的
     * 亮着决定补不补：档位关闭 / 这节课没有颜色时色条被隐藏，课名回到卡片
     * 默认边距，补了反而会错开。
     *
     * `setViewPadding` 收的是**像素**（不是 dp，与 [applyAdaptiveVerticalPadding]
     * 那里直接喂 dp 的口径不同），所以这里用 [dpToPx] 换算。
     */
    internal fun applyHeroTextGutter(
        views: RemoteViews,
        viewId: Int,
        accentBarVisible: Boolean,
        context: Context,
        gutterDp: Int = HERO_ACCENT_GUTTER_DP,
    ) {
        val gutterPx = if (accentBarVisible) dpToPx(context, gutterDp) else 0
        views.setViewPadding(viewId, gutterPx, 0, 0, 0)
    }

    /** dp → px：下发里那些收像素的接口（如 `setViewPadding`）别直接喂 dp。 */
    internal fun dpToPx(context: Context, dp: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            context.resources.displayMetrics,
        ).toInt()

    fun miniListVisibleRows(profile: TodayWidgetSizeProfile): Int {
        return when {
            profile.heightDp >= 190 -> 3
            profile.heightDp >= 150 -> 2
            else -> 1
        }
    }

    /**
     * 迷你列表卡要不要把这门课列进"今天还剩几节"。
     *
     * 原先是 `c.endTime > nowTime`，而 `nowTime` 来自
     * `SimpleDateFormat("HH:mm", Locale.getDefault())`（TodayMiniListWidgetProvider.kt:99-106），
     * 两个问题：
     * 1) 默认 Locale 用阿拉伯-印度数字时（ar 等），格式化出来的是 `١٠:٣٠`
     *    而快照里的 endTime 是 ASCII `10:30`，字典序比较整体失真 ——
     *    全天课程都被判成"已结束"，卡上只剩主角课，而"还有 N 门"仍按真实数显示；
     * 2) 教务适配器下发的钟点可能没补零（`8:00`，见
     *    `test/services/statistics_metric_scope_test.dart:99`），
     *    `'8' > '1'` 让已结束的课继续占位。
     * 改成按"当日分钟数"比较（与 Dart 侧 ClockTime 同一口径），
     * 解析不了的 endTime 一律保留该行 —— 宁可多列一行，也不把用户的课吞掉。
     */
    fun miniListShouldListCourse(endTime: String?, nowMinutes: Int): Boolean {
        val endMinutes = LiveClock.minutesOfDay(endTime) ?: return true
        return endMinutes > nowMinutes
    }

    /**
     * 迷你列表卡的「显示哪几行」与「还剩 N 门」必须同源。
     *
     * 旧实现里 rows 来自按 [miniListShouldListCourse] 过滤后的列表，而剩余数用的是
     * snapshot.visibleTodayCourses.size - rows.size（TodayMiniListWidgetProvider.kt:132）
     * —— 那份是**没过滤**的全天课表（widgetHideCompletedCourses 默认 false，:329）。
     * 于是当天 5 节里 3 节已经上完、maxRows=2 时，卡片显示「+3 门」而实际一门都不剩，
     * 点进去什么也没有。:856-863 那段注释当年正是把这种数字不一致当成旧 bug 的证据，
     * 却只修了行的过滤、没修计数。
     */
    fun miniListLayout(
        courses: List<TodayWidgetCourseInfo>,
        highlighted: TodayWidgetCourseInfo?,
        nowMinutes: Int,
        maxRows: Int,
    ): Pair<List<TodayWidgetCourseInfo>, Int> {
        val ordered = mutableListOf<TodayWidgetCourseInfo>()
        if (highlighted != null) ordered.add(highlighted)
        for (course in courses) {
            if (course.id == highlighted?.id) continue
            if (miniListShouldListCourse(course.endTime, nowMinutes)) {
                ordered.add(course)
            }
        }
        val rows = ordered.take(maxRows)
        return rows to (ordered.size - rows.size).coerceAtLeast(0)
    }

    fun mediumVisibleRows(profile: TodayWidgetSizeProfile): Int {
        return when {
            profile.heightDp >= 250 -> 3
            profile.heightDp >= 210 -> 2
            else -> 1
        }
    }

    fun largeVisibleRows(profile: TodayWidgetSizeProfile): Int {
        return when {
            profile.heightDp >= 360 -> 5
            profile.heightDp >= 300 -> 4
            else -> 3
        }
    }

    fun backgroundRes(style: String, cornerRadius: Int): Int {
        val radius = normalizedCornerRadius(cornerRadius)
        return when (style) {
            "glass" -> glassBackgroundRes(radius)
            "gradient" -> gradientBackgroundRes(radius)
            else -> solidBackgroundRes(radius)
        }
    }

    /**
     * 小组件渲染用的「系统当下深浅档」，**不能**读 `context.resources.configuration`。
     *
     * 进程自己的配置要等 `ACTION_CONFIGURATION_CHANGED` 真正派发给本进程才会更新；
     * MIUI/HyperOS 在后台保活下可能长期不派发，于是系统已换档、进程档还停在旧档。
     * 卡片底色由桌面按系统当下档解析（drawable-night），字色若按进程旧档现算，
     * 就会出现「深底深字 / 浅底浅字」，直到打开 App 让进程配置追上才恢复。
     * `UiModeManager.getNightMode` 反映系统设置里**当下**的档，不走进程本地配置缓存。
     * 定时切换（AUTO/CUSTOM）时系统档随时间变化，这里退回进程配置做兜底——
     * 手动切深浅（用户主诉场景）恒为 YES/NO，直读即可，不受进程配置过期影响。
     *
     * 2026-10-14 补 CUSTOM 档：Android 11+ 的「定时/自定义时段」报
     * [UiModeManager.MODE_NIGHT_CUSTOM]，原先只对 AUTO 回落，CUSTOM 落进
     * `else -> configured`，`isDarkMode` 恒 false → 夜间字色取浅色档、
     * 底色仍由桌面按夜间资源取深色，深底深字。
     */
    fun isDarkMode(context: Context): Boolean = WidgetPreviewSession.nightModeOverride
        ?: (currentSystemNightMode(context) == UiModeManager.MODE_NIGHT_YES)

    private fun currentSystemNightMode(context: Context): Int {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val configured = uiModeManager?.nightMode
            ?: UiModeManager.MODE_NIGHT_AUTO
        return when (configured) {
            // 跟时间走的档：日落日出（AUTO）与自定义时段（CUSTOM，Android 11+）。
            // 系统档本身不告诉用户"此刻亮不亮"，回落到进程配置的当下档。
            UiModeManager.MODE_NIGHT_AUTO,
            UiModeManager.MODE_NIGHT_CUSTOM,
            -> if (isNightNow(context)) {
                UiModeManager.MODE_NIGHT_YES
            } else {
                UiModeManager.MODE_NIGHT_NO
            }
            else -> configured
        }
    }

    private fun isNightNow(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiMode == Configuration.UI_MODE_NIGHT_YES
    }

    fun primaryTextColor(style: String, context: Context? = null): Int {
        if (style == "gradient") return Color.WHITE
        if (context != null && isDarkMode(context)) return Color.parseColor("#E2E8F0")
        return Color.parseColor("#0F172A")
    }

    fun secondaryTextColor(style: String, context: Context? = null): Int {
        if (style == "gradient") return Color.parseColor("#DDE7FF")
        if (context != null && isDarkMode(context)) return Color.parseColor("#94A3B8")
        return Color.parseColor("#64748B")
    }

    /**
     * 状态芯片文字色：按芯片底色联动，与 [statusBackgroundRes] 共用 [isStrongChipState]
     * 这一份状态事实来源。
     *
     * - gradient 风格（日夜同底）：夜间无独立资源、回落 [R.drawable.widget_today_bg_gradient_r16]
     *   亮色青→蓝渐变，白色半透明芯片（#55FFFFFF / #40FFFFFF）日夜一致，
     *   故文字统一深色 #0F172A，对比度 strong 6.2:1、dim 5.3:1（WCAG AA ≥4.5 达标）；
     * - 深色模式（非 gradient）：夜间芯片 #FF2C4A73 / #FF324561，统一近白 #E2E8F0，
     *   对比度 ≥7:1；
     * - 浅色模式（非 gradient）：strong 芯片浅蓝底 #E0EAFF 用品牌蓝 #1D4ED8（5.5:1），
     *   dim 芯片浅灰底 #EEF2F7 用深灰 #334155（9.2:1）。
     *
     * 此前各 Provider 直接复用 secondaryTextColor——浅色模式下「浅底+灰字」
     * 对比度不足，深色模式下「深蓝底+灰字」几乎不可读。
     * [state] 决定浅色模式 strong/dim 芯片的文字分档，与背景资源保持一致。
     */
    fun statusChipTextColor(state: String, style: String, context: Context? = null): Int {
        return chipTextColor(isStrongChipState(state), style, context)
    }

    /**
     * 芯片文字色的唯一事实来源：[statusChipTextColor] 按状态分档，[inkFallback] 按角色分档，
     * 两处都走这里，避免「背景用 strong 档、文字按 dim 档」这种分档漂移。
     */
    fun chipTextColor(strong: Boolean, style: String, context: Context? = null): Int {
        return when {
            style == "gradient" -> Color.parseColor("#0F172A")
            context != null && isDarkMode(context) -> Color.parseColor("#E2E8F0")
            !strong -> Color.parseColor("#334155")
            else -> Color.parseColor("#1D4ED8")
        }
    }

    /**
     * [WidgetInk] 在「不能走主题属性」那条路上的回落值（渐变风格 / Android 12 以下）。
     *
     * 必须与 `values/colors.xml` 与 `values-night/colors.xml` 里的四个 `widget_ink_*` 同值：
     * 那四个是宿主解析属性时用的，这里是 App 渲染时算的，两条路在不同机型/API 上生效。
     * 只改一边就会出现「同一个角色在两台设备上不是一个颜色」。
     */
    fun inkFallback(role: WidgetInk, style: String, context: Context? = null): Int {
        return when (role) {
            WidgetInk.PRIMARY -> primaryTextColor(style, context)
            WidgetInk.SECONDARY -> secondaryTextColor(style, context)
            WidgetInk.CHIP_STRONG -> chipTextColor(strong = true, style, context)
            WidgetInk.CHIP_DIM -> chipTextColor(strong = false, style, context)
        }
    }

    /**
     * strong 芯片状态集合：[statusBackgroundRes] 的 strong 分支与
     * [statusChipTextColor] 的文字分档共用此判断，保证背景/文字联动只有一份事实来源。
     */
    fun isStrongChipState(state: String): Boolean {
        return state == "ongoing" || state == "upcoming" || state == "holiday"
    }

    /**
     * 课程色贯穿的两件产物：色条颜色与文字颜色。
     *
     * 档位关闭（[WidgetCourseAccentMode.OFF]）时两者都返回 null，provider 直接
     * 沿用原有中性色 → 与加色之前的观感逐像素一致；[WidgetCourseAccentMode.BAR]
     * 只给色条、字回落中性色。
     */
    internal fun accentBar(
        snapshot: TodayWidgetSnapshotInfo?,
        course: TodayWidgetCourseInfo?,
        style: String,
        context: Context,
    ): Int? {
        if (snapshot == null) return null
        if (!snapshot.courseAccentMode.showsBar) return null
        val hex = course?.colorHex ?: return null
        if (hex.isBlank()) return null
        return CourseWidgetAccent.accentBarArgb(
            colorHex = hex,
            backgroundStyle = style,
            darkMode = isDarkMode(context),
        )
    }

    internal fun accentText(
        snapshot: TodayWidgetSnapshotInfo?,
        course: TodayWidgetCourseInfo?,
        style: String,
        context: Context,
    ): Int? {
        if (snapshot == null) return null
        if (!snapshot.courseAccentMode.showsText) return null
        val hex = course?.colorHex ?: return null
        if (hex.isBlank()) return null
        return CourseWidgetAccent.accentTextArgb(
            colorHex = hex,
            backgroundStyle = style,
            darkMode = isDarkMode(context),
        )
    }

    /**
     * 上色或隐藏课程色条：无课程色 / 档位关闭时隐藏，避免残留一根灰条。
     *
     * [barId] 指向的必须是 TextView（六个今日卡型的色条视图都是 TextView，里面是
     * 3dp 宽居中裁出的整块字符「███」）。颜色同时下发**文字色**与**背景色**两条
     * 通道：
     * - 文字色：与课程名同一条通道，实测在 MIUI/HyperOS 上每次重渲染都会刷新；
     * - 背景色：多数 ROM 上的常规做法，但在 MIUI/HyperOS 上实测**日常的原地重渲染里
     *   不生效**——色条会一直停在上一次渲染的颜色上（用户看到的「字是绿的、色条是红的」
     *   就是这么来的：课程名的字色刷新了，色条没跟着刷新；只有视图重新 inflate 时，
     *   色条才会再拿到一次当时的新颜色）。
     *
     * 两条通道发的是同一个颜色，谁生效都不冲突：文字色生效就是实心字符竖条，背景色
     * 生效就是同色实心块。写成 LinearLayout + 只发背景色会在部分 ROM 上退化成
     * 「永远不刷新的旧颜色」。
     *
     * 布局里色条字符的 `android:textColor` 是 transparent：万一某个 ROM 只认背景色
     * 通道，条就退化成一块纯色（而不是黑字压在色块上）；两个通道都失效时条不可见，
     * 不会留下错色。
     */
    internal fun applyAccentBar(
        views: RemoteViews,
        barId: Int,
        color: Int?,
    ) {
        if (color == null) {
            views.setViewVisibility(barId, View.GONE)
            return
        }
        views.setViewVisibility(barId, View.VISIBLE)
        views.setTextColor(barId, color)
        views.setInt(barId, "setBackgroundColor", color)
    }

    fun statusBackgroundRes(state: String, style: String): Int {
        val strong = isStrongChipState(state)
        return when {
            strong && style == "gradient" -> R.drawable.widget_status_chip_light
            strong -> R.drawable.widget_status_chip_strong
            style == "gradient" -> R.drawable.widget_status_chip_dim_light
            else -> R.drawable.widget_status_chip_dim
        }
    }

    private fun normalizedCornerRadius(cornerRadius: Int): Int {
        return (cornerRadius.coerceIn(0, 36) / 2) * 2
    }

    private fun glassBackgroundRes(radius: Int): Int {
        return when (radius) {
            0 -> R.drawable.widget_today_bg_glass_r00
            2 -> R.drawable.widget_today_bg_glass_r02
            4 -> R.drawable.widget_today_bg_glass_r04
            6 -> R.drawable.widget_today_bg_glass_r06
            8 -> R.drawable.widget_today_bg_glass_r08
            10 -> R.drawable.widget_today_bg_glass_r10
            12 -> R.drawable.widget_today_bg_glass_r12
            14 -> R.drawable.widget_today_bg_glass_r14
            16 -> R.drawable.widget_today_bg_glass_r16
            18 -> R.drawable.widget_today_bg_glass_r18
            20 -> R.drawable.widget_today_bg_glass_r20
            22 -> R.drawable.widget_today_bg_glass_r22
            24 -> R.drawable.widget_today_bg_glass_r24
            26 -> R.drawable.widget_today_bg_glass_r26
            28 -> R.drawable.widget_today_bg_glass_r28
            30 -> R.drawable.widget_today_bg_glass_r30
            32 -> R.drawable.widget_today_bg_glass_r32
            34 -> R.drawable.widget_today_bg_glass_r34
            else -> R.drawable.widget_today_bg_glass_r36
        }
    }

    private fun solidBackgroundRes(radius: Int): Int {
        return when (radius) {
            0 -> R.drawable.widget_today_bg_solid_r00
            2 -> R.drawable.widget_today_bg_solid_r02
            4 -> R.drawable.widget_today_bg_solid_r04
            6 -> R.drawable.widget_today_bg_solid_r06
            8 -> R.drawable.widget_today_bg_solid_r08
            10 -> R.drawable.widget_today_bg_solid_r10
            12 -> R.drawable.widget_today_bg_solid_r12
            14 -> R.drawable.widget_today_bg_solid_r14
            16 -> R.drawable.widget_today_bg_solid_r16
            18 -> R.drawable.widget_today_bg_solid_r18
            20 -> R.drawable.widget_today_bg_solid_r20
            22 -> R.drawable.widget_today_bg_solid_r22
            24 -> R.drawable.widget_today_bg_solid_r24
            26 -> R.drawable.widget_today_bg_solid_r26
            28 -> R.drawable.widget_today_bg_solid_r28
            30 -> R.drawable.widget_today_bg_solid_r30
            32 -> R.drawable.widget_today_bg_solid_r32
            34 -> R.drawable.widget_today_bg_solid_r34
            else -> R.drawable.widget_today_bg_solid_r36
        }
    }

    private fun gradientBackgroundRes(radius: Int): Int {
        return when (radius) {
            0 -> R.drawable.widget_today_bg_gradient_r00
            2 -> R.drawable.widget_today_bg_gradient_r02
            4 -> R.drawable.widget_today_bg_gradient_r04
            6 -> R.drawable.widget_today_bg_gradient_r06
            8 -> R.drawable.widget_today_bg_gradient_r08
            10 -> R.drawable.widget_today_bg_gradient_r10
            12 -> R.drawable.widget_today_bg_gradient_r12
            14 -> R.drawable.widget_today_bg_gradient_r14
            16 -> R.drawable.widget_today_bg_gradient_r16
            18 -> R.drawable.widget_today_bg_gradient_r18
            20 -> R.drawable.widget_today_bg_gradient_r20
            22 -> R.drawable.widget_today_bg_gradient_r22
            24 -> R.drawable.widget_today_bg_gradient_r24
            26 -> R.drawable.widget_today_bg_gradient_r26
            28 -> R.drawable.widget_today_bg_gradient_r28
            30 -> R.drawable.widget_today_bg_gradient_r30
            32 -> R.drawable.widget_today_bg_gradient_r32
            34 -> R.drawable.widget_today_bg_gradient_r34
            else -> R.drawable.widget_today_bg_gradient_r36
        }
    }
}
