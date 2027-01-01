package com.mutx163.qingyu.app

import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.TimetableSettings

/** 保存后同步活动档案的内嵌投影，避免下一次写档案时把旧值覆盖回去。 */
internal fun TimetableState.saveSettings(settings: TimetableSettings) {
    store.saveSettings(settings)
    loadedSettings = settings
    mergeProfileSettings(activeProfile.id, settings.toJson())
}

private fun TimetableState.mergeProfileSettings(profileId: String?, patch: Map<String, Any?>) {
    loadedProfiles = loadedProfiles.map { profile ->
        if (profile.id != profileId) return@map profile
        profile.copy(settings = mergeSettings(profile.settings, patch))
    }
    pendingNotify = true
}

internal fun TimetableState.editProfileSettings(
    profileId: String?,
    transform: (Map<String, Any?>) -> Map<String, Any?>,
) {
    val before = store.loadSettingsJson()
    val patch = settingsDiffPatch(before, transform(before))
    if (patch.isEmpty()) return
    check(patch.keys.all { it in AppGlobalSettingsStore.KEYS } ||
        profileId == activeProfile.id) { "settings_profile_changed" }
    applySettingsPatch(patch)
    verifySettings(store.loadSettingsJson(), patch)
}

internal fun TimetableState.restoreSessionSettings(
    profileId: String?,
    baseline: Map<String, Any?>,
    written: Map<String, Any?>,
): Map<String, Any?> {
    val active = store.loadSettingsJson()
    val isActive = profileId == activeProfile.id
    val original = if (isActive) active else requireNotNull(store.embeddedSettingsById()[profileId]) {
        "settings_profile_missing"
    }
    val current = original + AppGlobalSettingsStore.globalKeysOnly(active)
    val patch = written.filter { (key, value) -> MiniJson.encode(current[key]) == MiniJson.encode(value) }
        .mapValues { (key, _) -> baseline[key] }
    val localPatch = AppGlobalSettingsStore.stripGlobalKeys(patch)
    if (!isActive && localPatch.isNotEmpty()) {
        val profiles = MiniJson.parse(requireNotNull(store.rawJson(TimetableStore.KEY_PROFILES))) as List<*>
        val payload = profiles.map { item ->
            if (item !is Map<*, *> || item["id"] != profileId) return@map item
            item + ("settings" to original + localPatch)
        }
        store.saveRawProfiles(MiniJson.encode(payload))
        mergeProfileSettings(profileId, localPatch)
    }
    applySettingsPatch(if (isActive) patch else AppGlobalSettingsStore.globalKeysOnly(patch))
    val disk = if (isActive) store.loadSettingsJson()
        else requireNotNull(store.embeddedSettingsById()[profileId]) +
            AppGlobalSettingsStore.globalKeysOnly(store.loadSettingsJson())
    verifySettings(disk, patch)
    return disk
}

private fun verifySettings(disk: Map<String, Any?>, patch: Map<String, Any?>) {
    check(patch.all { (key, value) -> MiniJson.encode(disk[key]) == MiniJson.encode(value) }) {
        "settings_save_failed"
    }
}

internal fun TimetableState.applySettingsPatch(patch: Map<String, Any?>) {
    if (patch.isEmpty()) return
    val previousTop = store.loadSettingsJson()
    // 活动档案内嵌那份也要留快照：失败时两侧一起补回。
    val previousActive = activeProfileSettingsJson()
    val mergedTop = LinkedHashMap<String, Any?>(previousTop)
    mergedTop.putAll(patch)
    val nextSettings = TimetableSettings.fromJson(mergedTop)

    try {
        // P1-14：单次调用即写全三处；**不要**再补一次
        // saveSettingsPatchToActiveProfile——那是同一份档案的重复写。
        store.saveSettingsPatch(patch)
    } catch (error: Throwable) {
        compensateSettingsPatchFailure(previousTop, previousActive, error)
        throw error
    }

    loadedSettings = nextSettings
    mergeProfileSettings(activeProfile.id, patch)
}

