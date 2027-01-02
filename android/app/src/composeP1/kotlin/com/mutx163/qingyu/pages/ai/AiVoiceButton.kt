package com.mutx163.qingyu.pages.ai

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mutx163.qingyu.components.LocalAppSnackbar
import com.mutx163.qingyu.core.permission.PermissionFlow
import com.mutx163.qingyu.core.permission.PermissionStage
import com.mutx163.qingyu.core.permission.PermissionStep
import com.mutx163.qingyu.platform.AiLocalStore
import com.mutx163.qingyu.platform.ai.AiTranscriptionClient
import com.mutx163.qingyu.platform.ai.AiVoiceInput
import com.mutx163.qingyu.platform.permission.PermissionSystemActions
import kotlinx.coroutines.*
import top.yukonga.miuix.kmp.basic.TextButton

internal class AiVoiceTranscriptionState {
    var client by mutableStateOf<AiTranscriptionClient?>(null)
        private set
    val transcribing get() = client != null

    fun start(request: AiTranscriptionClient) { client = request }
    fun cancel() {
        val request = client
        client = null
        request?.close()
    }
    fun finish(request: AiTranscriptionClient) {
        request.close()
        if (client === request) client = null
    }
}

@Composable
fun AiVoiceButton(enabled: Boolean, onText: (String) -> Unit, onSettings: () -> Unit,
    onActiveChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val store = remember { AiLocalStore(context.applicationContext) }
    val recorder = remember { AiVoiceInput(context.applicationContext) }
    val ownership = remember { AiVoiceSessionState() }
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnText by rememberUpdatedState(onText)
    val currentOnActiveChange by rememberUpdatedState(onActiveChange)
    val permission = remember { PermissionFlow(PermissionSystemActions.isGranted(context, Manifest.permission.RECORD_AUDIO)) }
    val scope = rememberCoroutineScope()
    val snackbar = LocalAppSnackbar.current
    var recording by remember { mutableStateOf(false) }
    var requesting by remember { mutableStateOf(false) }
    val transcription = remember { AiVoiceTranscriptionState() }
    val transcribing = transcription.transcribing
    SideEffect { onActiveChange(requesting || recording || transcribing) }
    var job by remember { mutableStateOf<Job?>(null) }
    fun cancel() { ownership.cancel(); recorder.close(); recording = false; transcription.cancel(); job?.cancel() }
    fun start() {
        if (!currentEnabled || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) || recording || transcribing || !PermissionSystemActions.isGranted(context, Manifest.permission.RECORD_AUDIO)) return
        val endpoint = store.transcription()
        if (endpoint == null || store.transcriptionKey(endpoint).isBlank()) { snackbar.show(AiStrings.transcriptionMissing.text); return }
        try { recorder.start(); recording = true }
        catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
    }
    LaunchedEffect(enabled) { if (!enabled) cancel() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        requesting = false
        val activity = PermissionSystemActions.findHostActivity(context)
        permission.onSystemResult(granted, activity != null && PermissionSystemActions.canAskAgain(activity, Manifest.permission.RECORD_AUDIO))
        if (ownership.permissionReturned(granted, currentEnabled, lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))) start()
        if (!granted) snackbar.show(AiStrings.microphoneDenied.text)
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) cancel()
            if (event == Lifecycle.Event.ON_RESUME) permission.onHostResumed(PermissionSystemActions.isGranted(context, Manifest.permission.RECORD_AUDIO))
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); cancel(); currentOnActiveChange(false) }
    }
    TextButton(text = when { recording -> AiStrings.finishRecording.text; transcribing -> AiStrings.stop.text; else -> AiStrings.voice.text },
        enabled = enabled && !requesting || recording || transcribing, onClick = {
            if (transcribing) { cancel(); return@TextButton }
            if (recording) {
                val audio = try { recorder.stop() } catch (error: Exception) { recording = false; snackbar.show(AiStrings.error(error.message)); return@TextButton }
                recording = false
                ownership.own(audio)
                val request = AiTranscriptionClient()
                transcription.start(request)
                job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        val endpoint = requireNotNull(store.transcription()) { "ai_transcription_missing" }
                        val key = withContext(Dispatchers.IO) { store.transcriptionKey(endpoint) }
                        val text = request.transcribe(endpoint, key, audio)
                        ensureActive()
                        if (currentEnabled && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) currentOnText(text)
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (error: Exception) { snackbar.show(AiStrings.error(error.message)) }
                    finally { ownership.release(audio); transcription.finish(request) }
                }
                return@TextButton
            }
            val endpoint = store.transcription()
            if (endpoint == null || store.transcriptionKey(endpoint).isBlank()) { snackbar.show(AiStrings.transcriptionMissing.text); onSettings(); return@TextButton }
            if (permission.stage == PermissionStage.REQUESTING) return@TextButton
            when (permission.onTrigger()) {
                PermissionStep.Proceed -> if (permission.isGranted) start()
                PermissionStep.LaunchRequest -> if (ownership.beginPermission()) { requesting = true; launcher.launch(Manifest.permission.RECORD_AUDIO) }
                PermissionStep.OpenSettings -> PermissionSystemActions.openAppDetailsSettings(context)
            }
        })
    if (recording) TextButton(text = AiStrings.cancel.text, onClick = ::cancel)
}
