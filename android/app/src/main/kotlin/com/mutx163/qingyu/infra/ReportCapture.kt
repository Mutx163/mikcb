package com.mutx163.qingyu.infra

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

private val tokenPattern = Regex("[A-Za-z0-9_.+-]+")
internal fun reportToken(value: String): String =
    value.takeIf { it.length <= 80 && tokenPattern.matches(it) } ?: "unknown"

internal object ReportCapture {
    private const val MAX_PENDING = 512
    private const val MAX_EVENT_CHARS = 8192
    const val MAX_RECORDINGS = 10
    private val logcatLine = Regex("""^\s*(\d+)[.](\d{3})\s+\d+\s+\d+\s+([VDIWEF])\s+([^:]+):\s*(.*)$""")
    private val name = Regex("report-recording-([0-9]+)(?:-[a-f0-9-]+)?[.]log")
    private val io = Any()
    private val worker = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "report-writer").apply { isDaemon = true }
    }

    class ScreenshotToken(val recording: File)

    private class Session(val file: File, val start: Long, val nano: Long = System.nanoTime()) {
        val pending = ArrayDeque<String>()
        var sequence = 0L
        var dropped = 0L
        var truncated = 0L
        var lastDecision: String? = null
        var writer: ScheduledFuture<*>? = null
        var checkpointDropped = 0L
        var logcatAfter = start
        @Volatile var stopRequested = false
        @Volatile var screenshotToken = ScreenshotToken(file)
    }

    @Volatile private var current: Session? = null
    @Volatile private var sensitivePaused = false
    @Volatile var onStateChange: ((String) -> Unit)? = null
    @Volatile var onScene: ((File, String) -> Unit)? = null
    private var directory: File? = null
    private var mainThread: Thread? = null
    private var appVersion: String? = null

    fun initialize(dir: File, version: String?, applicationThread: Thread) = synchronized(io) {
        current?.let { finish(it, "interrupted") }
        directory = dir
        mainThread = applicationThread
        appVersion = version
        recent().forEach { file ->
            if (file.length() == 0L) deleteRecording(file)
        }
        dir.listFiles()?.filter { it.name.endsWith(".tmp") && name.matches(it.name.removeSuffix(".tmp")) }
            ?.forEach { it.delete() }
    }

    fun start(now: Long): File? = synchronized(io) {
        if (!AppLogStore.hasRecordingConsent()) return null
        current?.let { session -> return session.file.takeUnless { session.stopRequested } }
        val dir = directory ?: return null
        val file = File(dir, "report-recording-$now-${UUID.randomUUID()}.log")
        try {
            if (!file.createNewFile()) return null
            file.writeText("recordingStartedAt=$now\nrecordingFormat=2\n")
        } catch (_: IOException) {
            file.delete()
            return null
        }
        recent(active = file)
        val session = Session(file, now)
        current = session
        onScene?.invoke(file, "start")
        onStateChange?.invoke("started")
        appVersion?.let { enqueue("time=$now\ncategory=report_environment\nlevel=info\nversion=${reportToken(it)}") }
        session.writer = worker.scheduleWithFixedDelay({ writeBatch(session) }, 250, 250, TimeUnit.MILLISECONDS)
        file
    }

    fun activeRecording(): File? {
        val session = current ?: return null
        if (session.stopRequested || !AppLogStore.hasRecordingConsent()) return null
        return session.file
    }

    fun isActive(): Boolean = activeRecording() != null

    fun isSensitivePaused(): Boolean = sensitivePaused && isActive()

    fun captureScene(event: String) {
        val token = screenshotToken() ?: return
        onScene?.invoke(token.recording, event)
    }

    fun screenshotToken(): ScreenshotToken? {
        val session = current ?: return null
        if (session.stopRequested || sensitivePaused || !AppLogStore.hasRecordingConsent()) return null
        return session.screenshotToken
    }

    /** 敏感页（登录 / 密码弹窗等）只暂停触摸与自由文本日志，页面跳转、网络结果与教务已脱敏日志继续记录。 */
    fun setSensitivePaused(paused: Boolean) {
        val session = current ?: return
        synchronized(session) {
            if (current !== session || paused == sensitivePaused) return
            sensitivePaused = paused
            if (paused) session.screenshotToken = ScreenshotToken(session.file)
            if (!paused) session.logcatAfter = System.currentTimeMillis()
            ReportActionTrail.dataGap(if (paused) "sensitive_paused" else "sensitive_resumed")
        }
        if (!paused) captureScene("resume")
    }

    // logcat 的管道可能积压，按日志产生时间限定本次录制和最近一次恢复后的范围。
    fun enqueueLogcat(line: String): Boolean {
        val session = current ?: return false
        val match = logcatLine.matchEntire(line) ?: return false
        val time = (match.groupValues[1] + match.groupValues[2]).toLongOrNull() ?: return false
        val tag = match.groupValues[4].trim()
        val message = match.groupValues[5]
        if (tag == "ReportActionTrail" || tag == "report_action" || message.contains("category=report_action")) return false
        val level = when (match.groupValues[3]) {
            "F", "E" -> "error"
            "W" -> "warn"
            "V", "D" -> "debug"
            else -> "info"
        }
        val cleanTag = tag.filter { it.isLetterOrDigit() || it == '_' }.take(40).ifEmpty { "log" }
        synchronized(session) {
            if (current !== session || time <= session.logcatAfter) return false
            return enqueue("time=$time\nlevel=$level\ncategory=logcat_$cleanTag\nmessage=${message.take(2000)}")
        }
    }

    fun enqueue(payload: String, allowWhenPaused: Boolean = false): Boolean {
        val session = current ?: return false
        if (!AppLogStore.hasRecordingConsent()) return false
        if (sensitivePaused && !allowWhenPaused) return false
        synchronized(session) {
            if (current !== session || session.stopRequested) return false
            val sequence = ++session.sequence
            if (payload.length > MAX_EVENT_CHARS || session.pending.size >= MAX_PENDING) {
                session.dropped++
                return false
            }
            val thread = if (Thread.currentThread() === mainThread) "main" else "background"
            val elapsed = (System.nanoTime() - session.nano) / 1_000_000L
            session.pending.addLast("seq=$sequence\nelapsedMillis=$elapsed\nthread=$thread\n$payload")
        }
        return true
    }

    fun scheduleDecision(decision: String) {
        val session = current ?: return
        synchronized(session) {
            if (session.lastDecision == decision) return
            if (enqueue("time=${System.currentTimeMillis()}\nlevel=info\ncategory=live_update_decision\nmessage=${decision.take(1024).takeIf(tokenPattern::matches) ?: "unknown"}")) {
                session.lastDecision = decision
            }
        }
    }

    fun listRecent(): List<File> = synchronized(io) {
        if (!AppLogStore.hasRecordingConsent()) return emptyList()
        recent().filter { it.length() > 0 }
    }

    fun latest(): File? = synchronized(io) {
        if (!AppLogStore.hasRecordingConsent()) return null
        recent().firstOrNull { it.length() > 0 }
    }

    fun stop(reason: String): File? = synchronized(io) {
        val session = current ?: return null
        if (!AppLogStore.hasRecordingConsent()) {
            finish(session, "privacy_revoked")
            return null
        }
        finish(session, reason)
        session.file
    }

    fun stopInBackground(reason: String) {
        val session = current ?: return
        synchronized(session) {
            if (current !== session || session.stopRequested) return
            session.stopRequested = true
        }
        worker.execute { synchronized(io) { if (current === session) finish(session, reason) } }
    }

    fun flushCrash() {
        val session = current ?: return
        runCatching {
            worker.submit { synchronized(io) { if (current === session) finish(session, "crash") } }
                .get(250, TimeUnit.MILLISECONDS)
        }
    }

    fun screenshotDirectory(recording: File) = File(recording.parentFile, "${recording.name}.shots")

    private fun deleteRecording(file: File) {
        if (file.delete()) screenshotDirectory(file).deleteRecursively()
    }

    private fun recent(active: File? = current?.file): List<File> {
        val dir = directory ?: return emptyList()
        val all = dir.listFiles().orEmpty().mapNotNull { file ->
            if (file == active) return@mapNotNull null
            val start = name.matchEntire(file.name)?.groupValues?.get(1)?.toLongOrNull() ?: return@mapNotNull null
            start to file
        }.sortedByDescending { it.first }
        val limit = if (active == null) MAX_RECORDINGS else MAX_RECORDINGS - 1
        all.drop(limit).forEach { deleteRecording(it.second) }
        val retained = all.take(limit)
        // 旧版共用截图目录，无法确认归属，不随报告发送。最后一条旧录制淘汰时一并清理。
        val legacyShots = File(dir.parentFile, "report_screenshots")
        if (legacyShots.isDirectory && retained.none { (start, file) -> file.name == "report-recording-$start.log" }) {
            legacyShots.deleteRecursively()
        }
        return retained.map { it.second }
    }

    private fun writeBatch(session: Session) {
        synchronized(io) {
            if (current !== session || session.stopRequested) return
            if (!AppLogStore.hasRecordingConsent()) {
                finish(session, "privacy_revoked")
                return
            }
            if (System.nanoTime() - session.nano >= AppLogStore.REPORT_RECORDING_MAX_MILLIS * 1_000_000L) {
                finish(session, "timeout")
                return
            }
            val batch = drain(session)
            try {
                persist(session, batch)
            } catch (_: IOException) {
                synchronized(session) { session.dropped += batch.size }
                finish(session, "write_failed")
            }
        }
    }

    private fun drain(session: Session): List<String> = synchronized(session) {
        session.pending.toList().also { session.pending.clear() }
    }

    private fun persist(session: Session, batch: List<String>) {
        val dropped = synchronized(session) { session.dropped }
        if (batch.isEmpty() && dropped == session.checkpointDropped) return
        val encoded = batch.map { "entry=" + Base64.getEncoder().encodeToString(ReportRedactor.redactLogEntry(it).toByteArray()) + "." }
        val checkpoint = "recordingDropped=$dropped\n"
        val budget = AppLogStore.REPORT_RECORDING_MAX_BYTES - 256
        if (session.file.length() + encoded.sumOf { it.length + 1 } + checkpoint.length <= budget) {
            session.file.appendText(encoded.joinToString("") { "$it\n" } + checkpoint)
            session.checkpointDropped = dropped
            return
        }
        val old = session.file.readLines()
        val entries = old.drop(2).filter { it.startsWith("entry=") } + encoded
        var bytes = old.take(2).sumOf { it.length + 1 }
        val retained = entries.asReversed().takeWhile {
            bytes += it.length + 1
            bytes <= budget / 2
        }.asReversed()
        val temp = File(session.file.parentFile, session.file.name + ".tmp")
        try {
            val truncated = session.truncated + entries.size - retained.size
            temp.writeText((old.take(2) + retained).joinToString("\n", postfix = "\n") +
                checkpoint + "recordingTruncated=$truncated\n")
            Files.move(temp.toPath(), session.file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            session.checkpointDropped = dropped
            session.truncated = truncated
        } finally {
            temp.delete()
        }
    }

    private fun finish(session: Session, reason: String) {
        val collectScene = synchronized(session) {
            val collect = !sensitivePaused && reason in setOf("manual", "timeout") && AppLogStore.hasRecordingConsent()
            current = null
            sensitivePaused = false
            collect
        }
        onScene?.invoke(session.file, if (collectScene) "stop" else "discard_pending")
        session.writer?.cancel(false)
        val batch = drain(session)
        var stopReason = reason
        if (reason == "privacy_revoked" || reason == "write_failed") {
            session.dropped += batch.size
        } else {
            try {
                persist(session, batch)
            } catch (_: IOException) {
                stopReason = "write_failed"
                session.dropped += batch.size
            }
        }
        val stoppedAt = maxOf(session.start, System.currentTimeMillis())
        try {
            session.file.appendText("\nrecordingDropped=${session.dropped}\nrecordingTruncated=${session.truncated}\n" +
                "recordingStopped=$stopReason\nrecordingStoppedAt=$stoppedAt\n")
        } catch (_: IOException) {
            stopReason = "write_failed"
        }
        onStateChange?.invoke(stopReason)
    }
}
