package com.mutx163.qingyu.pages.import.warehouse

import com.mutx163.qingyu.platform.readWarehouseFetchOptions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.webkit.WebViewFeature
import com.mutx163.qingyu.app.KeyValueStore
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.components.glass.LocalQingyuPageBackdrop
import com.mutx163.qingyu.pages.import.CourseAutoRefreshDecision
import com.mutx163.qingyu.pages.import.CourseAutoRefreshModel
import com.mutx163.qingyu.pages.import.CourseAutoRefreshSettingsLogic
import com.mutx163.qingyu.pages.import.CourseAutoRefreshStore
import com.mutx163.qingyu.transfer.SchoolCourseApply
import com.mutx163.qingyu.transfer.SchoolCourseUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.glass.GlassDialog
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime

internal class CheckRun(val binding: WarehouseCheckBinding, val check: WarehouseCourseCheck, val automatic: Boolean)

class WarehouseChecks internal constructor(
    internal val prefs: KeyValueStore,
    internal val repository: TimetableRepository,
    internal val schedule: CourseAutoRefreshStore,
) {
    internal val store = WarehouseBoundCourseCheckStore(prefs)
    internal var source by mutableStateOf<WarehouseCheckBinding?>(null)
    internal var lastSuccess by mutableStateOf<LocalDateTime?>(null)
    internal var draft by mutableStateOf<SchoolCourseUpdate?>(null)
    internal var run by mutableStateOf<CheckRun?>(null)
    internal var manual by mutableStateOf(false)
    internal var action by mutableStateOf<String?>(null)
    internal var revision by mutableIntStateOf(0)
    internal var offer by mutableStateOf<Pair<WarehouseCheckBinding, String>?>(null)

    internal fun offerBinding(school: WarehouseSchoolEntry, adapter: WarehouseAdapterEntry, url: String) {
        val binding = WarehouseCheckBinding.candidate(repository.snapshot, school.id, adapter, url) ?: return
        if (binding != source) offer = binding to school.name
    }

    internal fun enterManual() {
        manual = true
        run = null
        action = null
    }

    internal fun cancelAutomatic() {
        if (run?.automatic == true) run = null
    }

    internal fun reload() {
        val current = repository.snapshot
        source = store.binding(current)
        lastSuccess = source?.let(store::lastSuccess)
        draft = store.draft(current)
        revision++
    }
}

