package com.mutx163.qingyu.pages.import.warehouse

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.LocalContext
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.pages.LocalShellTransition
import com.mutx163.qingyu.pages.LocalShellNavEffects
import com.mutx163.qingyu.pages.effectsForDisplay
import com.mutx163.qingyu.pages.ai.AiOperationResult
import com.mutx163.qingyu.pages.ai.AiUserActionRequest
import com.mutx163.qingyu.pages.ai.AiStrings
import com.mutx163.qingyu.pages.import.ImportConfirmation
import com.mutx163.qingyu.platform.PrefsKeyValueStore
import com.mutx163.qingyu.platform.readWarehouseFetchOptions
import com.mutx163.qingyu.components.QingyuLoadingCenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf

private object AiSchoolPicker : NavKey
private object AiAdapterDetail : NavKey
private data class AiSchoolLogin(val attempt: Int) : NavKey
private object AiSchoolDebug : NavKey

/** 使用原学校列表、登录、录制、回放和导入核对；始终传递同一个确认实例。 */
@Composable
internal fun AiWarehouseImportHost(
    request: AiUserActionRequest,
    repository: TimetableRepository,
    confirmation: ImportConfirmation,
    fetch: WarehouseFetch,
    onResult: (AiOperationResult) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember(context) { WarehouseImportPrefs(PrefsKeyValueStore(context)) }
    val state = remember(request.id) { WarehouseShellState() }
    val stack = remember(request.id) { navBackStackOf(AiSchoolPicker) }
    var loginAttempt by remember(request.id) { mutableIntStateOf(0) }
    var imported by remember(request.id) { mutableStateOf(false) }
    var autoRefreshBound by remember(request.id) { mutableStateOf(false) }
    val checks = remember(request.id) { WarehouseChecks(prefs.store, repository,
        com.mutx163.qingyu.pages.import.CourseAutoRefreshStore(prefs.store)) }
    val shell = LocalShellTransition.current
    val transition = remember(shell) { shell.forNestedDisplay() }
    val payload = remember(request.id) { com.mutx163.qingyu.core.MiniJson.parse(request.payloadJson) as Map<*, *> }
    var debugScript by remember(request.id) { mutableStateOf<String?>(null) }
    var loading by remember(request.id) { mutableStateOf(payload["schoolId"] != null || payload["mode"] == "debug") }
    LaunchedEffect(request.id) {
        try {
            if (payload["mode"] == "debug") {
                val record = withContext(Dispatchers.IO) { WarehouseCustomDebugStore(prefs.store).load().firstOrNull { it.id == payload["debugRecordId"] } }
                if (record == null || record.customUrl.isNullOrBlank()) { onResult(AiOperationResult.Failed("ai_target_missing", AiStrings.missingInfo.text)); return@LaunchedEffect }
                state.school = WarehouseSchoolEntry("custom-debug", record.name, resourceFolder = "custom-debug")
                state.adapter = WarehouseAdapterEntry(record.id, record.name, "debug.js", importUrl = record.customUrl)
                debugScript = record.script
                stack.add(AiSchoolLogin(loginAttempt))
                return@LaunchedEffect
            }
            val schoolId = payload["schoolId"] as? String ?: return@LaunchedEffect
            if (payload["mode"] == "replay") {
                val record = withContext(Dispatchers.IO) { WarehouseMacroStore(prefs.store).getMacro(schoolId, payload["adapterId"] as String) }
                if (record == null) { onResult(AiOperationResult.Failed("ai_target_missing", AiStrings.missingInfo.text)); return@LaunchedEffect }
                state.school = WarehouseSchoolEntry(record.schoolId, record.schoolName, resourceFolder = record.schoolResourceFolder)
                state.adapter = WarehouseAdapterEntry(record.adapterId, record.adapterName, record.adapterAssetJsPath, importUrl = record.importUrl)
                state.playbackMacro = record
                stack.add(AiSchoolLogin(loginAttempt))
                return@LaunchedEffect
            }
            val service = WarehouseRepositoryService(fetch, options = readWarehouseFetchOptions(prefs.store))
            val root = withContext(Dispatchers.IO) { service.loadRootIndex() }
            if (root is WarehouseLoad.Failed) { onResult(AiOperationResult.Failed(root.code, root.code)); return@LaunchedEffect }
            val school = (root as WarehouseLoad.Ok).value.schools.firstOrNull { it.id == schoolId }
            if (school == null) { onResult(AiOperationResult.Failed("ai_target_missing", AiStrings.missingInfo.text)); return@LaunchedEffect }
            state.school = school
            val adapterId = payload["adapterId"] as? String ?: return@LaunchedEffect
            val adapters = withContext(Dispatchers.IO) { service.loadAdaptersIndex(school) }
            if (adapters is WarehouseLoad.Failed) { onResult(AiOperationResult.Failed(adapters.code, adapters.code)); return@LaunchedEffect }
            val extras = withContext(Dispatchers.IO) { service.loadQingyuOnlyAdapters(school) }
            val adapter = mergeQingyuOnlyUpgrades((adapters as WarehouseLoad.Ok).value.adapters, extras).firstOrNull { it.id == adapterId }
            if (adapter == null) { onResult(AiOperationResult.Failed("ai_target_missing", AiStrings.missingInfo.text)); return@LaunchedEffect }
            state.adapter = adapter
            state.autoRecordMacro = payload["mode"] == "record"
            stack.add(AiSchoolLogin(loginAttempt))
        } finally { loading = false }
    }
    if (loading) { QingyuLoadingCenter(); return }
    fun cancel() {
        confirmation.cancel()
        if (checks.offer != null) request.recordCommitted?.invoke(AiOperationResult.Completed(
            com.mutx163.qingyu.core.MiniJson.encode(mapOf("bindingStatus" to "cancelled", "autoRefreshBound" to autoRefreshBound))))
        onResult(AiOperationResult.Cancelled(AiStrings.cancelled.text))
    }
    fun back() { if (stack.size > 1) { stack.removeLastOrNull(); return }; cancel() }
    fun open(id: String) {
        if (id == WarehouseRoutes.WEB_LOGIN) {
            state.autoRecordMacro = false
            state.playbackMacro = null
            loginAttempt++
            stack.add(AiSchoolLogin(loginAttempt))
            return
        }
        val route = when (id) {
            WarehouseRoutes.DETAIL -> AiAdapterDetail
            WarehouseRoutes.CUSTOM_DEBUG -> AiSchoolDebug
            else -> null
        }
        if (route != null && stack.last() != route) stack.add(route)
    }
    if (imported) {
        WarehouseCheckHost(checks, fetch, foreground = 0, authorizeBinding = request.authorize, onBindingResolved = { status ->
            if (status == "saved") autoRefreshBound = true
            request.recordCommitted?.invoke(AiOperationResult.Completed(com.mutx163.qingyu.core.MiniJson.encode(
                mapOf("bindingStatus" to status, "autoRefreshBound" to autoRefreshBound))))
        })
        LaunchedEffect(checks.offer) {
            if (checks.offer != null) return@LaunchedEffect
            val result = requireNotNull(confirmation.appliedResult)
            onResult(AiOperationResult.Completed(com.mutx163.qingyu.core.MiniJson.encode(
                mapOf("profileId" to result.profileId, "importedCount" to result.importedCount,
                    "autoRefreshBound" to autoRefreshBound))))
        }
        return
    }
    NavDisplay(backStack = stack, onBack = ::back, modifier = Modifier.fillMaxSize(), transition = transition,
        effects = transition.effectsForDisplay(LocalShellNavEffects.current)) {
        entry<AiSchoolPicker> { transition.BindTop(stack); WarehouseImportPickerHost(state, prefs, ::cancel, ::open, fetch) }
        entry<AiAdapterDetail> { transition.BindTop(stack); WarehouseAdapterDetailHost(state, prefs, ::back, ::open, fetch) }
        entry<AiSchoolDebug> {
            transition.BindTop(stack)
            WarehouseCustomDebugHost(::back, repository, fetch, request) { record ->
                state.school = WarehouseSchoolEntry("custom-debug", record.name, resourceFolder = "custom-debug")
                state.adapter = WarehouseAdapterEntry(record.id, record.name, "debug.js", importUrl = record.customUrl.orEmpty())
                state.autoRecordMacro = false
                state.playbackMacro = null
                debugScript = record.script
                loginAttempt++
                stack.add(AiSchoolLogin(loginAttempt))
            }
        }
        entry<AiSchoolLogin> {
            val controlId = remember { request.id + ":login:" + java.util.UUID.randomUUID() }
            transition.BindTop(stack)
            WarehouseWebLoginHost(state, prefs, onBack = ::cancel, onImported = {
                val result = confirmation.appliedResult
                when (result) {
                    null -> onResult(AiOperationResult.Failed("ai_import_not_applied", AiStrings.error.text))
                    else -> {
                        autoRefreshBound = repository.snapshot.activeProfileId == result.profileId && checks.store.binding(repository.snapshot) != null
                        request.recordCommitted?.invoke(AiOperationResult.Completed(com.mutx163.qingyu.core.MiniJson.encode(
                            mapOf("bindingStatus" to if (checks.offer != null) "offered" else "not_offered", "autoRefreshBound" to autoRefreshBound))))
                        imported = true
                    }
                }
            }, onOpenPage = ::open, repository = repository, fetch = fetch, targetId = request.profileId,
                courseChecks = checks, providedConfirmation = confirmation, onConfirmationCancelled = ::cancel,
                aiSessionId = controlId, aiControlProfileId = payload["ownerProfileId"] as? String, aiAuthorize = request.authorize, debugScript = debugScript,
                aiRecordCommitted = request.recordCommitted, aiAuthorizeSharedWrite = request.authorizeSharedWrite)
        }
    }
}
