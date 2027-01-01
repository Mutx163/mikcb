package com.mutx163.qingyu.platform

import android.content.Context
import com.mutx163.qingyu.app.TimetableRepository
import com.mutx163.qingyu.app.TimetableStore
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.pages.live.LiveImagePickLogic
import java.io.File
import kotlinx.coroutines.*

/** Only candidates owned by these settings flows are considered; every profile and history keeps references. */
object SettingsImageReclaimer {
    private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun schedule(context: Context, repository: TimetableRepository, candidates: List<String>) {
        if (candidates.isEmpty()) return
        cleanup.launch {
            delay(2500)
            runCatching { reclaim(context.applicationContext, repository, candidates) }
                .onFailure { android.util.Log.w("SettingsImageReclaimer", "Managed image cleanup failed", it) }
        }
    }
    fun reclaim(context: Context, repository: TimetableRepository, candidates: List<String>, retained: List<String> = emptyList()) {
        if (candidates.isEmpty()) return
        synchronized(repository) {
            val references = mutableSetOf<String>()
            fun collect(value: Any?) {
                when (value) {
                    is String -> references.add(value)
                    is Map<*, *> -> value.values.forEach(::collect)
                    is List<*> -> value.forEach(::collect)
                }
            }
            collect(repository.settingsJson())
            collect(com.mutx163.qingyu.platform.ai.aiSettingsPreviewBaseline(repository))
            val rawProfiles = repository.rawStoredJson(TimetableStore.KEY_PROFILES)
            if (rawProfiles != null) {
                val parsed = MiniJson.tryParse(rawProfiles) as? List<*> ?: return
                collect(parsed)
            }
            collect(com.mutx163.qingyu.pages.settings.BingWallpaperStore(PrefsKeyValueStore(context)).snapshot().downloadedPaths)
            references.addAll(retained)
            // Pending manual edit sessions can still cancel back to their original files.
            context.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE).all
                .filterKeys { it.contains("appearance_edit_session_") }.values.filterIsInstance<String>()
                .forEach { raw -> collect(MiniJson.tryParse(raw) ?: return) }
            val flutter = File(context.filesDir.parentFile, "app_flutter")
            val roots = listOf(ManagedWallpaperStore.directory(context), File(flutter, LiveImagePickLogic.LABEL_LOGO_DIR), File(flutter, LiveImagePickLogic.EXPANDED_ICON_DIR)).map { it.canonicalFile }
            candidates.distinct().filterNot { it in references }.forEach { path ->
                runCatching {
                    val file = File(path).canonicalFile
                    if (roots.any { file.parentFile == it }) file.delete()
                }.onFailure { android.util.Log.w("SettingsImageReclaimer", "Managed image cleanup failed", it) }
            }
        }
    }
}
