package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.infra.APP_LOG_FILE_NAME
import com.mutx163.qingyu.infra.APP_LOG_HEADER_TITLE
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.NATIVE_DIAGNOSTICS_FILE_NAME
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.infra.ReportCapture
import com.mutx163.qingyu.infra.appLogMaxBytes
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 应用日志存储壳测试（源：`lib/services/app_log_service.dart` 的 IO 段）。
 *
 * 用真实临时目录做真读写：`filesDir/logs/app_runtime.log`、512KB 上限、
 * 合并源、清空、指纹。Android 入口（`initialize(Context)`）的反射取 `filesDir`
 * 属平台胶水，JVM 侧无法构造 `Context`，因此**不在本测试覆盖范围**（见交付清单）。
 */
class AppLogStoreTest {

    private lateinit var tempDir: File

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("app-log-store-test").toFile()
        AppLogStore.initialize(tempDir, "1.2.3+456")
    }

    @After
    fun tearDown() {
        AppLogStore.resetGates()
        AppLogStore.clear()
        AppLogStore.clearNative()
        tempDir.deleteRecursively()
    }

    private fun logFile() = File(File(tempDir, "logs"), APP_LOG_FILE_NAME)

    private fun nativeFile() = File(File(tempDir, "logs"), NATIVE_DIAGNOSTICS_FILE_NAME)

    @Test
    fun `初始化后落在 filesDir_logs_app_runtime_log`() {
        assertTrue(AppLogStore.isInitialized())
        AppLogStore.append("info", "c", "m")
        assertTrue(logFile().isFile)
    }

    @Test
    fun `追加一条后文件内容就是那条 payload`() {
        assertTrue(AppLogStore.append("info", "update_check", "检查更新"))
        val content = logFile().readText()
        assertTrue(content.startsWith("time="))
        assertTrue(content.contains("\nlevel=info\n"))
        assertTrue(content.contains("\nsource=app\n"))
        assertTrue(content.contains("\ncategory=update_check\n"))
        assertTrue(content.contains("\nmessage=检查更新\n"))
        assertTrue(content.endsWith("\n\n"))
    }

    @Test
    fun `多条追加是追加不是覆盖`() {
        AppLogStore.append("info", "a", "第一条")
        AppLogStore.append("warn", "b", "第二条")
        val content = logFile().readText()
        assertEquals(2, Regex("^time=", RegexOption.MULTILINE).findAll(content).count())
    }

    @Test
    fun `读取带回头部且导出档多一行 exportedAt`() {
        AppLogStore.append("debug", "c", "m")
        val plain = AppLogStore.readText()
        val exported = AppLogStore.readText(forExport = true)
        assertTrue(plain.startsWith("$APP_LOG_HEADER_TITLE\nplatform=android\nversion=1.2.3+456\n----\n"))
        assertTrue(exported.contains("\nexportedAt="))
        assertTrue(plain.contains("\nmessage=m"))
    }

    @Test
    fun `没有日志文件时读取只有头部`() {
        val text = AppLogStore.readText()
        assertEquals("$APP_LOG_HEADER_TITLE\nplatform=android\nversion=1.2.3+456\n----", text)
        assertFalse(text.contains("\n----\n"))
    }

    @Test
    fun `合并源把原生诊断日志一起带出并打 source 标记`() {
        AppLogStore.append("info", "app_side", "来自应用")
        nativeFile().parentFile?.mkdirs()
        nativeFile().writeText("time=999\nlevel=warn\nmessage=来自原生\n\n")
        val merged = AppLogStore.readMergedText()
        assertTrue(merged.contains("source=app"))
        assertTrue(merged.contains("source=native"))
        assertTrue(merged.indexOf("source=app") < merged.indexOf("source=native"))
        assertTrue(merged.contains("message=来自原生"))
    }

    @Test
    fun `超过 512KB 时保留后一半再追加`() {
        // 先造一个超限文件（真实日志里这是长期运行攒出来的），再追加一条。
        logFile().parentFile?.mkdirs()
        logFile().writeText("A".repeat(appLogMaxBytes + 1024))
        assertTrue(AppLogStore.append("info", "c", "截断之后的一条"))
        val length = logFile().length()
        assertTrue("截断后应显著小于上限，实际 $length", length < appLogMaxBytes)
        assertTrue(logFile().readText().contains("message=截断之后的一条"))
    }

    @Test
    fun `清空删掉应用日志与原生日志`() {
        AppLogStore.append("info", "c", "m")
        nativeFile().parentFile?.mkdirs()
        nativeFile().writeText("time=1\nmessage=n\n")
        assertTrue(AppLogStore.clear())
        assertFalse(logFile().isFile)
        assertTrue(AppLogStore.clearNative())
        assertFalse(nativeFile().isFile)
    }

    @Test
    fun `指纹随写入变化_清空后为空`() {
        AppLogStore.append("info", "c", "m")
        val first = AppLogStore.fingerprint()
        assertNotNull(first)
        assertTrue(first!!.contains(":"))
        Thread.sleep(5)
        AppLogStore.append("info", "c", "m2")
        assertTrue(AppLogStore.fingerprint() != first)
        AppLogStore.clear()
        assertNull(AppLogStore.fingerprint())
    }

    @Test
    fun `原生日志指纹单独一份`() {
        assertNull(AppLogStore.nativeFingerprint())
        nativeFile().parentFile?.mkdirs()
        nativeFile().writeText("time=1\nmessage=n\n")
        assertNotNull(AppLogStore.nativeFingerprint())
        assertTrue(AppLogStore.readNativeText().contains("message=n"))
    }

    @Test
    fun `未同意隐私前任何日志与 force 均不落盘_同意后放行`() {
        var privacyAccepted = false
        var loggingEnabled = true
        AppLogStore.configureGates(
            privacyAccepted = { privacyAccepted },
            loggingEnabled = { loggingEnabled },
        )

        assertFalse(AppLogStore.append("info", "net", "blocked_normal", force = false))
        assertFalse(AppLogStore.append("error", "net", "blocked_force", force = true))
        assertFalse(AppLogStore.appendRawPayload("time=1\nmessage=blocked_crash\n\n"))
        assertFalse("未同意隐私时不许创建日志文件", logFile().exists())

        privacyAccepted = true
        loggingEnabled = false
        assertFalse(
            "隐私已同意但本地诊断开关关闭时，force=false 仍应被拦",
            AppLogStore.append("info", "net", "blocked_by_switch", force = false),
        )
        assertTrue(
            "force=true 在隐私同意后应放行",
            AppLogStore.append("info", "net", "allowed_force", force = true),
        )
        loggingEnabled = true
        assertTrue(AppLogStore.append("info", "net", "allowed_normal", force = false))

        val content = logFile().readText()
        assertFalse(content.contains("blocked_normal"))
        assertFalse(content.contains("blocked_force"))
        assertFalse(content.contains("blocked_crash"))
        assertFalse(content.contains("blocked_by_switch"))
        assertTrue(content.contains("allowed_force"))
        assertTrue(content.contains("allowed_normal"))
    }

    @Test
    fun crashPayloadRespectsLoggingSwitchWhileExplicitRecordingStaysAvailable() {
        var loggingEnabled = false
        AppLogStore.configureGates(privacyAccepted = { true }, loggingEnabled = { loggingEnabled })
        val payload = "time=200\nlevel=error\ncategory=native_crash\nmessage=crash\n\n"
        assertFalse(AppLogStore.appendRawPayload(payload))
        assertFalse(logFile().exists())
        val recording = requireNotNull(AppLogStore.startReportRecording())
        assertTrue(AppLogStore.appendRawPayload(payload))
        AppLogStore.stopReportRecording()
        assertEquals("crash", ReportRecording.completed(recording.readText())!!.entries.single { it.category == "native_crash" }.message)
        assertFalse(logFile().exists())
        loggingEnabled = true
        assertTrue(AppLogStore.appendRawPayload(payload))
        assertTrue(logFile().readText().contains("category=native_crash"))
    }

    @Test
    fun `录制期间收集应用与原生诊断日志且不打开常规日志开关`() {
        var privacyAccepted = true
        AppLogStore.configureGates(
            privacyAccepted = { privacyAccepted },
            loggingEnabled = { false },
        )
        val recording = AppLogStore.startReportRecording()
        assertNotNull(recording)

        assertTrue(AppLogStore.append("info", "reminder_plan", "plan evaluated", force = false))
        assertTrue(AppLogStore.appendReportRecordingPayload("time=200\nlevel=info\ncategory=notification_posted\n\n"))
        assertFalse(logFile().exists())
        AppLogStore.stopReportRecording()
        val entries = ReportRecording.completed(recording!!.readText())!!.entries
        assertTrue(entries.any { it.category == "reminder_plan" && it.message == "plan evaluated" })
        assertTrue(entries.any { it.category == "notification_posted" })
        assertNotNull(AppLogStore.startReportRecording(System.currentTimeMillis() + 1))
        privacyAccepted = false
        assertFalse(AppLogStore.appendReportRecordingPayload("must_not_be_saved"))
        assertFalse(AppLogStore.isReportRecordingActive())
        assertNull(AppLogStore.startReportRecording())
        assertNull(AppLogStore.stopReportRecording())
        assertNull(AppLogStore.latestReportRecording())
    }

    @Test
    fun restartKeepsEvidenceWithoutResumingOrSelectingEmptyFiles() {
        val start = System.currentTimeMillis()
        val file = AppLogStore.startReportRecording(start)!!
        assertTrue(AppLogStore.appendReportRecordingPayload("time=10\nmessage=first event\n"))
        File(file.parentFile, "report-recording-${start + 1}.log").createNewFile()
        AppLogStore.initialize(tempDir)
        assertFalse(AppLogStore.isReportRecordingActive())
        assertFalse(AppLogStore.appendReportRecordingPayload("late event"))
        assertEquals(file, AppLogStore.latestReportRecording())
        val recovered = ReportRecording.completed(file.readText())!!
        assertEquals("interrupted", recovered.stopReason)
        assertEquals("first event", recovered.entries.last().message)
        // 保留最近 10 次录制，单条报告不会因超过 24 小时而被删除。
        assertTrue(file.exists())
        assertEquals(file, AppLogStore.latestReportRecording())
    }

    @Test
    fun keepsUpToTenMostRecentRecordings() {
        val base = System.currentTimeMillis()
        val files = (0 until 12).map { index ->
            val f = AppLogStore.startReportRecording(base + index)!!
            assertTrue(AppLogStore.appendReportRecordingPayload("time=${base + index}\nmessage=event-$index\n"))
            AppLogStore.stopReportRecording()
            f
        }
        val kept = AppLogStore.recentReportRecordings()
        assertEquals(10, kept.size)
        assertEquals(files.drop(2).reversed(), kept)
        assertFalse(files[0].exists())
        assertFalse(files[1].exists())
    }

    @Test
    fun clockRollbackKeepsNewRecordingHeaderWhenHistoryIsFull() {
        val start = System.currentTimeMillis()
        repeat(10) {
            AppLogStore.startReportRecording(start + it + 1)!!
            AppLogStore.stopReportRecording()
        }
        val file = AppLogStore.startReportRecording(start)!!
        assertTrue(AppLogStore.appendReportRecordingPayload("time=$start\nmessage=after rollback\n"))
        AppLogStore.stopReportRecording()
        val kept = AppLogStore.recentReportRecordings()
        assertEquals(10, kept.size)
        assertTrue(file in kept)
        val recording = ReportRecording.completed(file.readText())!!
        assertEquals(start, recording.fromMillis)
        assertEquals("after rollback", recording.entries.last().message)
    }

    @Test
    fun sizeLimitKeepsRecentWholeEventsAndLeavesRegularLogAlone() {
        val file = AppLogStore.startReportRecording()!!
        assertNull(AppLogStore.latestReportRecording())
        assertTrue(AppLogStore.appendRawPayload("crash\n"))
        assertFalse(AppLogStore.appendReportRecordingPayload("x".repeat(350_000)))
        repeat(180) { assertTrue(AppLogStore.appendReportRecordingPayload("time=$it\nmessage=" + "x".repeat(5000))) }
        assertTrue(AppLogStore.isReportRecordingActive())
        assertEquals(file, AppLogStore.stopReportRecording())
        val recording = ReportRecording.completed(file.readText())!!
        assertTrue(recording.truncatedCount > 0)
        assertEquals(1L, recording.droppedCount)
        assertEquals(179L, recording.entries.last().timeMillis)
        assertEquals(0, recording.corruptCount)
        assertTrue(file.length() <= AppLogStore.REPORT_RECORDING_MAX_BYTES)
        assertEquals("crash\n", logFile().readText())
    }

    @Test
    fun repeatedDecisionsCollapseOnlyWithinOneRecording() {
        val start = System.currentTimeMillis() - 100
        val file = AppLogStore.startReportRecording(start)!!
        listOf("A", "A", "B", "A").forEach(AppLogStore::recordScheduleDecision)
        assertEquals(file, AppLogStore.stopReportRecording())
        assertEquals(listOf("A", "B", "A"), ReportRecording.completed(file.readText())!!.entries
            .filter { it.category == "live_update_decision" }.map { it.message })
        val next = AppLogStore.startReportRecording()!!
        AppLogStore.recordScheduleDecision("A")
        AppLogStore.stopReportRecording()
        assertEquals("A", ReportRecording.completed(next.readText())!!.entries.last().message)
        assertFalse(logFile().exists())
        assertFalse(nativeFile().exists())
    }

    @Test
    fun screenshotsExpireOnSensitivePageOrRecordingChange() {
        val start = System.currentTimeMillis() - 100
        AppLogStore.startReportRecording(start)
        val initial = ReportCapture.screenshotToken()!!
        assertTrue(initial === ReportCapture.screenshotToken())
        AppLogStore.setReportSensitivePaused(true)
        assertEquals(initial.recording, ReportCapture.activeRecording())
        assertNull(ReportCapture.screenshotToken())
        AppLogStore.setReportSensitivePaused(false)
        val resumed = ReportCapture.screenshotToken()!!
        assertTrue(initial !== resumed)
        AppLogStore.stopReportRecording()
        assertNull(ReportCapture.activeRecording())
        assertNull(ReportCapture.screenshotToken())
        AppLogStore.startReportRecording(start + 1)
        assertTrue(resumed !== ReportCapture.screenshotToken()!!)
        AppLogStore.stopReportRecording()
    }

    @Test
    fun delayedLogcatLinesStayWithinTheirRecordingAndNonSensitiveInterval() {
        val start = 1_700_000_000_000L
        val file = AppLogStore.startReportRecording(start)!!
        assertFalse(ReportCapture.enqueueLogcat("1699999999.999  42  48 I App: before-recording"))
        assertTrue(ReportCapture.enqueueLogcat("1700000000.100  42  48 I App: normal"))
        assertTrue(ReportCapture.enqueueLogcat("         1700000000.101    42    48 E App     :     at foo.Bar.run(Bar.kt:8)"))
        AppLogStore.setReportSensitivePaused(true)
        assertFalse(ReportCapture.enqueueLogcat("1700000001.000  42  48 I App: paused"))
        AppLogStore.setReportSensitivePaused(false)
        assertFalse(ReportCapture.enqueueLogcat("1700000001.500  42  48 I App: delayed"))
        assertFalse(ReportCapture.enqueueLogcat("  at unknown.timestamp"))
        AppLogStore.stopReportRecording()
        val logs = ReportRecording.completed(file.readText())!!.entries.filter { it.category == "logcat_App" }
        assertEquals(listOf("normal", "at foo.Bar.run(Bar.kt:8)"), logs.map { it.message })
        assertEquals(1_700_000_000_101L, logs.last().timeMillis)
        AppLogStore.startReportRecording(start + 2000)
        assertFalse(ReportCapture.enqueueLogcat("1700000001.999  42  48 I App: old-recording"))
        AppLogStore.stopReportRecording()
    }

    @Test
    fun sensitivePauseSkipsTouchAndPlainLogsButKeepsTrail() {
        AppLogStore.configureGates(privacyAccepted = { true }, loggingEnabled = { false })
        val file = AppLogStore.startReportRecording()!!
        assertNotNull(file)
        try {
            AppLogStore.setReportSensitivePaused(true)
            assertTrue(AppLogStore.isReportSensitivePaused())
            assertFalse(AppLogStore.append("info", "ui_detail", "password field tapped", force = false))
            ReportActionTrail.touchStart("g2.webLogin", 99)
            ReportActionTrail.navigationPush("g2.webLogin")
            assertTrue(AppLogStore.appendReportRecordingPayload("time=1\nlevel=info\ncategory=warehouse_import\nmessage=run=r1 kind=GATE result=ok", allowWhenPaused = true))
            AppLogStore.setReportSensitivePaused(false)
            assertTrue(AppLogStore.append("info", "ui_detail", "resumed log", force = false))
        } finally {
            AppLogStore.setReportSensitivePaused(false)
        }
        AppLogStore.stopReportRecording()
        val entries = ReportRecording.completed(file!!.readText())!!.entries
        assertFalse(entries.any { it.message == "password field tapped" })
        assertTrue(entries.any { it.eventOrNull() == "navigation_push" })
        assertTrue(entries.any { it.message?.contains("kind=GATE") == true })
        assertTrue(entries.any { it.message == "resumed log" })
    }

    private fun com.mutx163.qingyu.infra.DiagnosticsLogEntry.eventOrNull(): String? = fields["event"]
}
