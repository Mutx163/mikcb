package com.mutx163.qingyu.pages.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.*
import com.mutx163.qingyu.pages.LocalNestedBackStacks
import com.mutx163.qingyu.pages.LocalShellSwipeDismiss
import com.mutx163.qingyu.pages.import.warehouse.WarehouseStrings
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.core.MiniJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.ExpandLess
import top.yukonga.miuix.kmp.icon.symbol.ExpandMore
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.util.UUID

private object ServiceSettings : NavKey
private object TranscriptionSettings : NavKey

@Composable
fun AiSettingsPage(onBack: () -> Unit, createAiClient: () -> AiClient, session: AiSessionViewModel? = null) {
    val context = LocalContext.current
    val store = remember(context) { AiLocalStore(context) }
    val editRequest = session?.pending?.takeIf { it.kind == AiUserActionKind.EDIT_SERVICE && it.pageId == "ai.settings" }
    val editToken = if (editRequest != null) session.actionToken else -1
    fun finishEdit(result: AiOperationResult) {
        if (editRequest != null && session.complete(editRequest.id, result, editToken)) onBack()
    }
    fun leaveSettings() {
        if (editRequest == null) return onBack()
        finishEdit(AiOperationResult.Cancelled("ai_cancelled"))
    }
    if (editRequest != null) {
        val activity = androidx.activity.compose.LocalActivity.current
        DisposableEffect(editToken) {
            onDispose {
                if (activity?.isChangingConfigurations != true) {
                    session.complete(editRequest.id, AiOperationResult.Cancelled("ai_cancelled"), editToken)
                }
            }
        }
    }
    androidx.activity.compose.BackHandler(enabled = editRequest != null, onBack = ::leaveSettings)
    val editArguments = remember(editToken) { editRequest?.let { MiniJson.parse(it.payloadJson) as Map<*, *> } }
    val action = editArguments?.get("action")
    if (action in setOf("edit_transcription", "configure_transcription", "clear_transcription_key")) {
        AiTranscriptionSettings(store.selected()?.id, ::leaveSettings, editRequest, editToken, session, ::finishEdit)
        return
    }
    key(editToken) {
        AiServiceSettings(store, createAiClient, editRequest, editToken, editArguments, session, ::leaveSettings, ::finishEdit)
    }
}

