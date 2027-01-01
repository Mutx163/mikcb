package com.mutx163.qingyu.platform.ai

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import com.mutx163.qingyu.*
import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.live.*
import com.mutx163.qingyu.platform.*
import com.mutx163.qingyu.platform.permission.PermissionSystemActions

class AiLiveWidgetTools(private val androidContext: Context, private val repository: TimetableRepository,
    private val host: AiHostActions) : AiToolProvider {
    private val operations = SettingsOperations(repository)
    private fun display(duringEnd: Boolean): LiveDisplayState = if (duringEnd)
        LiveDisplayCodec.readDuringEnd(repository.settingsJson()) else LiveDisplayCodec.readBeforeClass(repository.settingsJson())
    private fun timing() = LiveDisplayCodec.readReminderTiming(repository.settingsJson())

    private fun displayOperations() = listOf(false, true).flatMap { during ->
        LiveOperationCatalog.display(LiveDisplayState(), during, true).map { (if (during) "during." else "before.") + it.id }
    } + ReminderOperationCatalog.timing(ReminderTimingState(), true).map { "timing." + it.id }

    override fun definitions(context: AiExecutionContext): List<AiToolDefinition> = listOf(
            settingsDefinition("live_update", "Set an explicit island display or reminder timing operation. live_settings_read returns values, choices and current prerequisites. Change prerequisite switches first, then call this tool again in the same request.", mapOf(
                "operationId" to mapOf("type" to "string", "enum" to displayOperations()), "value" to settingsValueSchema), scope = AiCapabilityScope.PROFILE, identityUsesProfile = { true }),
            settingsDefinition("live_settings_read", "Read before-class, during/end display and reminder timing settings",
                mutating = false, scope = AiCapabilityScope.PROFILE),
            settingsDefinition("live_display_reset", "Restore before-class or during/end display defaults after confirmation", mapOf(
                "duringEnd" to mapOf("type" to "boolean")), scope = AiCapabilityScope.PROFILE, identityUsesProfile = { true }),
            settingsDefinition("live_detail_reset", "Restore default expanded detail fields and order", mapOf("duringEnd" to mapOf("type" to "boolean")), scope = AiCapabilityScope.PROFILE, identityUsesProfile = { true }),
            settingsDefinition("live_clear_image", "Clear only the label logo or expanded custom image", mapOf(
                "duringEnd" to mapOf("type" to "boolean"), "target" to mapOf("type" to "string", "enum" to listOf("logo", "expanded"))), scope = AiCapabilityScope.PROFILE, identityUsesProfile = { true }),
            settingsDefinition("live_pick_image", "Pick and save an island label logo or expanded icon", mapOf(
                "duringEnd" to mapOf("type" to "boolean"), "target" to mapOf("type" to "string", "enum" to listOf("logo", "expanded"))), scope = AiCapabilityScope.PROFILE, identityUsesProfile = { true }),
            settingsDefinition("live_preview", "Start or stop the real notification stage preview, waiting for native notification acknowledgement", mapOf(
                "duringEnd" to mapOf("type" to "boolean"), "start" to mapOf("type" to "boolean")), scope = AiCapabilityScope.PROFILE, permissions = setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.READ_TIMETABLE), identityUsesProfile = { true }),
            settingsDefinition("live_permission", "Open an existing notification, DND, accessibility, battery or exact-alarm permission flow; user grants access",
                mapOf("target" to mapOf("type" to "string", "enum" to listOf("notification", "dnd", "accessibility", "battery", "exact_alarm"))), scope = AiCapabilityScope.INTERACTION),
            settingsDefinition("live_hide_recents", "Set whether the app is hidden in recent tasks explicitly", mapOf("enabled" to mapOf("type" to "boolean"))),
            settingsDefinition("widget_read", "Read all widget types, desktop instances and their timetable bindings", mutating = false, permissions = setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.READ_TIMETABLE)),
            settingsDefinition("widget_bind_profile", "Bind an existing today-course widget to a profile; empty profileId follows the active profile", mapOf(
                "widgetId" to mapOf("type" to "integer"), "profileId" to mapOf("type" to "string")), permissions = setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.READ_TIMETABLE)),
            settingsDefinition("widget_preview", "View the existing real preview for a widget type", mapOf("type" to mapOf("type" to "string", "enum" to WidgetProviderCatalog.all.map { it.first })), scope = AiCapabilityScope.INTERACTION, mutating = false, permissions = setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.READ_TIMETABLE)),
            settingsDefinition("widget_add", "Request adding a widget to the desktop, await user confirmation and verify a real new widget instance", mapOf(
                "type" to mapOf("type" to "string", "enum" to WidgetProviderCatalog.all.map { it.first })), scope = AiCapabilityScope.INTERACTION, permissions = setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.READ_TIMETABLE)),
            settingsDefinition("widget_refresh", "Refresh existing widgets and reschedule their next refresh", permissions = setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.READ_TIMETABLE)),
        )

    override suspend fun execute(toolName: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
        return try {
            val arguments = context.settingsArguments(argumentsJson)
            context.checkpoint()?.let { return it }
            val name = if (toolName == "live_update") "live_" + arguments.text("operationId").replace('.', '_') else toolName
            if (name == "live_settings_read") return AiOperationResult.Completed(MiniJson.encode(mapOf(
                "before" to LiveDisplayCodec.beforeClassPatch(display(false)), "duringEnd" to LiveDisplayCodec.duringEndPatch(display(true)),
                "timing" to LiveDisplayCodec.reminderTimingPatch(timing()),
                "operations" to listOf(false, true).flatMap { during -> LiveOperationCatalog.display(display(during), during).map {
                    mapOf("operationId" to (if (during) "during." else "before.") + it.id, "title" to it.title, "valueSchema" to it.schema)
                } } + ReminderOperationCatalog.timing(timing()).map { mapOf("operationId" to "timing." + it.id, "title" to it.title, "valueSchema" to it.schema) })))
            if (name == "widget_read") return AiOperationResult.Completed(MiniJson.encode(mapOf(
                "types" to WidgetProviderCatalog.all.map { it.first },
                "profiles" to repository.snapshot.profiles.map { mapOf("id" to it.id, "name" to it.name) },
                "instances" to WidgetSystemActions.listTodayWidgetInstances(androidContext).map { mapOf(
                    "id" to it.appWidgetId, "type" to it.widgetType, "profileId" to it.boundProfileId) })))
            if (name == "widget_bind_profile") {
                val widgetId = arguments["widgetId"] as? Number ?: error("widget_id_required")
                require(widgetId.toDouble() == widgetId.toInt().toDouble()) { "integer_required:widgetId" }
                val id = widgetId.toInt()
                require(WidgetSystemActions.listTodayWidgetInstances(androidContext).any { it.appWidgetId == id }) { "widget_not_found" }
                val profileId = (arguments["profileId"] as? String ?: error("profile_required")).ifEmpty { null }
                require(profileId == null || repository.snapshot.profiles.any { it.id == profileId }) { "profile_not_found" }
                return context.commit {
                WidgetSystemActions.setWidgetBinding(androidContext, id, profileId)
                check(WidgetSystemActions.listTodayWidgetInstances(androidContext).any { it.appWidgetId == id && it.boundProfileId == profileId }) { "binding_save_failed" }
                AiOperationResult.Completed("Widget profile binding saved")
                }
            }
            if (name == "widget_add" || name == "widget_preview") {
                val type = arguments.text("type")
                require(WidgetProviderCatalog.all.any { it.first == type }) { "invalid_widget_type" }
                return settingsInteraction(host, context,
                    if (name == "widget_add") AiUserActionKind.CONFIRM else AiUserActionKind.OPEN_PAGE,
                    if (name == "widget_add") "ai-widget-pin" else "b.homeWidget",
                    if (name == "widget_add") com.mutx163.qingyu.pages.settings.SettingsHomeWidgetPage.spec(com.mutx163.qingyu.pages.settings.SettingsHomeWidgetState()).title else com.mutx163.qingyu.pages.settings.SettingsHomeWidgetPage.spec(com.mutx163.qingyu.pages.settings.SettingsHomeWidgetState()).title, mapOf("type" to type))
            }
            if (name == "live_permission") return settingsInteraction(host, context, AiUserActionKind.REQUEST_PERMISSION,
                "ai-settings-permission", LiveKeepAliveStrings.liveKeepAliveTitle.text, mapOf("target" to arguments.text("target")))
            if (name == "live_preview") return settingsInteraction(host, context, AiUserActionKind.CONFIRM, "ai-live-preview",
                DisplaySettingsStrings.islandPreviewTitle.text, mapOf("duringEnd" to (arguments["duringEnd"] as? Boolean ?: error("boolean_required")),
                    "start" to (arguments["start"] as? Boolean ?: error("boolean_required"))))
            if (name == "live_hide_recents") {
                val enabled = arguments["enabled"] as? Boolean ?: error("boolean_required")
                val confirmation = settingsInteraction(host, context, AiUserActionKind.CONFIRM, "ai-live-recents",
                    LiveKeepAliveStrings.hideFromRecentsTitle.text, mapOf("enabled" to enabled))
                if (confirmation !is AiOperationResult.Completed) return confirmation
                return context.commit {
                    operations.savePatch(context.profileId, mapOf("liveHideFromRecents" to enabled))
                    val applied = runCatching {
                        check(androidContext.getSharedPreferences("native_runtime_prefs", Context.MODE_PRIVATE)
                            .edit().putBoolean("hide_from_recents", enabled).commit()) { "recents_runtime_save_failed" }
                        androidContext.getSystemService(android.app.ActivityManager::class.java).appTasks.forEach { it.setExcludeFromRecents(enabled) }
                    }
                    AiOperationResult.Completed(MiniJson.encode(mapOf("settingsSaved" to true, "enabled" to enabled,
                        "runtimeApplied" to applied.isSuccess, "runtimeFailure" to applied.exceptionOrNull()?.message)))
                }
            }
            if (name == "widget_refresh") {
                return context.commit {
                    refreshSettingsRuntime(androidContext, repository)
                    AiOperationResult.Completed("Desktop widgets refreshed")
                }
            }
            if (name.startsWith("live_timing_")) {
                val before = timing()
                val field = ReminderOperationCatalog.timing(before).firstOrNull { "live_timing_${it.id}" == name } ?: error("reminder_field_unavailable")
                val next = field.apply(before, arguments["value"])
                if ((next.liveEnableBeforeClass || next.liveEnableDuringClass) && !PermissionSystemActions.notificationsGranted(androidContext)) {
                    val result = settingsInteraction(host, context, AiUserActionKind.REQUEST_PERMISSION, "ai-settings-permission", ReminderTimingStrings.beforeClassReminderTitle.text,
                        mapOf("permissions" to listOf(Manifest.permission.POST_NOTIFICATIONS)))
                    if (result !is AiOperationResult.Completed) return result
                }
                return context.commit {
                operations.savePatch(context.profileId, SettingsOperations.changedFields(
                    LiveDisplayCodec.reminderTimingPatch(before), LiveDisplayCodec.reminderTimingPatch(next)))
                if (!next.livePromoteDuringClass && (LiveCourseTestSessions.current() != null || LiveUpdateScheduler.selfCheckActive)) {
                    LiveCourseTestSessions.clear()
                    LiveUpdateScheduler.suspendScheduleTriggers(androidContext, 0)
                    LiveUpdateScheduler.stopRunningLiveUpdate(androidContext)
                }
                refreshSettingsRuntime(androidContext, repository)
                AiOperationResult.Completed("Reminder timing saved")
                }
            }
            return editDisplay(name, arguments, context)
        } catch (error: Exception) {
            if (error is java.util.concurrent.CancellationException) throw error
            AiOperationResult.Failed("live_widget_failed", error.message ?: "live_widget_failed")
        }
    }

    private suspend fun editDisplay(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
        val duringEnd = when {
            name.startsWith("live_during_") -> true
            name.startsWith("live_before_") -> false
            else -> arguments["duringEnd"] as? Boolean ?: error("stage_required")
        }
        val before = display(duringEnd)
        var createdImage: String? = null
        try {
        val next = when (name) {
            "live_display_reset" -> {
                val confirmed = settingsInteraction(host, context, AiUserActionKind.CONFIRM, "ai-settings-confirm",
                    com.mutx163.qingyu.pages.settings.SettingsStringsExt4.settingsResetDefaultsConfirmTitle.text, mapOf("duringEnd" to duringEnd))
                if (confirmed !is AiOperationResult.Completed) return confirmed
                before.resetDisplayDefaults()
            }
            "live_detail_reset" -> {
                require(!duringEnd || !before.duringEndFollowBeforeClass) { "display_follows_before" }
                before.withExpandedDetailFields(LiveDisplayLogic.resetDetailFields())
            }
            "live_clear_image" -> {
                require(!duringEnd || !before.duringEndFollowBeforeClass) { "display_follows_before" }
                when (arguments.text("target")) {
                    "logo" -> {
                        require(before.enableMiuiIslandLabelImage && before.miuiIslandLabelStyle == MiuiIslandLabelStyle.ICON_AND_TEXT) { "logo_unavailable" }
                        before.withMiuiIslandLabelLogoPath(null)
                    }
                    "expanded" -> {
                        require(before.miuiIslandExpandedIconMode == MiuiIslandExpandedIconMode.CUSTOM_IMAGE) { "expanded_image_unavailable" }
                        before.withMiuiIslandExpandedIconPath(null)
                    }
                    else -> error("invalid_image_target")
                }
            }
            "live_pick_image" -> {
                require(!duringEnd || !before.duringEndFollowBeforeClass) { "display_follows_before" }
                val target = arguments.text("target")
                require(target == "logo" || target == "expanded") { "invalid_image_target" }
                require(target != "logo" || (before.enableMiuiIslandLabelImage && before.miuiIslandLabelStyle == MiuiIslandLabelStyle.ICON_AND_TEXT)) { "logo_unavailable" }
                require(target != "expanded" || before.miuiIslandExpandedIconMode == MiuiIslandExpandedIconMode.CUSTOM_IMAGE) { "expanded_image_unavailable" }
                val result = settingsInteraction(host, context, AiUserActionKind.PICK_IMAGE, "ai-settings-image", DisplaySettingsStrings.islandPreviewTitle.text,
                    mapOf("purpose" to "live_$target", "mime" to "image/*"))
                if (result !is AiOperationResult.Completed) return result
                val uri = Uri.parse(settingsArguments(result.text).text("uri"))
                val stored = LiveManagedImageStore.store(androidContext, uri,
                    if (target == "logo") LiveImagePickLogic.LABEL_LOGO_DIR else LiveImagePickLogic.EXPANDED_ICON_DIR,
                    (if (duringEnd) "during_end" else "before_class") + if (target == "logo") "_label_logo" else "_expanded_icon")
                check(stored is LiveImagePickOutcome.Stored) { "image_import_failed" }
                createdImage = stored.path
                if (target == "logo") before.withMiuiIslandLabelLogoPath(stored.path)
                    else before.withMiuiIslandExpandedIconMode(MiuiIslandExpandedIconMode.CUSTOM_IMAGE).withMiuiIslandExpandedIconPath(stored.path)
            }
            else -> {
                val field = LiveOperationCatalog.display(before, duringEnd).firstOrNull {
                    "live_${if (duringEnd) "during" else "before"}_${it.id}" == name } ?: error("display_field_unavailable")
                field.apply(before, arguments["value"])
            }
        }
        if (LiveDisplayLogic.requiresDoNotDisturbAccess(next.beforeClassQuickAction) &&
            !androidContext.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted) {
            val result = settingsInteraction(host, context, AiUserActionKind.REQUEST_PERMISSION, "ai-settings-permission",
                LiveKeepAliveStrings.guideStatusDoNotDisturbAccess.text, mapOf("target" to "dnd"))
            if (result !is AiOperationResult.Completed) return result
        }
        fun patch(state: LiveDisplayState) = if (duringEnd) LiveDisplayCodec.duringEndPatch(state) else LiveDisplayCodec.beforeClassPatch(state)
        return context.commit {
        operations.savePatch(context.profileId, SettingsOperations.changedFields(patch(before), patch(next)) - LiveDisplayCodec.KEY_PROMOTE_DURING_CLASS)
        refreshSettingsRuntime(androidContext, repository)
        AiOperationResult.Completed("Island display settings saved")
        }
        } finally {
            SettingsImageReclaimer.schedule(androidContext, repository, listOfNotNull(createdImage,
                before.miuiIslandLabelLogoPath, before.miuiIslandExpandedIconPath))
        }
    }
}
