package com.mutx163.qingyu.platform.ai

import android.content.Context
import android.os.Build
import com.mutx163.qingyu.TodayWidgetSupport
import com.mutx163.qingyu.WidgetSystemActions
import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.live.LiveSnapshotSyncRegistry
import com.mutx163.qingyu.pages.settings.*
import com.mutx163.qingyu.pages.NavigationBackPrefs
import com.mutx163.qingyu.pages.BackAnimationMode
import com.mutx163.qingyu.pages.BackExitDirection

fun createAiSettingsTools(context: Context, repository: TimetableRepository, host: AiHostActions,
    holidayLogs: () -> List<com.mutx163.qingyu.calendar.HolidayLogLine> = { emptyList() },
    runtimeRefresh: (Context, TimetableRepository) -> Unit = ::refreshSettingsRuntime,
    operations: SettingsOperations = SettingsOperations(repository),
): List<AiToolProvider> {
    synchronized(settingsPreviews) {
        settingsPreviews[repository]?.get()?.takeUnless { it === operations }?.retire()
        settingsPreviews[repository] = java.lang.ref.WeakReference(operations)
    }
    return listOf(AiSettingsTools(context.applicationContext, repository, operations, runtimeRefresh),
        AiAppearanceTools(context.applicationContext, repository, host, operations, runtimeRefresh),
        AiWeatherHolidayTools(context.applicationContext, repository, host, holidayLogs),
        AiLiveWidgetTools(context.applicationContext, repository, host), AiClassAlarmTools(repository, host))
}

private val settingsPreviews = java.util.WeakHashMap<TimetableRepository, java.lang.ref.WeakReference<SettingsOperations>>()
internal fun aiSettingsPreviewBaseline(repository: TimetableRepository): Map<String, Any?>? =
    synchronized(settingsPreviews) { settingsPreviews[repository]?.get() }?.previewBaseline()

/** A calls this on Stop, Clear and final session disposal, before discarding its operation scope. */
fun cancelAiSettingsPreview(repository: TimetableRepository, localOnly: Boolean = false, revokedGrant: String? = null): Result<Unit> = runCatching {
    synchronized(settingsPreviews) { settingsPreviews[repository]?.get() }?.cancelPreview(localOnly, revokedGrant)
    Unit
}

internal fun settingsToolName(id: String): String = "settings_set_" + id.replace('.', '_').lowercase()

internal fun settingsSchema(properties: Map<String, Any?> = emptyMap(), required: List<String> = properties.keys.toList()): String =
    MiniJson.encode(mapOf("type" to "object", "properties" to properties,
        "required" to required, "additionalProperties" to false))

internal fun settingValueSchema(row: SettingsRow): Map<String, Any?> {
    if (row.switchValue != null) return mapOf("type" to "boolean")
    if (row.options.isNotEmpty()) return mapOf("type" to "string", "enum" to row.options.map { it.id })
    row.slider?.let { return mapOf("type" to "number", "minimum" to it.min, "maximum" to it.max) }
    return mapOf("type" to "string")
}

internal fun settingsArguments(json: String): Map<String, Any?> {
    val parsed = MiniJson.parse(json)
    require(parsed is Map<*, *> && parsed.keys.all { it is String }) { "object_required" }
    @Suppress("UNCHECKED_CAST")
    return parsed as Map<String, Any?>
}

internal fun Map<String, Any?>.text(key: String): String =
    (get(key) as? String)?.takeIf { it.isNotBlank() } ?: error("missing_$key")

internal fun settingsDefinition(name: String, description: String, properties: Map<String, Any?> = emptyMap(),
    required: List<String> = properties.keys.toList(), scope: AiCapabilityScope = AiCapabilityScope.APP,
    mutating: Boolean = true,
    permissions: Set<AiDataPermission> = setOf(AiDataPermission.READ_SETTINGS),
    actionAccess: Map<String, AiToolAccess> = emptyMap(),
    identityUsesProfile: (Map<*, *>) -> Boolean = { false },
    requiresActiveProfile: (Map<*, *>) -> Boolean = { scope == AiCapabilityScope.PROFILE },
) = AiToolDefinition(name, description, settingsSchema(properties, required), scope, mutating,
    AiToolAccess(permissions + if (mutating) setOf(AiDataPermission.WRITE) else emptySet(), mutating), actionAccess, identityUsesProfile, requiresActiveProfile)

internal val settingsValueSchema = mapOf("anyOf" to listOf(
    mapOf("type" to "boolean"), mapOf("type" to "number"), mapOf("type" to "string"),
    mapOf("type" to "array", "items" to mapOf("type" to "string"))))

internal suspend fun settingsInteraction(host: AiHostActions, context: AiExecutionContext,
    kind: AiUserActionKind, pageId: String, title: String, payload: Map<String, Any?> = emptyMap()): AiOperationResult {
    context.checkpoint()?.let { return it }
    val result = host.perform(AiUserActionRequest(context.operationId + ":" + pageId + ":" + java.util.UUID.randomUUID(), kind, pageId, title, MiniJson.encode(payload), context.profileId))
    if (result is AiOperationResult.Completed && kotlin.coroutines.coroutineContext[AiOperationCommitState]?.committed == result) return result
    context.checkpoint()?.let { return it }
    return result
}

