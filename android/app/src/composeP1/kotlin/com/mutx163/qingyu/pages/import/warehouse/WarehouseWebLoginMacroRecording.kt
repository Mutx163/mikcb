package com.mutx163.qingyu.pages.import.warehouse

import android.util.Log
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.mutx163.qingyu.components.AppSnackbarController
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.ai.AiOperationResult
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 录制完成后的保存询问载荷：转出的步骤 + 来自哪个入口（自动完成 / 手动停止）。
 * 正文文案与 successfulImportCount 都按它区分（Dart widget.autoRecord 同语义）。
 */
internal class WarehouseMacroSavePrompt(
    val steps: List<WarehouseMacroStep>,
    val autoRecord: Boolean,
)

/** 仅包含录制会话使用的原始状态单元，由宿主按原顺序 remember。 */
internal class WarehouseMacroRecordingState(
    val macroState: MutableState<WarehouseMacroActionState>,
    val recordedStepsCount: MutableIntState,
    val macroRawEvents: MutableState<List<Map<String, Any?>>>,
    val macroDialogResponses: LinkedHashMap<String, Any?>,
    val pendingDialogResponseKey: MutableState<String?>,
    val macroSavePrompt: MutableState<WarehouseMacroSavePrompt?>,
    val macroBusy: MutableState<Boolean>,
    val recordingPaused: MutableState<Boolean>,
)

