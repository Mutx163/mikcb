package com.mutx163.qingyu

import com.mutx163.qingyu.app.LiveUpdateStageLogic
import android.content.Context
import android.content.Intent

internal class LiveUpdateState(private val context: Context) {
    var courseName = ""
    var shortCourseNameRaw = ""
    var location = ""
    var teacher = ""
    var note = ""
    var startTimeText = ""
    var endTimeText = ""
    var nextName = ""
    var autoDismissAfterStartMinutes = 0
    var activityStage = ""
    var endSecondsCountdownThreshold = 60
    var showCountdown = true
    var countdownTextStyle = "smart"
    var showStageText = true
    var showCourseNameInIsland = true
    var showLocationInIsland = true
    var useShortNameInIsland = false
    var hidePrefixText = false
    var duringClassTimeDisplayMode = "nearest"
    var enableMiuiIslandLabelImage = false
    var miuiIslandLabelStyle = "text_only"
    var miuiIslandLabelContent = "course_name"
    var miuiIslandLabelFontColor = "#FFFFFF"
    var miuiIslandLabelFontWeight = "bold"
    var miuiIslandLabelRenderQuality = "standard"
    var miuiIslandLabelFontSize = 14f
    var miuiIslandLabelOffsetX = 0f
    var miuiIslandLabelOffsetY = 0f
    var miuiIslandLabelLogoPath: String? = null
    var miuiIslandLabelLogoCornerRadius = 8f
    var miuiIslandExpandedIconMode = "app_icon"
    var miuiIslandExpandedIconPath: String? = null
    var expandedDetailFields: List<String>? = null
    var startAtMillis = 0L
    var endAtMillis = 0L
    var beforeClassLeadMillis = 0L
    var endReminderLeadMillis = 600_000L
    var liveClassReminderStartMinutes = 0
    var enableBeforeClass = true
    var enableDuringClass = true
    var enableBeforeEnd = true
    var promoteDuringClass = true
    var showNotificationDuringClass = true
    var beforeClassQuickAction = "none"
    var quickActionAutoLeadMillis = 0L
    var lastQuickActionState = ""
    var progressBreakOffsetsMillis = longArrayOf()
    var progressMilestoneLabels = emptyList<String>()
    var progressMilestoneTimeTexts = emptyList<String>()
    var lastRemainingText = "-1"
    var lastProgressUnits = -1
    var lastCriticalTimeText = ""
    var hasStartedForeground = false
    var validateAgainstSchedule = true

