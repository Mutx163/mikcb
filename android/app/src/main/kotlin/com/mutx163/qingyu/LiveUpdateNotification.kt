package com.mutx163.qingyu

import com.mutx163.qingyu.app.LiveUpdateStageLogic
import com.mutx163.qingyu.app.liveNotificationCourseName
import com.mutx163.qingyu.app.liveNotificationSubText
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.text.TextPaint
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.ceil
import com.mutx163.qingyu.LiveUpdateService.Companion.ACTION_ENABLE_SILENT_MODE
import com.mutx163.qingyu.LiveUpdateService.Companion.ACTION_ENABLE_DO_NOT_DISTURB
import com.mutx163.qingyu.LiveUpdateService.Companion.ACTION_ENABLE_PRIORITY_ONLY
import com.mutx163.qingyu.LiveUpdateService.Companion.ACTION_CANCEL_SILENT_MODE
import com.mutx163.qingyu.LiveUpdateService.Companion.ACTION_CANCEL_DO_NOT_DISTURB
import com.mutx163.qingyu.LiveUpdateService.Companion.ACTION_DISMISS_STATUS_BAR_STAGE

internal class LiveUpdateNotification(
    context: Context,
    private val state: LiveUpdateState,
) : ContextWrapper(context) {
    private companion object {
        private const val TAG = "LiveUpdateService"
        private const val OLD_CHANNEL_ID = "live_update_channel"
        private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
        private const val XIAOMI_FOCUS_CAPABILITY_TTL_MILLIS = 60_000L
        private val miuiSequenceCounter = AtomicLong(System.currentTimeMillis() / 1000)
    }

    private var cachedIslandBitmapKey: String? = null
    private var cachedIslandBitmap: Bitmap? = null
    private var cachedExpandedIconKey: String? = null
    private var cachedExpandedIconBitmap: Bitmap? = null

    fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }

        val manager = getSystemService(NotificationManager::class.java) ?: return
        // 清理老版本低优先级渠道，避免系统通知设置页残留两套重名渠道
        try {
            manager.deleteNotificationChannel(OLD_CHANNEL_ID)
        } catch (e: Exception) {
            Log.w(TAG, "delete old live update channel failed", e)
        }

        val channel = NotificationChannel(
            LiveUpdateService.CHANNEL_ID,
            getString(R.string.notification_channel_live_update_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.notification_channel_live_update_desc)
            setShowBadge(true)
            setBypassDnd(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun buildBootstrapNotification(title: String): Notification {
        val builder = Notification.Builder(this, LiveUpdateService.CHANNEL_ID)

        return builder
            .setContentTitle(title)
            .setContentText(getString(R.string.notification_preparing_reminder))
            .setSmallIcon(R.drawable.ic_course)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
    }

    private fun buildBeforeClassQuickActions(): List<Notification.Action> {
        val buttons = currentQuickActionButtons()
        val actions = mutableListOf<Notification.Action>()
        if (buttons.silentEnable) {
            actions += buildQuickActionNotificationAction(
                ACTION_ENABLE_SILENT_MODE,
                getString(R.string.action_enable_silent),
            )
        }
        if (buttons.silentCancel) {
            actions += buildQuickActionNotificationAction(
                ACTION_CANCEL_SILENT_MODE,
                getString(R.string.action_cancel_silent),
            )
        }
        // 「仅允许优先通知」档复用同一组开关位，但点的不是完全勿扰：
        // intent 与文案都要跟着配置走，否则用户选了优先档却被静默改成完全勿扰。
        val priorityOnly =
            state.beforeClassQuickAction == BeforeClassQuickActionRestore.ACTION_PRIORITY_ONLY
        if (buttons.dndEnable) {
            actions += buildQuickActionNotificationAction(
                if (priorityOnly) ACTION_ENABLE_PRIORITY_ONLY else ACTION_ENABLE_DO_NOT_DISTURB,
                getString(
                    if (priorityOnly) R.string.action_enable_priority_only
                    else R.string.action_enable_dnd,
                ),
            )
        }
        if (buttons.dndCancel) {
            actions += buildQuickActionNotificationAction(
                ACTION_CANCEL_DO_NOT_DISTURB,
                getString(
                    if (priorityOnly) R.string.action_cancel_priority_only
                    else R.string.action_cancel_dnd,
                ),
            )
        }
        return actions
    }

    private fun buildQuickActionNotificationAction(
        intentAction: String,
        label: String,
    ): Notification.Action {
        val pendingIntent = PendingIntent.getService(
            this,
            intentAction.hashCode(),
            Intent(this, LiveUpdateService::class.java).apply {
                this.action = intentAction
                putExtra("endAtMillis", state.endAtMillis)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(
            Icon.createWithResource(this, R.drawable.ic_notification),
            label,
            pendingIntent,
        ).build()
    }

    fun currentQuickActionButtons(): BeforeClassQuickActionButtons {
        if (state.beforeClassQuickAction == BeforeClassQuickActionRestore.ACTION_NONE) {
            return BeforeClassQuickActionButtons()
        }
        return beforeClassQuickActionButtons(
            action = state.beforeClassQuickAction,
            silentCurrentlyActive =
                BeforeClassQuickActionRestore.isSilentModeActive(applicationContext),
            dndCurrentlyActive =
                BeforeClassQuickActionRestore.isDoNotDisturbModeActive(applicationContext),
        )
    }

    private fun buildDismissStatusBarAction(): Notification.Action {
        val pendingIntent = PendingIntent.getService(
            this,
            ACTION_DISMISS_STATUS_BAR_STAGE.hashCode(),
            Intent(this, LiveUpdateService::class.java).apply {
                action = ACTION_DISMISS_STATUS_BAR_STAGE
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            getString(R.string.action_close),
            pendingIntent,
        ).build()
    }

    /**
     * 「这条通知实际会不会上岛」的**权威判定**（与诊断页 `isActuallyPromotable` 同源）。
     *
     * 小米 HyperOS 的焦点通知由 `miui.focus.param` 决定能否上岛，**不看 SDK**；
     * 上一版只查 `canPostPromotedNotificationsCompat`（SDK>=36+授权），于是小米设备上
     * 策略判「非 promoted」而通知实际已上岛 ⇒ 启用走字 ⇒ **岛内逐秒文本被冻结**。
     *
     * 构建通知时拿不到通知本体（`hasPromotableCharacteristics` 需要 Notification 对象），
     * 所以这里取**保守上界**：只要「可能上岛」就按上岛处理。误判为「会走岛」的代价是
     * 少省电；误判为「不走岛」的代价是岛观感冻结 —— 后者是红线，不能赌。
     */
    /** 同一次求值里得到的「阶段 + 是否要求上岛 + 是否真会上岛」，供 ticker 与通知构建共用。 */
    data class StageChrome(
        val now: Long,
        val stage: String?,
        val shouldPromote: Boolean,
        val promotedFormActive: Boolean,
    )

    /**
     * 每轮循环**只调一次**：把 `stage` / `shouldPromote` / `promotedFormActive` 收成单份结果，
     * ticker 的 tick 间隔与 `buildNotification` 消费同一份 —— 避免「两处各判、状态翻转的窄窗口
     * 里岛形态 + 60 秒心跳同时成立」（上岛设备被降频 = 冻岛，红线）。
     */
    fun resolveStageChrome(now: Long): StageChrome {
        val stage = state.resolveStage(now)
        val shouldPromote = LiveUpdateStageLogic.shouldPromote(stage, state.promoteDuringClass)
        return StageChrome(
            now = now,
            stage = stage,
            shouldPromote = shouldPromote,
            promotedFormActive = computedPromotedFormActive(stage, shouldPromote),
        )
    }

    private fun computedPromotedFormActive(stage: String?, shouldPromote: Boolean): Boolean =
        PromotedFormPolicy.isPromotedFormActive(
            stage = stage,
            shouldPromote = shouldPromote,
            isXiaomiFocusCapable = isXiaomiFocusCapable(),
            sdkInt = Build.VERSION.SDK_INT,
            notificationsAllowed = LiveUpdateLifecycle.areNotificationsEnabledCompat(this),
            channelEnabled = LiveUpdateLifecycle.isLiveUpdateChannelEnabledCompat(this),
            canPostPromoted = LiveUpdateLifecycle.canPostPromotedNotificationsCompat(this),
        )

    private fun isXiaomiFamilyDevice(): Boolean {
        val brand = Build.BRAND.lowercase()
        val manufacturer = Build.MANUFACTURER.lowercase()
        return manufacturer.contains("xiaomi") ||
            brand.contains("xiaomi") ||
            brand.contains("redmi") ||
            brand.contains("poco")
    }

    private var xiaomiFocusCapableCache: Boolean? = null
    private var xiaomiFocusCapableCheckedAt = 0L

    /**
     * 小米系且 ROM 真支持焦点通知（R19）。只判品牌会把 MIUI 12–14 / 精简 ROM / 关了焦点通知
     * 的机器也算成「会上岛」⇒ 逐秒 notify 只换来一条普通通知。`miui.focus.param` 照发，
     * 只有「是否按上岛节奏逐秒刷新」与自检结论看这里。
     */
    private fun isXiaomiFocusCapable(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        val cached = xiaomiFocusCapableCache
        if (cached != null && now - xiaomiFocusCapableCheckedAt < XIAOMI_FOCUS_CAPABILITY_TTL_MILLIS) {
            return cached
        }
        return LiveUpdateLifecycle.isXiaomiFocusCapableCompat(this).also {
            xiaomiFocusCapableCache = it
            xiaomiFocusCapableCheckedAt = now
        }
    }

    /**
     * 设备是否具备承载「左侧自定义图标位」的系统能力。
     *
     * 两条承载路径：
     * 1. 小米系：超级岛左侧槽位由 miui.focus.param 与 smallIcon 共同驱动；
     * 2. 原生 Live Updates（Android 16 / SDK 36，OPPO ColorOS 15+ 等）：
     *    胶囊左侧同样取通知 smallIcon，只要系统放行 promoted 即可展示自定义位图。
     *
     * 注意：这里只判断「系统是否可能承载」，最终能否上岛仍由
     * canPostPromotedNotifications() / hasPromotableCharacteristics() 等运行时条件决定。
     */
    private fun supportsIslandLabelImage(): Boolean {
        if (isXiaomiFamilyDevice()) {
            return true
        }
        return Build.VERSION.SDK_INT >= 36 && LiveUpdateLifecycle.canPostPromotedNotificationsCompat(this)
    }

    /**
     * 原生 Live Updates（非小米）的岛左侧槽位比小米窄，位图过宽会被系统裁切。
     * 这里给出按承载方区分的位图宽度上限。
     */
    private fun islandLabelMaxWidthDp(includeAppIcon: Boolean): Float {
        if (isXiaomiFamilyDevice()) {
            return if (includeAppIcon) 132f else 112f
        }
        // 原生岛槽位紧凑，收敛到约 72dp，避免课程名被硬裁。
        return if (includeAppIcon) 96f else 72f
    }

    private fun dp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    private fun resolveIslandLabelBitmap(text: String): Bitmap? {
        if (!state.enableMiuiIslandLabelImage || !supportsIslandLabelImage() || text.isBlank()) {
            return null
        }

        val cacheKey = listOf(
            text,
            state.miuiIslandLabelStyle,
            state.miuiIslandLabelFontColor,
            state.miuiIslandLabelFontWeight,
            state.miuiIslandLabelRenderQuality,
            state.miuiIslandLabelFontSize.toString(),
            state.miuiIslandLabelOffsetX.toString(),
            state.miuiIslandLabelOffsetY.toString(),
            state.miuiIslandLabelLogoPath.orEmpty(),
            state.miuiIslandLabelLogoCornerRadius.toString(),
        ).joinToString("|")
        if (cacheKey == cachedIslandBitmapKey && cachedIslandBitmap != null) {
            return cachedIslandBitmap
        }

        val bitmap = buildIslandLabelBitmap(
            text = text,
            includeAppIcon = state.miuiIslandLabelStyle == "icon_and_text",
            customIconPath = state.miuiIslandLabelLogoPath,
            customIconCornerRadiusDp = state.miuiIslandLabelLogoCornerRadius,
            fontColorHex = state.miuiIslandLabelFontColor,
            fontWeight = state.miuiIslandLabelFontWeight,
            renderQuality = state.miuiIslandLabelRenderQuality,
            fontSizeSp = state.miuiIslandLabelFontSize,
            offsetXDp = state.miuiIslandLabelOffsetX,
            offsetYDp = state.miuiIslandLabelOffsetY,
        )
        cachedIslandBitmapKey = cacheKey
        cachedIslandBitmap = bitmap
        return bitmap
    }

    private fun buildIslandLabelBitmap(
        text: String,
        includeAppIcon: Boolean,
        customIconPath: String?,
        customIconCornerRadiusDp: Float,
        fontColorHex: String,
        fontWeight: String,
        renderQuality: String,
        fontSizeSp: Float,
        offsetXDp: Float,
        offsetYDp: Float,
    ): Bitmap? {
        val resolvedFontSizeSp = fontSizeSp.coerceIn(1f, 32f)
        val renderScale = when (renderQuality) {
            "high" -> 3f
            "ultra" -> 4f
            else -> 2f
        }
        val textColor = parseColorHexOrDefault(fontColorHex, 0xFFFFFFFF.toInt())
        val typeface = resolveIslandLabelTypeface(fontWeight)
        val baseTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = sp(resolvedFontSizeSp)
            this.typeface = typeface
            // 粗细档位说明：真实 Typeface 的 BOLD 样式对拉丁字形有效，
            // 但中文字形走系统回退字体（MiSans 等），样式请求常不生效，
            // 可见的加粗主要依赖 isFakeBoldText 描边实现，故 bold 档必须保留。
            isFakeBoldText = fontWeight == "bold"
            isSubpixelText = true
            isLinearText = true
        }
        val iconSizeDp = if (includeAppIcon) 24f else 0f
        val iconGapDp = if (includeAppIcon) 3f else 0f
        val horizontalPaddingDp = if (includeAppIcon) 3f else 0.75f
        val verticalPaddingDp = 0.5f
        val maxWidthDp = islandLabelMaxWidthDp(includeAppIcon)
        val maxTextWidthPx = dp(
            maxWidthDp - horizontalPaddingDp * 2f - iconSizeDp - iconGapDp
        ).coerceAtLeast(dp(28f))

        var fittedSizeSp = resolvedFontSizeSp
        while (fittedSizeSp > 1f) {
            baseTextPaint.textSize = sp(fittedSizeSp)
            if (baseTextPaint.measureText(text) <= maxTextWidthPx) {
                break
            }
            fittedSizeSp -= 1f
        }

        // 清晰度修正（在保留字重档位可见性的前提下）：
        // 1) bold 档保留 isFakeBoldText——中文字形走系统回退字体，
        //    真实 Bold 样式请求常不生效，假粗体是“粗”的唯一可靠来源；
        // 2) 去掉 setShadowLayer 文字投影——半透明阴影经系统缩小后
        //    晕成灰色光晕包住笔画，是小字观感“完全模糊”的主要来源；
        // 3) 字号取整到整数物理像素，避免轮廓被分数像素缩放软化。
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = Math.round(sp(fittedSizeSp) * renderScale).toFloat()
            this.typeface = typeface
            isFakeBoldText = fontWeight == "bold"
            isSubpixelText = true
            isLinearText = true
        }

        val displayText = if (baseTextPaint.measureText(text) <= maxTextWidthPx) {
            text
        } else {
            TextUtils.ellipsize(
                text,
                baseTextPaint,
                maxTextWidthPx,
                TextUtils.TruncateAt.END
            ).toString()
        }

        val glyphBounds = Rect()
        textPaint.getTextBounds(displayText, 0, displayText.length, glyphBounds)
        val textWidthPx = textPaint.measureText(displayText)
        val textHeightPx = glyphBounds.height().toFloat().coerceAtLeast(sp(1f) * renderScale)
        val iconSizePx = (dp(iconSizeDp) * renderScale).toInt()
        val iconGapPx = dp(iconGapDp) * renderScale
        val horizontalPaddingPx = dp(horizontalPaddingDp) * renderScale
        val verticalPaddingPx = dp(verticalPaddingDp) * renderScale
        val textOnlyMinHeightPx = dp(18f) * renderScale
        val clampedOffsetXDp = offsetXDp.coerceIn(-2f, 2f)
        val clampedOffsetYDp = offsetYDp.coerceIn(-2f, 2f)
        val horizontalOffsetPx = dp(clampedOffsetXDp) * renderScale
        val verticalOffsetPx = dp(clampedOffsetYDp) * renderScale

        val contentWidth = (
            horizontalPaddingPx * 2f +
                textWidthPx +
                if (includeAppIcon) iconSizePx + iconGapPx else 0f
            )
        val width = maxOf(
            ceil(contentWidth).toInt(),
            if (includeAppIcon) (dp(20f) * renderScale).toInt() else 1
        )
        val contentHeight = (
            verticalPaddingPx * 2f + maxOf(textHeightPx, iconSizePx.toFloat())
            )
        val height = maxOf(
            contentHeight,
            if (includeAppIcon) sp(1f) * renderScale else textOnlyMinHeightPx
        ).toInt()
        if (width <= 0 || height <= 0) {
            return null
        }

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        var textStartX = horizontalPaddingPx
        val centerY = height / 2f

        if (includeAppIcon) {
            val iconTop = ((height - iconSizePx) / 2f).toInt()
            val customBitmap = customIconPath?.let {
                decodeSquareBitmap(it, iconSizePx.coerceAtLeast(1))
            }
            if (customBitmap != null) {
                drawRoundedBitmap(
                    canvas = canvas,
                    bitmap = customBitmap,
                    left = horizontalPaddingPx,
                    top = iconTop.toFloat(),
                    sizePx = iconSizePx.toFloat(),
                    cornerRadiusPx = (dp(customIconCornerRadiusDp.coerceIn(0f, 12f)) * renderScale)
                        .coerceAtMost(iconSizePx / 2f),
                )
            } else {
                val appIcon = packageManager.getApplicationIcon(packageName)
                appIcon.setBounds(
                    horizontalPaddingPx.toInt(),
                    iconTop,
                    horizontalPaddingPx.toInt() + iconSizePx,
                    iconTop + iconSizePx
                )
                appIcon.draw(canvas)
            }
            textStartX += iconSizePx + iconGapPx
        } else {
            textStartX = (
                (width - textWidthPx) / 2f + horizontalOffsetPx
            ).coerceIn(horizontalPaddingPx, width - horizontalPaddingPx - textWidthPx)
        }
        if (includeAppIcon) {
            textStartX = (
                textStartX + horizontalOffsetPx
            ).coerceIn(horizontalPaddingPx, width - horizontalPaddingPx - textWidthPx)
        }
        val baseline = centerY - (glyphBounds.top + glyphBounds.bottom) / 2f + verticalOffsetPx
        // 绘制坐标取整到整数物理像素，消除子像素抗锯齿造成的整体发蒙。
        canvas.drawText(
            displayText,
            Math.round(textStartX).toFloat(),
            Math.round(baseline).toFloat(),
            textPaint,
        )
        return bitmap
    }

    private fun drawRoundedBitmap(
        canvas: Canvas,
        bitmap: Bitmap,
        left: Float,
        top: Float,
        sizePx: Float,
        cornerRadiusPx: Float,
    ) {
        if (cornerRadiusPx <= 0f) {
            canvas.drawBitmap(bitmap, left, top, null)
            return
        }
        val rect = RectF(left, top, left + sizePx, top + sizePx)
        val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = shader
            isFilterBitmap = true
        }
        canvas.drawRoundRect(rect, cornerRadiusPx, cornerRadiusPx, paint)
    }

    private fun parseColorHexOrDefault(colorHex: String?, fallback: Int): Int {
        val normalized = colorHex?.trim()?.removePrefix("#")?.takeIf { it.isNotBlank() } ?: return fallback
        return try {
            when (normalized.length) {
                6 -> (0xFF000000 or normalized.toLong(16)).toInt()
                8 -> normalized.toLong(16).toInt()
                else -> fallback
            }
        } catch (_: Exception) {
            fallback
        }
    }

    private fun resolveIslandLabelTypeface(fontWeight: String): Typeface {
        return when (fontWeight) {
            "regular" -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            "medium" -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            else -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }

    private fun buildMiuiFocusParam(
        title: String,
        /**
         * 超级岛标题下方的副标题槽：放阶段前缀（即将上课 / 即将下课 / 上课中）。
         *
         * 2026-11-15 用户口径：标题只放课名（原样、不截断），阶段文案挪到这里。
         * 空串 = 不显示副标题。
         */
        islandSubTitle: String,
        remainingText: String,
        timeRangeText: String,
        bodyContent: String,
        visibleLocation: String,
        stage: String?,
        classProgress: LiveUpdateState.DuringClassProgress?,
        startAtMillis: Long,
        endAtMillis: Long,
        islandName: String,
        progressBreakOffsetsMillis: LongArray,
        progressMilestoneLabels: List<String>,
        progressMilestoneTimeTexts: List<String>,
    ): String? {
        if (!isXiaomiFamilyDevice()) {
            return null
        }

        return try {
            val extraInfo = JSONObject().apply {
                if (visibleLocation.isNotBlank()) put("location", visibleLocation)
                if (state.teacher.isNotBlank()) put("teacher", state.teacher)
                if (timeRangeText.isNotBlank()) put("time", timeRangeText)
                if (state.nextName.isNotBlank()) put("nextCourse", state.nextName)
            }

            // 摘要态：岛内容
            val paramIsland = buildIslandSummary(
                stage = stage,
                classProgress = classProgress,
                islandName = islandName,
                visibleLocation = visibleLocation,
                startAtMillis = startAtMillis,
                endAtMillis = endAtMillis,
                progressBreakOffsetsMillis = progressBreakOffsetsMillis,
                progressMilestoneLabels = progressMilestoneLabels,
                progressMilestoneTimeTexts = progressMilestoneTimeTexts,
            )

            val now = System.currentTimeMillis()
            val isBeforeClassCounting = stage == "beforeClass" && startAtMillis > now
            val isBeforeEndCounting = stage == "beforeEnd" && endAtMillis > now
            val isCountingDown = isBeforeClassCounting || isBeforeEndCounting
            val targetMillis = when {
                isBeforeClassCounting -> startAtMillis
                isBeforeEndCounting -> endAtMillis
                else -> 0L
            }

            val paramV2 = JSONObject().apply {
                put("protocol", 1)
                put("business", "class_schedule")
                put("updatable", true)
                put("enableFloat", true)
                put("islandFirstFloat", true)
                put("outEffectSrc", "outer_glow")
                put("reopen", "reopen")
                put("sequence", miuiSequenceCounter.incrementAndGet())
                put("ticker", title)
                put("aodTitle", islandName.ifBlank { title })
                // 展开态：焦点通知卡片
                put(
                    "baseInfo",
                    JSONObject().apply {
                        put("type", 2)
                        put("title", title)
                        put("content", bodyContent.ifBlank { remainingText })
                        // 阶段前缀（即将上课 / 即将下课 / 上课中）落在副标题槽：标题只放课名。
                        put("subTitle", islandSubTitle)
                        put("extraTitle", "")
                        put("specialTitle", "")
                        put("subContent", "")
                        put("picFunction", "")
                        put("showDivider", true)
                        put("showContentDivider", false)
                        put("colorTitle", "#111111")
                        put("colorTitleDark", "#ffffff")
                        put("colorContent", "#333333")
                        put("colorContentDark", "#cccccc")
                    }
                )
                put(
                    "picInfo",
                    JSONObject().apply {
                        put("type", 1)
                        put("pic", "")
                    }
                )
                put(
                    "hintInfo",
                    JSONObject().apply {
                        put("type", 2)
                        if (isCountingDown) {
                            put("content", when (stage) {
                                "beforeClass" -> getString(R.string.stage_before_class)
                                "beforeEnd" -> getString(R.string.stage_before_end)
                                else -> remainingText
                            })
                            put("title", "")
                            put(
                                "timerInfo",
                                JSONObject().apply {
                                    put("timerType", -1)
                                    put("timerWhen", targetMillis)
                                    put("timerTotal", 0L)
                                    put("timerSystemCurrent", now)
                                }
                            )
                        } else {
                            put("content", "")
                            put("title", remainingText.ifBlank {
                                when (stage) {
                                    "duringClass" -> getString(R.string.stage_in_class)
                                    else -> title
                                }
                            })
                            put(
                                "timerInfo",
                                JSONObject().apply {
                                    put("timerType", 0)
                                    put("timerWhen", 0L)
                                    put("timerTotal", 0L)
                                    put("timerSystemCurrent", 0L)
                                }
                            )
                        }
                        if (visibleLocation.isNotBlank()) {
                            put("subContent", getString(R.string.notification_location_label))
                            put("subTitle", visibleLocation)
                        }
                        put("colorContent", "#666666")
                        put("colorContentDark", "#aaaaaa")
                        put("colorTitle", "#222222")
                        put("colorTitleDark", "#eeeeee")
                        put("colorSubContent", "#666666")
                        put("colorSubContentDark", "#aaaaaa")
                        put("colorSubTitle", "#222222")
                        put("colorSubTitleDark", "#eeeeee")
                        put(
                            "actionInfo",
                            JSONObject().apply {
                                put("actionTitle", getString(R.string.notification_action_view_timetable))
                                put("actionIntentType", 1)
                                // 跳转目标统一走 [NotificationLaunchTarget]：正式包 / dev / perf
                                // 解析到 Compose 壳（Flutter 入口在这些包里已禁用 / 不再是启动页）。
                                // 壳不读页面参数，冷启动落在默认课表主屏（周视图或月视图），见该类注释。
                                // flags 与旧字符串一致：NEW_TASK | CLEAR_TOP（合并成 0x14000000）。
                                put(
                                    "actionIntent",
                                    NotificationLaunchTarget.intent(this@LiveUpdateNotification).apply {
                                        addFlags(
                                            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                                        )
                                    }.toUri(Intent.URI_INTENT_SCHEME)
                                )
                            }
                        )
                    }
                )
                if (extraInfo.length() > 0) {
                    put("extraInfo", extraInfo)
                }
                put("param_island", paramIsland)
            }

            JSONObject().apply {
                put("param_v2", paramV2)
            }.toString()
        } catch (e: Exception) {
            Log.w(TAG, DiagnosticLogMessages.LOG_BUILD_MIUI_FOCUS_PARAM_FAILED, e)
            null
        }
    }

    private fun buildIslandSummary(
        stage: String?,
        classProgress: LiveUpdateState.DuringClassProgress?,
        islandName: String,
        visibleLocation: String,
        startAtMillis: Long,
        endAtMillis: Long,
        progressBreakOffsetsMillis: LongArray,
        progressMilestoneLabels: List<String>,
        progressMilestoneTimeTexts: List<String>,
    ): JSONObject {
        val totalMillis = (endAtMillis - startAtMillis).coerceAtLeast(1L)
        val now = System.currentTimeMillis()
        val elapsedMillis = (now - startAtMillis).coerceIn(0L, totalMillis)
        val progressPercent = classProgress?.progressPercent
            ?: ((elapsedMillis.toDouble() / totalMillis.toDouble()) * 100).toInt().coerceIn(0, 100)

        val islandContentText = when (stage) {
            "beforeClass" -> remainingTextForIsland(stage, startAtMillis, endAtMillis)
            "beforeEnd" -> remainingTextForIsland(stage, startAtMillis, endAtMillis)
            else -> classProgress?.compactDisplayText ?: getString(R.string.stage_in_class)
        }

        val isBeforeClassCounting = stage == "beforeClass" && startAtMillis > now
        val isBeforeEndCounting = stage == "beforeEnd" && endAtMillis > now

        val bigIslandArea = JSONObject().apply {
            put("templateNo", 2)

            // A 区：图文组件1
            val imageTextInfoLeft = JSONObject().apply {
                put("type", 1)
                put(
                    "textInfo",
                    JSONObject().apply {
                        put("title", islandName)
                        put("content", "")
                        put("showHighlightColor", false)
                        put("narrowFont", false)
                    }
                )
                // 上课中阶段显示环形进度
                if (stage == "duringClass" && classProgress != null) {
                    put(
                        "progressInfo",
                        JSONObject().apply {
                            put("progress", progressPercent)
                            put("colorReach", "#4CAF50")
                            put("colorUnReach", "#33FFFFFF")
                        }
                    )
                }
            }
            put("imageTextInfoLeft", imageTextInfoLeft)

            // B 区：
            if (isBeforeClassCounting) {
                put(
                    "sameWidthDigitInfo",
                    JSONObject().apply {
                        put("content", getString(R.string.island_digit_class_start))
                        put("showHighlightColor", false)
                        put(
                            "timerInfo",
                            JSONObject().apply {
                                put("timerType", -1)
                                put("timerWhen", startAtMillis)
                                put("timerTotal", 0L)
                                put("timerSystemCurrent", now)
                            }
                        )
                    }
                )
                put(
                    "textInfo",
                    JSONObject().apply {
                        put("frontTitle", "")
                        put("title", "")
                        put("content", "")
                        put("showHighlightColor", false)
                        put("narrowFont", false)
                    }
                )
            } else if (isBeforeEndCounting) {
                put(
                    "sameWidthDigitInfo",
                    JSONObject().apply {
                        put("content", getString(R.string.island_digit_class_end))
                        put("showHighlightColor", false)
                        put(
                            "timerInfo",
                            JSONObject().apply {
                                put("timerType", -1)
                                put("timerWhen", endAtMillis)
                                put("timerTotal", 0L)
                                put("timerSystemCurrent", now)
                            }
                        )
                    }
                )
                put(
                    "textInfo",
                    JSONObject().apply {
                        put("frontTitle", "")
                        put("title", "")
                        put("content", "")
                        put("showHighlightColor", false)
                        put("narrowFont", false)
                    }
                )
            } else if (stage == "duringClass" && classProgress != null) {
                // 上课中阶段显示线性进度+节点
                val milestonePoints = buildMilestonePoints(
                    progressBreakOffsetsMillis,
                    progressMilestoneLabels,
                    progressMilestoneTimeTexts,
                    totalMillis,
                )
                val progressTextInfo = JSONObject().apply {
                    put(
                        "progressInfo",
                        JSONObject().apply {
                            put("progress", progressPercent)
                            put("colorReach", "#4CAF50")
                            put("colorUnReach", "#33FFFFFF")
                            if (milestonePoints.isNotEmpty()) {
                                put("picMiddle", milestonePoints.first().picKey)
                            }
                        }
                    )
                    put(
                        "textInfo",
                        JSONObject().apply {
                            val nextMilestone = classProgress.nextMilestoneDisplayText
                            if (nextMilestone != null) {
                                put("title", nextMilestone)
                            } else {
                                put("title", classProgress.finalDismissDisplayText)
                            }
                        }
                    )
                }
                put("progressTextInfo", progressTextInfo)
            } else {
                put(
                    "textInfo",
                    JSONObject().apply {
                        put("frontTitle", "")
                        put("title", islandContentText)
                        put("content", "")
                        put("showHighlightColor", false)
                        put("narrowFont", false)
                    }
                )
            }
        }

        val smallIslandArea = JSONObject().apply {
            put(
                "picInfo",
                JSONObject().apply {
                    put("type", 1)
                    put("pic", "miui.focus.pic_small")
                    put("picDark", "miui.focus.pic_small_dark")
                }
            )
        }

        return JSONObject().apply {
            put("islandProperty", 1)
            put("islandTimeout", 3600)
            put("bigIslandArea", bigIslandArea)
            put("smallIslandArea", smallIslandArea)
        }
    }

    private fun remainingTextForIsland(
        stage: String?,
        startAtMillis: Long,
        endAtMillis: Long,
    ): String {
        val now = System.currentTimeMillis()
        return when (stage) {
            "beforeClass" -> {
                val remaining = startAtMillis - now
                if (remaining > 0) {
                    getString(R.string.remaining_until_class_start, state.formatCountdownDuration(remaining))
                } else {
                    getString(R.string.stage_before_class)
                }
            }
            "beforeEnd" -> {
                val remaining = endAtMillis - now
                if (remaining > 0) {
                    getString(R.string.remaining_until_class_end, state.formatCountdownDuration(remaining))
                } else {
                    getString(R.string.stage_before_end)
                }
            }
            else -> getString(R.string.stage_in_class)
        }
    }

    private data class MilestonePoint(
        val position: Int,
        val picKey: String,
    )

    private fun buildMilestonePoints(
        progressBreakOffsetsMillis: LongArray,
        progressMilestoneLabels: List<String>,
        progressMilestoneTimeTexts: List<String>,
        totalMillis: Long,
    ): List<MilestonePoint> {
        if (progressBreakOffsetsMillis.isEmpty() || totalMillis <= 0) return emptyList()
        val points = mutableListOf<MilestonePoint>()
        for (index in progressBreakOffsetsMillis.indices) {
            val offsetMillis = progressBreakOffsetsMillis[index]
            val position = ((offsetMillis.toDouble() / totalMillis.toDouble()) * 100)
                .toInt().coerceIn(1, 99)
            val label = progressMilestoneLabels.getOrNull(index) ?: continue
            points.add(MilestonePoint(position = position, picKey = "miui.focus.pic_milestone_$index"))
        }
        return points.distinctBy { it.position }.sortedBy { it.position }
    }

    private fun decodeSquareBitmap(path: String, targetSize: Int): Bitmap? {
        val resolvedTargetSize = targetSize.coerceAtLeast(1)
        // 先只读边界，再按目标尺寸取 2 的幂采样。
        // 原来直接 BitmapFactory.decodeFile(path)：超级岛的大图标是
        // dp(56)（≈96-168px）的一张小方图，却要先把用户相册里
        // 4000×3000 的原件（ARGB_8888 约 46MB）整张解进内存，
        // 而 computeNextTickDelayMillis 在课前/课末的一分钟里返回 1000L
        // （:2613），:2135 每次重建通知都会再解一遍 —— 主线程每秒一次全尺寸解码。
        // 解码失败（含 OOM 守卫返回 null）时 BitmapFactory 不抛异常，只返回 null，
        // 表现就是图标静默消失。
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = computeSquareBitmapSampleSize(
                bounds.outWidth,
                bounds.outHeight,
                resolvedTargetSize,
            )
        }
        val source = BitmapFactory.decodeFile(path, options) ?: return null
        val side = minOf(source.width, source.height)
        if (side <= 0) {
            source.recycle()
            return null
        }
        val offsetX = ((source.width - side) / 2).coerceAtLeast(0)
        val offsetY = ((source.height - side) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(source, offsetX, offsetY, side, side)
        if (cropped != source) {
            source.recycle()
        }
        if (cropped.width == resolvedTargetSize && cropped.height == resolvedTargetSize) {
            return cropped
        }
        val scaled = Bitmap.createScaledBitmap(
            cropped,
            resolvedTargetSize,
            resolvedTargetSize,
            true,
        )
        if (scaled != cropped) {
            cropped.recycle()
        }
        return scaled
    }

    private fun decodeExpandedIconBitmap(path: String): Bitmap? {
        val targetSize = dp(56f).toInt().coerceAtLeast(96)
        val cacheKey = "$path|$targetSize"
        // 与同文件 resolveIslandLabelBitmap 的 cacheKey 同款做法：
        // 每秒重建通知时不该反复解码同一张图。只留一份、按引用替换，
        // 不 recycle —— 旧图可能仍被已 posted 的通知引用着。
        // 与同文件 resolveIslandLabelBitmap 的守卫同款（:1310 的
        // `&& cachedIslandBitmap != null`）：**解码失败（null）不许进缓存**。
        // 只比 key 的话，一次瞬时失败（文件正被写入、解码器忙）会被钉成整个
        // Service 生命周期都没有大图标 —— 缓存命中时直接返回 null，连重试的机会
        // 都没有，用户看到的是通知大图标一直空着，直到杀进程重开。
        if (cachedExpandedIconKey == cacheKey && cachedExpandedIconBitmap != null) {
            return cachedExpandedIconBitmap
        }
        val bitmap = decodeSquareBitmap(path, targetSize)
        cachedExpandedIconKey = cacheKey
        cachedExpandedIconBitmap = bitmap
        return bitmap
    }

    private fun applyExpandedLargeIcon(builder: Notification.Builder) {
        when (state.miuiIslandExpandedIconMode) {
            "hidden" -> return
            "custom_image" -> {
                val path = state.miuiIslandExpandedIconPath ?: return
                decodeExpandedIconBitmap(path)?.let(builder::setLargeIcon)
            }
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    builder.setLargeIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
                }
            }
        }
    }

    /**
     * 展开通知的详情行构建器：按 [order] 逐个字段输出已格式化的行。
     * [order] 由调用方在 [expandedDetailFields] 为空时补默认顺序传入；
     * 字段值空缺时自动跳过，空的 order 即「全部隐藏」。
     *
     * 每行都套上字段名前缀（`简称:` / `状态:` / `时间:` / `地点:` / `教师:` /
     * `下一节:` / `备注:` / `下一节点:` / `整节下课:`），与设置页「展开态预览」
     * `liveExpandedDetailLine*` 文案一一对应。**只有 stage 行例外**：它取
     * 阶段词原文（即将上课 / 上课中 / 下课提醒），历史如此，预览同规则。
     *
     * 注意：[R.string.label_location] 是地点，[R.string.detail_location] 不存在。
     */
    private fun expandedDetailLineList(
        order: List<String>,
        stageTitle: String?,
        shortNameLabel: String?,
        progressNextText: String?,
        progressFinalText: String?,
        showProgressBlock: Boolean,
        statusText: String?,
        timeRangeText: String,
        locationText: String,
        teacherText: String,
        nextText: String,
        noteText: String,
    ): List<String> {
        val lines = mutableListOf<String>()
        for (key in order) {
            when (key) {
                "stage" -> stageTitle?.takeIf { it.isNotBlank() }?.let(lines::add)
                "shortName" -> shortNameLabel?.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.detail_short_name, it))
                }
                "progress" -> {
                    if (showProgressBlock) {
                        progressNextText?.takeIf { it.isNotBlank() }?.let {
                            lines.add(getString(R.string.detail_next_milestone, it))
                        }
                        progressFinalText?.takeIf { it.isNotBlank() }?.let {
                            lines.add(getString(R.string.detail_final_dismiss, it))
                        }
                    }
                }
                "status" -> statusText?.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.detail_status, it))
                }
                "time" -> timeRangeText.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.detail_time, it))
                }
                "location" -> locationText.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.label_location, it))
                }
                "teacher" -> teacherText.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.detail_teacher, it))
                }
                "next" -> nextText.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.detail_next_course, it))
                }
                "note" -> noteText.takeIf { it.isNotBlank() }?.let {
                    lines.add(getString(R.string.detail_note, it))
                }
            }
        }
        return lines
    }

    private fun buildRoundedLauncherIcon(targetSizePx: Int, cornerRadiusPx: Float): Icon? {
        val size = targetSizePx.coerceAtLeast(1)
        return try {
            val drawable = packageManager.getApplicationIcon(packageName)
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val clipPath = Path().apply {
                addRoundRect(
                    RectF(0f, 0f, size.toFloat(), size.toFloat()),
                    cornerRadiusPx,
                    cornerRadiusPx,
                    Path.Direction.CW
                )
            }
            canvas.save()
            canvas.clipPath(clipPath)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            canvas.restore()
            Icon.createWithBitmap(bitmap)
        } catch (e: Exception) {
            Log.w(TAG, DiagnosticLogMessages.LOG_BUILD_ROUNDED_LAUNCHER_ICON_FAILED, e)
            null
        }
    }

    /**
     * 展开详情默认行序兜底（非提升态）。
     *
     * [expandedDetailFields] 正常情况下由 scheduler 的 parseExpandedDetailFields
     * 给出（含默认顺序补齐），为 null 只可能是异常/旧路径：此时回退历史固定
     * 顺序，保证展开态与加自定义功能之前完全一致。
     * 改这里必须同步 LiveUpdateScheduler.EXPANDED_DETAIL_DEFAULT_ORDER。
     */
    private val expandedDetailDefaultOrder = listOf(
        "stage", "shortName", "progress", "status",
        "time", "location", "teacher", "next", "note",
    )

    /** 提升态（超级岛展开）默认行序兜底，语义同上但历史默认无 stage 首行。 */
    private val promotedExpandedDetailDefaultOrder = listOf(
        "progress", "status", "time", "location",
        "teacher", "shortName", "next", "note",
    )

    fun buildNotification(remainingText: String, stageChrome: StageChrome): Notification {
        val now = stageChrome.now
        val stage = stageChrome.stage
        val isUpcoming = stage == "beforeClass"
        val isDuringClassStatusBar = stage == "duringClassStatusBar"
        val isEndingSoon = stage == "beforeEnd"
        val isDuringClass = stage == "duringClass" || isDuringClassStatusBar
        val shouldPromote = stageChrome.shouldPromote
        val showStandardNotification = when {
            isDuringClassStatusBar -> true
            isDuringClass -> state.showNotificationDuringClass
            else -> true
        }
        val classProgress = if (stage == "duringClass") state.buildDuringClassProgress(now) else null
        val usesProgressExpandedStyle = Build.VERSION.SDK_INT >= 36 && classProgress != null

        // ── 标题只放课名，前缀进副标题槽（2026-11-15）──
        // 原来课名在这里被截成 8 字 + ".."，岛上再截成 5 字：括号里的教室号会被吃掉，
        // 用户读到的课名与输入不一致。现在两处截断都删了，放不下交给系统末尾省略
        //（`liveNotificationCourseName`）。阶段前缀（即将上课 / 即将下课 / 上课中）
        // 在下面的 `subText` 与岛的 `baseInfo.subTitle` 里。
        val titleCourseName = liveNotificationCourseName(
            courseName = state.courseName,
            shortName = state.shortCourseNameRaw,
            useShortName = state.useShortNameInIsland,
        )
        val nameToUse = titleCourseName
        val islandCourseName = if (state.showCourseNameInIsland) nameToUse else ""
        val visibleLocation = if (state.showLocationInIsland) state.location else ""
        val islandLocation = visibleLocation
        val miuiIslandLabelText = when (state.miuiIslandLabelContent) {
            "location" -> state.location
            "course_name_and_location" -> listOf(
                nameToUse.takeIf { it.isNotBlank() },
                state.location.takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString(" ")
            else -> nameToUse
        }
        // 左侧自定义图标位仅在「确实要上岛/吸附胶囊」时才注入：
        // 普通状态栏通知沿用系统矢量小图标，避免宽位图在状态栏被硬裁成怪图。
        val miuiIslandLabelBitmap = if (shouldPromote) {
            resolveIslandLabelBitmap(miuiIslandLabelText)
        } else {
            null
        }

        val stageTitle = when (stage) {
            "beforeClass" -> getString(R.string.stage_before_class)
            "beforeEnd" -> getString(R.string.stage_before_end)
            else -> getString(R.string.stage_in_class)
        }
        val visibleStatusText = when {
            !state.showCountdown && state.showStageText -> stageTitle
            !state.showCountdown -> ""
            else -> remainingText.ifBlank { stageTitle }
        }
        // 标题只剩**课名**（原样，不截断）：阶段前缀挪进副标题槽，见下面 `subText`
        // 与超级岛 `baseInfo.subTitle`（2026-11-15 用户口径）。
        val title = titleCourseName
        val shortNameLabel = state.shortCourseNameRaw.takeIf { it.isNotBlank() && it != state.courseName }
        val timeRangeText = if (state.startTimeText.isNotBlank() || state.endTimeText.isNotBlank()) {
            "${state.startTimeText} - ${state.endTimeText}".trim()
        } else {
            ""
        }
        val subTextDetail = if (isUpcoming) {
            listOf(
                timeRangeText.takeIf { it.isNotBlank() }?.let { getString(R.string.label_class_start_time, it) },
                visibleLocation.takeIf { it.isNotBlank() }?.let { getString(R.string.label_location, it) }
            ).filterNotNull().joinToString("  ·  ")
        } else if (isEndingSoon) {
            listOf(
                timeRangeText.takeIf { it.isNotBlank() }?.let { getString(R.string.label_class_end_time, it) },
                visibleLocation.takeIf { it.isNotBlank() }?.let { getString(R.string.label_location, it) }
            ).filterNotNull().joinToString("  ·  ")
        } else {
            ""
        }
        // 阶段前缀（即将上课 / 即将下课 / 上课中）进副标题槽：标题只放课名（用户口径 2026-11-15）。
        val subText = liveNotificationSubText(prefix = stageTitle, detail = subTextDetail)
        val summaryText = if ((isDuringClass || isEndingSoon) && classProgress != null && state.showCountdown) {
            listOf(
                classProgress.nextMilestoneDisplayText,
                classProgress.finalDismissDisplayText,
                visibleLocation.takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString(" · ")
        } else {
            listOf(
                visibleLocation.takeIf { it.isNotBlank() },
                state.teacher.takeIf { it.isNotBlank() },
                visibleStatusText.takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString(" · ")
        }

        val notificationIntent = NotificationLaunchTarget.intent(this).apply {
            this.action = Intent.ACTION_MAIN
            this.addCategory(Intent.CATEGORY_LAUNCHER)
            this.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            notificationIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val detailStatusText = when {
            (isDuringClass || isEndingSoon) && classProgress != null && state.showCountdown -> null
            visibleStatusText.isNotBlank() && !shouldPromote -> visibleStatusText
            else -> null
        }

        val expandedDetailText = buildString {
            val order = state.expandedDetailFields ?: expandedDetailDefaultOrder
            append(
                expandedDetailLineList(
                    order = order,
                    stageTitle = stageTitle,
                    shortNameLabel = shortNameLabel,
                    progressNextText = classProgress?.nextMilestoneDisplayText,
                    progressFinalText = classProgress?.finalDismissDisplayText,
                    showProgressBlock =
                        (isDuringClass || isEndingSoon) && classProgress != null && state.showCountdown,
                    statusText = detailStatusText,
                    timeRangeText = timeRangeText,
                    locationText = state.location,
                    teacherText = state.teacher,
                    nextText = state.nextName,
                    noteText = state.note,
                ).joinToString("\n"),
            )
        }

        val promotedContentText = if ((isDuringClass || isEndingSoon) && classProgress != null && state.showCountdown) {
            listOf(
                classProgress.compactDisplayText,
                visibleLocation.takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString(" · ")
        } else {
            listOf(
                visibleStatusText.takeIf { it.isNotBlank() },
                timeRangeText.takeIf { it.isNotBlank() },
                visibleLocation.takeIf { it.isNotBlank() },
                state.teacher.takeIf { it.isNotBlank() }
            ).filterNotNull().joinToString(" · ")
        }
        val promotedExpandedDetailText = buildString {
            val order = state.expandedDetailFields ?: promotedExpandedDetailDefaultOrder
            append(
                expandedDetailLineList(
                    order = order,
                    stageTitle = null,
                    shortNameLabel = shortNameLabel,
                    progressNextText = classProgress?.nextMilestoneDisplayText,
                    progressFinalText = classProgress?.finalDismissDisplayText,
                    showProgressBlock =
                        (isDuringClass || isEndingSoon) && classProgress != null && state.showCountdown,
                    statusText = detailStatusText,
                    timeRangeText = timeRangeText,
                    locationText = state.location,
                    teacherText = state.teacher,
                    nextText = state.nextName,
                    noteText = state.note,
                ).joinToString("\n"),
            )
        }

        val contentText = if (!showStandardNotification) {
            ""
        } else if ((isDuringClass || isEndingSoon) && classProgress != null) {
            promotedContentText
        } else if (shouldPromote && !state.showCourseNameInIsland && !state.showLocationInIsland) {
            visibleStatusText
        } else {
            listOf(islandCourseName, islandLocation, state.teacher, visibleStatusText)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
        }
        val miuiFocusHintText = if (
            liveShouldMirrorStatusIntoMiuiFocusHint(
                sdkInt = Build.VERSION.SDK_INT,
                shouldPromote = shouldPromote,
            )
        ) {
            visibleStatusText
        } else {
            ""
        }

        val miuiFocusParam = if (!shouldPromote || isDuringClassStatusBar) {
            null
        } else {
            buildMiuiFocusParam(
                title = title,
                // 阶段前缀进副标题槽（用户口径 2026-11-15）：标题只放课名。
                islandSubTitle = stageTitle,
                remainingText = miuiFocusHintText,
                timeRangeText = timeRangeText,
                bodyContent = promotedContentText,
                visibleLocation = visibleLocation,
                stage = stage,
                classProgress = classProgress,
                startAtMillis = state.startAtMillis,
                endAtMillis = state.endAtMillis,
                islandName = nameToUse,
                progressBreakOffsetsMillis = state.progressBreakOffsetsMillis,
                progressMilestoneLabels = state.progressMilestoneLabels,
                progressMilestoneTimeTexts = state.progressMilestoneTimeTexts,
            )
        }

        val islandCriticalStatusText = if ((isDuringClass || isEndingSoon) && classProgress != null && state.showCountdown) {
            classProgress.criticalTimeText
        } else {
            visibleStatusText
        }

        val islandCriticalText = if (shouldPromote && !state.showCourseNameInIsland && !state.showLocationInIsland) {
            islandCriticalStatusText
        } else {
            listOf(islandCourseName, islandLocation, islandCriticalStatusText)
                .filter { it.isNotBlank() }
                .joinToString(" ")
        }

        val iconRes = when (stage) {
            "beforeClass" -> R.drawable.ic_upcoming
            "beforeEnd" -> R.drawable.ic_countdown
            else -> R.drawable.ic_course
        }
        val builder = Notification.Builder(this, LiveUpdateService.CHANNEL_ID)

        val notificationTitle = if (shouldPromote || showStandardNotification) {
            title
        } else {
            ""
        }
        val notificationContentText = if (shouldPromote) {
            promotedContentText
        } else if (!showStandardNotification) {
            ""
        } else {
            contentText
        }
        val notificationExpandedText = if (shouldPromote) {
            promotedExpandedDetailText
        } else if (!showStandardNotification) {
            ""
        } else {
            expandedDetailText
        }

        builder.apply {
            setContentTitle(notificationTitle)
            setContentText(notificationContentText)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && miuiIslandLabelBitmap != null) {
                setSmallIcon(Icon.createWithBitmap(miuiIslandLabelBitmap))
            } else {
                setSmallIcon(iconRes)
            }
            applyExpandedLargeIcon(this)
            setContentIntent(pendingIntent)
            setOngoing(true)
            setAutoCancel(false)
            setOnlyAlertOnce(true)
            setCategory(
                if (isDuringClassStatusBar) {
                    Notification.CATEGORY_REMINDER
                } else {
                    Notification.CATEGORY_PROGRESS
                }
            )
            setColorized(false)
            // chrome 决策统一走 LiveUpdateChromePolicy：只看「是否真走 promoted（超级岛）形态」
            // 决定 when 区显隐（原来用 shouldPromote 这个本地意图位，导致开课前 when 被恒藏）。
            val chrome = LiveUpdateChromePolicy.chromeFor(
                // 单一求值源：promoted 判定在 resolveStageChrome 里算过一次，这里直接消费，
                // 不再自己 computedPromotedFormActive（两处各判会在状态翻转窄窗口里打架）。
                promotedFormActive = stageChrome.promotedFormActive,
            )
            setShowWhen(chrome.showWhen)
            setWhen(if (isUpcoming) state.startAtMillis else state.endAtMillis)
            // 走字方案已撤（静态前缀是悬空句、且会架空 showCountdown 设置）：
            // 标准通知回到整句文案 + 按分钟重发（见 computeNextTickDelayMillis），
            // 岛上仍逐秒重绘。这里显式写 false，防止任何上游再把它打开。
            setUsesChronometer(false)
            if (usesProgressExpandedStyle) {
                val progress = requireNotNull(classProgress)
                setProgress(progress.progressMax, progress.progressUnits, false)
            } else {
                setProgress(0, 0, false)
            }

            if (showStandardNotification && !shouldPromote && subText.isNotBlank()) {
                setSubText(subText)
            }

            if (Build.VERSION.SDK_INT >= 36) {
                if (isDuringClassStatusBar) {
                    setShortCriticalText("")
                    setExtras(Bundle())
                } else if (shouldPromote) {
                    setShortCriticalText(islandCriticalText)
                    setExtras(
                        Bundle().apply {
                            putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
                        }
                    )
                } else {
                    setShortCriticalText("")
                    setExtras(Bundle())
                }
            }
        }

        if (isUpcoming) {
            buildBeforeClassQuickActions().forEach(builder::addAction)
        }
        if (isDuringClassStatusBar) {
            builder.addAction(buildDismissStatusBarAction())
        }

        if (usesProgressExpandedStyle) {
            val progress = requireNotNull(classProgress)
            builder.setStyle(
                Notification.ProgressStyle()
                    .setStyledByProgress(true)
                    .setProgress(progress.progressUnits)
                    .setProgressSegments(
                        listOf(
                            Notification.ProgressStyle.Segment(
                                progress.progressMax
                            )
                        )
                    )
                    .setProgressTrackerIcon(
                        buildRoundedLauncherIcon(dp(28f).toInt(), dp(9f))
                            ?: Icon.createWithResource(this, R.mipmap.ic_launcher)
                    )
                    .setProgressPoints(
                        progress.breakPointUnits.map { point ->
                            Notification.ProgressStyle.Point(point)
                        }
                    )
            )
        } else {
            // 展开详情字段被全部关掉时 notificationExpandedText 会是空串；
            // BigTextStyle 收到空正文会出现「能展开但无内容」的怪通知，回退
            // summaryText → contentText → title 保证始终有一行可读文本。
            val bigTextFallback =
                notificationExpandedText.ifBlank {
                    summaryText.ifBlank {
                        notificationContentText.ifBlank { notificationTitle }
                    }
                }
            builder.setStyle(
                Notification.BigTextStyle()
                    .setBigContentTitle(notificationTitle)
                    .bigText(bigTextFallback)
                    .setSummaryText(if (showStandardNotification) summaryText else "")
            )
        }

        val notification = builder.build()
        if (miuiFocusParam != null) {
            notification.extras.putString("miui.focus.param", miuiFocusParam)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && isXiaomiFamilyDevice()) {
                val appIcon = Icon.createWithResource(this, R.mipmap.ic_launcher)
                val smallIcon = if (miuiIslandLabelBitmap != null) {
                    Icon.createWithBitmap(miuiIslandLabelBitmap)
                } else {
                    appIcon
                }
                val picsBundle = Bundle().apply {
                    putParcelable("miui.focus.pic_app_icon", appIcon)
                    putParcelable("miui.focus.pic_app_icon_dark", appIcon)
                    putParcelable("miui.focus.pic_small", smallIcon)
                    putParcelable("miui.focus.pic_small_dark", smallIcon)
                }
                notification.extras.putBundle("miui.focus.pics", picsBundle)
            }
        }

        val canPostPromoted = if (Build.VERSION.SDK_INT >= 36) {
            getSystemService(NotificationManager::class.java)?.canPostPromotedNotifications() == true
        } else {
            false
        }
        val hasPromotableCharacteristics = if (Build.VERSION.SDK_INT >= 36) {
            notification.hasPromotableCharacteristics()
        } else {
            null
        }
        val isMiuiFocusIslandReady =
            isXiaomiFocusCapable() &&
                miuiFocusParam != null &&
                shouldPromote &&
                !isDuringClassStatusBar
        // 应用级或渠道级通知任一被关时 notify() 都会被系统静默丢弃，
        // 必须先于两条就绪路径拦截，否则自检页会误报「已满足上岛条件」而实际无法上岛。
        val notificationsAllowed = LiveUpdateLifecycle.areNotificationsEnabledCompat(this)
        val liveChannelEnabled = LiveUpdateLifecycle.isLiveUpdateChannelEnabledCompat(this)
        val isActuallyPromotable = when {
            isDuringClassStatusBar || !shouldPromote -> false
            !notificationsAllowed || !liveChannelEnabled -> false
            Build.VERSION.SDK_INT >= 36 &&
                canPostPromoted &&
                hasPromotableCharacteristics == true -> true
            isMiuiFocusIslandReady -> true
            else -> false
        }
        val notIslandReason = when {
            !state.hasStartedForeground -> getString(R.string.debug_foreground_not_started)
            stage == null -> getString(R.string.debug_stage_not_displayable)
            !state.promoteDuringClass -> getString(R.string.debug_island_disabled)
            isDuringClassStatusBar -> getString(R.string.debug_status_bar_only)
            !shouldPromote -> getString(R.string.debug_promote_not_requested)
            !notificationsAllowed -> getString(R.string.debug_notification_permission_off)
            !liveChannelEnabled -> getString(R.string.debug_notification_channel_disabled)
            isActuallyPromotable -> ""
            Build.VERSION.SDK_INT >= 36 && !LiveUpdateLifecycle.isPromotedPermissionDeclaredCompat(this) ->
                getString(R.string.debug_promoted_permission_not_declared)
            Build.VERSION.SDK_INT >= 36 && !canPostPromoted && !isMiuiFocusIslandReady ->
                getString(R.string.debug_system_denied_promoted)
            Build.VERSION.SDK_INT >= 36 && hasPromotableCharacteristics == false && !isMiuiFocusIslandReady ->
                getString(R.string.debug_notification_not_promotable)
            isXiaomiFamilyDevice() && miuiFocusParam == null ->
                getString(R.string.debug_miui_focus_param_missing)
            // 小米系但 ROM 不支持焦点通知（或用户关了本应用焦点通知）。
            isXiaomiFamilyDevice() && !isXiaomiFocusCapable() ->
                getString(R.string.debug_os_not_supported)
            Build.VERSION.SDK_INT < 36 && !isXiaomiFamilyDevice() ->
                getString(R.string.debug_os_not_supported)
            else -> getString(R.string.debug_try_return_home)
        }

        LiveUpdateLifecycle.updateDebugSnapshot(
            linkedMapOf(
                "summary" to linkedMapOf(
                    "serviceRunning" to true,
                    "currentStage" to state.activityStage,
                    "resolvedStage" to stage,
                    "isExpectedToShowIsland" to shouldPromote,
                    "isActuallyPromotable" to isActuallyPromotable,
                    "statusText" to if (isActuallyPromotable) {
                        getString(R.string.debug_island_ready)
                    } else {
                        getString(R.string.debug_island_not_ready)
                    },
                    "notIslandReason" to notIslandReason,
                ),
                "service" to linkedMapOf(
                    "serviceRunning" to true,
                    "hasStartedForeground" to state.hasStartedForeground,
                    "activityStage" to state.activityStage,
                    "resolvedStage" to stage,
                    "lastRemainingText" to remainingText,
                    "lastProgressUnits" to state.lastProgressUnits,
                    "lastCriticalTimeText" to state.lastCriticalTimeText,
                ),
                "course" to linkedMapOf(
                    "courseName" to state.courseName,
                    "shortCourseNameRaw" to state.shortCourseNameRaw,
                    "nextCourseName" to state.nextName,
                    "location" to state.location,
                    "teacher" to state.teacher,
                    "note" to state.note,
                    "startTimeText" to state.startTimeText,
                    "endTimeText" to state.endTimeText,
                ),
                "timing" to linkedMapOf(
                    "nowMillis" to now,
                    "startAtMillis" to state.startAtMillis,
                    "endAtMillis" to state.endAtMillis,
                    "remainingToStartMillis" to (state.startAtMillis - now).coerceAtLeast(0L),
                    "remainingToEndMillis" to (state.endAtMillis - now).coerceAtLeast(0L),
                    "endReminderLeadMillis" to state.endReminderLeadMillis,
                    "liveClassReminderStartMinutes" to state.liveClassReminderStartMinutes,
                    "endSecondsCountdownThreshold" to state.endSecondsCountdownThreshold,
                    "autoDismissAfterStartMinutes" to state.autoDismissAfterStartMinutes,
                ),
                "switches" to linkedMapOf(
                    "enableBeforeClass" to state.enableBeforeClass,
                    "enableDuringClass" to state.enableDuringClass,
                    "enableBeforeEnd" to state.enableBeforeEnd,
                    "promoteDuringClass" to state.promoteDuringClass,
                    "showNotificationDuringClass" to state.showNotificationDuringClass,
                ),
                "display" to linkedMapOf(
                    "showCountdown" to state.showCountdown,
                    "countdownTextStyle" to state.countdownTextStyle,
                    "showStageText" to state.showStageText,
                    "showCourseNameInIsland" to state.showCourseNameInIsland,
                    "showLocationInIsland" to state.showLocationInIsland,
                    "useShortNameInIsland" to state.useShortNameInIsland,
                    "hidePrefixText" to state.hidePrefixText,
                    "duringClassTimeDisplayMode" to state.duringClassTimeDisplayMode,
                    "enableMiuiIslandLabelImage" to state.enableMiuiIslandLabelImage,
                    "miuiIslandLabelStyle" to state.miuiIslandLabelStyle,
                    "miuiIslandLabelContent" to state.miuiIslandLabelContent,
                    "miuiIslandLabelFontColor" to state.miuiIslandLabelFontColor,
                    "miuiIslandLabelFontWeight" to state.miuiIslandLabelFontWeight,
                    "miuiIslandLabelRenderQuality" to state.miuiIslandLabelRenderQuality,
                    "miuiIslandLabelFontSize" to state.miuiIslandLabelFontSize,
                    "miuiIslandLabelOffsetX" to state.miuiIslandLabelOffsetX,
                    "miuiIslandLabelOffsetY" to state.miuiIslandLabelOffsetY,
                    "miuiIslandLabelLogoPath" to state.miuiIslandLabelLogoPath,
                    "miuiIslandLabelLogoCornerRadius" to state.miuiIslandLabelLogoCornerRadius,
                    "miuiIslandExpandedIconMode" to state.miuiIslandExpandedIconMode,
                    "miuiIslandExpandedIconPath" to state.miuiIslandExpandedIconPath,
                    "beforeClassQuickAction" to state.beforeClassQuickAction,
                    "quickActionAutoLeadMillis" to state.quickActionAutoLeadMillis,
                ),
                "notification" to linkedMapOf(
                    "shouldPromote" to shouldPromote,
                    "showStandardNotification" to showStandardNotification,
                    "isDuringClassStatusBar" to isDuringClassStatusBar,
                    "notificationsAllowed" to notificationsAllowed,
                    "liveUpdateChannelEnabled" to liveChannelEnabled,
                    "canPostPromotedNotifications" to canPostPromoted,
                    "hasPromotableCharacteristics" to hasPromotableCharacteristics,
                    "miuiFocusParamPresent" to (miuiFocusParam != null),
                    "notificationTitle" to notificationTitle,
                    "notificationContentText" to notificationContentText,
                    "notificationExpandedText" to notificationExpandedText,
                    "visibleStatusText" to visibleStatusText,
                    "islandCriticalText" to islandCriticalText,
                    "promotedContentText" to promotedContentText,
                ),
            )
        )

        if (Build.VERSION.SDK_INT >= 36) {
            if (shouldPromote && (hasPromotableCharacteristics != true || !canPostPromoted)) {
                UmengDiagnosticReporter.record(
                    context = applicationContext,
                    category = "live_update_not_promoted",
                    message = DiagnosticLogMessages.LIVE_UPDATE_NOT_PROMOTED,
                    extras = mapOf(
                        "courseName" to state.courseName,
                        "stage" to stage,
                        "canPostPromoted" to canPostPromoted,
                        "hasPromotableCharacteristics" to hasPromotableCharacteristics,
                        "notificationsAllowed" to notificationsAllowed,
                        "liveChannelEnabled" to liveChannelEnabled,
                        "miuiIslandExpandedIconMode" to state.miuiIslandExpandedIconMode,
                    )
                )
                UmengDiagnosticReporter.report(
                    context = applicationContext,
                    category = "live_update_promoted_not_shown",
                    message = DiagnosticLogMessages.LIVE_UPDATE_PROMOTED_NOT_SHOWN,
                    dedupeKey = "live_update_promoted_not_shown:${state.courseName}:${state.activityStage}",
                    extras = mapOf(
                        "courseName" to state.courseName,
                        "stage" to stage,
                        "canPostPromoted" to canPostPromoted,
                        "hasPromotableCharacteristics" to hasPromotableCharacteristics,
                        "notificationsAllowed" to notificationsAllowed,
                        "liveChannelEnabled" to liveChannelEnabled,
                        "showStandardNotification" to showStandardNotification,
                        "remainingText" to remainingText,
                        "miuiIslandExpandedIconMode" to state.miuiIslandExpandedIconMode,
                    )
                )
            }
        }

        return notification
    }

}

/**
 * 方图缩略采样比（2 的幂，BitmapFactory 只认 2 的幂）。
 *
 * 按**短边**算，因为调用方会先裁成正方形：长边被裁掉，短边才是有效信息量。
 * 返回值保证 `side / sample >= targetSize`，即采样后仍不小于目标尺寸，
 * 不会出现放大导致的模糊；已经够小的图返回 1（不采样）。
 */
internal fun computeSquareBitmapSampleSize(
    sourceWidth: Int,
    sourceHeight: Int,
    targetSize: Int,
): Int {
    if (sourceWidth <= 0 || sourceHeight <= 0 || targetSize <= 0) {
        return 1
    }
    val side = minOf(sourceWidth, sourceHeight)
    if (side <= targetSize) {
        return 1
    }
    var sample = 1
    while (side / (sample * 2) >= targetSize) {
        sample *= 2
    }
    return sample
}

private const val FALLBACK_NOTIFICATION_TAG = "live_update_fallback"
private const val FALLBACK_NOTIFICATION_ID = 3002
private const val FALLBACK_NOTIFICATION_REQUEST_CODE = 3003

/** FGS 反复被拒后的兜底：以普通（非前台服务）通知把本课节提醒送达用户。 */
internal fun postFallbackNotification(context: Context, selection: ScheduledSelection) {
    try {
        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // 与 LiveUpdateService.CHANNEL_ID (v2) 同渠道；顺带清理旧版本低优先级渠道。
            try {
                manager.deleteNotificationChannel("live_update_channel")
            } catch (e: Exception) {
                Log.w("LiveUpdateScheduler", "delete legacy live update channel failed", e)
            }
            manager.createNotificationChannel(
                NotificationChannel(
                    LiveUpdateService.CHANNEL_ID,
                    context.getString(R.string.notification_channel_live_update_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = context.getString(
                        R.string.notification_channel_live_update_desc,
                    )
                    setShowBadge(true)
                    setBypassDnd(true)
                },
            )
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            FALLBACK_NOTIFICATION_REQUEST_CODE,
            context.packageManager.getLaunchIntentForPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(context, LiveUpdateService.CHANNEL_ID)
            .setContentTitle(
                context.getString(
                    R.string.notification_course_reminder_title,
                    selection.currentCourse.name,
                ),
            )
            .setContentText(context.getString(R.string.notification_fgs_fallback_text))
            .setSmallIcon(R.drawable.ic_course)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
        manager.notify(
            FALLBACK_NOTIFICATION_TAG,
            FALLBACK_NOTIFICATION_ID,
            builder.build(),
        )
    } catch (e: Exception) {
        Log.w("LiveUpdateScheduler", DiagnosticLogMessages.LOG_POST_FALLBACK_NOTIFICATION_FAILED, e)
    }
}