/** 录制、尾部事件补收、保存和放弃；回放与导入执行窗口由宿主协调。 */
internal class WarehouseWebLoginMacroRecording(
    state: WarehouseMacroRecordingState,
    sessionState: MutableState<WarehouseWebLoginSessionState>,
    private val controller: WarehouseWebViewController,
    private val macroStore: WarehouseMacroStore,
    private val school: WarehouseSchoolEntry,
    private val adapter: WarehouseAdapterEntry,
    private val target: WarehouseWebLoginTarget,
    private val scope: CoroutineScope,
    private val appSnackbar: AppSnackbarController,
    private val aiAuthorize: (() -> AiOperationResult.Failed?)?,
    private val aiRecordCommitted: ((AiOperationResult.Completed) -> Unit)?,
    private val onImported: () -> Unit,
) {
    private var macroState by state.macroState
    private var recordedStepsCount by state.recordedStepsCount
    private var macroRawEvents by state.macroRawEvents
    private val macroDialogResponses = state.macroDialogResponses
    private var pendingDialogResponseKey by state.pendingDialogResponseKey
    private var macroSavePrompt by state.macroSavePrompt
    private var macroBusy by state.macroBusy
    private var recordingPaused by state.recordingPaused
    private val session by sessionState

    private fun recordImportFact(values: Map<String, Any?>) {
        aiRecordCommitted?.invoke(AiOperationResult.Completed(MiniJson.encode(values)))
    }
    private fun resetMacroRecording() {
        macroState = WarehouseMacroActionState.IDLE
        recordingPaused = false
        recordedStepsCount = 0
        macroRawEvents = emptyList()
        macroDialogResponses.clear()
        pendingDialogResponseKey = null
    }

    fun startMacroRecording(autoRecord: Boolean) {
        if (macroState == WarehouseMacroActionState.RECORDING || macroBusy) return
        macroState = WarehouseMacroActionState.RECORDING
        recordImportFact(mapOf("macroStatus" to "recording"))
        recordedStepsCount = 0
        macroRawEvents = emptyList()
        // 每次录制从干净的应答表开始：上次「停止但不保存」（或同一 WebView 上重录）
        // 不能把旧应答泄漏进新宏（Dart _startMacroRecording 的防泄漏注释同款）。
        macroDialogResponses.clear()
        controller.injectJavaScript(WarehouseMacroRecorderJs.INJECT_SCRIPT)
        controller.injectJavaScript("window.__qingyuMacroRecordedSteps = []; window.__qingyuMacroRecorderPaused = false;")
        recordingPaused = false
        appSnackbar.show(
            if (autoRecord) {
                WarehouseStrings.courseImportAutoRecordingStartedTip.text
            } else {
                WarehouseStrings.courseImportRecordingStartedTip.text
            },
        )
    }

    /** dump 补收：把页面缓冲里的尾部事件并进已收列表（桥不可用时的兜底，失败留痕不中断）。 */
    private fun dumpRecordedEvents(onDone: () -> Unit) {
        controller.evaluateJavaScript(WarehouseMacroRecorderJs.DUMP_SCRIPT) { result ->
            if (!result.isNullOrEmpty() && result != "[]") {
                val decoded = MiniJson.tryParse(result)
                if (decoded is List<*>) {
                    val merged = macroRawEvents.toMutableList()
                    for (item in decoded) {
                        val map = item as? Map<*, *> ?: continue
                        val event = LinkedHashMap<String, Any?>()
                        for ((k, v) in map) {
                            if (k is String) event[k] = v
                        }
                        merged.add(event)
                    }
                    macroRawEvents = merged
                }
            }
            onDone()
        }
    }

    fun stopMacroRecording() {
        if (macroState != WarehouseMacroActionState.RECORDING || macroBusy) return
        macroState = WarehouseMacroActionState.STOPPED
        macroBusy = true
        dumpRecordedEvents {
            val steps = WarehouseMacroRecordingConverter.convert(macroRawEvents)
            macroBusy = false
            if (steps.isEmpty()) {
                // 未录到任何操作：回 IDLE + 提示，不问保存（Dart 同款）。
                resetMacroRecording()
                appSnackbar.show(WarehouseStrings.courseImportRecordingEmptyTip.text)
                recordImportFact(mapOf("macroStatus" to "empty"))
            } else {
                macroSavePrompt = WarehouseMacroSavePrompt(steps = steps, autoRecord = false)
                recordImportFact(mapOf("macroStatus" to "awaiting_save"))
            }
        }
    }

    /** 导入成功自动完成：0 步骤直接退出不打扰（导入本身已成功），有步骤则问保存。 */
    fun completeMacroAndPop() {
        if (macroState != WarehouseMacroActionState.RECORDING || macroBusy) return
        macroState = WarehouseMacroActionState.STOPPED
        macroBusy = true
        dumpRecordedEvents {
            val steps = WarehouseMacroRecordingConverter.convert(macroRawEvents)
            macroBusy = false
            if (steps.isEmpty()) {
                resetMacroRecording()
                // 导入成功自动完成：没有步骤也直接回首页（发布版 `_completeMacroAndPop` 同口径）。
                recordImportFact(mapOf("macroStatus" to "empty"))
                onImported()
            } else {
                macroSavePrompt = WarehouseMacroSavePrompt(steps = steps, autoRecord = true)
                recordImportFact(mapOf("macroStatus" to "awaiting_save"))
            }
        }
    }

    fun saveCurrentMacro(authorize: (() -> AiOperationResult.Failed?)? = aiAuthorize, onCommitted: (() -> Unit)? = null, onSaved: ((Boolean) -> Unit)? = null) {
        val prompt = macroSavePrompt ?: return
        if (authorize?.invoke() != null) { recordImportFact(mapOf("macroStatus" to "denied")); onSaved?.invoke(false); return }
        macroBusy = true
        scope.launch {
            val scriptPageUrl = sanitizeWarehouseScriptPageUrl(
                controller.liveUrl() ?: session.currentUrl.ifEmpty { target.loginUrl },
            )
            val desktopMode = controller.isDesktopMode
            val saved = withContext(Dispatchers.IO) {
                try {
                    if (authorize?.invoke() != null) { recordImportFact(mapOf("macroStatus" to "denied")); return@withContext false }
                    val now = LocalDateTime.now()
                    macroStore.saveMacro(
                        WarehouseMacroRecord(
                            schoolId = school.id,
                            adapterId = adapter.id,
                            schoolName = school.name,
                            adapterName = adapter.adapterName,
                            importUrl = target.loginUrl,
                            // 脚本页地址按旧版同款脱敏（session id 之类不进宏 / 不进云同步）。
                            scriptPageUrl = scriptPageUrl,
                            schoolResourceFolder = school.resourceFolder,
                            adapterAssetJsPath = adapter.script,
                            steps = prompt.steps,
                            dialogResponses = LinkedHashMap<String, Any?>(macroDialogResponses),
                            createdAt = now,
                            updatedAt = now,
                            // 自动完成（导入成功）计一次成功；手动停止保存不计（Dart 同口径）。
                            successfulImportCount = if (prompt.autoRecord) 1 else 0,
                            useDesktopMode = desktopMode,
                        ),
                    )
                    val completed = AiOperationResult.Completed(MiniJson.encode(mapOf(
                        "macroStatus" to "saved", "macroSaved" to true, "schoolId" to school.id, "adapterId" to adapter.id)))
                    aiRecordCommitted?.invoke(completed)
                    onCommitted?.invoke()
                    true
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    recordImportFact(mapOf("macroStatus" to "failed"))
                    Log.w("WarehouseWebLogin", "macro save failed: ${error.javaClass.simpleName}")
                    false
                }
            }
            onSaved?.invoke(saved)
            macroBusy = false
            macroSavePrompt = null
            resetMacroRecording()
            if (saved) {
                appSnackbar.show(
                    WarehouseStrings.courseImportRecordingSavedStatus
                        .filled("count", prompt.steps.size.toString()),
                )
                // 只有「导入成功自动完成」（autoRecord=true）才回首页；
                // 手动停止录制保存宏不离开原页——用户可能还要继续操作。
                if (prompt.autoRecord) onImported()
            } else {
                appSnackbar.show(WarehouseStrings.saveFailed.text)
            }
        }
    }

    fun discardCurrentMacro() {
        // 发布版两种问答去向不同：导入成功自动完成那一问，存不存都回首页；
        // 手动停止录制那一问，不保存就留在原页继续操作（用户实报的误弹回首页）。
        val leaveAfterImport = macroSavePrompt?.autoRecord == true
        recordImportFact(mapOf("macroStatus" to "discarded", "macroDiscarded" to true))
        macroSavePrompt = null
        resetMacroRecording()
        if (leaveAfterImport) onImported()
    }

    /** `macro:event` 分支：录制态收事件进缓冲（坏 payload 丢这一条，不中断录制）。 */
    fun handleMacroEvent(raw: String) {
        if (macroState != WarehouseMacroActionState.RECORDING || recordingPaused) return
        val event = parseWarehouseMacroEventPayload(raw) ?: return
        macroRawEvents = macroRawEvents + event
        recordedStepsCount += 1
    }

    /** 录制态把挂起弹层的应答 key 算好（key 口径与 Dart warehouseDialogResponseKey 逐字一致）。 */
    fun rememberPendingDialogKey(raw: String) {
        if (macroState != WarehouseMacroActionState.RECORDING) {
            pendingDialogResponseKey = null
            return
        }
        val message = MiniJson.tryParse(raw) as? Map<*, *>
        val type = warehouseBridgeMessageType(raw)
        pendingDialogResponseKey = if (message == null || type == null) {
            null
        } else {
            warehouseDialogResponseKey(type, message)
        }
    }

    /**
     * 用户作答后把应答存进录制表：confirm 存 bool（取消也是 false）；
     * prompt 存文本（取消 null 不存）；单选存「所选项文字」（宿主日后调整
     * 选项顺序也不会选错，回放时还原成下标属 P2）。
     */
    fun recordMacroDialogResponse(value: Any?) {
        if (macroState != WarehouseMacroActionState.RECORDING || recordingPaused) return
        val key = pendingDialogResponseKey ?: return
        if (value == null) return
        macroDialogResponses[key] = value
    }

}