    fun readIntent(intent: Intent?) {
        courseName = sanitizeTextExtra(intent?.getStringExtra("courseName"))
        shortCourseNameRaw = sanitizeTextExtra(intent?.getStringExtra("shortName"))
        location = sanitizeTextExtra(intent?.getStringExtra("location"))
        teacher = sanitizeTextExtra(intent?.getStringExtra("teacher"))
        note = sanitizeTextExtra(intent?.getStringExtra("note"))
        startTimeText = sanitizeTextExtra(intent?.getStringExtra("startTime"))
        endTimeText = sanitizeTextExtra(intent?.getStringExtra("endTime"))
        nextName = sanitizeTextExtra(intent?.getStringExtra("nextName"))
        autoDismissAfterStartMinutes = intent?.getIntExtra("autoDismissAfterStartMinutes", 0) ?: 0
        activityStage = intent?.getStringExtra("stage").orEmpty()
        endSecondsCountdownThreshold =
            intent?.getIntExtra("endSecondsCountdownThreshold", 60) ?: 60
        showCountdown = intent?.getBooleanExtra("showCountdown", true) ?: true
        countdownTextStyle = intent?.getStringExtra("countdownTextStyle") ?: "smart"
        showStageText = intent?.getBooleanExtra("showStageText", true) ?: true
        showCourseNameInIsland = intent?.getBooleanExtra("showCourseNameInIsland", true) ?: true
        showLocationInIsland = intent?.getBooleanExtra("showLocationInIsland", true) ?: true
        useShortNameInIsland = intent?.getBooleanExtra("useShortNameInIsland", false) ?: false
        hidePrefixText = intent?.getBooleanExtra("hidePrefixText", false) ?: false
        duringClassTimeDisplayMode =
            intent?.getStringExtra("duringClassTimeDisplayMode") ?: "nearest"
        enableMiuiIslandLabelImage =
            intent?.getBooleanExtra("enableMiuiIslandLabelImage", false) ?: false
        miuiIslandLabelStyle = intent?.getStringExtra("miuiIslandLabelStyle") ?: "text_only"
        miuiIslandLabelContent =
            intent?.getStringExtra("miuiIslandLabelContent") ?: "course_name"
        miuiIslandLabelFontColor =
            intent?.getStringExtra("miuiIslandLabelFontColor") ?: "#FFFFFF"
        miuiIslandLabelFontWeight =
            intent?.getStringExtra("miuiIslandLabelFontWeight") ?: "bold"
        miuiIslandLabelRenderQuality =
            intent?.getStringExtra("miuiIslandLabelRenderQuality") ?: "standard"
        miuiIslandLabelFontSize =
            intent?.getFloatExtra("miuiIslandLabelFontSize", 14f) ?: 14f
        miuiIslandLabelOffsetX =
            intent?.getFloatExtra("miuiIslandLabelOffsetX", 0f) ?: 0f
        miuiIslandLabelOffsetY =
            intent?.getFloatExtra("miuiIslandLabelOffsetY", 0f) ?: 0f
        miuiIslandLabelLogoPath =
            intent?.getStringExtra("miuiIslandLabelLogoPath")?.takeIf { it.isNotBlank() }
        miuiIslandLabelLogoCornerRadius =
            intent?.getFloatExtra("miuiIslandLabelLogoCornerRadius", 8f) ?: 8f
        miuiIslandExpandedIconMode =
            intent?.getStringExtra("miuiIslandExpandedIconMode") ?: "app_icon"
        miuiIslandExpandedIconPath =
            intent?.getStringExtra("miuiIslandExpandedIconPath")?.takeIf { it.isNotBlank() }
        expandedDetailFields = intent?.getStringArrayListExtra("expandedDetailFields")
        beforeClassLeadMillis =
            intent?.getLongExtra("beforeClassLeadMillis", 0L)
                ?.coerceAtLeast(0L)
                ?: 0L
        endReminderLeadMillis =
            intent?.getLongExtra("endReminderLeadMillis", 600_000L)
                ?.coerceAtLeast(0L)
                ?: 600_000L
        liveClassReminderStartMinutes =
            intent?.getIntExtra("liveClassReminderStartMinutes", 0)?.coerceAtLeast(0) ?: 0
        enableBeforeClass = intent?.getBooleanExtra("enableBeforeClass", true) ?: true
        enableDuringClass = intent?.getBooleanExtra("enableDuringClass", true) ?: true
        enableBeforeEnd = intent?.getBooleanExtra("enableBeforeEnd", true) ?: true
        promoteDuringClass = intent?.getBooleanExtra("promoteDuringClass", true) ?: true
        showNotificationDuringClass =
            intent?.getBooleanExtra("showNotificationDuringClass", true) ?: true
        beforeClassQuickAction =
            intent?.getStringExtra("beforeClassQuickAction") ?: "none"
        quickActionAutoLeadMillis =
            intent?.getLongExtra("quickActionAutoLeadMillis", 0L) ?: 0L
        validateAgainstSchedule =
            intent?.getBooleanExtra("validateAgainstSchedule", true) ?: true
        progressBreakOffsetsMillis =
            intent?.getLongArrayExtra("progressBreakOffsetsMillis") ?: longArrayOf()
        progressMilestoneLabels =
            intent?.getStringArrayListExtra("progressMilestoneLabels")
                ?.map { localizeLiveMilestoneLabel(context, it) }
                ?: emptyList()
        progressMilestoneTimeTexts =
            intent?.getStringArrayListExtra("progressMilestoneTimeTexts") ?: emptyList()
        startAtMillis =
            intent?.getLongExtra("startAtMillis", 0L)?.takeIf { it > 0L }
                ?: buildCourseTimeMillis(startTimeText)
                ?: System.currentTimeMillis()
        endAtMillis =
            intent?.getLongExtra("endAtMillis", 0L)?.takeIf { it > 0L }
                ?: buildCourseTimeMillis(endTimeText)
                ?: startAtMillis
    }

