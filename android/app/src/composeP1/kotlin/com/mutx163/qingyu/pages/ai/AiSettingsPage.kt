package com.mutx163.qingyu.pages.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.*
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.platform.OkHttpAiClient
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
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import java.util.UUID

@Composable
fun AiSettingsPage(onBack: () -> Unit, session: AiSessionViewModel? = null) {
    val context = LocalContext.current
    val store = remember(context) { AiLocalStore(context) }
    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    val editRequest = session?.pending?.takeIf { it.kind == AiUserActionKind.EDIT_SERVICE }
    val editToken = session?.actionToken ?: -1
    androidx.activity.compose.BackHandler(enabled = editRequest != null) {
        editRequest?.let { session?.complete(it.id, AiOperationResult.Cancelled("ai_cancelled"), editToken) }
        onBack()
    }
    val editArguments = remember(editRequest?.id, editToken) { editRequest?.let { MiniJson.parse(it.payloadJson) as Map<*, *> } }
    if ((editArguments?.get("action") as? String)?.endsWith("transcription") == true || editArguments?.get("action") == "clear_transcription_key") {
        QingyuPageScaffold(title = AiStrings.transcription.text, onBack = {
            editRequest?.let { session?.complete(it.id, AiOperationResult.Cancelled("ai_cancelled"), editToken) }
            onBack()
        }) {
            QingyuPageList(innerPadding = innerPadding, scrollBehavior = scrollBehavior) {
                item { AiTranscriptionSettings(store.selected()?.id, request = editRequest, token = editToken, session = session) }
            }
        }
        return
    }
    var entries by remember { mutableStateOf(store.endpoints()) }
    var selected by remember(editToken) { mutableStateOf(if (editRequest == null || editArguments?.get("action") == "permissions") store.selected()
        else entries.firstOrNull { it.id == editArguments?.get("id") }) }
    var name by remember(selected, editToken) { mutableStateOf(editArguments?.get("name") as? String ?: selected?.name.orEmpty()) }
    var address by remember(selected, editToken) { mutableStateOf(editArguments?.get("baseUrl") as? String ?: selected?.baseUrl.orEmpty()) }
    var model by remember(selected, editToken) { mutableStateOf(editArguments?.get("model") as? String ?: selected?.model.orEmpty()) }
    var key by remember(selected, editToken) { mutableStateOf(selected?.id?.let(store::key).orEmpty()) }
    var temperature by remember(selected, editToken) { mutableStateOf(if (editArguments?.containsKey("temperature") == true) editArguments["temperature"]?.toString().orEmpty() else selected?.temperature?.toString().orEmpty()) }
    var topP by remember(selected, editToken) { mutableStateOf(if (editArguments?.containsKey("topP") == true) editArguments["topP"]?.toString().orEmpty() else selected?.topP?.toString().orEmpty()) }
    var tokens by remember(selected, editToken) { mutableStateOf(if (editArguments?.containsKey("maxTokens") == true) editArguments["maxTokens"]?.toString().orEmpty() else selected?.maxTokens?.toString().orEmpty()) }
    var timeout by remember(selected, editToken) { mutableStateOf((editArguments?.get("timeoutSeconds") ?: selected?.timeoutSeconds ?: 120).toString()) }
    var parameter by remember(selected, editToken) { mutableStateOf(editArguments?.get("tokenParameter") as? String ?: selected?.tokenParameter ?: "max_completion_tokens") }
    var json by remember(selected, editToken) { mutableStateOf((editArguments?.get("responseFormat") ?: selected?.responseFormat) == "json_object") }
    var vision by remember(selected, editToken) { mutableStateOf(editArguments?.get("vision") as? Boolean ?: (store.selected(true)?.id == selected?.id)) }
    var advanced by remember { mutableStateOf(false) }
    var permissionsExpanded by remember { mutableStateOf(false) }
    var testsExpanded by remember { mutableStateOf(false) }
    var pickingService by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var client by remember { mutableStateOf<OkHttpAiClient?>(null) }
    var toolClient by remember { mutableStateOf<com.mutx163.qingyu.platform.ai.QingyuKoogHttpClient?>(null) }
    var showKey by remember { mutableStateOf(false) }
    var availableModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var readPermission by remember { mutableStateOf(store.permission("read")) }
    var settingsPermission by remember { mutableStateOf(store.permission("settings")) }
    var writePermission by remember { mutableStateOf(store.permission("write")) }
    var storeRevision by remember { mutableIntStateOf(0) }
    LaunchedEffect(editRequest?.id, editToken) {
        if (editRequest == null) return@LaunchedEffect
        if (editArguments?.get("action") == "permissions") permissionsExpanded = true
    }
    DisposableEffect(Unit) { onDispose { client?.cancel(); toolClient?.close() } }
    fun endpoint() = AiEndpoint(selected?.id ?: UUID.randomUUID().toString(), name.ifBlank { model }, address.trim(), model.trim(),
        temperature.takeIf(String::isNotBlank)?.toDouble(), topP.takeIf(String::isNotBlank)?.toDouble(), tokens.takeIf(String::isNotBlank)?.toInt(),
        parameter, when (json) { true -> "json_object"; false -> "prompt" }, timeout.toInt())
    fun run(test: Boolean, imageTest: Boolean = false) {
        if (busy) return
        busy = true
        val request = editRequest
        val token = editToken
        val action = editArguments?.get("action")
        val target = editArguments?.get("id") as? String
        scope.launch {
            try {
                val draft = endpoint()
                withContext(Dispatchers.IO) {
                    when (test) {
                        true -> {
                            if (!imageTest) {
                                val connection = com.mutx163.qingyu.platform.ai.QingyuKoogHttpClient(draft, key)
                                toolClient = connection
                                com.mutx163.qingyu.platform.ai.AiKoogRunner().verifyToolSupport(draft, connection)
                                return@withContext
                            }
                            val request = OkHttpAiClient(); client = request
                            com.mutx163.qingyu.platform.ai.verifyAiVision(request, draft, key)
                        }
                        false -> {
                            commitAiSettingsEdit(request, token, session) {
                                store.save(draft, key, vision)
                                AiOperationResult.Completed(MiniJson.encode(store.endpoints().first { it.id == draft.id }.toJson()))
                            }
                        }
                    }
                }
                if (!test) {
                    entries = store.endpoints(); selected = draft
                    storeRevision++
                    if (request != null && action in setOf("edit_service", "configure_service") && (target == null || target == draft.id))
                        session?.complete(request.id, AiOperationResult.Completed(MiniJson.encode(store.endpoints().first { it.id == draft.id }.toJson())), token)
                }
                snackbar.show(when (test) { true -> AiStrings.testPassed.text; false -> AiStrings.saved.text })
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
                val request = OkHttpAiClient()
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
    fun setPermission(name: String, allowed: Boolean, onSaved: () -> Unit) {
        if (busy) return
        busy = true
        val request = editRequest
        val token = editToken
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    commitAiSettingsEdit(request, token, session) {
                        store.savePermission(name, allowed)
                        AiOperationResult.Completed(MiniJson.encode(mapOf(
                            "read" to store.permission("read"), "settings" to store.permission("settings"), "write" to store.permission("write"))))
                    }
                }
                onSaved()
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
            finally { busy = false }
        }
    }
    QingyuPageScaffold(
        title = AiStrings.services.text,
        onBack = {
            editRequest?.let { session?.complete(it.id, AiOperationResult.Cancelled("ai_cancelled"), editToken) }
            onBack()
        },
        bottomBar = {
            if (editRequest == null || editArguments?.get("action") in setOf("edit_service", "configure_service")) Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Button(onClick = { run(false) }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary()) { Text(AiStrings.save.text) }
            }
        },
    ) {
        QingyuPageList(innerPadding = innerPadding, scrollBehavior = scrollBehavior,
            contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (editRequest == null) item { AiTranscriptionSettings(selected?.id, storeRevision) }
            item {
                QingyuSectionTitle(AiStrings.currentService.text)
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    ArrowPreference(title = selected?.name ?: AiStrings.newService.text, summary = selected?.model,
                        enabled = !busy && editRequest == null, onClick = { pickingService = true })
                }
            }
            item {
                QingyuSectionTitle(AiStrings.connectionConfig.text)
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AiTextField(name, { name = it }, label = AiStrings.serviceName.text, singleLine = true, modifier = Modifier.fillMaxWidth())
                        AiTextField(address, { address = it }, label = AiStrings.address.text, singleLine = true, modifier = Modifier.fillMaxWidth())
                        AiTextField(model, { model = it }, label = AiStrings.model.text, singleLine = true,
                            modifier = Modifier.fillMaxWidth(), trailingIcon = {
                                IconButton(onClick = ::getModels, enabled = !busy) {
                                    Icon(MiuixIcons.Symbol.ListView.toImageVector(), contentDescription = AiStrings.getModels.text)
                                }
                            })
                        AiTextField(key, { key = it }, label = AiStrings.key.text,
                            visualTransformation = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true, modifier = Modifier.fillMaxWidth(), trailingIcon = {
                                IconButton(onClick = { showKey = !showKey }) {
                                    Icon(if (showKey) MiuixIcons.Symbol.Hide.toImageVector() else MiuixIcons.Symbol.Show.toImageVector(),
                                        contentDescription = AiStrings.showKey.text)
                                }
                            })
                    }
                    SwitchPreference(title = AiStrings.visionModel.text, checked = vision, onCheckedChange = { vision = it })
                }
                Text(AiStrings.requestNotice.text, Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
                    style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            item {
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    ArrowPreference(title = AiStrings.advanced.text, onClick = { advanced = !advanced })
                    if (advanced) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AiTextField(temperature, { temperature = it }, label = AiStrings.temperature.text, singleLine = true, modifier = Modifier.weight(1f))
                            AiTextField(topP, { topP = it }, label = AiStrings.topP.text, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AiTextField(tokens, { tokens = it }, label = AiStrings.tokenLimit.text, singleLine = true, modifier = Modifier.weight(1f))
                            AiTextField(timeout, { timeout = it }, label = AiStrings.timeout.text, singleLine = true, modifier = Modifier.weight(1f))
                        }
                    }
                    if (advanced) {
                        ArrowPreference(title = AiStrings.tokenParameter.text, summary = parameter,
                            onClick = { parameter = if (parameter == "max_tokens") "max_completion_tokens" else "max_tokens" })
                        SwitchPreference(title = AiStrings.outputFormat.text, summary = "JSON", checked = json,
                            onCheckedChange = { json = it })
                    }
                }
            }
            item {
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    ArrowPreference(title = AiStrings.permissions.text, onClick = { permissionsExpanded = !permissionsExpanded })
                    if (permissionsExpanded) {
                        SwitchPreference(title = AiStrings.readTimetable.text, checked = readPermission, enabled = !busy && (editRequest == null || editArguments?.get("action") == "permissions"), onCheckedChange = { allowed ->
                            setPermission("read", allowed) { readPermission = allowed }
                        })
                        SwitchPreference(title = AiStrings.readSettings.text, checked = settingsPermission, enabled = !busy && (editRequest == null || editArguments?.get("action") == "permissions"), onCheckedChange = { allowed ->
                            setPermission("settings", allowed) { settingsPermission = allowed }
                        })
                        SwitchPreference(title = AiStrings.writeChanges.text, checked = writePermission, enabled = !busy && (editRequest == null || editArguments?.get("action") == "permissions"), onCheckedChange = { allowed ->
                            setPermission("write", allowed) { writePermission = allowed }
                        })
                        if (editArguments?.get("action") == "permissions") TextButton(text = AiStrings.confirm.text, enabled = !busy, onClick = {
                            editRequest?.let { request ->
                                if (session?.isCurrent(request.id, editToken) != true) return@let
                                val result = AiOperationResult.Completed(MiniJson.encode(mapOf(
                                    "read" to store.permission("read"), "settings" to store.permission("settings"), "write" to store.permission("write"))))
                                request.recordCommitted?.invoke(result)
                                session.complete(request.id, result, editToken)
                            }
                        })
                    }
                }
            }
            item {
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    ArrowPreference(title = AiStrings.connectionTests.text, onClick = { testsExpanded = !testsExpanded })
                    if (testsExpanded) {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { run(true) }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(AiStrings.test.text) }
                            Button(onClick = { run(true, true) }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(AiStrings.testVision.text) }
                        }
                    }
                    if (busy) TextButton(text = AiStrings.stop.text, onClick = { client?.cancel(); toolClient?.close() }, modifier = Modifier.fillMaxWidth())
                }
            }
            selected?.let { entry -> item {
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    ArrowPreference(title = AiStrings.clearKey.text, enabled = !busy && (editRequest == null || editArguments?.get("action") == "clear_key" && editArguments["id"] == entry.id), onClick = {
                        val request = editRequest
                        val token = editToken
                        val matches = editArguments?.get("action") == "clear_key" && editArguments["id"] == entry.id
                        busy = true
                        scope.launch { try {
                            withContext(Dispatchers.IO) {
                                commitAiSettingsEdit(request, token, session) {
                                    store.clearKey(entry.id)
                                    AiOperationResult.Completed("key_cleared")
                                }
                            }; key = ""
                            storeRevision++
                            if (matches && request != null && store.key(entry.id).isEmpty()) session?.complete(request.id, AiOperationResult.Completed("key_cleared"), token)
                        }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
                            finally { busy = false } }
                    })
                    ArrowPreference(title = AiStrings.delete.text, enabled = !busy && editRequest == null, onClick = {
                        scope.launch { try { withContext(Dispatchers.IO) { store.delete(entry.id) }; entries = store.endpoints(); selected = null; storeRevision++ }
                            catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) } }
                    })
                }
            } }
        }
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
            LazyColumn(Modifier.weight(1f, fill = false).overScrollVertical()) {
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
