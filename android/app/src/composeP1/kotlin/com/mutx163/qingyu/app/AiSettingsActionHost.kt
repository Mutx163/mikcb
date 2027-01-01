package com.mutx163.qingyu.app

import android.app.ActivityManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.DpSize
import com.mutx163.qingyu.*
import com.mutx163.qingyu.R
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.guide.GuidePermissionAction
import com.mutx163.qingyu.pages.live.*
import com.mutx163.qingyu.pages.settings.*
import com.mutx163.qingyu.platform.ai.settingsArguments
import com.mutx163.qingyu.platform.ai.text
import com.mutx163.qingyu.platform.guide.GuidePermissionProbe
import com.mutx163.qingyu.platform.permission.PermissionSystemActions
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog

fun isAiSettingsAction(request: AiUserActionRequest): Boolean = request.pageId in setOf(
    "ai-settings-image", "ai-settings-confirm", "ai-settings-permission", "ai-live-preview", "ai-live-recents", "ai-widget-pin", "ai-class-alarm")

/** Embed in A's current-request UI. Completion comes from selection, permission or native result. */
@Composable
fun AiSettingsActionHost(request: AiUserActionRequest, repository: TimetableRepository, actionToken: Int = 0, onResult: (AiOperationResult) -> Unit) {
    key(request.id, actionToken) { AiSettingsActionBody(request, repository, onResult) }
}