    fun computeRemainingText(now: Long): String {
        val stage = resolveStage(now)
        val timeUntilEnd = endAtMillis - now

        val prefixTextStart = if (hidePrefixText) "" else context.getString(R.string.prefix_until_class_start)
        val prefixTextEnd = if (hidePrefixText) "" else context.getString(R.string.prefix_until_class_end)

        return if (!showCountdown) {
            ""
        } else {
            when (stage) {
                "beforeClass" -> {
                    val timeUntilStart = (startAtMillis - now).coerceAtLeast(0L)
                    "${prefixTextStart}${formatCountdownDuration(
                        durationMillis = timeUntilStart,
                        secondsThresholdMillis = 60_000L,
                    )}"
                }
                "beforeEnd" -> {
                    "${prefixTextEnd}${formatCountdownDuration(
                        durationMillis = timeUntilEnd,
                        secondsThresholdMillis = endSecondsCountdownThreshold * 1000L,
                    )}"
                }
                "duringClass",
                "duringClassStatusBar" -> context.getString(R.string.stage_in_class)
                else -> ""
            }
        }
    }

    fun resolveStage(now: Long): String? {
        // P1-13：算法唯一一份在 `app/LiveUpdateStageLogic`，调度侧同一份。
        // 服务侧没有「连堂课屏蔽点」概念 ⇒ blockedUntil 传 null（**行为差异保留**，
        // 是否让服务也吃屏蔽点属用户可见的阶段变化，留后续真机专项）。
        // beforeClassLeadMillis > 0 才是窗口；0 = 调用方没给窗口，信任 start ⇒ 传 null。
        return LiveUpdateStageLogic.resolveStage(
            nowMillis = now,
            startAtMillis = startAtMillis,
            endAtMillis = endAtMillis,
            blockedUntilMillis = null,
            beforeClassLeadMillis = beforeClassLeadMillis.takeIf { it > 0L },
            liveClassReminderStartMinutes = liveClassReminderStartMinutes,
            endReminderLeadMillis = endReminderLeadMillis,
            enableBeforeClass = enableBeforeClass,
            enableDuringClass = enableDuringClass,
            enableBeforeEnd = enableBeforeEnd,
            promoteDuringClass = promoteDuringClass,
            showDuringClassNotification = showNotificationDuringClass,
        )
    }

    private fun sanitizeTextExtra(value: String?): String {
        val normalized = value?.trim().orEmpty()
        return if (normalized.equals("null", ignoreCase = true)) "" else normalized
    }

    private fun buildCourseTimeMillis(timeText: String): Long? =
        LiveClock.toTodayMillis(timeText)

    fun formatCountdownDuration(
        durationMillis: Long,
        secondsThresholdMillis: Long = 60_000L,
    ): String = formatCountdownWithLocalizedUnits(
        context = context,
        durationMillis = durationMillis,
        style = countdownTextStyle,
        secondsThresholdMillis = secondsThresholdMillis,
    )

    data class DuringClassProgress(
        val progressMax: Int,
        val progressUnits: Int,
        val progressPercent: Int,
        val nextMilestoneDisplayText: String?,
        val finalDismissDisplayText: String,
        val compactDisplayText: String,
        val criticalTimeText: String,
        val breakPointUnits: List<Int>,
        val updatesEverySecond: Boolean,
    )

    fun buildDuringClassProgress(now: Long): DuringClassProgress? {
        val totalMillis = (endAtMillis - startAtMillis).coerceAtLeast(1L)
        val elapsedMillis = (now - startAtMillis).coerceIn(0L, totalMillis)
        val remainingMillis = (endAtMillis - now).coerceAtLeast(0L)
        val progressMax = 1000
        val progressUnits =
            ((elapsedMillis.toDouble() / totalMillis.toDouble()) * progressMax)
                .toInt()
                .coerceIn(0, progressMax)
        val progressPercent = ((progressUnits * 100L) / progressMax).toInt().coerceIn(0, 100)
        val breakPointUnits = progressBreakOffsetsMillis
            .map { offsetMillis ->
                ((offsetMillis.coerceIn(0L, totalMillis).toDouble() / totalMillis.toDouble()) * progressMax)
                    .toInt()
                    .coerceIn(1, progressMax - 1)
            }
            .distinct()
            .sorted()
        val nextMilestoneIndex =
            progressBreakOffsetsMillis.indexOfFirst { it > elapsedMillis }.takeIf { it >= 0 }
        val nextMilestoneLabel =
            nextMilestoneIndex?.let { progressMilestoneLabels.getOrNull(it)?.takeIf { label -> label.isNotBlank() } }
        val nextMilestoneRemainingText =
            nextMilestoneIndex?.let { formatCountdownDuration(progressBreakOffsetsMillis[it] - elapsedMillis) }
        val finalDismissRemainingText = formatCountdownDuration(remainingMillis)
        val nextMilestoneDisplayText =
            if (nextMilestoneLabel != null && nextMilestoneRemainingText != null) {
                "$nextMilestoneLabel $nextMilestoneRemainingText"
            } else if (nextMilestoneRemainingText != null) {
                nextMilestoneRemainingText
            } else {
                null
            }
        val finalDismissDisplayText = context.getString(R.string.final_dismiss_with_time, finalDismissRemainingText)
        val compactDisplayText = if (duringClassTimeDisplayMode == "total") {
            finalDismissDisplayText
        } else {
            nextMilestoneDisplayText ?: finalDismissDisplayText
        }
        val criticalTimeText = if (duringClassTimeDisplayMode == "total") {
            finalDismissRemainingText
        } else {
            nextMilestoneRemainingText ?: finalDismissRemainingText
        }
        return DuringClassProgress(
            progressMax = progressMax,
            progressUnits = progressUnits,
            progressPercent = progressPercent,
            nextMilestoneDisplayText = nextMilestoneDisplayText,
            finalDismissDisplayText = finalDismissDisplayText,
            compactDisplayText = compactDisplayText,
            criticalTimeText = criticalTimeText,
            breakPointUnits = breakPointUnits,
            updatesEverySecond = shouldRefreshEverySecond(
                durationMillis = nextMilestoneIndex?.let { progressBreakOffsetsMillis[it] - elapsedMillis }
                    ?: remainingMillis,
                secondsThresholdMillis = 60_000L,
            ),
        )
    }

    private fun shouldRefreshEverySecond(
        durationMillis: Long,
        secondsThresholdMillis: Long,
    ): Boolean {
        if (!showCountdown) {
            return false
        }
        return when (countdownTextStyle) {
            "minute_second_cn",
            "minute_second_colon",
            "minute_second_min_s",
            "minute_second_min_slash_s",
            "second_only_cn",
            "second_only_short",
            "second_only_slash" -> true
            "smart",
            "smart_min_s" -> durationMillis <= secondsThresholdMillis
            else -> false
        }
    }

    private fun nextCountdownTextChangeDelayMillis(
        durationMillis: Long,
        secondsThresholdMillis: Long,
    ): Long {
        if (!showCountdown) {
            return 60_000L
        }
        val safeDurationMillis = durationMillis.coerceAtLeast(0L)
        val totalSeconds = (safeDurationMillis / 1000L).coerceAtLeast(0L)
        return when (countdownTextStyle) {
            "minute_second_cn",
            "minute_second_colon",
            "minute_second_min_s",
            "minute_second_min_slash_s",
            "second_only_cn",
            "second_only_short",
            "second_only_slash" -> 1_000L
            "minute_only_cn",
            "minute_only_min",
            "minute_only_slash" -> {
                val currentMinutes = (totalSeconds / 60L).coerceAtLeast(1L)
                if (currentMinutes <= 1L) {
                    safeDurationMillis.coerceAtLeast(1_000L)
                } else {
                    (safeDurationMillis - currentMinutes * 60_000L + 1L).coerceAtLeast(1_000L)
                }
            }
            else -> {
                when {
                    safeDurationMillis <= secondsThresholdMillis -> 1_000L
                    totalSeconds > 120L -> {
                        val currentMinutes = (totalSeconds / 60L).coerceAtLeast(1L)
                        (safeDurationMillis - currentMinutes * 60_000L + 1L).coerceAtLeast(1_000L)
                    }
                    totalSeconds > 60L -> {
                        (safeDurationMillis - secondsThresholdMillis + 1L).coerceAtLeast(1_000L)
                    }
                    else -> 1_000L
                }
            }
        }
    }

    fun computeNextTickDelayMillis(
        now: Long,
        stage: String?,
        duringClassProgress: DuringClassProgress?,
        promotedFormActive: Boolean,
    ): Long {
        // 标准通知（不上岛）：整句倒计时文案按分钟重发一次（文本真变，去抖放行；
        // 一小时 60 次 vs 逐秒 3600 次）。不逐秒、不用 chronometer —— 对齐发布版形态，
        // 且沿用原文案计算，天然尊重 showCountdown / hidePrefixText。
        // 范围仅 beforeClass / beforeEnd；**上课中（duringClass）的进度条仍逐秒**（观感，不降频）。
        // 非上岛设备的秒级样式最多滞后 ≤59 秒 —— 这是「按分钟」设计的自然结果（真机验点）。
        if (!promotedFormActive && (stage == "beforeClass" || stage == "beforeEnd")) {
            val untilFlip = when (stage) {
                "beforeClass" -> startAtMillis - now
                else -> endAtMillis - now
            }.coerceAtLeast(1_000L)
            return minOf(untilFlip, 60_000L).coerceAtLeast(1_000L)
        }
        val refreshEverySecond = when (stage) {
            "beforeClass" -> shouldRefreshEverySecond(
                durationMillis = (startAtMillis - now).coerceAtLeast(0L),
                secondsThresholdMillis = 60_000L,
            )
            "beforeEnd" -> shouldRefreshEverySecond(
                durationMillis = (endAtMillis - now).coerceAtLeast(0L),
                secondsThresholdMillis = endSecondsCountdownThreshold * 1000L,
            )
            "duringClass" -> duringClassProgress?.updatesEverySecond == true
            else -> false
        }
        if (refreshEverySecond) {
            return 1000L
        }
        val stageDelay = when (stage) {
            "beforeClass" -> minOf(
                (startAtMillis - now).coerceAtLeast(1_000L),
                nextCountdownTextChangeDelayMillis(
                    durationMillis = (startAtMillis - now).coerceAtLeast(0L),
                    secondsThresholdMillis = 60_000L,
                ),
            )
            "beforeEnd" -> minOf(
                (endAtMillis - now).coerceAtLeast(1_000L),
                nextCountdownTextChangeDelayMillis(
                    durationMillis = (endAtMillis - now).coerceAtLeast(0L),
                    secondsThresholdMillis = endSecondsCountdownThreshold * 1000L,
                ),
            )
            "duringClass" -> {
                val elapsedMillis = (now - startAtMillis).coerceAtLeast(0L)
                val nextMilestoneDelay = progressBreakOffsetsMillis
                    .firstOrNull { it > elapsedMillis }
                    ?.minus(elapsedMillis)
                listOfNotNull(
                    nextMilestoneDelay?.takeIf { it > 0L },
                    (endAtMillis - now).takeIf { it > 0L },
                    nextCountdownTextChangeDelayMillis(
                        durationMillis = nextMilestoneDelay ?: (endAtMillis - now).coerceAtLeast(0L),
                        secondsThresholdMillis = 60_000L,
                    ),
                ).minOrNull() ?: 60_000L
            }
            "duringClassStatusBar" -> {
                val beforeEndStartMillis = maxOf(
                    startAtMillis,
                    endAtMillis - liveClassReminderStartMinutes * 60_000L,
                )
                listOfNotNull(
                    (beforeEndStartMillis - now).takeIf { it > 0L },
                    (endAtMillis - now).takeIf { it > 0L },
                ).minOrNull() ?: 60_000L
            }
            else -> 60_000L
        }
        return stageDelay.coerceIn(1_000L, 60_000L)
    }
}

internal fun hasCompleteLivePayload(intent: Intent?): Boolean {
    if (intent == null) {
        return false
    }
    val courseName = intent.getStringExtra("courseName")
    val stage = intent.getStringExtra("stage")
    val startAtMillis = intent.getLongExtra("startAtMillis", 0L)
    val endAtMillis = intent.getLongExtra("endAtMillis", 0L)
    return !courseName.isNullOrBlank() &&
        !stage.isNullOrBlank() &&
        startAtMillis > 0L &&
        endAtMillis > 0L &&
        endAtMillis >= startAtMillis
}
