package com.mutx163.qingyu.platform

import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.ReportActionTrail
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.Executors

/**
 * 主动录制期间读取本进程的 logcat（`logcat --pid=<selfPid>` 只含本应用进程，无需 READ_LOGS 权限）。
 * 脱敏后批量写入录制文件；敏感页暂停时由 `ReportCapture.enqueue` 默认拒绝写入。
 */
internal object ReportLogcatReader {
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "report-logcat-reader").apply { isDaemon = true } }
    @Volatile private var running = false
    @Volatile private var process: java.lang.Process? = null
    private val linePattern = Regex("""^\d{2}-\d{2}\s+(\d{2}:\d{2}:\d{2}\.\d{3})\s+(\d+)\s+(\d+)\s+([VDIWEF])\s+([^:]+):\s*(.*)$""")
    private val selfTags = setOf("ReportActionTrail", "report_action")

    fun start() {
        if (running) return
        running = true
        executor.execute {
            var localProcess: java.lang.Process? = null
            try {
                val pb = ProcessBuilder(
                    "logcat", "--pid=${android.os.Process.myPid()}", "-v", "threadtime", "-T", "1", "*:V",
                ).redirectErrorStream(true)
                val p = pb.start()
                localProcess = p
                process = p
                val reader = BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8))
                val pending = StringBuilder()
                var lastFlush = System.nanoTime()
                while (running && AppLogStore.isReportRecordingActive()) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) continue
                    val match = linePattern.find(line)
                    if (match != null) {
                        if (pending.isNotEmpty()) flushBatch(pending)
                        val tag = match.groupValues[5].trim()
                        val prio = match.groupValues[4]
                        val msg = match.groupValues[6]
                        if (tag in selfTags || msg.contains("category=report_action")) continue
                        val level = when (prio) {
                            "F", "E" -> "error"
                            "W" -> "warn"
                            "V", "D" -> "debug"
                            else -> "info"
                        }
                        val cleanTag = tag.filter { it.isLetterOrDigit() || it == '_' }.take(40).ifEmpty { "log" }
                        pending.append("time=${System.currentTimeMillis()}\nlevel=$level\ncategory=logcat_$cleanTag\nmessage=").append(msg.take(2000)).append('\n')
                    } else if (pending.isNotEmpty()) {
                        // 堆栈续行（如 "at ..." / "Caused by:"）
                        pending.append("  ").append(line.trim().take(500)).append('\n')
                    }
                    if (System.nanoTime() - lastFlush >= 300_000_000L && pending.isNotEmpty()) {
                        flushBatch(pending)
                        lastFlush = System.nanoTime()
                    }
                }
                if (pending.isNotEmpty() && AppLogStore.isReportRecordingActive()) flushBatch(pending)
            } catch (_: Throwable) {
                ReportActionTrail.dataGap("logcat_reader_stopped")
            } finally {
                running = false
                process = null
                localProcess?.destroy()
            }
        }
    }

    private fun flushBatch(sb: StringBuilder) {
        val entries = sb.toString().trimEnd('\n').split("\n\n")
        sb.setLength(0)
        for (entry in entries) {
            AppLogStore.appendReportRecordingPayload(entry)
        }
    }

    fun stop() {
        running = false
        runCatching { process?.destroy() }
        process = null
    }
}