@Composable
private fun AiSettingsActionBody(request: AiUserActionRequest, repository: TimetableRepository, onResult: (AiOperationResult) -> Unit) {
    val context = LocalContext.current
    val arguments = remember(request.id, request.payloadJson) { settingsArguments(request.payloadJson) }
    val currentResult = remember(request.id) { onResult }
    val scope = rememberCoroutineScope()
    var launched by rememberSaveable(request.id) { mutableStateOf(false) }
    var waiting by rememberSaveable(request.id) { mutableStateOf(false) }
    var baselineIds by rememberSaveable(request.id) { mutableStateOf(intArrayOf()) }
    fun cancel() = currentResult(AiOperationResult.Cancelled("settings_action_cancelled"))
    fun authorized(): Boolean {
        val denied = request.authorize?.invoke() ?: return true
        currentResult(denied)
        return false
    }
    fun committed(result: AiOperationResult.Completed) {
        request.recordCommitted?.invoke(result)
        currentResult(result)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) { cancel(); return@rememberLauncherForActivityResult }
        currentResult(AiOperationResult.Completed(MiniJson.encode(mapOf("uri" to uri.toString()))))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.isNotEmpty() && (if (arguments["grantMode"] == "any") grants.values.any { it } else grants.values.all { it })) currentResult(AiOperationResult.Completed("permission_granted"))
        else currentResult(AiOperationResult.Cancelled("permission_denied"))
    }
    fun widgetIds(): IntArray {
        val provider = requireNotNull(WidgetProviderCatalog.providerClass(arguments.text("type")))
        return AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, provider))
    }
    fun permissionGranted(): Boolean {
        val target = arguments["target"] as? String ?: return false
        if (target == "exact_alarm") return WidgetSystemActions.canScheduleExactAlarms(context)
        val state = GuidePermissionProbe.probe(context)
        return when (target) {
            "notification" -> state.notification == true
            "dnd" -> state.doNotDisturbAccess == true
            "accessibility" -> state.keepAliveAccessibility == true
            "battery" -> state.batteryUnrestricted == true
            else -> false
        }
    }
    LaunchedEffect(request.id, waiting) {
        if (!waiting) return@LaunchedEffect
        while (true) {
            if (request.pageId == "ai-widget-pin") {
                val added = widgetIds().filter { it !in baselineIds }
                if (added.isNotEmpty()) {
                    committed(AiOperationResult.Completed(MiniJson.encode(mapOf("widgetIds" to added))))
                    return@LaunchedEffect
                }
            }
            if (request.pageId == "ai-settings-permission" && permissionGranted()) {
                currentResult(AiOperationResult.Completed("permission_granted"))
                return@LaunchedEffect
            }
            delay(750)
        }
    }
    LaunchedEffect(request.id) {
        if (launched) return@LaunchedEffect
        if (!authorized()) return@LaunchedEffect
        if (request.pageId == "ai-class-alarm") {
            launched = true
            try {
                val activity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().first()
                if (arguments["action"] == "open_clock") {
                    check(SystemAlarmHelper.fireShowAlarms(activity)) { "system_clock_unavailable" }
                    committed(AiOperationResult.Completed(MiniJson.encode(mapOf("status" to "clock_opened"))))
                    return@LaunchedEffect
                }
                check(repository.snapshot.activeProfileId == request.profileId) { "settings_profile_changed" }
                val plan = ClassAlarmOperation.plan(repository.snapshot, arguments.text("courseId"), java.time.LocalDate.parse(arguments.text("date")),
                    (arguments["leadMinutes"] as Number).toInt(), (arguments["minuteOfDay"] as? Number)?.toInt(), java.time.LocalDateTime.now())
                check(plan.hour == (arguments["hour"] as Number).toInt() && plan.minute == (arguments["minute"] as Number).toInt() &&
                    plan.label == arguments["label"] && plan.repeatDays.map { it.toLong() } == (arguments["repeatDays"] as List<*>).map { (it as Number).toLong() }) { "class_alarm_changed_confirm_again" }
                val label = activity.applicationInfo.loadLabel(context.packageManager).toString() + " · " + plan.label
                val outcome = SystemAlarmHelper.fireSetAlarm(activity, plan.hour, plan.minute, label, false, plan.repeatDays)
                check(outcome.launched) { "system_clock_unavailable" }
                committed(AiOperationResult.Completed(MiniJson.encode(mapOf("status" to "clock_save_screen_opened", "saved" to null, "systemSaveVerifiable" to false))))
            } catch (error: Exception) {
                if (error is java.util.concurrent.CancellationException) throw error
                currentResult(AiOperationResult.Failed("class_alarm_failed", error.message ?: "class_alarm_failed"))
            }
            return@LaunchedEffect
        }
        if (request.pageId == "ai-settings-image") { launched = true; picker.launch("image/*") }
        if (request.pageId == "ai-settings-permission" && arguments["permissions"] is List<*>) {
            val permissions = (arguments["permissions"] as List<*>).map { it as String }
            if (if (arguments["grantMode"] == "any") PermissionSystemActions.anyGranted(context, *permissions.toTypedArray()) else permissions.all { PermissionSystemActions.isGranted(context, it) }) {
                currentResult(AiOperationResult.Completed("permission_granted")); return@LaunchedEffect
            }
            launched = true
            permission.launch(permissions.toTypedArray())
        }
    }
    if (request.pageId == "ai-settings-image" || request.pageId == "ai-class-alarm") return
    if (request.pageId == "ai-settings-permission" && arguments["permissions"] is List<*>) return
    val resetScope = (arguments["arguments"] as? Map<*, *>)?.get("scope") as? String
    val confirmationBody = SettingsResetScope.entries.firstOrNull { it.arg == resetScope }?.confirmBody?.text
        ?: if (arguments["target"] == "accessibility") LiveKeepAliveStrings.keepAliveConfirmBody.text else (arguments["detail"] as? String ?: request.title)
    GlassDialog(show = true, title = request.title, summary = confirmationBody,
        insideMargin = DpSize(16.dp, 16.dp),
        backdrop = LocalQingyuPageBackdrop.current, onDismissRequest = ::cancel) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(text = SettingsStringsExt4.cancelAction.text, modifier = Modifier.weight(1f), onClick = ::cancel)
            Button(enabled = !waiting, modifier = Modifier.weight(1f), onClick = {
                scope.launch {
                    try {
                        if (!authorized()) return@launch
                        when (request.pageId) {
                            "ai-settings-confirm" -> currentResult(AiOperationResult.Completed("confirmed"))
                            "ai-settings-permission" -> {
                                if (permissionGranted()) { currentResult(AiOperationResult.Completed("permission_granted")); return@launch }
                                val target = arguments.text("target")
                                if (target == "exact_alarm") {
                                    check(WidgetSystemActions.requestScheduleExactAlarm(context) != "failed") { "permission_page_unavailable" }
                                    waiting = true
                                    return@launch
                                }
                                val action = when (target) {
                                    "notification" -> GuidePermissionAction.Notification
                                    "dnd" -> GuidePermissionAction.DoNotDisturbAccess
                                    "accessibility" -> GuidePermissionAction.KeepAliveAccessibility
                                    "battery" -> GuidePermissionAction.Battery
                                    else -> error("unknown_permission_target")
                                }
                                GuidePermissionProbe.open(context, action)
                                waiting = true
                            }
                            "ai-widget-pin" -> {
                                baselineIds = widgetIds()
                                check(WidgetSystemActions.requestPinWidget(context, arguments.text("type")) == "requested") { "widget_pin_not_requested" }
                                waiting = true
                            }
                            "ai-live-recents" -> currentResult(AiOperationResult.Completed("confirmed"))
                            "ai-live-preview" -> {
                                val duringEnd = arguments["duringEnd"] as Boolean
                                val trigger = LiveTestTrigger(context, repository, repository::settingsJson) { key ->
                                    context.getString(if (key == com.mutx163.qingyu.widgetdata.MILESTONE_RECENT_END_LABEL_KEY)
                                        R.string.milestone_recent_end else R.string.milestone_next_start) }
                                if (arguments["start"] == false) {
                                    trigger.cancelStagePreview()
                                    committed(AiOperationResult.Completed("preview_stopped"))
                                    return@launch
                                }
                                val settings = repository.settingsJson()
                                val display = if (duringEnd) LiveDisplayCodec.readDuringEnd(settings) else LiveDisplayCodec.readBeforeClass(settings)
                                when (val result = trigger.startStagePreview(duringEnd, display)) {
                                    is LiveTestTrigger.Outcome.Started -> {
                                        committed(AiOperationResult.Completed("preview_notification_posted"))
                                        trigger.moveTaskToBack()
                                    }
                                    else -> currentResult(AiOperationResult.Failed("preview_failed", result.toString()))
                                }
                            }
                        }
                    } catch (error: Exception) {
                        if (error is java.util.concurrent.CancellationException) throw error
                        currentResult(AiOperationResult.Failed("settings_action_failed", error.message ?: "settings_action_failed"))
                    }
                }
            }) { Text(SettingsStrings.confirmAction.text) }
        }
    }
}