/** 差量补回顶层与活动档内嵌设置。补偿失败附加到原始异常。 */
private fun TimetableState.compensateSettingsPatchFailure(
    previousTop: Map<String, Any?>,
    previousActive: Map<String, Any?>?,
    error: Throwable,
) {
    runCatching {
        val patch = settingsDiffPatch(store.loadSettingsJson(), previousTop)
        if (patch.isNotEmpty()) store.saveSettingsPatch(patch)
    }.onFailure(error::addSuppressed)
    if (previousActive == null) return
    runCatching {
        val current = activeProfileSettingsJson() ?: return@runCatching
        val patch = settingsDiffPatch(current, previousActive)
        if (patch.isNotEmpty()) store.saveSettingsPatchToActiveProfile(patch)
    }.onFailure(error::addSuppressed)
}

internal fun TimetableState.restoreSettingsDocument(values: Map<String, Any?>) {
    val patch = settingsDiffPatch(store.loadSettingsJson(), values)
    if (patch.isEmpty()) return
    val nextSettings = TimetableSettings.fromJson(values)
    store.saveSettingsPatch(patch)
    loadedSettings = nextSettings
    pendingNotify = true
}

internal fun TimetableState.restoreEmbeddedSettings(values: Map<String, Any?>) {
    if (loadedProfiles.isEmpty()) return
    val current = activeProfileSettingsJson() ?: emptyMap()
    val patch = settingsDiffPatch(current, values)
    val nextSettings = TimetableSettings.fromJson(values)
    if (patch.isNotEmpty()) store.saveSettingsPatchToActiveProfile(patch)

    val activeId = activeProfile.id
    val nextProfiles = loadedProfiles.map { profile ->
        if (profile.id == activeId) profile.copy(settings = nextSettings) else profile
    }
    if (nextProfiles != loadedProfiles) {
        loadedProfiles = nextProfiles
        pendingNotify = true
    }
}

/** 内存模型合并一份设置补丁（只关心时间/周次五键；其余键由存储层保留）。 */
private fun mergeSettings(base: TimetableSettings, patch: Map<String, Any?>): TimetableSettings {
    val merged = LinkedHashMap<String, Any?>(base.toJson())
    // 开学日双键：外来只给毫秒时，别让本机旧的文本键把它压掉（fromJson 文本优先）。
    if (patch.containsKey("semesterStartDate") && !patch.containsKey("semesterStartDateText")) {
        merged.remove("semesterStartDateText")
    }
    merged.putAll(patch)
    return TimetableSettings.fromJson(merged)
}

/**
 * 「把 [current] 改成 [target]」所需的合并补丁：缺的键写 null（删除），
 * 值不同的键写目标值。键序不影响语义。
 */
private fun settingsDiffPatch(
    current: Map<String, Any?>,
    target: Map<String, Any?>,
): Map<String, Any?> {
    val patch = LinkedHashMap<String, Any?>()
    for (key in current.keys) if (key !in target) patch[key] = null
    for ((key, value) in target) {
        if (current[key] != value) patch[key] = value
    }
    return patch
}

internal fun TimetableState.activeProfileSettingsJson(): Map<String, Any?>? {
    val raw = store.rawJson(TimetableStore.KEY_PROFILES) ?: return null
    val decoded = MiniJson.tryParse(raw)
    if (decoded !is List<*>) return null
    val activeId = activeProfile.id
    val profile = decoded.firstOrNull { item ->
        item is Map<*, *> && item["id"] == activeId
    } as? Map<*, *> ?: return null
    val settings = profile["settings"] as? Map<*, *> ?: return null
    val out = LinkedHashMap<String, Any?>()
    for ((key, value) in settings) if (key is String) out[key] = value
    return out
}

internal fun TimetableState.saveRawPatchAndReload(patch: Map<String, Any?>): Boolean =
    try {
        // saveSettingsPatch 现在同时写活动档案内嵌 settings（真源）与顶层镜像，
        // 不必再单独调 saveSettingsPatchToActiveProfile（避免同一份档案写两遍）。
        store.saveSettingsPatch(patch)
        reload()
        pendingNotify = true
        true
    } catch (_: Exception) {
        // 顶层写与档案内嵌写之间失败时，盘上可能只落了前一半；
        // 本层不实现跨 key 事务，内存保持旧值。
        false
    }
