package com.mutx163.qingyu.pages

import android.app.Activity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.SystemAlarmHelper
import com.mutx163.qingyu.app.CourseActionDispatcher
import com.mutx163.qingyu.app.TimetableHomeViewMode
import com.mutx163.qingyu.app.TimetableHostDisplayPrefs
import com.mutx163.qingyu.app.TimetableHostLogic
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.LocalQingyuPageIsRootEntry
import com.mutx163.qingyu.components.QingyuLocalWindowAdaptive
import com.mutx163.qingyu.components.rememberQingyuWindowAdaptive
import com.mutx163.qingyu.core.ClassAlarmEvent
import com.mutx163.qingyu.core.ClassAlarmPlanLogic
import com.mutx163.qingyu.core.ClassReminderEntry
import com.mutx163.qingyu.core.ClassReminderLogic
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.QingyuAdaptiveRules
import com.mutx163.qingyu.core.TimeSchemeLogic
import com.mutx163.qingyu.pages.course.CourseActionEvent
import com.mutx163.qingyu.pages.course.CourseActionSheet
import com.mutx163.qingyu.pages.course.CourseActionSheetModel
import com.mutx163.qingyu.pages.course.CourseDeleteScope
import com.mutx163.qingyu.pages.course.CourseFieldSuggestionLogic
import com.mutx163.qingyu.pages.course.CourseGroup
import com.mutx163.qingyu.pages.course.CourseSheetWeatherInfo
import com.mutx163.qingyu.pages.course.CourseSheetWeatherPrefs
import com.mutx163.qingyu.pages.course.CourseSuspendScope
import com.mutx163.qingyu.pages.timetable.TimetableDateLogic
import com.mutx163.qingyu.pages.timetable.TimetableStrings
import com.mutx163.qingyu.weather.WeatherProvider
import com.mutx163.qingyu.widgetdata.CoupleOverlaySource
import java.time.LocalDate

