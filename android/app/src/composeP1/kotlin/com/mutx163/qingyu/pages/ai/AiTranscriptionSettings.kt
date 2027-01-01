package com.mutx163.qingyu.pages.ai

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
fun AiTranscriptionSettings(currentServiceId: String?, revision: Int = 0, request: AiUserActionRequest? = null,
    token: Int = -1, session: AiSessionViewModel? = null,
) {
    val context = LocalContext.current
    val store = remember { AiLocalStore(context.applicationContext) }
    var saved by remember { mutableStateOf(store.transcription()) }
    LaunchedEffect(revision) { saved = store.transcription() }
    val arguments = remember(request?.id, token) { request?.let { MiniJson.parse(it.payloadJson) as Map<*, *> } }
    var expanded by remember(request?.id, token) { mutableStateOf(request != null) }
    var url by remember(request?.id, token) { mutableStateOf(arguments?.get("url") as? String ?: saved?.url.orEmpty()) }
    var model by remember(request?.id, token) { mutableStateOf(arguments?.get("model") as? String ?: saved?.model ?: "whisper-1") }
    val credentialId = if (arguments?.containsKey("credentialServiceId") == true) arguments["credentialServiceId"] as? String else saved?.credentialServiceId
    var reference by remember(request?.id, token) { mutableStateOf(credentialId != null) }
    var referenceId by remember(request?.id, token) { mutableStateOf(credentialId ?: currentServiceId) }
    var pickingReference by remember { mutableStateOf(false) }
    var key by remember(request?.id, token) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    QingyuSectionTitle(AiStrings.transcription.text)
    QingyuCard(Modifier.fillMaxWidth().padding(horizontal = QingyuPageCardMargin)) {
        ArrowPreference(title = AiStrings.transcription.text, onClick = { expanded = !expanded })
        if (expanded) Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            saved?.let { if (store.transcriptionKey(it).isBlank()) Text(AiStrings.transcriptionMissing.text, style = MiuixTheme.textStyles.body2) }
            AiTextField(url, { url = it }, label = AiStrings.transcriptionUrl.text, singleLine = true)
            AiTextField(model, { model = it }, label = AiStrings.model.text, singleLine = true)
            SwitchPreference(title = AiStrings.useChatCredential.text, checked = reference, enabled = store.endpoints().isNotEmpty(), onCheckedChange = {
                reference = it
                if (it && referenceId == null) referenceId = currentServiceId
            })
            if (reference) ArrowPreference(title = AiStrings.currentService.text, summary = store.endpoints().firstOrNull { it.id == referenceId }?.name ?: AiStrings.transcriptionMissing.text,
                onClick = { pickingReference = true })
            if (!reference) AiTextField(key, { key = it }, label = AiStrings.key.text, visualTransformation = PasswordVisualTransformation(), singleLine = true)
            Text(AiStrings.transcriptionHint.text, style = MiuixTheme.textStyles.body2)
            Button(enabled = !busy && arguments?.get("action") != "clear_transcription_key", modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColorsPrimary(), onClick = {
                busy = true
                scope.launch {
                    try {
                        val endpoint = AiTranscriptionEndpoint(url.trim(), model.trim(), if (reference) requireNotNull(referenceId) else null,
                            (arguments?.get("timeoutSeconds") as? Number)?.toInt() ?: saved?.timeoutSeconds ?: 120)
                        if (reference) require(store.transcriptionKey(endpoint).isNotBlank()) { "ai_transcription_missing" }
                        val result = withContext(Dispatchers.IO) {
                            commitAiSettingsEdit(request, token, session) {
                                store.saveTranscription(endpoint, key)
                                AiOperationResult.Completed(MiniJson.encode(store.transcriptionState()))
                            }
                        }
                        saved = endpoint
                        key = ""
                        if (request != null && arguments?.get("action") in setOf("configure_transcription", "edit_transcription")) session?.complete(request.id, result, token)
                        snackbar.show(AiStrings.saved.text)
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
                    finally { busy = false }
                }
            }) { Text(AiStrings.save.text) }
            ArrowPreference(title = AiStrings.clearKey.text, enabled = !busy && (request == null || arguments?.get("action") == "clear_transcription_key"), onClick = {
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
                        if (request != null && arguments?.get("action") == "clear_transcription_key") session?.complete(request.id, result, token)
                        snackbar.show(AiStrings.saved.text)
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
                    finally { busy = false }
                }
            })
        }
    }
    QingyuSheet(show = pickingReference, title = AiStrings.currentService.text, onDismissRequest = { pickingReference = false }) {
        QingyuCard(Modifier.fillMaxWidth()) {
            store.endpoints().forEach { service -> ArrowPreference(title = service.name, summary = service.model, onClick = {
                referenceId = service.id
                pickingReference = false
            }) }
        }
    }
}