@Composable
internal fun WarehouseCheckHost(
    checks: WarehouseChecks,
    fetch: WarehouseFetch,
    foreground: Int,
    authorizeBinding: (() -> com.mutx163.qingyu.pages.ai.AiOperationResult.Failed?)? = null,
    onBound: (() -> Unit)? = null,
    onBindingResolved: ((String) -> Unit)? = null,
) {
    val repo = checks.repository
    val store = checks.store
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    var snapshot by remember(repo) { mutableStateOf(repo.snapshot) }
    var reviewing by remember { mutableStateOf<SchoolCourseUpdate?>(null) }
    var writing by remember { mutableStateOf(false) }
    DisposableEffect(repo) {
        val subscription = repo.observe { snapshot = it }
        onDispose { subscription.close() }
    }
    LaunchedEffect(snapshot.activeProfileId, snapshot.semesterStartEpochDay, snapshot.courseImportGeneration,
        snapshot.courses, snapshot.settings, snapshot.timeSchemes, snapshot.scheduleDateRules, snapshot.locationTimeGroups) {
        checks.run = null
        reviewing = null
        if (onBindingResolved != null && checks.offer?.first?.matches(repo.snapshot) == false) {
            onBindingResolved("stale")
            checks.offer = null
        }
        try {
            checks.reload()
        } catch (_: IOException) {
            snackbar.show(WarehouseStrings.saveFailed.text)
        }
    }
    fun start(automatic: Boolean) {
        if (checks.manual || checks.run != null || writing || reviewing != null) return
        val current = repo.snapshot
        val binding = store.binding(current) ?: return
        val now = LocalDateTime.now()
        if (automatic && CourseAutoRefreshModel.decideCourseAutoRefresh(
                checks.schedule.load(), now, store.lastSuccess(binding), store.lastAttempt(binding),
            ) != CourseAutoRefreshDecision.RUN
        ) return
        val run = CheckRun(binding, WarehouseCourseCheck(current), automatic)
        if (!WarehouseCourseCheckGate.acquire(repo, run)) return
        try {
            store.recordAttempt(binding, now)
        } catch (error: IOException) {
            WarehouseCourseCheckGate.release(repo, run)
            throw error
        }
        checks.run = run
        if (!automatic) snackbar.show(WarehouseStrings.schoolChecking.text)
    }
    LaunchedEffect(foreground) {
        if (foreground <= 0) {
            checks.run = null
            return@LaunchedEffect
        }
        delay(800)
        try {
            start(automatic = true)
        } catch (_: IOException) {
            snackbar.show(WarehouseStrings.saveFailed.text)
        }
    }
    fun write(onFailure: (() -> Unit)? = null, operation: suspend () -> Unit) {
        if (writing) return
        writing = true
        scope.launch {
            try {
                operation()
                checks.reload()
            } catch (_: IOException) {
                onFailure?.invoke()
                snackbar.show(WarehouseStrings.saveFailed.text)
            } finally {
                writing = false
            }
        }
    }
    val action = checks.action
    LaunchedEffect(action) {
        if (action == null) return@LaunchedEffect
        checks.action = null
        when (action) {
            CourseAutoRefreshSettingsLogic.ROW_TRY_NOW -> try {
                if (checks.run != null) snackbar.show(WarehouseStrings.schoolChecking.text)
                start(automatic = false)
            } catch (_: IOException) {
                snackbar.show(WarehouseStrings.saveFailed.text)
            }
            "general.autoRefresh.review" -> {
                checks.run = null
                reviewing = checks.draft
            }
            "general.autoRefresh.unbind" -> checks.source?.let { binding ->
                checks.run = null
                write { store.unbind(binding.profileId) }
            }
            "general.autoRefresh.undo" -> write {
                val result = withContext(Dispatchers.IO) { repo.undoSchoolCourseUpdate() }
                snackbar.show(WarehouseStrings.schoolCheckUndone.filled(
                    "restored" to result.restored.toString(), "skipped" to result.skipped.toString(),
                ))
            }
        }
    }
    val offer = checks.offer
    var shownOffer by remember { mutableStateOf(offer) }
    if (offer != null) shownOffer = offer
    GlassDialog(
        backdrop = LocalQingyuPageBackdrop.current,
        insideMargin = DpSize(16.dp, 16.dp),
        show = offer != null && !checks.manual && offer.first.matches(snapshot),
        title = WarehouseStrings.schoolBind.text,
        onDismissRequest = { onBindingResolved?.invoke("cancelled"); checks.offer = null },
    ) {
        val (binding, school) = shownOffer ?: return@GlassDialog
        Column {
            Text(WarehouseStrings.schoolBindHint.filled(
                "school" to school,
                "profile" to snapshot.profiles.first { it.id == binding.profileId }.name,
                "date" to LocalDate.ofEpochDay(binding.semesterStart).toString(),
            ))
            TextButton(text = WarehouseStrings.schoolBind.text, onClick = {
                write(onFailure = { onBindingResolved?.invoke("failed") }) {
                    synchronized(repo) {
                        authorizeBinding?.invoke()?.let {
                            snackbar.show(it.message)
                            onBindingResolved?.invoke("denied")
                            checks.offer = null
                            return@synchronized
                        }
                        if (!binding.matches(repo.snapshot)) {
                            onBindingResolved?.invoke("stale")
                            checks.offer = null
                            return@synchronized
                        }
                        store.bind(binding)
                        onBound?.invoke()
                        onBindingResolved?.invoke("saved")
                        checks.offer = null
                    }
                }
            })
            TextButton(text = WarehouseStrings.cancelAction.text, onClick = { onBindingResolved?.invoke("cancelled"); checks.offer = null })
        }
    }
    WarehouseSchoolCourseUpdateSheet(
        update = reviewing,
        onDismiss = { reviewing = null },
        onIgnore = {
            val update = requireNotNull(reviewing)
            write { store.ignore(update); reviewing = null }
        },
        onApply = { selected ->
            val update = requireNotNull(reviewing)
            write {
                val result = withContext(Dispatchers.IO) { store.applyDraft(repo, update, selected) }
                reviewing = null
                snackbar.show(when (result) {
                    SchoolCourseApply.APPLIED -> WarehouseStrings.schoolCheckApplied.text
                    SchoolCourseApply.STALE -> WarehouseStrings.schoolCheckStale.text
                    SchoolCourseApply.UNCHANGED -> WarehouseStrings.schoolCheckUnchanged.text
                })
            }
        },
    )
    checks.run?.let { run ->
        DisposableEffect(run) { onDispose { WarehouseCourseCheckGate.release(repo, run) } }
        key(run) {
            ReadSchoolCourses(run, checks.prefs, fetch) { update ->
                if (checks.run !== run) return@ReadSchoolCourses
                checks.run = null
                if (update == null) {
                    snackbar.show(WarehouseStrings.schoolManual.text)
                    return@ReadSchoolCourses
                }
                if (!update.appliesTo(repo.snapshot) || store.binding(repo.snapshot) != run.binding) return@ReadSchoolCourses
                if (run.automatic && !checks.schedule.load().enabled) return@ReadSchoolCourses
                write {
                    val changed = store.saveDraft(run.binding, update)
                    store.recordSuccess(run.binding, LocalDateTime.now())
                    when {
                        changed && run.automatic -> snackbar.show(WarehouseStrings.schoolChanged.text)
                        changed -> reviewing = update
                        !run.automatic && (update.changes.isNotEmpty() || update.review.isNotEmpty()) ->
                            snackbar.show(WarehouseStrings.schoolCheckIgnored.text)
                        !run.automatic -> snackbar.show(WarehouseStrings.schoolCheckUnchanged.text)
                    }
                }
            }
        }
    }
}

