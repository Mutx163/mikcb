package com.mutx163.qingyu.platform.ai

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.snapshotFlow
import com.mutx163.qingyu.MemoryStatsCollector
import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.pages.ai.*
import com.mutx163.qingyu.pages.about.*
import com.mutx163.qingyu.pages.diagnostics.*
import com.mutx163.qingyu.pages.guide.MoreFeaturesModel
import com.mutx163.qingyu.pages.guide.UserGuideModel
import com.mutx163.qingyu.pages.shell.ShellPageCatalog
import com.mutx163.qingyu.pages.feedback.*
import com.mutx163.qingyu.platform.OkHttpAboutHttp
import com.mutx163.qingyu.pages.transfer.PickupCodesModel
import com.mutx163.qingyu.platform.ReportSceneMonitor
import com.mutx163.qingyu.platform.ReportScreenshotStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal class AiUtilityTools(private val androidContext: Context, private val repository: TimetableRepository, private val host: AiHostActions) : AiToolProvider {
    private fun showcaseVisible() = ShellPageCatalog.isVisible("i2.showcase", !com.mutx163.qingyu.BuildConfig.DEBUG, MemoryStatsCollector.isDiagnosticsPackage(androidContext))
    override fun definitions(context: AiExecutionContext) = listOf(
        appTool("diagnostics_problem_report", "Select a recording by fileName with optional timetable and screenshots. action=preview/save/submit uses the actual report sheet, ZIP writer, credential binding and issue submission.", true,
            mapOf("fileName" to "string", "action" to "string", "includeTimetable" to "boolean", "includeScreenshots" to "boolean"), listOf("fileName", "action"),
            choices = mapOf("action" to listOf("preview", "save", "submit"))),
        appTool("diagnostics_view", "Operate the actual diagnostic page session. page=logs/memory/performance; action=state/set/refresh/copy/load_earlier/latest/export/clear. Logs copy/export follow level, networkOnly and order; scope=filtered(default)/all includes every matching entry beyond pagination. latest resumes following the newest logs. clear deletes all logs regardless of filters. Build visibility applies.", true,
            mapOf("page" to "string", "action" to "string", "autoRefresh" to "boolean", "showRaw" to "boolean", "networkOnly" to "boolean",
                "view" to "string", "order" to "string", "level" to "string", "expandedIds" to "array", "deviceInfoExpanded" to "boolean", "format" to "string", "scope" to "string"), listOf("page", "action"),
            actionAccess = listOf("state", "set", "refresh", "copy", "load_earlier", "latest", "export", "clear").associateWith { action ->
                AiToolAccess(setOf(AiDataPermission.READ_TIMETABLE, AiDataPermission.READ_SETTINGS) + if (action == "state") emptySet() else setOf(AiDataPermission.WRITE), action != "state")
            }, choices = mapOf("page" to listOf("logs", "memory", "performance"), "view" to listOf("structured", "raw"), "order" to listOf("asc", "desc"), "format" to listOf("text", "json"), "scope" to listOf("filtered", "all"),
                "level" to com.mutx163.qingyu.infra.DiagnosticsLogLevel.entries.map { it.name.lowercase() })),
        appTool("help_features", "Search the existing feature directory and actual entry points.", properties = mapOf("query" to "string")),
        appTool("help_guide", "Operate the actual guide: state/page/next/back/permission/refresh. Pages are zero-based. permission uses Notification/PromotedIsland/AutoStart/Battery/KeepAliveAccessibility/DoNotDisturbAccess. Privacy consent remains manual. System permission launch is not a grant.", true,
            mapOf("action" to "string", "page" to "integer", "permission" to "string"), listOf("action"),
            actionAccess = listOf("state", "page", "next", "back", "permission", "refresh").associateWith { action -> AiToolAccess(setOf(AiDataPermission.READ_SETTINGS) + if (action == "state") emptySet() else setOf(AiDataPermission.WRITE), action != "state") }),
        appTool("help_showcase", "Operate the visible showcase target=miuix(default)/hyperos. HyperOS supports state/interact with field switch,checkbox,accordion1,accordion2 (enabled), radio (text S/M/L), slider (value 0..1), input (text), picker (value integer 1..30), color (value index 0..4). Miuix supports state/search/category/remove_history/clear_history/interact; its fields remain button,wifi,bluetooth,airplane,remember,autoLogin,triState,radio,slider,steppedSlider,range,verticalSlider,username,location,themeMode,brightness,fontSize,dropdown,spinner,hour,minute,colorSpace,date,basicDialog,confirmDialog,snackbar,progress,resetProgress,bottomSheet,actionSheet,increment,decrement,tab,contourTab,navigation,seedColor,paletteStyle,darkTheme,blurRadius,saturation,squircleRadius,hapticType. Numeric controls use value (range also end), text/date/color use text, dialogs use enabled. Demo state only; manual build visibility applies.", true,
            mapOf("action" to "string", "target" to "string", "query" to "string", "category" to "string", "field" to "string", "value" to "number", "end" to "number", "text" to "string", "enabled" to "boolean"), listOf("action"),
            actionAccess = listOf("state", "search", "category", "remove_history", "clear_history", "interact").associateWith { action -> AiToolAccess(setOf(AiDataPermission.READ_SETTINGS) + if (action == "state") emptySet() else setOf(AiDataPermission.WRITE), action != "state") },
            choices = mapOf("target" to listOf("miuix", "hyperos"))),
        appTool("help_startup", "Read actual startup settings (state), or finish startup date setup with explicit date YYYY-MM-DD and weeks 1..40 after confirmation. Saves the existing semester settings/current week and verifies onboardingCompleted. Does not accept privacy consent or migration actions.", true,
            mapOf("action" to "string", "date" to "string", "weeks" to "integer"), listOf("action"), scope = AiCapabilityScope.PROFILE,
            actionAccess = mapOf("state" to AiToolAccess(setOf(AiDataPermission.READ_SETTINGS)),
                "finish" to AiToolAccess(setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.WRITE), true)),
            bounds = mapOf("weeks" to 1..40)).copy(identityUsesProfile = { it["action"] == "finish" }),
        appTool("help_about", "Read actual licenses, contributors, support donors, feedback or FAQ. open=true additionally opens the page. repository/repository_copy use fixed target=main(default)/warehouse. support_qr_state/select/preview/save operate the actual support page, optional method=wechat/alipay (otherwise current); save reports actual gallery result, never payment. feedback_open/feedback_copy use channel. refresh reloads contributors.", true,
            properties = mapOf("action" to "string", "open" to "boolean", "query" to "string", "refresh" to "boolean", "channel" to "string", "target" to "string", "method" to "string"), required = listOf("action"),
            actionAccess = listOf("licenses", "contributors", "support", "feedback", "guide", "repository", "repository_copy", "support_qr_state", "support_qr_select", "support_qr_preview", "support_qr_save", "feedback_open", "feedback_copy").associateWith { action ->
                val mutating = action in setOf("repository", "repository_copy", "support_qr_select", "support_qr_preview", "support_qr_save", "feedback_open", "feedback_copy")
                AiToolAccess(setOf(AiDataPermission.READ_SETTINGS) + if (mutating) setOf(AiDataPermission.WRITE) else emptySet(), mutating)
            }, choices = mapOf("target" to listOf("main", "warehouse"), "method" to listOf("wechat", "alipay"))),
        appTool("update_history", "Read bundled release history. Without version list available versions; with version return the full release body.", properties = mapOf("version" to "string")),
        appTool("pickup_codes", "action=list lists pickup-code entries; action=open with entry launches an existing external route. Report launch only.", true, properties = mapOf("action" to "string", "entry" to "string"), required = listOf("action"),
            actionAccess = mapOf("list" to AiToolAccess(setOf(AiDataPermission.READ_SETTINGS)), "open" to AiToolAccess(setOf(AiDataPermission.READ_SETTINGS, AiDataPermission.WRITE), true))),
    ).filter { it.name != "help_showcase" || showcaseVisible() }

    override suspend fun execute(name: String, arguments: Map<String, Any?>, context: AiExecutionContext): AiOperationResult {
        if (name == "help_showcase" && !showcaseVisible()) return AiOperationResult.Failed("ai_forbidden", "showcase_build_required")
        val definition = definitions(context).first { it.name == name }
        val args = appArguments(arguments, definition)
        context.checkpoint()?.let { return it }
        if (name in setOf("help_guide", "help_showcase", "help_startup") || name == "help_about" && (args["action"] as String).startsWith("support_qr_")) {
            val pageId = when (name) {
                "help_guide" -> "i.userGuide"
                "help_startup" -> "i.startup"
                "help_about" -> "a.support"
                else -> if (args["target"] == "hyperos") "i.hyperosShowcase" else "i2.showcase"
            }
            if (name == "help_startup" && args["action"] == "finish") {
                require(args.keys.containsAll(listOf("date", "weeks"))) { "ai_information_missing" }
                val confirmed = host.perform(appRequest(context, AiUserActionKind.CONFIRM, com.mutx163.qingyu.pages.guide.GuideStrings.setSemesterStartDateAction.text, MiniJson.encode(args)))
                if (confirmed !is AiOperationResult.Completed) return confirmed
                context.checkpoint()?.let { return it }
            }
            val opened = host.perform(appRequest(context, AiUserActionKind.OPEN_PAGE, AiStrings.permissions.text, "{}").copy(pageId = pageId))
            if (opened !is AiOperationResult.Completed) return opened
            return withContext(Dispatchers.Main) {
                val perform = withTimeoutOrNull(5_000) { snapshotFlow { when (pageId) {
                    "i.userGuide" -> AiDomainPageSessions.guide
                    "i.startup" -> AiDomainPageSessions.startup
                    "a.support" -> AiDomainPageSessions.support
                    "i.hyperosShowcase" -> AiDomainPageSessions.hyperos
                    else -> AiDomainPageSessions.showcase
                } }.filterNotNull().first() }
                    ?: return@withContext AiOperationResult.Failed("page_session_unavailable", "page_session_unavailable")
                context.checkpoint()?.let { return@withContext it }
                perform(args).also { result ->
                    if (definition.accessFor(args).mutating && result is AiOperationResult.Completed) kotlin.coroutines.coroutineContext[AiOperationCommitState]?.record(result)
                }
            }
        }
        if (name == "diagnostics_problem_report") {
            val action = args["action"] as String
            require(action in setOf("preview", "save", "submit"))
            val file = AppLogStore.recentReportRecordings().firstOrNull { it.name == args["fileName"] }
                ?: return AiOperationResult.Failed("report_not_found", "report_not_found")
            val includeTimetable = args["includeTimetable"] == true
            val bundle = withContext(Dispatchers.IO) {
                val recording = ReportSceneMonitor.read(file)
                val screenshots = if (args["includeScreenshots"] == true) ReportScreenshotStore.listForRecording(file).map { (name, image) -> name to image.readBytes() } else emptyList()
                buildProblemReportBundle(androidContext, recording, TimetableSettingsModel.fromJson(repository.readRawSettings()), repository.snapshot.settings, screenshots)
            }
            val request = appRequest(context, AiUserActionKind.EDIT_SERVICE, DiagnosticsStrings.problemReportSummaryLine.text, MiniJson.encode(mapOf(
                "action" to action, "fileName" to file.name, "includeTimetable" to includeTimetable, "files" to bundle.forExport(includeTimetable).files.map { it.name },
                "screenshots" to bundle.attachments.map { it.name }))).copy(pageId = "ai.problem.report")
            val session = AiProblemReportSession(bundle, includeTimetable, action == "save", context, currentCoroutineContext()[AiOperationCommitState])
            AiProblemReportSession.register(request.id, session)
            return try {
                host.perform(request.copy(onFinished = session::finished))
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                session.finished(AiOperationResult.Cancelled("report_cancelled"))
                throw cancelled
            } finally { AiProblemReportSession.remove(request.id) }
        }
        if (name == "diagnostics_view") {
            val page = args["page"] as String
            val action = args["action"] as String
            require(page in setOf("logs", "memory", "performance"))
            require(action in setOf("state", "set", "refresh", "copy", "load_earlier", "latest", "export", "clear"))
            require(page == "logs" || action !in setOf("load_earlier", "latest"))
            require(page != "memory" || action !in setOf("export", "clear"))
            if (action == "clear") {
                val confirmed = host.perform(appRequest(context, AiUserActionKind.CONFIRM, DiagnosticsStrings.aboutAppLogsTitle.text, MiniJson.encode(args)))
                if (confirmed !is AiOperationResult.Completed) return confirmed
            }
            if (page != "logs" && !MemoryStatsCollector.isDiagnosticsPackage(androidContext)) return AiOperationResult.Failed("ai_forbidden", "diagnostics_build_required")
            (args["view"] as? String)?.let { require(it.uppercase() in DiagnosticsLogViewMode.entries.map { mode -> mode.name }) }
            (args["level"] as? String)?.let { com.mutx163.qingyu.infra.DiagnosticsLogLevel.valueOf(it.uppercase()) }
            (args["order"] as? String)?.let { require(it in setOf("asc", "desc")) }
            val opened = host.perform(appRequest(context, AiUserActionKind.OPEN_PAGE, AiStrings.permissions.text, "{}").copy(
                pageId = when (page) { "logs" -> "h.log"; "memory" -> "h.memory"; else -> "h.perfReport" }))
            if (opened !is AiOperationResult.Completed) return opened
            context.checkpoint()?.let { return it }
            return withContext(Dispatchers.Main) {
                val perform = withTimeoutOrNull(5_000) { snapshotFlow {
                    when (page) { "logs" -> AiDiagnosticsPageSession.logs; "memory" -> AiDiagnosticsPageSession.memory; else -> AiDiagnosticsPageSession.performance }
                }.filterNotNull().first() } ?: return@withContext AiOperationResult.Failed("page_session_unavailable", "page_session_unavailable")
                context.checkpoint()?.let { return@withContext it }
                withContext(kotlinx.coroutines.NonCancellable) {
                    context.checkpoint()?.let { return@withContext it }
                    perform(args).also { result ->
                        if (action != "state" && result is AiOperationResult.Completed) kotlin.coroutines.coroutineContext[AiOperationCommitState]?.record(result)
                    }
                }
            }
        }
        if (name == "pickup_codes") {
            if (args["action"] == "list") return appCompleted(PickupCodesModel.presets.map { mapOf("id" to it.titleKey, "title" to it.title, "hint" to it.hint) })
            require(args["action"] == "open")
            val entry = args["entry"] as String
            require(PickupCodesModel.presets.any { it.titleKey == entry })
            return host.perform(appRequest(context, AiUserActionKind.OPEN_PAGE, PickupCodesModel.presets.first { it.titleKey == entry }.title, MiniJson.encode(mapOf("entry" to entry))).copy(pageId = "ai.pickup"))
        }
        if (name == "help_about") {
            val action = args["action"] as String
            val page = when (action) { "licenses" -> "a.licenses"; "contributors" -> "a.contributors"; "support" -> "a.support"; "feedback", "feedback_open", "feedback_copy" -> "k.feedback"; "guide" -> "i.userGuide"; "repository", "repository_copy" -> null; else -> error("ai_invalid_request") }
            if (action in setOf("repository", "repository_copy")) return withContext(Dispatchers.Main) {
                val url = if (args["target"] == "warehouse") AboutRepositoryStrings.warehouseRepoUrl else AboutRepositoryStrings.mainRepoUrl
                context.checkpoint()?.let { return@withContext it }
                if (action == "repository_copy") return@withContext context.commit {
                    (androidContext.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText(AboutRepositoryStrings.copyAddress, url))
                    appCompleted(mapOf("copied" to true, "value" to url))
                }
                try {
                    androidContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    appCompleted(mapOf("status" to "external_started", "url" to url, "completedExternally" to null)).also { kotlin.coroutines.coroutineContext[AiOperationCommitState]?.record(it) }
                } catch (_: android.content.ActivityNotFoundException) { AiOperationResult.Failed("no_handler", "no_handler") }
            }
            if (action in setOf("feedback_open", "feedback_copy")) return withContext(Dispatchers.Main) {
                val channel = buildFeedbackPageView().channels.first { it.id == args["channel"] }
                val commits = kotlin.coroutines.coroutineContext[AiOperationCommitState]
                fun copy(value: String) {
                    require(context.authorize?.invoke() == null) { "ai_forbidden" }
                    (androidContext.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText(channel.title, value))
                    commits?.record(appCompleted(mapOf("copied" to true, "value" to value)))
                }
                context.checkpoint()?.let { return@withContext it }
                if (action == "feedback_copy") return@withContext context.commit { copy(channel.copyValue); appCompleted(mapOf("copied" to true, "value" to channel.copyValue)) }
                when (val outcome = runFeedbackOpenPlan(feedbackOpenPlanFor(channel), launch = { url ->
                    require(context.authorize?.invoke() == null) { "ai_forbidden" }
                    try {
                        androidContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        commits?.record(appCompleted(mapOf("status" to "external_started", "url" to url, "completedExternally" to null)))
                        true
                    } catch (_: android.content.ActivityNotFoundException) { false }
                }, copy = ::copy)) {
                    is FeedbackOpenOutcome.Opened -> appCompleted(mapOf("status" to "external_started", "url" to outcome.url, "completedExternally" to null))
                    is FeedbackOpenOutcome.CopiedFallback -> appCompleted(mapOf("status" to "copied_fallback", "value" to outcome.value, "externalStarted" to false))
                }
            }
            if (args["open"] == true) {
                val opened = host.perform(appRequest(context, AiUserActionKind.OPEN_PAGE, action, "{}").copy(pageId = page))
                if (opened !is AiOperationResult.Completed) return opened
            }
            return withContext(Dispatchers.IO) { when (action) {
                "licenses" -> appCompleted(filterOpenSourcePackages(loadOpenSourcePackageLicenses(androidContext), args["query"] as? String ?: "").map { mapOf("packageName" to it.packageName, "licenses" to it.licenseBodies) })
                "feedback" -> appCompleted(buildFeedbackPageView().channels.map { mapOf("id" to it.id, "title" to it.title, "subtitle" to it.subtitle, "urls" to it.urls, "copyValue" to it.copyValue, "preCopy" to it.preCopy) })
                "guide" -> appCompleted(UserGuideModel.filterFaq(query = args["query"] as? String ?: "").map { mapOf("id" to it.id, "question" to it.question, "answer" to it.answer) })
                "contributors" -> {
                    val store = com.mutx163.qingyu.platform.PrefsKeyValueStore(androidContext)
                    val cached = readMaintainersCache(store)
                    if (cached.isNotEmpty() && args["refresh"] != true) return@withContext appCompleted(mapOf("cachedAt" to readMaintainersCacheTime(store), "maintainers" to cached.map { mapOf("name" to it.name, "adapters" to it.adapterLabels) }))
                    when (val outcome = WarehouseMaintainersFeed(OkHttpAboutHttp()).fetch()) {
                        is MaintainersFetchOutcome.Success -> appCompleted(mapOf("developer" to ContributorsStrings.developerName, "maintainers" to outcome.groups.map { mapOf("name" to it.name, "adapters" to it.adapterLabels) }))
                        is MaintainersFetchOutcome.Failure -> AiOperationResult.Failed("contributors_fetch_failed", outcome.reason)
                    }
                }
                "support" -> when (val outcome = SupportDonorsFeed(OkHttpAboutHttp(), AppUpdateSettings.fromJson(repository.readRawSettings()).downloadChannel == com.mutx163.qingyu.infra.AppUpdateDownloadChannel.GITCODE).fetch()) {
                    is DonorsFetchOutcome.Success -> appCompleted(mapOf("title" to outcome.data.title, "subtitle" to outcome.data.subtitle, "subtitleNote" to outcome.data.subtitleNote, "updatedAt" to outcome.data.updatedAt,
                        "donors" to outcome.data.donors.map { mapOf("name" to it.name, "amount" to it.amount, "date" to it.date, "message" to it.message) }))
                    DonorsFetchOutcome.NotModified -> appCompleted(mapOf("notModified" to true, "dataAvailable" to false))
                    is DonorsFetchOutcome.Failure -> AiOperationResult.Failed("support_fetch_failed", outcome.reason)
                }
                else -> error("ai_invalid_request")
            } }
        }
        if (name == "help_features") return appCompleted(MoreFeaturesModel.filterGroups(MoreFeaturesModel.buildDefaultFeatureGroups(), args["query"] as? String ?: "").flatMap { it.items }.map { mapOf("id" to it.id, "title" to it.title, "description" to it.subtitle) })
        if (name == "update_history") return withContext(Dispatchers.IO) {
            val versions = androidContext.assets.list("docs/releases").orEmpty().mapNotNull { matchReleaseAssetKey("docs/releases/$it") }.let(::sortReleaseVersionsDesc)
            val version = args["version"] as? String ?: return@withContext appCompleted(mapOf("versions" to versions))
            require(version in versions) { "version_not_found" }
            appCompleted(mapOf("version" to version, "body" to androidContext.assets.open("docs/releases/$version.md").bufferedReader().use { it.readText() }))
        }
        return AiOperationResult.Failed("unknown_tool", name)
    }
}
