package com.mutx163.qingyu.pages.ai

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.*
import com.mutx163.qingyu.platform.AiLocalStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun AiTranscriptionSettings(currentServiceId: String?, revision: Int = 0) {
    val context = LocalContext.current
    val store = remember { AiLocalStore(context.applicationContext) }
    var saved by remember { mutableStateOf(store.transcription()) }
    LaunchedEffect(revision) { saved = store.transcription() }
    var expanded by remember { mutableStateOf(false) }
    var url by remember { mutableStateOf(saved?.url.orEmpty()) }
    var model by remember { mutableStateOf(saved?.model ?: "whisper-1") }
    var reference by remember { mutableStateOf(saved?.credentialServiceId != null) }
    var referenceId by remember { mutableStateOf(saved?.credentialServiceId ?: currentServiceId) }
    var pickingReference by remember { mutableStateOf(false) }
    var key by remember { mutableStateOf("") }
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
            Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColorsPrimary(), onClick = {
                busy = true
                scope.launch {
                    try {
                        val endpoint = AiTranscriptionEndpoint(url.trim(), model.trim(), if (reference) requireNotNull(referenceId) else null)
                        if (reference) require(store.transcriptionKey(endpoint).isNotBlank()) { "ai_transcription_missing" }
                        withContext(Dispatchers.IO) { store.saveTranscription(endpoint, key) }
                        saved = endpoint
                        key = ""
                        snackbar.show(AiStrings.saved.text)
                    } catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
                    finally { busy = false }
                }
            }) { Text(AiStrings.save.text) }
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