private fun loadBoundScript(binding: WarehouseCheckBinding, service: WarehouseRepositoryService): String? {
    val index = (service.loadRootIndex() as? WarehouseLoad.Ok)?.value ?: return null
    val school = index.schools.singleOrNull { it.id == binding.schoolId } ?: return null
    val adapters = (service.loadAdaptersIndex(school) as? WarehouseLoad.Ok)?.value ?: return null
    val adapter = adapters.adapters.singleOrNull { it.id == binding.adapterId }
        ?: service.loadQingyuOnlyAdapters(school).singleOrNull { it.id == binding.adapterId } ?: return null
    if (warehouseSessionOrigin(binding.resultUrl) != warehouseSessionOrigin(adapter.importUrl)) return null
    return (service.loadAdapterScript(school, adapter) as? WarehouseLoad.Ok)?.value
}

@Composable
internal fun ReadSchoolCourses(run: CheckRun, prefs: KeyValueStore, fetch: WarehouseFetch, finish: (SchoolCourseUpdate?) -> Unit) {
    val url = run.binding.resultUrl
    val controller = rememberWarehouseWebViewController()
    var script by remember { mutableStateOf<String?>(null) }
    var injected by remember { mutableStateOf(false) }
    var complete by remember { mutableStateOf(false) }
    LaunchedEffect(run) {
        delay(45_000)
        finish(null)
    }
    LaunchedEffect(run) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            finish(null)
            return@LaunchedEffect
        }
        script = withContext(Dispatchers.IO) {
            loadBoundScript(run.binding, WarehouseRepositoryService(fetch, options = readWarehouseFetchOptions(prefs)))
        }
        if (script == null) finish(null)
    }
    if (complete) {
        LaunchedEffect(run) {
            finish(withContext(Dispatchers.Default) { run.check.preview(requireConfirmedStart = true) })
        }
        return
    }
    val ready = script ?: return
    WarehouseWebViewHost(
        initialUrl = url, controller = controller, modifier = Modifier.size(0.dp), checkOnly = true,
        onPageStarted = { if (it != url || injected) finish(null) },
        onPageFinished = { page ->
            if (page != url || controller.liveUrl() != url) finish(null)
            if (!injected && page == url && controller.liveUrl() == url) {
                injected = true
                controller.injectJavaScript(warehouseImportScriptWrapper(ready, WarehouseStrings.confirmImportAction.text))
            }
        },
        onError = { finish(null) },
        onNavigationBlocked = { finish(null) },
        onBridgeMessage = { raw ->
            if (!injected || complete || controller.liveUrl() != url) return@WarehouseWebViewHost
            when (warehouseBridgeMessageType(raw)) {
                "toast" -> Unit
                "courses" -> run.check.receiveCourses(raw)
                "saveCourseConfig" -> {
                    val config = warehouseBridgeDialogRequest(raw) as? WarehouseBridgeDialogRequest.SaveConfig
                    if (config == null) {
                        finish(null)
                        return@WarehouseWebViewHost
                    }
                    run.check.acceptConfig(config)
                    controller.injectJavaScript(warehouseBridgeResolveScript(config.requestId, "true"))
                }
                "complete" -> complete = true
                else -> finish(null)
            }
        },
    )
}