internal fun refreshSettingsRuntime(context: Context, repository: TimetableRepository) {
    com.mutx163.qingyu.LiveUpdateScheduler.syncTimetable(context, repository)
    com.mutx163.qingyu.app.AiLivePreviewRefresh.refresh(context, repository)
    TodayWidgetSupport.updateAll(context)
    WidgetSystemActions.rescheduleRefresh(context)
}

internal suspend fun AiOperationResult.refreshSettingsAfterCommit(context: Context, repository: TimetableRepository,
    runtimeRefresh: (Context, TimetableRepository) -> Unit,
): AiOperationResult {
    if (this !is AiOperationResult.Completed) return this
    val facts = MiniJson.parse(text) as Map<*, *>
    val refreshError = try {
        runtimeRefresh(context, repository)
        null
    } catch (cancelled: java.util.concurrent.CancellationException) { throw cancelled }
    catch (failure: Exception) { failure.message ?: failure.javaClass.simpleName }
    val result = AiOperationResult.Completed(MiniJson.encode(facts + mapOf(
        "status" to if (refreshError == null) "completed" else "partially_completed",
        "runtimeRefreshed" to (refreshError == null)) +
        if (refreshError == null) emptyMap() else mapOf("runtimeRefreshError" to refreshError)))
    kotlin.coroutines.coroutineContext[AiOperationCommitState]?.record(result)
    return result
}

