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
import kotlinx.coroutines.Dispatchers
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
fun AiSettingsPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { AiLocalStore(context) }
    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    var entries by remember { mutableStateOf(store.endpoints()) }
    var selected by remember { mutableStateOf(store.selected()) }
    var name by remember(selected) { mutableStateOf(selected?.name.orEmpty()) }
    var address by remember(selected) { mutableStateOf(selected?.baseUrl.orEmpty()) }
    var model by remember(selected) { mutableStateOf(selected?.model.orEmpty()) }
    var key by remember(selected) { mutableStateOf(selected?.id?.let(store::key).orEmpty()) }
    var temperature by remember(selected) { mutableStateOf(selected?.temperature?.toString().orEmpty()) }
    var topP by remember(selected) { mutableStateOf(selected?.topP?.toString().orEmpty()) }
    var tokens by remember(selected) { mutableStateOf(selected?.maxTokens?.toString().orEmpty()) }
    var timeout by remember(selected) { mutableStateOf((selected?.timeoutSeconds ?: 120).toString()) }
    var parameter by remember(selected) { mutableStateOf(selected?.tokenParameter ?: "max_completion_tokens") }
    var json by remember(selected) { mutableStateOf(selected?.responseFormat == "json_object") }
    var vision by remember(selected) { mutableStateOf(store.selected(true)?.id == selected?.id) }
    var advanced by remember { mutableStateOf(false) }
    var permissionsExpanded by remember { mutableStateOf(false) }
    var testsExpanded by remember { mutableStateOf(false) }
    var managementExpanded by remember { mutableStateOf(false) }
    var pickingService by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var client by remember { mutableStateOf<OkHttpAiClient?>(null) }
    var showKey by remember { mutableStateOf(false) }
    var availableModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var readPermission by remember { mutableStateOf(store.permission("read")) }
    var settingsPermission by remember { mutableStateOf(store.permission("settings")) }
    var writePermission by remember { mutableStateOf(store.permission("write")) }
    DisposableEffect(Unit) { onDispose { client?.cancel() } }
    fun endpoint() = AiEndpoint(selected?.id ?: UUID.randomUUID().toString(), name.ifBlank { model }, address.trim(), model.trim(),
        temperature.takeIf(String::isNotBlank)?.toDouble(), topP.takeIf(String::isNotBlank)?.toDouble(), tokens.takeIf(String::isNotBlank)?.toInt(),
        parameter, when (json) { true -> "json_object"; false -> "prompt" }, timeout.toInt())
    fun run(test: Boolean, imageTest: Boolean = false) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val draft = endpoint()
                withContext(Dispatchers.IO) {
                    when (test) {
                        true -> {
                            val request = OkHttpAiClient(); client = request
                            val image = when (imageTest) {
                                true -> {
                                    val bitmap = android.graphics.Bitmap.createBitmap(200, 100, android.graphics.Bitmap.Config.ARGB_8888)
                                    try {
                                        val canvas = android.graphics.Canvas(bitmap)
                                        canvas.drawColor(android.graphics.Color.WHITE)
                                        canvas.drawText("QY 123", 10f, 65f, android.graphics.Paint().apply { color = android.graphics.Color.BLACK; textSize = 36f })
                                        val bytes = java.io.ByteArrayOutputStream(); bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bytes)
                                        listOf("data:image/png;base64," + android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP))
                                    } finally { bitmap.recycle() }
                                }
                                false -> emptyList()
                            }
                            val response = request.complete(draft, key, listOf(AiMessage("user", when (imageTest) {
                                true -> "Read the text in this image. Reply as JSON: {\"action\":\"reply\",\"reply\":\"exact image text\"}"
                                false -> "Reply with JSON: {\"action\":\"reply\",\"reply\":\"OK\"}"
                            }, image)))
                            if (imageTest) require(response.text.contains("123")) { "ai_invalid_response" }
                        }
                        false -> store.save(draft, key, vision)
                    }
                }
                if (!test) { entries = store.endpoints(); selected = draft }
                snackbar.show(when (test) { true -> AiStrings.testPassed.text; false -> AiStrings.saved.text })
            } catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
            finally { busy = false; client = null }
        }
    }
    fun getModels() {
        if (busy) return
        scope.launch {
            busy = true
            try {
                val draft = endpoint()
                availableModels = withContext(Dispatchers.IO) { OkHttpAiClient().models(draft, key) }
            } catch (error: Exception) {
                snackbar.show(AiStrings.error(error.message))
            } finally {
                busy = false
            }
        }
    }
    QingyuPageScaffold(
        title = AiStrings.services.text,
        onBack = onBack,
        bottomBar = {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Button(onClick = { run(false) }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColorsPrimary()) { Text(AiStrings.save.text) }
            }
        },
    ) {
        QingyuPageList(innerPadding = innerPadding, scrollBehavior = scrollBehavior,
            contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                QingyuSectionTitle(AiStrings.currentService.text)
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    ArrowPreference(title = selected?.name ?: AiStrings.newService.text, summary = selected?.model,
                        enabled = !busy, onClick = { pickingService = true })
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
                        SwitchPreference(title = AiStrings.readTimetable.text, checked = readPermission, onCheckedChange = { allowed ->
                            scope.launch { withContext(Dispatchers.IO) { store.savePermission("read", allowed) }; readPermission = allowed }
                        })
                        SwitchPreference(title = AiStrings.readSettings.text, checked = settingsPermission, onCheckedChange = { allowed ->
                            scope.launch { withContext(Dispatchers.IO) { store.savePermission("settings", allowed) }; settingsPermission = allowed }
                        })
                        SwitchPreference(title = AiStrings.writeChanges.text, checked = writePermission, onCheckedChange = { allowed ->
                            scope.launch { withContext(Dispatchers.IO) { store.savePermission("write", allowed) }; writePermission = allowed }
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
                    if (busy) TextButton(text = AiStrings.stop.text, onClick = { client?.cancel() }, modifier = Modifier.fillMaxWidth())
                }
            }
            item {
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    ArrowPreference(title = AiStrings.manageService.text, onClick = { managementExpanded = !managementExpanded })
                    if (managementExpanded) {
                        TextButton(text = AiStrings.newService.text, enabled = !busy, onClick = { selected = null }, modifier = Modifier.fillMaxWidth())
                        selected?.let { entry -> TextButton(text = AiStrings.clearKey.text, onClick = {
                            scope.launch { try { withContext(Dispatchers.IO) { store.clearKey(entry.id) }; key = "" } catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) } }
                        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                        selected?.let { entry -> TextButton(text = AiStrings.delete.text, onClick = {
                            scope.launch { try { withContext(Dispatchers.IO) { store.delete(entry.id) }; entries = store.endpoints(); selected = null }
                            catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) } }
                        }, enabled = !busy, modifier = Modifier.fillMaxWidth()) }
                    }
                }
            }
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
