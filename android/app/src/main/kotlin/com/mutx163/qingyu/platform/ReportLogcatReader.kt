package com.mutx163.qingyu.platform

import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.infra.ReportCapture
import java.io.IOException
import java.util.concurrent.Executors

/**
 * 主动录制期间读取本进程的 logcat（`logcat --pid=<selfPid>` 只含本应用进程，无需 READ_LOGS 权限）。
 * 脱敏后批量写入录制文件；敏感页暂停时由 `ReportCapture.enqueue` 默认拒绝写入。
 */
internal object ReportLogcatReader {
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "report-logcat-reader").apply { isDaemon = true } }
    @Volatile private var generation = 0L
    @Volatile private var process: Process? = null

    fun start() {
        val readerGeneration = ++generation
        executor.execute {
            if (readerGeneration != generation) return@execute
            try {
                val child = ProcessBuilder(
                    "logcat", "--pid=${android.os.Process.myPid()}", "-v", "threadtime", "-v", "epoch", "-T", "1", "*:V",
                ).redirectErrorStream(true).start()
                process = child
                child.inputStream.bufferedReader().use { reader ->
                    while (readerGeneration == generation && AppLogStore.isReportRecordingActive()) {
                        val line = reader.readLine() ?: break
                        if (readerGeneration != generation) break
                        ReportCapture.enqueueLogcat(line)
                    }
                }
            } catch (_: IOException) {
                if (readerGeneration == generation) ReportActionTrail.dataGap("logcat_reader_stopped")
            } catch (_: SecurityException) {
                if (readerGeneration == generation) ReportActionTrail.dataGap("logcat_reader_stopped")
            } finally {
                process?.destroy()
                process = null
            }
        }
    }

    fun stop() {
        generation++
        process?.destroy()
    }
}
