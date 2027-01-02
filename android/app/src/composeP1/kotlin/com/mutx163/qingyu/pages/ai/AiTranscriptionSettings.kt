package com.mutx163.qingyu.pages.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.*
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.core.MiniJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AiTranscriptionSettings(currentServiceId: String?, onBack: () -> Unit, request: AiUserActionRequest? = null,
    token: Int = -1, session: AiSessionViewModel? = null, onCommitted: ((AiOperationResult.Completed) -> Unit)? = null,
) {
    val context = LocalContext.current
    val store = remember { AiLocalStore(context.applicationContext) }
    var saved by remember(request?.id, token) { mutableStateOf(store.transcription()) }
    val services = remember(token) { store.endpoints() }
    val arguments = remember(request?.id, token) { request?.let { MiniJson.parse(it.payloadJson) as Map<*, *> } }
    val clearingKey = arguments?.get("action") == "clear_transcription_key"
    var url by remember(request?.id, token) { mutableStateOf(arguments?.get("url") as? String ?: saved?.url.orEmpty()) }
    var model by remember(request?.id, token) { mutableStateOf(arguments?.get("model") as? String ?: saved?.model ?: "whisper-1") }
    val credentialId = if (arguments?.containsKey("credentialServiceId") == true) arguments["credentialServiceId"] as? String else saved?.credentialServiceId
    var reference by remember(request?.id, token) { mutableStateOf(credentialId != null) }
    var referenceId by remember(request?.id, token) { mutableStateOf(credentialId ?: currentServiceId) }
    var pickingReference by remember(token) { mutableStateOf(false) }
    var key by remember(request?.id, token) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    var missingIndependentKey by remember(request?.id, token) {
        mutableStateOf(saved?.let { store.transcriptionKey(it.copy(credentialServiceId = null)).isBlank() } == true)
    }
    val referencedService = services.firstOrNull { it.id == referenceId }
    val missingKey = when (reference) {
        true -> remember(token, referencedService) {
            referencedService == null || store.key(referencedService.id).isBlank()
        }
        false -> missingIndependentKey && key.isBlank()
    }
    fun save() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val endpoint = AiTranscriptionEndpoint(
                    url.trim(), model.trim(), if (reference) requireNotNull(referenceId) else null,
                    (arguments?.get("timeoutSeconds") as? Number)?.toInt() ?: saved?.timeoutSeconds ?: 120,
                )
                val credential = key
                val result = withContext(Dispatchers.IO) {
                    commitAiSettingsEdit(request, token, session) {
                        if (endpoint.credentialServiceId != null) {
                            require(store.transcriptionKey(endpoint).isNotBlank()) { "ai_transcription_missing" }
                        }
                        store.saveTranscription(endpoint, credential)
                        AiOperationResult.Completed(MiniJson.encode(store.transcriptionState()))
                    }
                }
                saved = endpoint
                if (endpoint.credentialServiceId == null) missingIndependentKey = false
                key = ""
                snackbar.show(AiStrings.saved.text)
                onCommitted?.invoke(result)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (error.message == "ai_invalid_key") missingIndependentKey = true
                val keyError = error.message in setOf("ai_invalid_key", "ai_transcription_missing")
                snackbar.show(if (keyError) AiStrings.transcriptionMissing.text else AiStrings.error(error.message))
            } finally { busy = false }
        }
    }
    fun clearKey() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    commitAiSettingsEdit(request, token, session) {
                        store.clearTranscriptionKey()
                        AiOperationResult.Completed(MiniJson.encode(store.transcriptionState() + mapOf("independentKeyCleared" to true)))
                    }
                }
                key = ""
                missingIndependentKey = true
                snackbar.show(AiStrings.saved.text)
                onCommitted?.invoke(result)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
            finally { busy = false }
        }
    }
    QingyuPageScaffold(
        title = AiStrings.transcription.text,
        onBack = onBack,
        bottomBar = {
            if (!clearingKey) Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Button(onClick = ::save, enabled = !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColorsPrimary()) {
                    Text(AiStrings.save.text)
                }
            }
        },
    ) {
        QingyuPageList(innerPadding = innerPadding, scrollBehavior = scrollBehavior,
            contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                QingyuSectionTitle(AiStrings.connectionConfig.text)
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AiTextField(url, { url = it }, label = AiStrings.transcriptionUrl.text, singleLine = true,
                            enabled = !clearingKey && !busy, modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
                    }
                    QingyuTextFieldPreference(model, { model = it }, title = AiStrings.model.text,
                        enabled = !clearingKey && !busy, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
                }
                Text(AiStrings.transcriptionHint.text, Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
                    style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            if (!clearingKey) item {
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    SwitchPreference(title = AiStrings.useChatCredential.text, checked = reference,
                        enabled = !busy && (reference || services.isNotEmpty()), onCheckedChange = {
                            reference = it
                            if (it && referencedService == null) {
                                referenceId = currentServiceId ?: services.first().id
                            }
                        })
                    if (reference) ArrowPreference(title = AiStrings.currentService.text,
                        summary = referencedService?.name ?: AiStrings.transcriptionMissing.text,
                        enabled = !busy && services.isNotEmpty(), onClick = { pickingReference = true })
                    if (!reference) AiTextField(key, { key = it }, label = AiStrings.key.text, enabled = !busy,
                        visualTransformation = PasswordVisualTransformation(), singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
                }
                if (missingKey) {
                    Text(AiStrings.transcriptionMissing.text, Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
                        style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.error)
                }
            }
            if (request == null || clearingKey) item {
                QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
                    ArrowPreference(title = AiStrings.clearKey.text, enabled = !busy, onClick = ::clearKey)
                }
            }
        }
    }
    QingyuSheet(show = pickingReference, title = AiStrings.currentService.text, onDismissRequest = { pickingReference = false }) {
        QingyuCard(Modifier.fillMaxWidth()) {
            services.forEach { service -> ArrowPreference(title = service.name, summary = service.model, onClick = {
                referenceId = service.id
                pickingReference = false
            }) }
        }
    }
}
