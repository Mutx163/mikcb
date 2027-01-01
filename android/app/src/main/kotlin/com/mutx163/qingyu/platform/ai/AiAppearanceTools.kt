package com.mutx163.qingyu.platform.ai

import android.content.Context
import android.net.Uri
import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.settings.*
import com.mutx163.qingyu.pages.import.*
import com.mutx163.qingyu.platform.*
import com.mutx163.qingyu.weather.WallpaperTargetSize
import java.time.LocalDateTime
import java.util.UUID

class AiAppearanceTools(private val androidContext: Context, private val repository: TimetableRepository,
    private val host: AiHostActions, private val operations: SettingsOperations = SettingsOperations(repository),
    private val runtimeRefresh: (Context, TimetableRepository) -> Unit = ::refreshSettingsRuntime,
) : AiToolProvider {
    private val bing = BingWallpaperStore(PrefsKeyValueStore(androidContext))
    private val gallery = BingGalleryDataSource(OkHttpBingGalleryHttp())
    private val downloader = BingGalleryDownloader(ManagedWallpaperStore.directory(androidContext), OkHttpBingGalleryBinaryHttp())
    private val removedHistory = WallpaperHistoryUndoLedger()
    private fun resetUsesProfile(arguments: Map<*, *>): Boolean {
        val reset = SettingsResetScope.entries.firstOrNull { it.arg == arguments["scope"] } ?: return false
        return (reset.fields + reset.clearFlags).any { it !in AppGlobalSettingsStore.KEYS }
    }

    override fun definitions(context: AiExecutionContext): List<AiToolDefinition> = listOf(
        settingsDefinition("appearance_course_recolor", "Recolor the current timetable, replay previous or next scheme, preserving original colors and per-profile history", mapOf(
            "action" to mapOf("type" to "string", "enum" to listOf("new", "previous", "next")),
            "group" to mapOf("type" to "string", "enum" to ImportRandomColorStore.GROUP_OPTIONS),
            "matchingTextColor" to mapOf("type" to "boolean")), listOf("action"), AiCapabilityScope.PROFILE, permissions = setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.READ_TIMETABLE), identityUsesProfile = { true }),
        settingsDefinition("appearance_preview_edit", "Begin live appearance preview, save it, or cancel only assistant-written fields that nobody has changed again", mapOf(
            "action" to mapOf("type" to "string", "enum" to listOf("begin", "save", "cancel"))), scope = AiCapabilityScope.INTERACTION, identityUsesProfile = { true }, requiresActiveProfile = { true }),
        settingsDefinition("appearance_theme_export", "Copy the current theme configuration to the clipboard", scope = AiCapabilityScope.INTERACTION, identityUsesProfile = { true }, requiresActiveProfile = { true }),
        settingsDefinition("appearance_theme_read", "Read saved themes and the current theme export configuration", mutating = false, scope = AiCapabilityScope.INTERACTION),
        settingsDefinition("appearance_theme_edit", "Save, apply, rename, duplicate, delete or import a theme; confirm changes spanning app and profile appearance", mapOf(
            "action" to mapOf("type" to "string", "enum" to listOf("save", "apply", "rename", "duplicate", "delete", "import", "checkpoint")),
            "id" to mapOf("type" to "string"), "name" to mapOf("type" to "string"),
            "config" to mapOf("type" to "object")), listOf("action"), AiCapabilityScope.INTERACTION,
            identityUsesProfile = { it["action"] in setOf("apply", "import", "checkpoint") },
            requiresActiveProfile = { it["action"] in setOf("apply", "import", "checkpoint") }),
        settingsDefinition("appearance_reset", "Restore defaults for a specified scope after confirmation", mapOf(
            "scope" to mapOf("type" to "string", "enum" to SettingsResetScope.entries.map { it.arg })),
            scope = AiCapabilityScope.INTERACTION, identityUsesProfile = ::resetUsesProfile, requiresActiveProfile = ::resetUsesProfile),
        settingsDefinition("appearance_wallpaper", "Read, pick or clear wallpaper, adjust framing, apply or remove history, or undo removal", mapOf(
            "action" to mapOf("type" to "string", "enum" to listOf("read", "pick", "clear", "frame", "history_apply", "history_remove", "history_undo")),
            "key" to mapOf("type" to "string"),
            "x" to mapOf("type" to "number", "minimum" to -1, "maximum" to 1),
            "y" to mapOf("type" to "number", "minimum" to -1, "maximum" to 1),
            "scale" to mapOf("type" to "number", "minimum" to 1, "maximum" to 4)),
            listOf("action"), AiCapabilityScope.PROFILE, identityUsesProfile = { true }, actionAccess = mapOf(
                "read" to AiToolAccess(setOf(AiDataPermission.READ_SETTINGS))) +
                listOf("pick", "clear", "frame", "history_apply", "history_remove", "history_undo").associateWith {
                    AiToolAccess(setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.WRITE), true) }),
        settingsDefinition("appearance_background_color", "Set the solid background color of the current timetable", mapOf("color" to mapOf("type" to "string")), scope = AiCapabilityScope.PROFILE, identityUsesProfile = { true }),
        settingsDefinition("appearance_bing_list", "Refresh and read the Bing daily wallpaper list", mutating = false),
        settingsDefinition("appearance_bing_apply", "Download and apply the Bing image for a date from the current list", mapOf("date" to mapOf("type" to "string")), scope = AiCapabilityScope.PROFILE, identityUsesProfile = { true }),
        settingsDefinition("appearance_bing_auto", "Set daily automatic wallpaper explicitly; enabling immediately applies the latest image",
            mapOf("enabled" to mapOf("type" to "boolean")), scope = AiCapabilityScope.INTERACTION, identityUsesProfile = { it["enabled"] == true }, requiresActiveProfile = { it["enabled"] == true }),
    )

    override suspend fun execute(name: String, argumentsJson: String, context: AiExecutionContext): AiOperationResult {
        return try {
            val arguments = context.settingsArguments(argumentsJson)
            context.checkpoint()?.let { return it }
            if (name == "appearance_course_recolor") return recolor(arguments, context)
            if (name == "appearance_preview_edit") {
                val external = AiAsyncOperationGateway.currentExecutionId() != null
                val action = arguments.text("action")
                return context.commit {
                when (action) {
                    "begin" -> operations.beginPreview(context.profileId, external)
                    "save" -> operations.finishPreview(context.profileId, true)
                    "cancel" -> operations.finishPreview(context.profileId, false)
                    else -> error("invalid_preview_action")
                }
                AiOperationResult.Completed(MiniJson.encode(mapOf("previewAction" to action, "runtimeRefreshed" to false)))
                }.refreshSettingsAfterCommit(androidContext, repository, runtimeRefresh)
            }
            if (name == "appearance_theme_export") {
                val text = MiniJson.encode(SettingsActionDispatcher.themeConfigOf(operations.read()))
                return context.commit {
                androidContext.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(
                    android.content.ClipData.newPlainText(SettingsStrings.appearanceTitle.text, text))
                AiOperationResult.Completed("Current theme configuration copied")
                }
            }
            if (name == "appearance_theme_read") return AiOperationResult.Completed(MiniJson.encode(mapOf(
                "themes" to operations.read().savedThemes, "config" to SettingsActionDispatcher.themeConfigOf(operations.read()))))
            if (name == "appearance_bing_list") {
                val items = gallery.fetch()
                check(items.isNotEmpty()) { "bing_fetch_failed" }
                return AiOperationResult.Completed(MiniJson.encode(items.map { it.toJson() }))
            }
            if (name == "appearance_reset" || (name == "appearance_theme_edit" && (arguments["action"] in listOf("delete", "import") || (arguments["action"] == "apply" && SettingsActionDispatcher.hasThemeModifications(operations.read()))))) {
                val confirmation = settingsInteraction(host, context, AiUserActionKind.CONFIRM, "ai-settings-confirm",
                    SettingsStrings.appearanceTitle.text, mapOf("tool" to name, "arguments" to arguments, "detail" to (
                        when {
                            name == "appearance_theme_edit" && arguments["action"] in listOf("delete", "apply") -> {
                                val themeName = operations.read().savedThemes.firstOrNull { it["id"] == arguments["id"] }?.get("name")?.toString() ?: error("theme_not_found")
                                if (arguments["action"] == "delete") SettingsStrings.themeDeleteConfirmMessage.filled("name", themeName)
                                else SettingsStrings.themeApply.text + " · " + themeName
                            }
                            arguments["action"] == "import" -> SettingsStrings.themeImport.text + "\n" + MiniJson.encode(arguments["config"])
                            else -> MiniJson.encode(arguments)
                        })))
                if (confirmation !is AiOperationResult.Completed) return confirmation
            }
            if (name == "appearance_bing_apply") return applyBing(arguments.text("date"), context)
            if (name == "appearance_bing_auto") {
                val enabled = arguments["enabled"] as? Boolean ?: error("boolean_required")
                if (enabled) return applyBing(null, context, true)
                return context.commit {
                    bing.setAutoApplyEnabled(false)
                    check(!bing.autoApplyEnabled()) { "bing_setting_save_failed" }
                    AiOperationResult.Completed("Automatic wallpaper disabled")
                }
            }
            if (name == "appearance_wallpaper") return wallpaper(arguments, context)
            return context.commit {
            operations.update(context.profileId) { model ->
                when (name) {
                    "appearance_theme_edit" -> {
                        val result = when (arguments.text("action")) {
                            "save" -> SettingsActionDispatcher.saveTheme(model, arguments.text("name"), UUID.randomUUID().toString(), LocalDateTime.now().toString())
                            "apply" -> SettingsActionDispatcher.applySavedTheme(model, arguments.text("id"))
                            "rename" -> SettingsActionDispatcher.renameSavedTheme(model, arguments.text("id"), arguments.text("name"))
                            "duplicate" -> SettingsActionDispatcher.duplicateSavedTheme(model, arguments.text("id"), UUID.randomUUID().toString(), arguments.text("name"), LocalDateTime.now().toString())
                            "delete" -> SettingsActionDispatcher.deleteSavedTheme(model, arguments.text("id"))
                            "checkpoint" -> (SettingsActionDispatcher.dispatch(SettingsActionKind.WRITE_SETTING, null,
                                SettingsActionDispatcher.ROW_THEME_CURRENT_RESET, model) as? SettingsDispatch.Write)?.model
                            "import" -> {
                                val config = arguments["config"] as? Map<*, *> ?: error("config_required")
                                require(config.keys.all { it is String }) { "invalid_config" }
                                @Suppress("UNCHECKED_CAST")
                                val typed = config as Map<String, Any?>
                                require(SettingsActionDispatcher.themeConfigIsUsable(typed)) { "invalid_theme" }
                                SettingsActionDispatcher.applyThemeConfig(model, typed)
                            }
                            else -> error("unknown_theme_action")
                        }
                        requireNotNull(result) { "theme_not_found_or_invalid" }
                    }
                    "appearance_reset" -> requireNotNull(SettingsActionDispatcher.applyResetScope(model, arguments.text("scope"))) { "invalid_scope" }
                    "appearance_background_color" -> {
                        val color = arguments.text("color")
                        require(Regex("#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?").matches(color)) { "invalid_color" }
                        model.copy(timetablePageBackgroundColor = color, homePageBackgroundFill = HomePageBackgroundFill.COLOR)
                    }
                    else -> error("unknown_appearance_tool")
                }
            }
            AiOperationResult.Completed(MiniJson.encode(mapOf("settingsSaved" to true, "runtimeRefreshed" to false)))
            }.refreshSettingsAfterCommit(androidContext, repository, runtimeRefresh)
        } catch (error: Exception) {
            if (error is java.util.concurrent.CancellationException) throw error
            AiOperationResult.Failed("appearance_failed", error.message ?: "appearance_failed")
        }
    }

    private suspend fun recolor(arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
        val snapshot = repository.snapshot
        require(snapshot.activeProfileId == context.profileId) { "profile_changed" }
        require(snapshot.profiles.none { it.id == context.profileId && it.isPartnerImported }) { "profile_read_only" }
        require(snapshot.courses.isNotEmpty()) { "no_courses" }
        val profileId = requireNotNull(context.profileId)
        val prefs = PrefsKeyValueStore(androidContext)
        val colorStore = ImportRandomColorStore(prefs)
        val history = CourseRecolorHistoryStore(prefs)
        val previous = history.load(profileId)
        val action = arguments.text("action")
        val schemes = previous.schemes.take(previous.index + 1).toMutableList()
        val targetIndex = when (action) {
            "new" -> {
                if (schemes.isEmpty()) schemes.add(captureCourseRecolorSnapshot(snapshot.courses))
                val group = arguments["group"] as? String ?: colorStore.groupId()
                require(group in ImportRandomColorStore.GROUP_OPTIONS) { "invalid_color_group" }
                schemes.add(CourseRecolorScheme.Seed(kotlin.random.Random.nextInt(Int.MAX_VALUE), group,
                    arguments["matchingTextColor"] as? Boolean ?: colorStore.isTextColorEnabled(), LocalDateTime.now()))
                schemes.lastIndex
            }
            "previous" -> previous.index - 1
            "next" -> previous.index + 1
            else -> error("invalid_recolor_action")
        }
        val targetSchemes = if (action == "new") schemes.toList() else previous.schemes
        val scheme = requireNotNull(targetSchemes.getOrNull(targetIndex)) { "recolor_history_unavailable" }
        return context.commit {
        check(history.save(profileId, targetSchemes, targetIndex)) { "recolor_history_save_failed" }
        val changed = try {
            repository.applyCourseRecolors(applyCourseRecolorScheme(snapshot.courses, scheme), snapshot)
        } catch (error: Exception) {
            history.save(profileId, previous.schemes, previous.index)
            throw error
        }
        AiOperationResult.Completed(MiniJson.encode(mapOf("settingsSaved" to true, "changedCourses" to changed,
            "historyIndex" to targetIndex, "runtimeRefreshed" to false)))
        }.refreshSettingsAfterCommit(androidContext, repository, runtimeRefresh)
    }

    private suspend fun applyBing(date: String?, context: AiExecutionContext, auto: Boolean = false): AiOperationResult {
        val items = gallery.fetch()
        context.checkpoint()?.let { return it }
        val item = (if (date == null) items.firstOrNull() else items.firstOrNull { it.dateKey == date }) ?: error("bing_image_not_found")
        val metrics = androidContext.resources.displayMetrics
        val downloaded = downloader.download(item, WallpaperTargetSize(metrics.widthPixels, metrics.heightPixels))
        check(downloaded is BingGalleryDownloadResult.Success) { "bing_download_failed" }
        val candidates = mutableListOf(downloaded.file.absolutePath)
        try {
            return context.commit {
                operations.update(context.profileId) { model ->
                    val planned = BingGalleryApplyPlanner.settingsAfterApply(model, downloaded.file.absolutePath,
                        profilesJson = repository.rawStoredJson(TimetableStore.KEY_PROFILES))
                    candidates.addAll(planned.filesToDelete)
                    planned.settings
                }
                candidates.addAll(bing.recordApplied(item.dateKey, downloaded.resolution, downloaded.file.absolutePath, autoApplied = auto).evictedPaths)
                if (auto) {
                    bing.setAutoApplyEnabled(true)
                    check(bing.autoApplyEnabled()) { "wallpaper_applied_but_auto_setting_failed" }
                }
                AiOperationResult.Completed(MiniJson.encode(mapOf("settingsSaved" to true, "wallpaperApplied" to true,
                    "automaticWallpaperEnabled" to bing.autoApplyEnabled(), "runtimeRefreshed" to false)))
            }.refreshSettingsAfterCommit(androidContext, repository, runtimeRefresh)
        } finally {
            SettingsImageReclaimer.schedule(androidContext, repository, candidates)
        }
    }

    private suspend fun wallpaper(arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
        val action = arguments.text("action")
        if (action == "read") return AiOperationResult.Completed(MiniJson.encode(operations.read().toJsonPatch().filterKeys {
            it.startsWith("homePageWallpaper") || it == "wallpaperHistory" || it == "homePageBackdropFollowsWeekPager" }))
        val picked = if (action == "pick") {
            val result = settingsInteraction(host, context, AiUserActionKind.PICK_IMAGE, "ai-settings-image",
                SettingsStrings.appearanceTitle.text, mapOf("purpose" to "wallpaper", "mime" to "image/*"))
            if (result !is AiOperationResult.Completed) return result
            val uri = settingsArguments(result.text).text("uri")
            requireNotNull(ManagedWallpaperStore.storePickedImage(androidContext, Uri.parse(uri))) { "wallpaper_import_failed" }
        } else null
        val candidates = mutableListOf<String>()
        picked?.let(candidates::add)
        try {
        return context.commit {
        operations.update(context.profileId) { model ->
            when (action) {
                "pick" -> requireNotNull(WallpaperHistoryLedger.applyPicked(model, requireNotNull(picked))).let {
                    candidates.addAll(it.evictedPaths); it.settings
                }
                "clear" -> model.copy(homePageWallpaperPath = null, homePageBackgroundImagePath = null,
                    homePageBackgroundFill = HomePageBackgroundFill.COLOR)
                "frame" -> {
                    require(model.homePageWallpaperPath != null) { "wallpaper_required" }
                    val x = (arguments["x"] as? Number)?.toDouble() ?: model.homePageWallpaperAlignX
                    val y = (arguments["y"] as? Number)?.toDouble() ?: model.homePageWallpaperAlignY
                    val scale = (arguments["scale"] as? Number)?.toDouble() ?: model.homePageWallpaperScale
                    require(x in -1.0..1.0 && y in -1.0..1.0 && scale in 1.0..4.0) { "invalid_framing" }
                    model.copy(homePageWallpaperAlignX = x, homePageWallpaperAlignY = y, homePageWallpaperScale = scale)
                }
                "history_apply" -> requireNotNull(WallpaperHistoryLedger.select(model, arguments.text("key"))) { "wallpaper_not_found" }.let {
                    candidates.addAll(it.evictedPaths)
                    it.settings
                }
                "history_remove" -> {
                    val key = arguments.text("key")
                    val removal = requireNotNull(WallpaperHistoryLedger.remove(model, key)) { "wallpaper_not_removable" }
                    removedHistory.record(key, context.profileId, removal.previousHistory, removal.settings.wallpaperHistory)
                    candidates.add(removal.removedPath)
                    removal.settings
                }
                "history_undo" -> {
                    model.copy(wallpaperHistory = removedHistory.consume(arguments.text("key"), context.profileId, model.wallpaperHistory))
                }
                else -> error("unknown_wallpaper_action")
            }
        }
        AiOperationResult.Completed(MiniJson.encode(mapOf("settingsSaved" to true, "runtimeRefreshed" to false)))
        }.refreshSettingsAfterCommit(androidContext, repository, runtimeRefresh)
        } finally {
            SettingsImageReclaimer.schedule(androidContext, repository, candidates)
        }
    }
}