class AiSettingsTools(private val context: Context, private val repository: TimetableRepository,
    private val operations: SettingsOperations = SettingsOperations(repository),
    private val runtimeRefresh: (Context, TimetableRepository) -> Unit = ::refreshSettingsRuntime,
) : AiToolProvider {
    private val navigation = NavigationBackPrefs(context)
    private fun backRows(): List<SettingsRow> = SettingsGeneralPage.spec(SettingsPageState(navigationBack = NavigationBackState(
        supportsPredictiveBack = com.mutx163.qingyu.pages.PredictiveBackController.supportsPredictiveBack, enablePredictiveBack = navigation.enablePredictiveBack,
        enableSwipeBack = navigation.enableSwipeBack,
        animationMode = when (navigation.backAnimationMode) {
            BackAnimationMode.Miuix -> NavigationBackState.MODE_MIUIX
            BackAnimationMode.None -> NavigationBackState.MODE_NONE
            BackAnimationMode.Scale -> NavigationBackState.MODE_SCALE
            BackAnimationMode.Expansion -> NavigationBackState.MODE_EXPANSION
        }, exitDirection = when (navigation.backExitDirection) {
            BackExitDirection.FollowGesture -> NavigationBackState.DIR_FOLLOW
            BackExitDirection.AlwaysRight -> NavigationBackState.DIR_RIGHT
            BackExitDirection.AlwaysLeft -> NavigationBackState.DIR_LEFT
        }))).nodes.flattenedSettingsRows().filter { it.id.startsWith("general.back.") }
    private fun rows() = SettingsOperationCatalog.rows(operations.read(), Build.VERSION.SDK_INT >= 34)
    private fun rowScope(row: SettingsRow): AiCapabilityScope {
        val model = operations.read()
        val baseline = if (row.switchValue != null) SettingsOperationCatalog.assign(model, row.copy(enabled = true), row.switchValue) else model
        return if (SettingsOperationCatalog.changedKeys(baseline, row).all { it in AppGlobalSettingsStore.KEYS })
            AiCapabilityScope.APP else AiCapabilityScope.PROFILE
    }

    private fun completeRows() = SettingsOperationCatalog.allRows(Build.VERSION.SDK_INT >= 34)
    private fun operationUsesProfile(arguments: Map<*, *>): Boolean = completeRows().firstOrNull { it.id == arguments["operationId"] }
        ?.let { rowScope(it) == AiCapabilityScope.PROFILE } == true
    private fun completeBackRows() = SettingsGeneralPage.spec(SettingsPageState(navigationBack = NavigationBackState(
        supportsPredictiveBack = com.mutx163.qingyu.pages.PredictiveBackController.supportsPredictiveBack,
        animationMode = NavigationBackState.MODE_SCALE))).nodes.flattenedSettingsRows().filter { it.id.startsWith("general.back.") }
    override fun definitions(context: AiExecutionContext): List<AiToolDefinition> = listOf(
        settingsDefinition("settings_update", "Set one explicit page operation. Read settings for its values and prerequisites; satisfy prerequisites first in the same request.", mapOf(
            "operationId" to mapOf("type" to "string", "enum" to (completeRows() + completeBackRows()).map { it.id }),
            "value" to settingsValueSchema), identityUsesProfile = ::operationUsesProfile, requiresActiveProfile = ::operationUsesProfile),
        settingsDefinition("settings_read_app", "Read app-wide settings, available choices, menu and dock order", mutating = false),
        settingsDefinition("settings_read_profile", "Read current profile display settings and available choices", mutating = false, scope = AiCapabilityScope.PROFILE),
        settingsDefinition("settings_arrange_navigation", "Add or remove menu/dock entries by ID, order relative to another ID, set full order, or reset defaults", mapOf(
            "area" to mapOf("type" to "string", "enum" to listOf("menu", "dock")),
            "action" to mapOf("type" to "string", "enum" to listOf("add", "remove", "before", "after", "order", "reset")),
            "id" to mapOf("type" to "string"), "relativeTo" to mapOf("type" to "string"),
            "order" to mapOf("type" to "array", "items" to mapOf("type" to "string"))), listOf("area", "action")),
        settingsDefinition("settings_set_dock_icon", "Set the dock button icon; an empty name restores the default plus icon",
            mapOf("name" to mapOf("type" to "string"))),
    )

    override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
        return try {
            context.checkpoint()?.let { return it }
            val operationId = if (name == "settings_update") arguments.text("operationId") else null
            val back = backRows().firstOrNull { it.id == operationId }
            if (back != null) {
                val value = arguments["value"]
                if (back.switchValue != null) require(value is Boolean) { "boolean_required" }
                if (back.options.isNotEmpty()) require(back.options.any { it.id == value }) { "invalid_option" }
                return context.commit {
                when (back.id) {
                    SettingsGeneralPage.ROW_BACK_PREDICTIVE -> navigation.enablePredictiveBack = value as Boolean
                    SettingsGeneralPage.ROW_BACK_SWIPE -> navigation.enableSwipeBack = value as Boolean
                    SettingsGeneralPage.ROW_BACK_ANIMATION -> navigation.backAnimationMode = when (value) {
                        NavigationBackState.MODE_MIUIX -> BackAnimationMode.Miuix
                        NavigationBackState.MODE_NONE -> BackAnimationMode.None
                        NavigationBackState.MODE_EXPANSION -> BackAnimationMode.Expansion
                        else -> BackAnimationMode.Scale
                    }
                    SettingsGeneralPage.ROW_BACK_EXIT_DIRECTION -> navigation.backExitDirection = when (value) {
                        NavigationBackState.DIR_FOLLOW -> BackExitDirection.FollowGesture
                        NavigationBackState.DIR_RIGHT -> BackExitDirection.AlwaysRight
                        else -> BackExitDirection.AlwaysLeft
                    }
                }
                repository.notifyStateChanged()
                AiOperationResult.Completed("Navigation preferences saved")
                }
            }
            if (name == "settings_read_app" || name == "settings_read_profile") {
                val app = name == "settings_read_app"
                val values = rows().filter { (rowScope(it) == AiCapabilityScope.APP) == app } + if (app) backRows() else emptyList()
                val result = mapOf("rows" to values.map { mapOf("id" to it.id, "tool" to "settings_update",
                    "operationId" to it.id, "title" to it.title, "enabled" to it.enabled, "value" to (it.switchValue ?: it.sliderValue ?: it.selectedOptionId ?: it.value),
                    "valueSchema" to settingValueSchema(it), "options" to it.options.map { option -> mapOf("id" to option.id, "label" to option.label) }) })
                if (!app) return AiOperationResult.Completed(MiniJson.encode(result))
                return AiOperationResult.Completed(MiniJson.encode(result + mapOf(
                "menu" to operations.read().homeGridMenuActions, "dock" to operations.read().glassDockActions,
                "menuCandidates" to SettingsHomeNavigationPage.catalog(false).filter { it.visible(false) }.map { it.id },
                "dockCandidates" to DockCategory.entries.flatMap { SettingsGlassDockEditorPage.candidates(it, emptyList(), false) }.map { it.id } + listOf("day", "week"),
                "icons" to GlassDockIconCatalog.names)))
            }
            return context.commit {
            operations.update(context.profileId, context.grantId) { model ->
                if (name == "settings_arrange_navigation") {
                    val order = arguments["order"] as? List<*>
                    require(order == null || order.all { it is String }) { "invalid_order" }
                    return@update SettingsOperationCatalog.arrange(model, arguments.text("area"), arguments.text("action"),
                        arguments["id"] as? String, arguments["relativeTo"] as? String, order?.map { it as String })
                }
                if (name == "settings_set_dock_icon") {
                    val icon = arguments["name"] as? String ?: error("missing_name")
                    require(icon.isEmpty() || icon in GlassDockIconCatalog.names) { "invalid_icon" }
                    return@update model.copy(glassDockButtonIconName = icon.ifEmpty { null })
                }
                val row = SettingsOperationCatalog.rows(model, Build.VERSION.SDK_INT >= 34).firstOrNull { it.id == operationId }
                    ?: error("unknown_settings_tool")
                SettingsOperationCatalog.assign(model, row, arguments["value"])
            }
            AiOperationResult.Completed(MiniJson.encode(mapOf("settingsSaved" to true, "runtimeRefreshed" to false)))
            }.refreshSettingsAfterCommit(this.context, repository, runtimeRefresh)
        } catch (error: Exception) {
            if (error is java.util.concurrent.CancellationException) throw error
            AiOperationResult.Failed("settings_failed", error.message ?: "settings_failed")
        }
    }
}
