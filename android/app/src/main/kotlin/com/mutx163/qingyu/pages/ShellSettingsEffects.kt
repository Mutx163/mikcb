package com.mutx163.qingyu.pages

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.LiveUpdateScheduler
import com.mutx163.qingyu.app.AiLivePreviewRefresh
import com.mutx163.qingyu.app.FrozenValueCodec
import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.calendar.HolidayPreferences
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.pages.live.LiveSnapshotSyncRegistry
import com.mutx163.qingyu.pages.live.LiveSnapshotSyncer
import com.mutx163.qingyu.pages.schedule.ScheduleDateRuleAutoApplyHost
import com.mutx163.qingyu.pages.shell.rememberDockToday
import com.mutx163.qingyu.pages.sync.CoupleDomainChanges
import com.mutx163.qingyu.pages.timetable.month.MonthHolidaySettings
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun installLiveSnapshotSync(context: Context) {
    LiveSnapshotSyncRegistry.install(
        LiveSnapshotSyncer { settingsJson ->
            runCatching { LiveUpdateScheduler.syncSettings(context, settingsJson) }.onFailure {
                ReportActionTrail.action("live_snapshot_sync", phase = "result", result = "failed")
            }
        },
    )
}

@Composable
internal fun ShellReminderEffects(wiring: ShellWiring, launch: ShellStartup?) {
    val applicationContext = LocalContext.current.applicationContext
    val schedulePrefs = remember { PrefsKeyValueStore(applicationContext) }
    val repository = wiring.timetable
    val today = rememberDockToday()
    var rulesApplied by remember(repository, today) { mutableStateOf(false) }
    LaunchedEffect(repository, today) {
        launch?.mark("rulesStart")
        var persistFailed = false
        val result = withContext(Dispatchers.IO) {
            ScheduleDateRuleAutoApplyHost.applyDue(repository, schedulePrefs) { persistFailed = true }
        }
        if (launch != null) {
            val valid = !persistFailed && !result.failedWhileDue
            launch.checkRules(today, valid)
        }
        rulesApplied = true
    }
    var timetable by remember(repository) { mutableStateOf(repository.snapshot) }
    var settingsRevision by remember(repository) { mutableIntStateOf(0) }
    var holidayRevision by remember(repository) { mutableIntStateOf(0) }
    var holidaySettings by remember(repository) { mutableStateOf<MonthHolidaySettings?>(null) }
    DisposableEffect(repository) {
        val subscription = repository.observe { timetable = it }
        val prefs = applicationContext.getSharedPreferences(PrefsKeyValueStore.PREFS_NAME, Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            val logical = key?.let(FrozenValueCodec::logicalKey) ?: return@OnSharedPreferenceChangeListener
            if (logical == TimetableStore.KEY_SETTINGS) settingsRevision++
            if (logical == HolidayPreferences.CUSTOM_HOLIDAYS_KEY ||
                logical.startsWith(HolidayPreferences.DATA_KEY_PREFIX)
            ) holidayRevision++
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
            subscription.close()
        }
    }
    // 假期开关不在课表快照里，只有这两个值改变才需要为设置变更重排提醒。
    LaunchedEffect(repository, settingsRevision) {
        holidaySettings = withContext(Dispatchers.IO) {
            MonthHolidaySettings.fromSettingsJson(repository.settingsJson())
        }
    }
    LaunchedEffect(
        repository,
        rulesApplied,
        today,
        holidaySettings,
        holidayRevision,
        timetable.activeProfileId,
        timetable.scheduledCourses,
        timetable.currentWeek,
        timetable.semesterStartEpochDay,
        timetable.settings.semesterStartDate,
    ) {
        if (!rulesApplied || holidaySettings == null) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            LiveUpdateScheduler.syncTimetable(applicationContext, repository)
        }
        launch?.finished("liveSync")
    }
}

@Composable
internal fun ShellSettingsEffects(
    wiring: ShellWiring,
    onReloadSettings: (TimetableSettingsModel) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    DisposableEffect(wiring) {
        val preferences = context.getSharedPreferences(PrefsKeyValueStore.PREFS_NAME, Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            val logical = key?.let(FrozenValueCodec::logicalKey)
            if (logical == TimetableStore.KEY_SETTINGS) scope.launch {
                val fresh = withContext(Dispatchers.IO) { wiring.settingsModel.load() }
                onReloadSettings(fresh)
                wiring.pageTransitionSpeed = fresh.pageTransitionSpeed
                wiring.enableHaptics = fresh.enableHaptics
                wiring.settingsRevision++
            }
            if (logical?.startsWith("weather_") == true) scope.launch {
                withContext(Dispatchers.IO) { wiring.weather.reloadCached() }
            }
            if (logical == HolidayPreferences.CUSTOM_HOLIDAYS_KEY ||
                logical?.startsWith(HolidayPreferences.DATA_KEY_PREFIX) == true
            ) scope.launch {
                withContext(Dispatchers.IO) { wiring.holiday.reloadCached() }
            }
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        val navigation = context.getSharedPreferences("qingyu_nav_back_prefs", Context.MODE_PRIVATE)
        val navigationListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            scope.launch {
                if (!wiring.reloadNavigationBackPrefs()) return@launch
                PredictiveBackController.applyPredictiveBackEnabled(
                    context.applicationContext as Application,
                    wiring.enablePredictiveBack,
                )
                (context as? Activity)?.recreate()
            }
        }
        navigation.registerOnSharedPreferenceChangeListener(navigationListener)
        val repositoryListener = wiring.timetable.observe {
            scope.launch {
                val fresh = withContext(Dispatchers.IO) { wiring.settingsModel.load() }
                wiring.pageTransitionSpeed = fresh.pageTransitionSpeed
                wiring.enableHaptics = fresh.enableHaptics
                onReloadSettings(fresh)
                AiLivePreviewRefresh.refresh(context, wiring.timetable)
                wiring.settingsRevision++
            }
        }
        val coupleListener = CoupleDomainChanges.observe {
            scope.launch { wiring.coupleOverlayRevision++ }
        }
        onDispose {
            preferences.unregisterOnSharedPreferenceChangeListener(listener)
            navigation.unregisterOnSharedPreferenceChangeListener(navigationListener)
            repositoryListener.close()
            coupleListener.close()
        }
    }
}

@Composable
internal fun ReloadHomeSettingsOnReturn(
    wiring: ShellWiring,
    settingsModel: TimetableSettingsModel,
    atRoot: Boolean,
    onReloadSettings: (TimetableSettingsModel) -> Unit,
) {
    // 设置页返回时，只有内容变了才让首页重组。转场期间不在主线程解析设置。
    LaunchedEffect(atRoot) {
        if (!atRoot) return@LaunchedEffect
        val current = settingsModel
        val startNs = System.nanoTime()
        val fresh = withContext(Dispatchers.Default) { wiring.settingsModel.load() }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        val changed = fresh != current
        ReportActionTrail.action(
            "settings_reload",
            phase = "root_return",
            result = if (changed) "changed" else "unchanged",
            detail = "ms_$elapsedMs",
        )
        if (!changed) return@LaunchedEffect
        onReloadSettings(fresh)
        wiring.settingsRevision++
    }
}