/** 课程详情和周课表共享同一份仓储快照，宽屏时在课表旁保留课程面板。 */
@Composable
internal fun ShellCourseActions(
    wiring: ShellWiring,
    timetableState: State<TimetableSnapshot>,
    settingsModel: TimetableSettingsModel,
    weatherProvider: WeatherProvider?,
    onNavigate: (String) -> Unit,
    openDayMove: (LocalDate) -> Unit,
    timetable: @Composable (onOpenCourse: (Course) -> Unit) -> Unit,
) {
    val appSnackbar = LocalAppSnackbar.current
    val repository = wiring.timetable
    val snapshot by timetableState
    val inactiveDock = LocalQingyuPageIsRootEntry.current == true && !wiring.homeDockActive
    var actionTarget by remember(snapshot.activeProfileId, snapshot.currentWeek, wiring.homeViewMode, inactiveDock) {
        mutableStateOf<Course?>(null)
    }
    LaunchedEffect(wiring.pendingCourseDetailId, wiring.homeNavigationRevision, inactiveDock) {
        if (inactiveDock) return@LaunchedEffect
        val id = wiring.pendingCourseDetailId ?: return@LaunchedEffect
        actionTarget = repository.snapshot.courses.firstOrNull { it.id == id }
        wiring.pendingCourseDetailId = null
    }
    val context = LocalContext.current
    val week = snapshot.currentWeek

    // 「这节课闹钟」的两个提醒设置键（Dart `classAlarmLeadMinutes` / `classAlarmSkipUi`，
    // timetable_settings.dart:1746-1747 的读口径在 ClassAlarmPlanLogic）。这两个键属
    // 「提醒」设置族（P35-settings-model 认领表里未覆盖的键），这里按原始 JSON 只读，
    // 不动设置模型的 OWNED_KEYS。
    val alarmSettings = remember(wiring.settingsRevision) { wiring.loadRawSettingsJson() }
    val classAlarmLeadMinutes = ClassAlarmPlanLogic.leadMinutesFromSettings(alarmSettings)
    val classAlarmSkipUi = ClassAlarmPlanLogic.skipUiFromSettings(alarmSettings)

    // 「已设提醒」读侧（Dart `class_reminder_sheet` 的旧条目块，2026-11-03 接线）：
    // 按「课程 + 真实日期」从 classReminders 取响点。日期与 details 的 alarmDate
    // 同一源（dateForCourseOccurrence）；匹配判据与 ClassReminderLogic 增删同一条
    //（courseId + yyyy-MM-dd 逐字相等，即条目 key 的两半）。null = 没设过 / 日期未知
    // ——子弹层整块不画，不做假入口。**主课口径**：值按 actionTarget 算；弹层内切到
    // 冲突课时沿用主课的已设块，与节次表解析同属一条「冲突课」已知差异诚实清单。
    val existingReminderMinuteOfDay = remember(actionTarget, week, snapshot) {
        val target = actionTarget
        val date = target?.let { repository.dateForCourseOccurrence(it, week)?.toLocalDate() }
        if (target == null || date == null) return@remember null
        snapshot.settings.classReminders
            .firstOrNull { it.courseId == target.id && it.date == ClassReminderEntry.formatDate(date) }
            ?.minuteOfDay
    }

    // 天气 provider **不是** Compose 可观察的（它是 `addListener` 那套）。这里用一个计数
    // 把「数据到了 / 城市变了」转成重组；`DisposableEffect` 负责订阅与退订，
    // 退订必须用**同一个** lambda 引用，否则监听器会漏在 provider 里。
    var weatherTick by remember(weatherProvider) { mutableIntStateOf(0) }
    DisposableEffect(weatherProvider) {
        val provider = weatherProvider ?: return@DisposableEffect onDispose { }
        val listener: () -> Unit = { weatherTick += 1 }
        provider.addListener(listener)
        onDispose { provider.removeListener(listener) }
    }

    // 预览条目：主课 + 同周冲突课（Dart `timetable_course_action_items.dart`）。
    // 情侣课（B1 第二阶段，2026-11-06）：叠加生效时把对方课表也递进去——点对方的课
    // 变成**只读**预览（`buildPreviewItems` 内部判 primary 是否落在对方课表里）。
    val coupleOverlayForSheet = remember(wiring.coupleOverlayRevision, snapshot) {
        CoupleOverlaySource.load(repository)
    }
    val previewItems = remember(actionTarget, week, snapshot.scheduledCourses, coupleOverlayForSheet) {
        val target = actionTarget ?: return@remember emptyList()
        CourseActionSheetModel.buildPreviewItems(
            courses = snapshot.scheduledCourses,
            primary = target,
            week = week,
            partnerCourses = coupleOverlayForSheet?.partnerCourses.orEmpty(),
            coupleOverlayActive = coupleOverlayForSheet != null,
        )
    }

    val weatherPrefs = remember(settingsModel) {
        CourseSheetWeatherPrefs(
            showOnSheet = settingsModel.weatherShowOnSheet,
            showPhenomenon = settingsModel.weatherShowPhenomenon,
            showTemperature = settingsModel.weatherShowTemperature,
            showProbability = settingsModel.weatherShowProbability,
        )
    }

    // 调课弹层要的节次表：Dart 是
    // `resolvedSectionsForCourse(course) ?? scheme?.sections ?? settings.sections`
    // （`timetable_screen.dart:9153-9158`）。**不能**直接传全局 `settings.sections`：
    // 钉了自定义钟点的课会显示错时间、选到越界节还会被写库校验拒掉。
    // 这里按**主课**解析（弹层允许切到冲突课，冲突课一般同作息；差异记在审核报告诚实清单）。
    val sectionTimes = remember(actionTarget, snapshot.timeSchemes, snapshot.settings) {
        val scheme = actionTarget?.let { target ->
            TimeSchemeLogic.resolveCourseTimeScheme(
                schemes = snapshot.timeSchemes,
                settings = snapshot.settings,
                course = target,
            )
        }
        scheme?.sections?.takeIf { it.isNotEmpty() } ?: snapshot.settings.sections
    }

    // 弹层内容描述（模型层算，渲染层只画）。
    // 依赖里带 `snapshot`：作业 / 设置 / 课程任何一处变更后都要重算那一行的标题与副题。
    val details = remember(previewItems, week, snapshot, weatherTick, weatherPrefs, sectionTimes) {
        CourseActionSheetModel.build(
            previewItems = previewItems,
            week = week,
            tasks = repository.tasks,
            weatherPrefs = weatherPrefs,
            dateOf = { course -> repository.dateForCourseOccurrence(course, week)?.toLocalDate() },
            weatherOf = { course ->
                val date = repository.dateForCourseOccurrence(course, week)
                val provider = weatherProvider
                when {
                    date == null -> CourseSheetWeatherInfo()
                    provider == null -> CourseSheetWeatherInfo(date = date.toLocalDate())
                    else -> CourseSheetWeatherInfo(
                        date = date.toLocalDate(),
                        summary = provider.summaryForCourse(date, course.startTime, course.endTime),
                        awaiting = provider.isAwaitingData,
                    )
                }
            },
            weekCount = snapshot.settings.semesterWeekCount,
            sectionTimes = sectionTimes,
        )
    }

    // 弹层可以切到冲突课，写入时按事件里的课程 id 回查。
    fun handleCourseEvent(event: CourseActionEvent) {
        val target = snapshot.courses.firstOrNull { it.id == event.courseId }
        actionTarget = null
        if (target == null) return
        when (event) {
            is CourseActionEvent.Edit -> {
                // 带**同名整组**进编辑页（Dart `_editCourse` → `courseGroupForCourse`，
                // `timetable_screen.dart:1644-1655`）。只带单门课会让组编辑上下文缺失：
                // 保存走整组替换时，同名其它课次会被当成「被删掉的课次」一起清掉
                // （P0：编辑一门课删掉同名其它课次）。`siblings` 必含 target，不会为空。
                val siblings = snapshot.courses.filter { it.name == target.name }
                wiring.pendingEditCourse = target
                wiring.pendingAddCourseSeed = null
                wiring.pendingEditWeek = null
                wiring.pendingEditGroup = CourseGroup(name = target.name, courses = siblings)
                onNavigate("d1.addCourse")
            }
            is CourseActionEvent.AddTask -> {
                wiring.pendingTaskCourse = target
                // 从课程加作业是「新建」，必须清掉可能残留的「编辑目标」，
                // 否则会误把上一次没保存的编辑对象载进表单。
                wiring.pendingTaskForEdit = null
                onNavigate("d2.addTask")
            }
            // 删除 / 停课 / 调课 / 备注：分派器写库并通知，宿主会自己重组。
            // 落盘失败的分派器会回滚并 rethrow（Dart 同一口径），**不接就是静默失败**，
            // 所以每条都如实 toast 出来。
            is CourseActionEvent.Delete -> try {
                when (event.scope) {
                    CourseDeleteScope.WHOLE_COURSE ->
                        CourseActionDispatcher.deleteCourse(repository, target.id)
                    CourseDeleteScope.THIS_WEEK ->
                        CourseActionDispatcher.deleteOccurrence(repository, target.id, week)
                }
            } catch (_: Exception) {
                appSnackbar.show(TimetableStrings.deleteFailed.text)
            }
            is CourseActionEvent.Suspend -> try {
                when (event.scope) {
                    CourseSuspendScope.THIS_WEEK ->
                        CourseActionDispatcher.toggleSuspensionThisWeek(repository, target.id, week)
                    // 整门：当前有停课记录 ⇒ 恢复全部；否则停全部。
                    // 判据与弹层里那两行文案同源（`CourseFollowupModel.suspendScopeOptions`）。
                    CourseSuspendScope.ALL_WEEKS ->
                        if (target.suspendedWeeks.isNullOrEmpty()) {
                            CourseActionDispatcher.suspendAllWeeks(repository, target.id)
                        } else {
                            CourseActionDispatcher.unsuspendAllWeeks(repository, target.id)
                        }
                }
            } catch (_: Exception) {
                appSnackbar.show(TimetableStrings.saveFailed.text)
            }
            is CourseActionEvent.Reschedule -> try {
                CourseActionDispatcher.rescheduleOccurrence(
                    port = repository,
                    courseId = target.id,
                    sourceWeek = week,
                    targetWeek = event.target.targetWeek,
                    targetDayOfWeek = event.target.targetDayOfWeek,
                    targetStartSection = event.target.targetStartSection,
                    targetEndSection = event.target.targetEndSection,
                    targetLocation = event.target.targetLocation,
                )
            } catch (_: Exception) {
                appSnackbar.show(TimetableStrings.saveFailed.text)
            }
            is CourseActionEvent.SaveNotes -> try {
                // `hasHomework` 由分派器保留原值（Dart `course_note_sheet.dart:160-175`）。
                CourseActionDispatcher.saveCourseNotes(
                    port = repository,
                    courseId = target.id,
                    week = week,
                    wholeNote = event.wholeNote,
                    sessionNoteText = event.sessionNote,
                )
            } catch (_: Exception) {
                appSnackbar.show(TimetableStrings.saveFailed.text)
            }
        }
    }

    fun handleAlarmEvent(event: ClassAlarmEvent) {
        val activity = context as? Activity
        when (event) {
            is ClassAlarmEvent.SetSystemAlarm -> {
                val appName = activity?.applicationInfo?.loadLabel(context.packageManager)
                    ?.toString()?.trim().orEmpty()
                val label = if (appName.isEmpty()) event.courseLabel else "$appName · ${event.courseLabel}"
                val outcome = activity?.let {
                    SystemAlarmHelper.fireSetAlarm(
                        activity = it,
                        hour = event.hour,
                        minute = event.minute,
                        label = label,
                        skipUi = event.skipUi,
                        days = event.repeatDays,
                    )
                }
                val ok = outcome?.launched == true
                appSnackbar.show((if (ok) {
                        com.mutx163.qingyu.app.CourseActionStrings.classAlarmAddedToast
                    } else {
                        com.mutx163.qingyu.app.CourseActionStrings.classAlarmLaunchFailedToast
                    }).text)
            }
            ClassAlarmEvent.OpenSystemClock -> {
                val ok = activity?.let { SystemAlarmHelper.fireShowAlarms(it) } ?: false
                if (!ok) {
                    appSnackbar.show(com.mutx163.qingyu.app.CourseActionStrings.classAlarmLaunchFailedToast.text)
                }
            }
        }
    }

    /**
     * 「取消已设提醒」（Dart `removeClassReminder`）：从 classReminders 删掉
     * 「这门课 × 这一天」那条，经仓储公开入口合并写落盘。成功才收弹层；
     * 失败如实 toast、弹层留着——静默就是「点了没反应」的另一种形态。
     */
    fun removeTargetClassReminder() {
        val target = actionTarget ?: return
        val date = repository.dateForCourseOccurrence(target, week)?.toLocalDate()
        if (date == null) {
            appSnackbar.show(TimetableStrings.saveFailed.text)
            return
        }
        try {
            val dateText = ClassReminderEntry.formatDate(date)
            val current = repository.snapshot.settings
            // 删表走共享的 ClassReminderLogic.remove（Dart removeClassReminder 同口径，
            // 与统计「设过提醒」/课卡铃铛同一份判据，不另写一套）；落盘走
            // updateSettings——内部即 saveSettings → saveSettingsPatch 合并写
            //（保留盘上 Dart 侧 250+ 其它键），并按仓储契约排空通知，
            // 课卡铃铛与统计「设过提醒」跟着刷新。
            val updated = ClassReminderLogic.remove(current.classReminders, target.id, dateText)
            repository.updateSettings(current.copy(classReminders = updated))
            appSnackbar.show(com.mutx163.qingyu.app.CourseActionStrings.classAlarmRemovedToast.text)
            actionTarget = null
        } catch (_: Exception) {
            appSnackbar.show(TimetableStrings.saveFailed.text)
        }
    }

    val course = actionTarget
    val adaptive = rememberQingyuWindowAdaptive()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val display = TimetableHostDisplayPrefs.fromSettings(settingsModel)
        val weekendClass = snapshot.scheduledCourses.any { it.dayMove != null && it.dayOfWeek >= 6 && it.isActiveInWeek(week) }
        val days = TimetableHostLogic.visibleDayNumbers(display.hideWeekends && !weekendClass)
        val width = if (wiring.homeViewMode == TimetableHomeViewMode.WEEK && adaptive.isWideScreen) {
            QingyuAdaptiveRules.coursePaneWidthDp(
                availableWidth = maxWidth.value,
                visibleDays = days.size,
                timeColumnWidth = TimetableHostLogic.timeColumnWidthDp(display.wideTimeColumn),
                fontScale = LocalDensity.current.fontScale,
            )
        } else null
        val weekCourses = remember(width != null, snapshot.scheduledCourses, week, days) {
            if (width == null) return@remember emptyList()
            snapshot.scheduledCourses.filter { it.dayOfWeek in days && it.isInWeek(week) }
                .sortedWith(compareBy(Course::dayOfWeek, Course::startSection))
        }
        val paneWidth = width?.dp?.takeIf { weekCourses.isNotEmpty() || course != null }
        val companionWidth = QingyuAdaptiveRules.settingsPaneWidthDp(
            maxWidth.value, maxHeight.value, LocalDensity.current.fontScale,
        )
        Row(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                val grid = when {
                    paneWidth != null -> adaptive.copy(maxContentWidth = null)
                    wiring.homeViewMode != TimetableHomeViewMode.WEEK && companionWidth != null ->
                        adaptive.copy(maxContentWidth = (QingyuAdaptiveRules.DEFAULT_MAX_CONTENT_WIDTH_DP + companionWidth).dp)
                    else -> adaptive
                }
                CompositionLocalProvider(QingyuLocalWindowAdaptive provides grid) {
                    timetable { actionTarget = it }
                }
            }
            CourseActionSheet(
                course = course,
                requestedPanel = wiring.courseDetailPanel,
                requestRevision = wiring.homeNavigationRevision,
                onPanelConsumed = { wiring.courseDetailPanel = null },
                snapshot = snapshot,
                onMoveDay = { selected, sourceWeek ->
                    openDayMove(
                        TimetableDateLogic.dateForWeekDay(
                            snapshot.settings.semesterStartDate?.toLocalDate(), sourceWeek, selected.dayOfWeek,
                        ) ?: LocalDate.now(),
                    )
                },
                paneWidth = paneWidth,
                weekCourses = weekCourses,
                onSelectCourse = { actionTarget = it },
                week = week,
                previewItems = previewItems,
                details = details,
                leadMinutes = classAlarmLeadMinutes,
                skipUi = classAlarmSkipUi,
                // 调课子弹层的地点候选（发布版 `course_followup_sheets.dart:421` 的 locationSuggestions；
                // 日程地点拍平成 List<String?> 交给纯函数，与加课页同一份）。
                locationSuggestions = CourseFieldSuggestionLogic.build(snapshot.courses, snapshot.scheduleItems.map { it.location }).locations,
                existingReminderMinuteOfDay = existingReminderMinuteOfDay,
                onRemoveReminder = { removeTargetClassReminder() },
                onDismiss = { actionTarget = null },
                onEvent = ::handleCourseEvent,
                onAlarmEvent = ::handleAlarmEvent,
            )
        }
    }
}
