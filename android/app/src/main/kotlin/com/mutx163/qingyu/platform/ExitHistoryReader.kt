package com.mutx163.qingyu.platform

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import com.mutx163.qingyu.pages.diagnostics.ExitEventRecord

internal object ExitHistoryReader {
    private val abnormalReasons: Set<Int> by lazy {
        buildSet {
            add(ApplicationExitInfo.REASON_ANR)
            add(ApplicationExitInfo.REASON_CRASH)
            add(ApplicationExitInfo.REASON_CRASH_NATIVE)
            add(ApplicationExitInfo.REASON_SIGNALED)
            add(ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE)
            add(ApplicationExitInfo.REASON_MEMORY_LIMITER)
            add(ApplicationExitInfo.REASON_ANOMALY)
        }
    }

    fun read(context: Context, mainProcessOnly: Boolean = false): List<ExitEventRecord> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return emptyList()
        val history = runCatching { manager.getHistoricalProcessExitReasons(context.packageName, 0, 0) }.getOrNull().orEmpty()
        return history
            .filter { it.reason in abnormalReasons }
            .filter { !mainProcessOnly || it.processName == context.applicationInfo.processName }
            .sortedByDescending { it.timestamp }
            .take(1)
            .map { info ->
                ExitEventRecord(
                    timestampMs = info.timestamp,
                    reasonCode = info.reason,
                    reasonName = reasonName(info.reason),
                    description = info.description,
                    traceText = if (info.reason in setOf(ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE))
                        readTrace(info) else null,
                )
            }
    }

    private fun readTrace(info: ApplicationExitInfo): String? = runCatching {
        info.traceInputStream?.use { stream -> stream.bufferedReader(Charsets.UTF_8).use { it.readText() } }
    }.getOrNull()

    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_CRASH -> "JAVA_CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "NATIVE_CRASH"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_MEMORY_LIMITER -> "MEMORY_LIMITER"
        ApplicationExitInfo.REASON_ANOMALY -> "ANOMALY"
        else -> "OTHER_$reason"
    }
}
