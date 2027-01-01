package com.mutx163.qingyu.pages.guide

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.app.AiDomainPageSessions
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.pages.ShellWiring
import com.mutx163.qingyu.pages.ai.AiOperationResult
import com.mutx163.qingyu.pages.shellTimetableMenuPageId
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import top.yukonga.miuix.kmp.basic.SnackbarDuration

@Composable
internal fun MoreFeaturesWithSearch(
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
    repository: com.mutx163.qingyu.app.TimetableRepository,
) {
    var searchOpen by remember { mutableStateOf(false) }
    val snapshot = remember(repository) { mutableStateOf(repository.snapshot) }
    DisposableEffect(repository) {
        val subscription = repository.observe { snapshot.value = it }
        onDispose { subscription.close() }
    }
    val current = snapshot.value
    val activeProfileName = current.profiles.firstOrNull { it.id == current.activeProfileId }?.name
    val activeTimeSchemeName = current.timeSchemes.firstOrNull { it.id == current.activeTimeSchemeId }?.name
    val groups = MoreFeaturesModel.buildDefaultFeatureGroups(
        activeProfileName = activeProfileName,
        activeTimeSchemeName = activeTimeSchemeName,
    )
    val openFeature: (String) -> Unit = { featureId ->
        shellTimetableMenuPageId(featureId)?.let(onOpenPage)
    }

    MoreFeaturesPage(
        activeProfileName = activeProfileName,
        activeTimeSchemeName = activeTimeSchemeName,
        onBack = onBack,
        onOpenSearch = { searchOpen = true },
        onOpenFeature = openFeature,
    )
    if (searchOpen) {
        MoreFeaturesSearchOverlay(
            groups = groups,
            onDismiss = { searchOpen = false },
            onSelectFeature = { featureId ->
                searchOpen = false
                openFeature(featureId)
            },
        )
    }
}

@Composable
internal fun StartupFlowHost(
    repository: com.mutx163.qingyu.app.TimetableRepository,
    onBack: () -> Unit,
    onOpenPage: (String) -> Unit,
) {
    val appSnackbar = LocalAppSnackbar.current

    val context = LocalContext.current
    val snapshot = remember(repository) { mutableStateOf(repository.snapshot) }
    DisposableEffect(repository) {
        val subscription = repository.observe { snapshot.value = it }
        onDispose { subscription.close() }
    }
    // 与 `ShellWiring` 里的 `keyValueStore` 同一个 SharedPreferences 文件（按名字缓存，进程内一份）。
    val preferences = remember(context) { StartupFlowPreferences(PrefsKeyValueStore(context)) }
    val current = snapshot.value
    fun startupState() = AiOperationResult.Completed(MiniJson.encode(mapOf(
        "semesterStartDate" to TimetableSettings.formatSemesterStartDateText(repository.snapshot.settings.semesterStartDate),
        "semesterWeekCount" to repository.snapshot.settings.semesterWeekCount,
        "currentWeek" to repository.snapshot.currentWeek, "onboardingCompleted" to preferences.isOnboardingCompleted(),
    )))
    fun finishStartupFlow(date: String, weeks: Int): AiOperationResult {
        val plan = planStartupSemesterWrite(date, weeks)
            ?: return AiOperationResult.Failed("ai_invalid_parameters", GuideStrings.saveFailed.text)
        val saved = runCatching {
            repository.updateSettings(repository.snapshot.settings.copy(
                semesterStartDate = plan.semesterStartDate, semesterWeekCount = plan.semesterWeekCount,
            ))
            repository.setCurrentWeek(plan.currentWeek)
            preferences.markOnboardingCompletedAndVerify()
        }.getOrDefault(false)
        if (!saved) return AiOperationResult.Failed("startup_save_failed", GuideStrings.saveFailed.text)
        val result = startupState()
        onBack()
        return result
    }
    val startupAction by rememberUpdatedState<suspend (Map<*, *>) -> AiOperationResult>({ args ->
        when (args["action"]) {
            "state" -> startupState()
            "finish" -> finishStartupFlow(args["date"] as String, (args["weeks"] as Number).toInt())
            else -> error("ai_invalid_request")
        }
    })
    val startupSession: suspend (Map<*, *>) -> AiOperationResult = remember { { args -> startupAction(args) } }
    DisposableEffect(startupSession) {
        AiDomainPageSessions.startup = startupSession
        onDispose { if (AiDomainPageSessions.startup === startupSession) AiDomainPageSessions.startup = null }
    }

    StartupFlowPage(
        // 初始值取真仓储：用户在 `b.semester` 改过开学日期/周数，这里必须看到改后的值，
        // 否则「回显」当场就是假的（同一条数据两个入口显示两套值）。
        initialState = StartupFlowState(
            semesterStartDate = TimetableSettings.formatSemesterStartDateText(
                current.settings.semesterStartDate,
            ),
            totalWeeks = current.settings.semesterWeekCount,
            currentWeek = current.currentWeek,
        ),
        onBack = onBack,
        onOpenOldApp = {
            if (!openLegacyApp(context, STARTUP_LEGACY_PACKAGE_CANDIDATES)) {
                appSnackbar.show(GuideStrings.openOldAppFailed.text, duration = SnackbarDuration.Long)
            }
        },
        onGoImportBackup = { onOpenPage("f.backupList") },
        onFinishStartupFlow = { date, weeks ->
            if (finishStartupFlow(date, weeks) is AiOperationResult.Failed) appSnackbar.show(GuideStrings.saveFailed.text)
        },
    )
}

private fun openLegacyApp(context: Context, candidates: List<String>): Boolean {
    val manager = context.packageManager
    for (packageName in candidates) {
        val intent = manager.getLaunchIntentForPackage(packageName) ?: continue
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return true
    }
    return false
}