@Composable
private fun AiServiceSettings(
    store: AiLocalStore,
    createAiClient: () -> AiClient,
    editRequest: AiUserActionRequest?,
    editToken: Int,
    editArguments: Map<*, *>?,
    session: AiSessionViewModel?,
    leaveSettings: () -> Unit,
    finishEdit: (AiOperationResult) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    val action = editArguments?.get("action")
    val editingPermissions = action == "permissions"
    val showService = editRequest == null || action in setOf("edit_service", "configure_service")
    var entries by remember { mutableStateOf(store.endpoints()) }
    val target = editArguments?.get("id") as? String
    var selected by remember {
        mutableStateOf(if (editRequest == null) store.selected() else entries.firstOrNull { it.id == target })
    }
    if (!editingPermissions && selected == null && (target != null || action == "clear_key")) {
        LaunchedEffect(Unit) { finishEdit(AiOperationResult.Failed("ai_invalid_service", "ai_invalid_service")) }
        return
    }
    val backStack = remember { navBackStackOf(ServiceSettings) }
    val swipeDismiss = LocalShellSwipeDismiss.current
    LocalNestedBackStacks.current?.let { stacks ->
        val host = checkNotNull(LocalNavTransitionScope.current.entryKey)
        DisposableEffect(stacks, host, backStack) {
            stacks[host] = backStack
            onDispose { stacks.remove(host) }
        }
    }
    val serviceList = rememberLazyListState()
    var name by remember(selected) { mutableStateOf(editArguments?.get("name") as? String ?: selected?.name.orEmpty()) }
    var address by remember(selected) { mutableStateOf(editArguments?.get("baseUrl") as? String ?: selected?.baseUrl.orEmpty()) }
    var model by remember(selected) { mutableStateOf(editArguments?.get("model") as? String ?: selected?.model.orEmpty()) }
    var key by remember(selected) { mutableStateOf(selected?.id?.let(store::key).orEmpty()) }
    var temperature by remember(selected) { mutableStateOf(if (editArguments?.containsKey("temperature") == true) editArguments["temperature"]?.toString().orEmpty() else selected?.temperature?.toString().orEmpty()) }
    var topP by remember(selected) { mutableStateOf(if (editArguments?.containsKey("topP") == true) editArguments["topP"]?.toString().orEmpty() else selected?.topP?.toString().orEmpty()) }
    var tokens by remember(selected) { mutableStateOf(if (editArguments?.containsKey("maxTokens") == true) editArguments["maxTokens"]?.toString().orEmpty() else selected?.maxTokens?.toString().orEmpty()) }
    var timeout by remember(selected) { mutableStateOf((editArguments?.get("timeoutSeconds") ?: selected?.timeoutSeconds ?: 120).toString()) }
    var parameter by remember(selected) { mutableStateOf(editArguments?.get("tokenParameter") as? String ?: selected?.tokenParameter ?: "max_completion_tokens") }
    var json by remember(selected) { mutableStateOf((editArguments?.get("responseFormat") ?: selected?.responseFormat) == "json_object") }
    var vision by remember(selected) { mutableStateOf(editArguments?.get("vision") as? Boolean ?: (store.selected(true)?.id == selected?.id)) }
    var advanced by remember { mutableStateOf(false) }
    var pickingService by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var client by remember { mutableStateOf<AiClient?>(null) }
    var toolClient by remember { mutableStateOf<com.mutx163.qingyu.platform.ai.QingyuKoogHttpClient?>(null) }
    var showKey by remember(selected) { mutableStateOf(false) }
    var availableModels by remember { mutableStateOf<List<String>>(emptyList()) }
    val permissions = remember {
        mutableStateMapOf("read" to store.permission("read"), "settings" to store.permission("settings"), "write" to store.permission("write"))
    }
    var storeRevision by remember { mutableIntStateOf(0) }
    fun leaveTranscription() {
        if (backStack.lastOrNull() == TranscriptionSettings) {
            backStack.removeLastOrNull()
            storeRevision++
        }
    }
    DisposableEffect(Unit) { onDispose { client?.cancel(); toolClient?.close() } }
    fun endpoint() = AiEndpoint(selected?.id ?: UUID.randomUUID().toString(), name.ifBlank { model }, address.trim(), model.trim(),
        temperature.takeIf(String::isNotBlank)?.toDouble(), topP.takeIf(String::isNotBlank)?.toDouble(), tokens.takeIf(String::isNotBlank)?.toInt(),
        parameter, when (json) { true -> "json_object"; false -> "prompt" }, timeout.toInt())
    fun run(test: Boolean, imageTest: Boolean = false) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val draft = endpoint()
                val credential = key
                val useForVision = vision
                if (test) {
                    withContext(Dispatchers.IO) {
                        if (!imageTest) {
                            val connection = com.mutx163.qingyu.platform.ai.QingyuKoogHttpClient(draft, credential)
                            toolClient = connection
                            com.mutx163.qingyu.platform.ai.AiKoogRunner().verifyToolSupport(draft, connection)
                            return@withContext
                        }
                        val request = createAiClient()
                        client = request
                        com.mutx163.qingyu.platform.ai.verifyAiVision(request, draft, credential)
                    }
                    snackbar.show(AiStrings.testPassed.text)
                    return@launch
                }
                val result = withContext(Dispatchers.IO) {
                    commitAiSettingsEdit(editRequest, editToken, session) {
                        store.save(draft, credential, useForVision)
                        AiOperationResult.Completed(MiniJson.encode(draft.toJson()))
                    }
                }
                entries = store.endpoints()
                selected = draft
                storeRevision++
                snackbar.show(AiStrings.saved.text)
                finishEdit(result)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
            finally { busy = false; client = null; toolClient = null }
        }
    }
    fun getModels() {
        if (busy) return
        scope.launch {
            busy = true
            try {
                val draft = endpoint()
                val request = createAiClient()
                client = request
                availableModels = withContext(Dispatchers.IO) { request.models(draft, key) }
            } catch (error: Exception) {
                snackbar.show(AiStrings.error(error.message))
            } finally {
                busy = false
                client = null
            }
        }
    }
    fun setPermission(name: String, allowed: Boolean) {
        if (editingPermissions) {
            permissions[name] = allowed
            return
        }
        if (busy) return
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { store.savePermission(name, allowed) }
                permissions[name] = allowed
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
            finally { busy = false }
        }
    }
    fun confirmPermissions() {
        if (busy) return
        busy = true
        val draft = permissions.toMap()
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    commitAiSettingsEdit(editRequest, editToken, session) {
                        draft.forEach { (name, allowed) ->
                            if (store.permission(name) != allowed) store.savePermission(name, allowed)
                        }
                        AiOperationResult.Completed(MiniJson.encode(draft))
                    }
                }
                finishEdit(result)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
            finally { busy = false }
        }
    }
    fun removeServiceData(entry: AiEndpoint, delete: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                if (delete) {
                    withContext(Dispatchers.IO) { store.delete(entry.id) }
                    entries = store.endpoints()
                    selected = store.selected()
                    storeRevision++
                    return@launch
                }
                val result = withContext(Dispatchers.IO) {
                    commitAiSettingsEdit(editRequest, editToken, session) {
                        store.clearKey(entry.id)
                        AiOperationResult.Completed("key_cleared")
                    }
                }
                key = ""
                showKey = false
                storeRevision++
                snackbar.show(AiStrings.saved.text)
                finishEdit(result)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
            finally { busy = false }
        }
    }
    val services: @Composable () -> Unit = {
        QingyuPageScaffold(
            title = if (editingPermissions) AiStrings.permissions.text else AiStrings.services.text,
            onBack = { if (backStack.last() == ServiceSettings) leaveSettings() },
            bottomBar = {
                if (showService || editingPermissions) Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Button(onClick = {
                        when (editingPermissions) {
                            true -> confirmPermissions()
                            false -> run(false)
                        }
                    }, enabled = !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColorsPrimary()) {
                        Text(if (editingPermissions) AiStrings.confirm.text else AiStrings.save.text)
                    }
                }
            },
        ) {
            QingyuPageList(innerPadding = innerPadding, scrollBehavior = scrollBehavior, state = serviceList,
                contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!editingPermissions) item {
                    QingyuSectionTitle(AiStrings.currentService.text)
                    QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                        ArrowPreference(title = selected?.name ?: AiStrings.newService.text, summary = selected?.model,
                            enabled = !busy && editRequest == null, onClick = { pickingService = true })
                    }
                }
                if (showService) item {
                    QingyuSectionTitle(AiStrings.connectionConfig.text)
                    QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                        QingyuTextFieldPreference(name, { name = it }, title = AiStrings.serviceName.text, enabled = !busy,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AiTextField(address, { address = it }, label = AiStrings.address.text, singleLine = true, enabled = !busy,
                                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
                            AiTextField(model, { model = it }, label = AiStrings.model.text, singleLine = true, enabled = !busy,
                                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next), trailingIcon = {
                                    IconButton(onClick = ::getModels, enabled = !busy) {
                                        Icon(MiuixIcons.Symbol.ListView.toImageVector(), contentDescription = AiStrings.getModels.text)
                                    }
                                })
                            AiTextField(key, { key = it }, label = AiStrings.key.text,
                                visualTransformation = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                                singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth(), trailingIcon = {
                                    IconButton(onClick = { showKey = !showKey }) {
                                        Icon(if (showKey) MiuixIcons.Symbol.Hide.toImageVector() else MiuixIcons.Symbol.Show.toImageVector(),
                                            contentDescription = AiStrings.showKey.text)
                                    }
                                })
                        }
                        SwitchPreference(title = AiStrings.visionModel.text, checked = vision, enabled = !busy, onCheckedChange = { vision = it })
                    }
                    Text(AiStrings.requestNotice.text, Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
                        style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                if (showService) item {
                    QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                        BasicComponent(title = AiStrings.advanced.text, onClick = { advanced = !advanced }, endActions = {
                            Icon(
                                imageVector = if (advanced) MiuixIcons.Symbol.ExpandLess.toImageVector() else MiuixIcons.Symbol.ExpandMore.toImageVector(),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        })
                        if (advanced) {
                            QingyuTextFieldPreference(temperature, { temperature = it }, title = AiStrings.temperature.text, enabled = !busy,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next))
                            QingyuTextFieldPreference(topP, { topP = it }, title = AiStrings.topP.text, enabled = !busy,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next))
                            QingyuTextFieldPreference(tokens, { tokens = it }, title = AiStrings.tokenLimit.text, enabled = !busy,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next))
                            QingyuTextFieldPreference(timeout, { timeout = it }, title = AiStrings.timeout.text, enabled = !busy,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done))
                            ArrowPreference(title = AiStrings.tokenParameter.text, summary = parameter, enabled = !busy,
                                onClick = { parameter = if (parameter == "max_tokens") "max_completion_tokens" else "max_tokens" })
                            SwitchPreference(title = AiStrings.outputFormat.text, summary = "JSON", checked = json, enabled = !busy,
                                onCheckedChange = { json = it })
                        }
                    }
                }
                if (showService) item {
                    QingyuSectionTitle(AiStrings.connectionTests.text)
                    QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { run(true) }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(AiStrings.test.text) }
                            Button(onClick = { run(true, true) }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(AiStrings.testVision.text) }
                        }
                        if (client != null || toolClient != null) TextButton(text = AiStrings.stop.text, onClick = { client?.cancel(); toolClient?.close() }, modifier = Modifier.fillMaxWidth())
                    }
                }
                if (editRequest == null || editingPermissions) item {
                    if (!editingPermissions) QingyuSectionTitle(AiStrings.permissions.text)
                    QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                        SwitchPreference(title = AiStrings.readTimetable.text, checked = permissions.getValue("read"), enabled = !busy,
                            onCheckedChange = { setPermission("read", it) })
                        SwitchPreference(title = AiStrings.readSettings.text, checked = permissions.getValue("settings"), enabled = !busy,
                            onCheckedChange = { setPermission("settings", it) })
                        SwitchPreference(title = AiStrings.writeChanges.text, checked = permissions.getValue("write"), enabled = !busy,
                            onCheckedChange = { setPermission("write", it) })
                    }
                }
                if (editRequest == null) item {
                    val transcription = remember(storeRevision) {
                        store.transcription()?.takeIf { store.transcriptionKey(it).isNotBlank() }
                    }
                    QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                        ArrowPreference(
                            title = AiStrings.transcription.text,
                            summary = transcription?.model ?: WarehouseStrings.unsetConfigLabel.text,
                            enabled = !busy,
                            onClick = { if (backStack.last() == ServiceSettings) backStack.add(TranscriptionSettings) },
                        )
                    }
                }
                if (editRequest == null || action == "clear_key") selected?.let { entry ->
                    item {
                        QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                            ArrowPreference(title = AiStrings.clearKey.text, enabled = !busy,
                                onClick = { removeServiceData(entry, delete = false) })
                            if (editRequest == null) ArrowPreference(title = AiStrings.delete.text, enabled = !busy,
                                onClick = { removeServiceData(entry, delete = true) })
                        }
                    }
                }
            }
        }
    }
    NavDisplay(
        backStack = backStack,
        modifier = Modifier.fillMaxSize(),
        onBack = ::leaveTranscription,
        transition = NavTransitions.MiuixDefault,
        effects = NavDisplayEffects.Default,
    ) {
        entry<ServiceSettings> { services() }
        entry<TranscriptionSettings>(swipeDismiss = swipeDismiss) { AiTranscriptionSettings(selected?.id, ::leaveTranscription) }
    }
    QingyuSheet(show = pickingService, title = AiStrings.currentService.text, onDismissRequest = { pickingService = false }) {
        QingyuCard(Modifier.fillMaxWidth()) {
            entries.forEach { entry ->
                ArrowPreference(title = entry.name, summary = entry.model, enabled = !busy,
                    onClick = { selected = entry; pickingService = false })
            }
            ArrowPreference(title = AiStrings.newService.text, enabled = !busy,
                onClick = { selected = null; pickingService = false })
        }
    }
    var shownModels by remember { mutableStateOf(availableModels) }
    if (availableModels.isNotEmpty()) shownModels = availableModels
    QingyuSheet(show = availableModels.isNotEmpty(), title = AiStrings.model.text,
        contentScrolls = true, maxHeightFraction = 0.65f, onDismissRequest = { availableModels = emptyList() }) {
        Column(Modifier.fillMaxWidth()) {
            val modelListState = rememberLazyListState()
            val canScrollModels = modelListState.canScrollBackward || modelListState.canScrollForward
            LazyColumn(
                state = modelListState,
                userScrollEnabled = canScrollModels,
                modifier = Modifier.weight(1f, fill = false).overScrollVertical(isEnabled = { canScrollModels }),
            ) {
                shownModels.forEach { entry -> item(key = entry) {
                    ArrowPreference(title = entry, onClick = { model = entry; availableModels = emptyList() })
                } }
            }
            Spacer(Modifier.height(bottomInset))
        }
    }
}

internal fun commitAiSettingsEdit(request: AiUserActionRequest?, token: Int, session: AiSessionViewModel?,
    save: () -> AiOperationResult.Completed,
): AiOperationResult.Completed {
    if (request != null && session?.isCurrent(request.id, token) != true) throw CancellationException("ai_cancelled")
    return save().also { request?.recordCommitted?.invoke(it) }
}
