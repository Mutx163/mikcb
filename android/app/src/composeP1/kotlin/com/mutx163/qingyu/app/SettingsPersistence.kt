package com.mutx163.qingyu.app

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 设置按编辑时的档案合并写入，以读回结果判断是否生效。 */
internal fun saveVerified(
    store: TimetableSettingsModelStore,
    before: TimetableSettingsModel,
    next: TimetableSettingsModel,
    profileId: String?,
): Boolean {
    val disk = runCatching { store.saveChanges(before, next, profileId) }.getOrNull() ?: return false
    return SettingsActionDispatcher.persistLanded(before, next, disk)
}

/**
 * 拖动类设置行的**防抖落盘**（Dart `settings_general.dart:109-126` 的 Kotlin 版）。
 *
 * 拖动中只更新内存，最后一次改动之后 [DEBOUNCE_MILLIS] 毫秒才 `save` 一次；
 * 离开页面时由宿主的 `DisposableEffect` 调 [flush] 补写，所以**不会丢最后一档**。
 *
 * 为什么非要做：`PrefsKeyValueStore.putString` 是 `commit()`（同步落盘），
 * 而滑杆的 `onValueChange` 每个像素都会回调一次 —— 不做防抖就是主线程上每帧
 * 一次「读-合并-序列化-写盘」。
 */
internal class DebouncedSettingsWriter(
    private val store: TimetableSettingsModelStore,
    private val profileId: String?,
    private val scope: CoroutineScope,
    /**
     * 防抖那一档**写失败**时的回调（2026-10-29 补口）：
     * 宿主据此把内存模型拉回盘上真值并提示，与 Dart 的 `resetDraft` 同语义。
     */
    private val onWriteFailed: (TimetableSettingsModel) -> Unit,
) {

    private val pending = PendingSettingsEdits(store, profileId)
    private var job: Job? = null

    fun schedule(before: TimetableSettingsModel, next: TimetableSettingsModel) {
        pending.schedule(before, next)
        job?.cancel()
        job = scope.launch {
            delay(DEBOUNCE_MILLIS)
            flush()
        }
    }

    fun flush() {
        job?.cancel()
        job = null
        runCatching { pending.flush() }.onFailure { onWriteFailed(store.load()) }
    }

    companion object {
        /** Dart 侧同一个数（`settings_general.dart:116` 的 `Duration(milliseconds: 250)`）。 */
        const val DEBOUNCE_MILLIS: Long = 250L
    }
}
