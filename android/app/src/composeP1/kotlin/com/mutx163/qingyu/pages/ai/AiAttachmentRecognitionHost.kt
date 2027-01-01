package com.mutx163.qingyu.pages.ai

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mutx163.qingyu.components.*
import com.mutx163.qingyu.pages.import.warehouse.AI_IMPORT_SYSTEM_PROMPT
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.platform.AndroidAiAttachments
import com.mutx163.qingyu.platform.OkHttpAiClient
import kotlinx.coroutines.*
import top.yukonga.miuix.kmp.basic.*

@OptIn(InternalCoroutinesApi::class)
@Composable
fun AiAttachmentRecognitionHost(session: AiSessionViewModel, request: AiUserActionRequest, token: Int,
    onCancel: () -> Unit, onRecognized: (String) -> Unit) {
    val context = LocalContext.current
    val store = remember { AiLocalStore(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    var busy by remember { mutableStateOf(false) }
    var client by remember { mutableStateOf<OkHttpAiClient?>(null) }
    var worker by remember { mutableStateOf<Job?>(null) }
    val sources = session.pendingSources
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.size in 1..5) session.updatePendingSources(request.id, token, session.pendingSources.copy(attachments = uris))
    }
    DisposableEffect(Unit) { onDispose { client?.cancel(); worker?.cancel() } }
    QingyuPageList(innerPadding = PaddingValues(0.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            QingyuCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(text = AiStrings.chooseImage.text, enabled = !busy, onClick = { picker.launch(arrayOf("image/*", "application/pdf")) })
                    sources.attachments.forEach { uri -> TextButton(text = uri.lastPathSegment.orEmpty(), enabled = !busy, onClick = { session.updatePendingSources(request.id, token, sources.copy(attachments = sources.attachments - uri)) }) }
                    if (sources.attachments.any { context.contentResolver.getType(it) == "application/pdf" })
                        AiTextField(sources.pdfPage, { session.updatePendingSources(request.id, token, sources.copy(pdfPage = it)) }, label = AiStrings.pdfPage.text, singleLine = true)
                    Text(AiStrings.requestNotice.text)
                    Button(enabled = !busy && sources.attachments.isNotEmpty(), onClick = {
                        val endpoint = store.selected(true)
                        if (endpoint == null) { snackbar.show(AiStrings.configureFirst.text); return@Button }
                        val attachments = sources.attachments
                        val page = sources.pdfPage.toIntOrNull() ?: 0
                        busy = true
                        worker = scope.launch {
                            val network = OkHttpAiClient()
                            client = network
                            val cancellation = currentCoroutineContext()[Job]?.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { network.cancel() }
                            try {
                                require(session.isCurrent(request.id, token)) { "ai_cancelled" }
                                val images = withContext(Dispatchers.IO) { attachments.map { AndroidAiAttachments(context).read(it, page) } }
                                val result = withContext(Dispatchers.IO) { network.complete(endpoint, store.key(endpoint.id),
                                    listOf(AiMessage("system", AI_IMPORT_SYSTEM_PROMPT), AiMessage("user", AiStrings.chooseImage.text, images)), decodeCommand = false).text }
                                if (!session.isCurrent(request.id, token)) return@launch
                                session.updatePendingSources(request.id, token, session.pendingSources.copy(previews = images))
                                onRecognized(result)
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
                            finally { cancellation?.dispose(); network.cancel(); client = null; busy = false }
                        }
                    }, colors = ButtonDefaults.buttonColorsPrimary()) { Text(AiStrings.send.text) }
                    TextButton(text = AiStrings.cancel.text, onClick = { client?.cancel(); worker?.cancel(); onCancel() })
                }
            }
        }
    }
}
