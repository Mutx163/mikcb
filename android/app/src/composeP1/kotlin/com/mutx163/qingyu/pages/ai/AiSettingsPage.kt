package com.mutx163.qingyu.pages.ai

import androidx.compose.foundation.layout.*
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
import top.yukonga.miuix.kmp.theme.MiuixTheme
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
    QingyuPageScaffold(title = AiStrings.services.text, onBack = onBack) {
        QingyuPageList(innerPadding = innerPadding, scrollBehavior = scrollBehavior,
            contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    entries.forEach { entry -> ArrowPreference(title = entry.name, summary = entry.model, onClick = { selected = entry }) }
                    ArrowPreference(title = AiStrings.newService.text, onClick = { selected = null })
                }
            }
            item {
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AiTextField(name, { name = it }, label = AiStrings.serviceName.text, singleLine = true, modifier = Modifier.fillMaxWidth())
                        AiTextField(address, { address = it }, label = AiStrings.address.text, singleLine = true, modifier = Modifier.fillMaxWidth())
                        AiTextField(model, { model = it }, label = AiStrings.model.text, singleLine = true, modifier = Modifier.fillMaxWidth())
                        AiTextField(key, { key = it }, label = AiStrings.key.text, visualTransformation = when (showKey) { true -> androidx.compose.ui.text.input.VisualTransformation.None; false -> PasswordVisualTransformation() }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text(AiStrings.requestNotice.text, style = MiuixTheme.textStyles.body2)
                    }
                    SwitchPreference(title = AiStrings.visionModel.text, checked = vision, onCheckedChange = { vision = it })
                    SwitchPreference(title = AiStrings.showKey.text, checked = showKey, onCheckedChange = { showKey = it })
                    SwitchPreference(title = AiStrings.advanced.text, checked = advanced, onCheckedChange = { advanced = it })
                    if (advanced) Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AiTextField(temperature, { temperature = it }, label = AiStrings.temperature.text, singleLine = true)
                        AiTextField(topP, { topP = it }, label = AiStrings.topP.text, singleLine = true)
                        AiTextField(tokens, { tokens = it }, label = AiStrings.tokenLimit.text, singleLine = true)
                        AiTextField(timeout, { timeout = it }, label = AiStrings.timeout.text, singleLine = true)
                        ArrowPreference(title = AiStrings.tokenParameter.text, summary = parameter, onClick = {
                            parameter = when (parameter) { "max_tokens" -> "max_completion_tokens"; else -> "max_tokens" }
                        })
                        SwitchPreference(title = AiStrings.outputFormat.text, summary = "JSON", checked = json, onCheckedChange = { json = it })
                    }
                }
            }
            item {
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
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
            item {
                Row(Modifier.padding(horizontal = QingyuPageCardMargin), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { run(false) }, enabled = !busy, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColorsPrimary()) { Text(AiStrings.save.text) }
                    Button(onClick = { run(true) }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(AiStrings.test.text) }
                }
                if (busy) TextButton(text = AiStrings.stop.text, onClick = { client?.cancel() })
                TextButton(text = AiStrings.testVision.text, onClick = { run(true, true) }, enabled = !busy)
                TextButton(text = AiStrings.getModels.text, enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        try { val endpoint = endpoint(); availableModels = withContext(Dispatchers.IO) { OkHttpAiClient().models(endpoint, key) } }
                        catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
                        finally { busy = false }
                    }
                })
                availableModels.forEach { item -> TextButton(text = item, onClick = { model = item; availableModels = emptyList() }) }
                selected?.let { entry -> TextButton(text = AiStrings.clearKey.text, onClick = {
                    scope.launch { try { withContext(Dispatchers.IO) { store.clearKey(entry.id) }; key = "" } catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) } }
                }) }
                selected?.let { entry -> TextButton(text = AiStrings.delete.text, onClick = {
                    scope.launch { try { withContext(Dispatchers.IO) { store.delete(entry.id) }; entries = store.endpoints(); selected = null }
                    catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) } }
                }) }
            }
        }
    }
}
