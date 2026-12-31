package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.ReportRedactor
import com.mutx163.qingyu.infra.NetLog
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.infra.ReportCapture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipInputStream

class ProblemReportBundleTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun summaryIncludesStallsGroupedWithinEachWindow() {
        AppLogStore.initialize(directory.root)
        val file = AppLogStore.startReportRecording()!!
        repeat(2) {
            ReportActionTrail.frameStall("nav_over_50ms")
            ReportActionTrail.action("frame_stall_summary", phase = "window", result = "count_2")
        }
        AppLogStore.stopReportRecording()
        val bundle = ProblemReportBundle.fromRecording(ReportRecording.completed(file.readText())!!, emptyList())
        val timeline = bundle.files.single { it.name == "timeline.txt" }.text
        assertTrue(timeline.contains(" stalls=6 "))
    }

    @Test fun summaryCountsOnlyTransitionsIntoSensitivePages() {
        AppLogStore.initialize(directory.root)
        val file = AppLogStore.startReportRecording()!!
        repeat(2) {
            AppLogStore.setReportSensitivePaused(true)
            AppLogStore.setReportSensitivePaused(false)
        }
        ReportActionTrail.dataGap("missing_callback")
        AppLogStore.stopReportRecording()
        val bundle = ProblemReportBundle.fromRecording(ReportRecording.completed(file.readText())!!, emptyList())
        val timeline = bundle.files.single { it.name == "timeline.txt" }.text
        assertTrue(timeline.contains("sensitivePauseCount=2 "))
    }

    @Test fun completedRecordingPreservesFirstEntryAndInternalBlankLines() {
        val recording = checkNotNull(ReportRecording.completed(
            "recordingStartedAt=10\ntime=10\nmessage=first\n\n  continuation\n\n" +
                "time=20\nmessage=last\n\nrecordingStopped=timeout\nrecordingStoppedAt=20\n",
        ))
        assertEquals("timeout", recording.stopReason)
        assertEquals(listOf(10L, 20L), recording.entries.map { it.timeMillis })
        assertTrue(recording.entries.first().rawBlock.contains("first\n\n  continuation"))
        assertEquals("interrupted", ReportRecording.completed("recordingStartedAt=10\ntime=10\nmessage=unfinished\n")?.stopReason)
    }

    @Test fun recentLogsAreBoundedAndUntimedPreambleIsExcluded() {
        val recording = ReportRecording.recent(
            "header\n----\nignored\n\ntime=9\nmessage=before\n\n" +
                "time=10\nmessage=start\n\ntime=20\nmessage=end\n\ntime=21\nmessage=after", 10, 20,
        )
        assertEquals(listOf("start", "end"), recording.entries.map { it.message })
    }

    @Test fun secretsAreRemovedAtWriteAndRedactionIsIdempotent() {
        AppLogStore.initialize(directory.root)
        val file = checkNotNull(AppLogStore.startReportRecording())
        val raw = "Authorization: Bearer private-auth\nSet-Cookie: a=private-cookie; b=also-private\n" +
            "refresh_token=\"private token\"\n  token-continuation\n" +
            "courseName=Private Course Name\nmessage=https://user:pass@example.org/p?q=hidden\n" +
            "path=/storage/emulated/0/Private Folder\ncontact=somebody@example.edu"
        try {
            assertTrue(AppLogStore.appendReportRecordingPayload("time=10\nmessage=test\n$raw"))
            AppLogStore.stopReportRecording()
            val persistedEntry = ReportRecording.completed(file.readText())!!.entries.single()
            val safe = ReportRedactor.redactLogEntry(raw)
            assertTrue(persistedEntry.rawBlock.contains(safe))
            assertEquals(safe, ReportRedactor.redactLogEntry(safe))
            listOf("private-auth", "private-cookie", "also-private", "private token", "token-continuation",
                "Private Course", "example.org", "Private Folder", "somebody@example.edu").forEach {
                assertFalse("leaked " + it + " in " + safe, safe.contains(it))
            }
        } finally {
            AppLogStore.stopReportRecording()
        }
    }

    @Test fun recordingToZipRetainsOutcomesWithoutPathsAndHighlightsMarker() {
        AppLogStore.initialize(directory.root)
        AppLogStore.configureGates({ true }, { false })
        val file = AppLogStore.startReportRecording(System.currentTimeMillis() + 5000)!!
        ReportActionTrail.setVisiblePage("c3.day")
        repeat(215) { ReportActionTrail.touchStart("c3.day", it.toLong()) }
        ReportActionTrail.during(301) {
            ReportActionTrail.action("persist_day", phase = "result", result = "failed", detail = "IOException")
        }
        NetLog.record("https://jw.example.edu/path/private-file?token=private-key", status = 503,
            elapsedMs = 347, bytes = 91, failure = "timeout", errorClass = "SocketTimeoutException",
            detail = "password=secret fake=private-field")
        ReportActionTrail.markProblem()
        ReportActionTrail.pageVisible("b.diagnostics")
        ReportActionTrail.dataGap("missing_callback")
        AppLogStore.stopReportRecording()
        val recording = ReportRecording.completed(file.readText())!!
        assertEquals("manual", recording.stopReason)
        assertTrue(recording.toMillis >= recording.fromMillis)
        val actions = ReportActionTrail.collect(recording.entries)
        assertEquals(219, actions.size)
        assertEquals(301L, actions[215].operation)
        assertEquals("main", actions[215].thread)
        assertEquals("IOException", actions[215].detail)
        val bundle = ProblemReportBundle.build(recording, ReportEnvironment("1", "Phone", 36),
            TimetableSettingsModel(), TimetableSettings())
        assertEquals("c3.day", bundle.lastPage)
        val zipFile = bundle.cacheZip(directory.root)
        val files = java.util.zip.ZipFile(zipFile).use { zip ->
            zip.entries().asSequence().associate { it.name to zip.getInputStream(it).bufferedReader().readText() }
        }
        assertTrue(files.getValue("recording.log").contains("status=503 elapsedMs=347 bytes=91 failure=timeout errorClass=SocketTimeoutException host=jw.example.edu path=***"))
        assertTrue(files.getValue("actions.json").contains("IOException"))
        assertTrue(files.getValue("timeline.txt").substringBefore("--- Timeline").contains("problem_marker"))
        assertTrue(files.getValue("report.json").contains("partial"))
        assertTrue(files.values.none { "private-" in it || "secret" in it })
        assertEquals("password=***", ReportRedactor.redact("password=secret fake=private-field"))
        assertEquals("*** *** *** ***", ReportRedactor.redact("tel:123 mailto:x@y.org intent://private market://private"))
    }

    @Test fun crashFlushAndTornTailAreDistinguishable() {
        AppLogStore.initialize(directory.root)
        val file = AppLogStore.startReportRecording()!!
        AppLogStore.appendReportRecordingPayload("time=12\nmessage=raw\ntime=42\n")
        ReportActionTrail.exception("IllegalStateException")
        ReportCapture.flushCrash()
        val text = file.readText()
        val crash = ReportRecording.completed(text)!!
        assertEquals(2, crash.entries.size)
        assertEquals("crash", crash.stopReason)
        val torn = ReportRecording.completed(text.substringBeforeLast("entry=") + "entry=AAAA")!!
        assertEquals(1, torn.entries.size)
        assertEquals(1, torn.corruptCount)
        assertFalse(torn.complete)
        assertEquals("privacy_revoked", ReportRecording.completed("recordingStartedAt=1\nrecordingStopped=privacy_revoked\nrecordingStoppedAt=1")?.stopReason)
    }

    @Test fun screenshotsArePackedIntoZipAndCountedInReportJson() {
        val rec = ReportRecording.recent("time=10\nlevel=info\nmessage=test", 10, 20)
        val image = byteArrayOf(1, 2, 3, 4)
        val bundle = ProblemReportBundle.build(rec, ReportEnvironment("1", "Phone", 36),
            TimetableSettingsModel(), TimetableSettings(), screenshots = listOf("screenshots/01-c1.week-000001.jpg" to image))
        assertEquals(1, bundle.attachments.size)
        assertTrue(bundle.attachments.first().isImage)
        assertEquals(4, bundle.attachmentBytes("screenshots/01-c1.week-000001.jpg")?.size)
        assertTrue(bundle.files.first { it.name == "report.json" }.text.contains("\"screenshotCount\":1"))
        val zipFile = bundle.cacheZip(directory.root)
        java.util.zip.ZipFile(zipFile).use { zip ->
            val entry = zip.getEntry("screenshots/01-c1.week-000001.jpg")
            assertTrue(entry != null)
            assertTrue(image.contentEquals(zip.getInputStream(entry).readBytes()))
        }
    }

    @Test fun restoredSaveUsesOnlyItsOwnCachedPreview() {
        val bundle = ProblemReportBundle.build(
            ReportRecording.recent("time=10\nmessage=first", 10, 20), ReportEnvironment("1", "Phone", 36),
            TimetableSettingsModel(), TimetableSettings(),
        )
        val pending = bundle.cacheZip(directory.root)
        val expected = pending.readBytes()
        val shared = bundle.cacheZip(directory.root)
        val destination = ByteArrayOutputStream()
        assertTrue(ProblemReportBundle.finishSave(directory.root, pending.name) { destination })
        assertTrue(expected.contentEquals(destination.toByteArray()))
        assertFalse(pending.exists())
        assertTrue(shared.isFile)
        assertThrows(IOException::class.java) {
            ProblemReportBundle.finishSave(directory.root, pending.name) { error("Missing source must not open destination") }
        }
    }

    @Test fun cancelledAndFailedSavesDiscardTheArchive() {
        val cancelled = directory.newFile()
        assertFalse(ProblemReportBundle.finishSave(directory.root, cancelled.name) { null })
        assertFalse(cancelled.exists())
        val failed = directory.newFile()
        assertThrows(IOException::class.java) {
            ProblemReportBundle.finishSave(directory.root, failed.name) { throw IOException("Cannot write") }
        }
        assertFalse(failed.exists())
    }

    @Test fun zipMatchesThePreviewAndSeparatesAllowedActionsFromLogs() {
        val recording = ReportRecording.recent(
            "time=10\nlevel=error\nmessage=token=private-value\n\n" +
                "time=11\ncategory=report_action\npage=c1.week\n\n" +
                "time=12\ncategory=report_action\npage=private-page\n", 10, 20,
        )
        val bundle = ProblemReportBundle.build(recording, ReportEnvironment("1.2", "Phone", 36),
            TimetableSettingsModel(), TimetableSettings())
        assertEquals(3, bundle.entryCount)
        assertEquals(1, bundle.errorCount)
        assertEquals("c1.week", bundle.lastPage)
        val output = ByteArrayOutputStream()
        bundle.writeZip(output)
        val extracted = ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.map { it.name to zip.readBytes().decodeToString() }.toList()
        }
        assertEquals(bundle.files.map { it.name to it.text }, extracted)
        assertEquals(listOf("report.json", "timeline.txt", "settings.json", "recording.log", "actions.json"), extracted.map { it.first })
        assertTrue(extracted.none { "private-" in it.second })
        assertFalse(extracted.first { it.first == "recording.log" }.second.contains("report_action"))
    }

    @Test fun pageWhitelistCoversCatalogAndShellIds() {
        assertEquals("c1.week", ReportActionTrail.safePageId("c1.week"))
        assertEquals("c3.day", ReportActionTrail.safePageId("c3.day"))
        assertEquals("b.settingsHome", ReportActionTrail.safePageId("b.settingsHome"))
        assertEquals("d1.overview", ReportActionTrail.safePageId("d1.overview"))
        assertEquals("unknown_page", ReportActionTrail.safePageId("private-page"))

        ReportActionTrail.pageVisible("b.settingsHome")
        assertEquals("b.settingsHome", ReportActionTrail.visiblePage())
        ReportActionTrail.setVisiblePage("unknown_page")
    }

    @Test fun windowHandledTouchesAloneDoNotMarkReportIncomplete() {
        AppLogStore.initialize(directory.root)
        AppLogStore.configureGates({ true }, { false })
        val file = AppLogStore.startReportRecording(System.currentTimeMillis() + 60_000)!!
        ReportActionTrail.setVisiblePage("c1.week")
        ReportActionTrail.pageVisible("c1.week")
        repeat(20) {
            val op = ReportActionTrail.nextOperation()
            ReportActionTrail.touchStart("c1.week", op)
            ReportActionTrail.touchEnd("c1.week", "right", true, op)
        }
        ReportActionTrail.pageVisible("b.settingsHome")
        AppLogStore.stopReportRecording()
        val recording = ReportRecording.completed(file.readText())!!
        val bundle = ProblemReportBundle.build(recording, ReportEnvironment("1", "Phone", 36),
            TimetableSettingsModel(), TimetableSettings())
        assertEquals("b.settingsHome", bundle.lastPage)
        val reportJson = bundle.files.first { it.name == "report.json" }.text
        assertTrue(reportJson.contains("\"windowDispatchOnly\":20"))
        assertTrue(reportJson.contains("\"dataObservation\":\"observed\""))
    }

    @Test fun markerPageBeatsLaterDiagnosticsAndLogsKeepReason() {
        AppLogStore.initialize(directory.root)
        AppLogStore.configureGates({ true }, { false })
        val file = AppLogStore.startReportRecording(System.currentTimeMillis() + 60_000)!!
        ReportActionTrail.pageVisible("c3.day")
        ReportActionTrail.markProblem()
        ReportActionTrail.pageVisible("b.diagnostics")
        AppLogStore.append("warn", "day_swipe", "ignored_day=Mon token=super-secret courseName=Math 101")
        AppLogStore.appendRawPayload("time=${System.currentTimeMillis()}\nlevel=error\ncategory=native_crash\nmessage=boom\nstackTrace=\n  at com.example.Foo.bar(Foo.kt:1)\n\n")
        AppLogStore.stopReportRecording()
        val recording = ReportRecording.completed(file.readText())!!
        val bundle = ProblemReportBundle.build(recording, ReportEnvironment("1", "Phone", 36),
            TimetableSettingsModel(), TimetableSettings())
        assertEquals("c3.day", bundle.lastPage)
        val recordingText = bundle.files.first { it.name == "recording.log" }.text
        assertTrue(recordingText.contains("ignored_day=Mon"))
        assertTrue(recordingText.contains("Foo.kt:1"))
        assertFalse(recordingText.contains("super-secret"))
        assertFalse(recordingText.contains("Math 101"))
    }

    @Test fun extraSettingsBuildTypeAndPerfReportArePackedAndRedacted() {
        AppLogStore.initialize(directory.root)
        AppLogStore.configureGates({ true }, { false })
        val file = AppLogStore.startReportRecording(System.currentTimeMillis() + 60_000)!!
        ReportActionTrail.navigationPush("b.general", detail = "page")
        ReportActionTrail.frameStall("nav_over_50ms", "total_68ms.ui_42ms.gpu_19ms.swap_7ms.nav_1")
        ReportActionTrail.navigationPop("b.general", detail = "predictive_back")
        AppLogStore.stopReportRecording()
        val recording = ReportRecording.completed(file.readText())!!
        val bundle = ProblemReportBundle.build(
            recording,
            ReportEnvironment("3.1.2", "Phone", 36, buildType = "debug"),
            TimetableSettingsModel(),
            TimetableSettings(),
            extraSettings = linkedMapOf(
                "backAnimationMode" to "scale",
                "enablePredictiveBack" to true,
            ),
            perfReportText = "[perf-probe] page=c1.week janky=2/10 token=private-token\n",
        )
        val byName = bundle.files.associate { it.name to it.text }
        assertTrue(byName.getValue("report.json").contains("\"buildType\":\"debug\""))
        assertTrue(byName.getValue("report.json").contains("\"hasPerfReport\":true"))
        assertTrue(byName.getValue("settings.json").contains("\"backAnimationMode\":\"scale\""))
        assertTrue(byName.getValue("settings.json").contains("\"enablePredictiveBack\":true"))
        assertTrue(byName.getValue("actions.json").contains("total_68ms.ui_42ms.gpu_19ms.swap_7ms.nav_1"))
        assertTrue(byName.getValue("actions.json").contains("predictive_back"))
        val perf = byName.getValue("perf-report.txt")
        assertTrue(perf.contains("janky=2/10"))
        assertFalse(perf.contains("private-token"))
    }

    @Test fun recordingKeepsFrameMetricsWithoutGlobalProbe() {
        val file = directory.newFile()
        val frames = ReportFrameStats(120.0)
        val writer = ReportSceneWriter(file, 10, frames)
        frames.beginPage("c1.week")
        assertEquals(null, frames.record(6_000, 3_000, 500, 10_000, 2))
        frames.beginPage("b.general")
        frames.markNavigation()
        assertEquals("nav_over_50ms", frames.record(50_000, 40_000, 3_000, 20_000, 1))
        assertEquals("nav_over_50ms", frames.record(70_000, 59_000, 2_000, 70_000, 3))
        writer.capture("stop", 20, "b.general", "Phone", emptyMap(), emptyMap(), null, emptyMap(), null, null)
        val recording = ReportRecording(10, 20, "manual", emptyList(), scenes = ReportScenes.read(file))
        val report = ProblemReportBundle.fromRecording(recording, emptyList()).files.associate { it.name to it.text }
        assertEquals(true, (MiniJson.tryParse(report.getValue("report.json")) as Map<*, *>)["hasPerfReport"])
        val perf = report.getValue("perf-report.txt")
        assertTrue(perf.contains("frames=3 frameMetricsDropped=6 worstTotalUs=70000"))
        assertTrue(perf.contains("page=c1.week frames=1"))
        assertTrue(perf.contains("page=b.general frames=2"))
        assertTrue(ReportFrameStats(120.0).reportText().contains("frames=0 frameMetricsDropped=0"))
    }

    @Test fun navigationChangesCaptureEachSelectionUnlessPaused() {
        AppLogStore.initialize(directory.root)
        val file = AppLogStore.startReportRecording()!!
        val events = mutableListOf<String>()
        val previous = ReportCapture.onScene
        ReportCapture.onScene = { _, event -> events.add(event) }
        try {
            for (mode in listOf("scale", "none", "miuix")) {
                ReportActionTrail.navigationPreference("mode_$mode")
            }
            assertEquals(List(3) { "navigation" }, events)
            ReportCapture.setSensitivePaused(true)
            ReportActionTrail.navigationPreference("swipe_false")
            assertEquals(3, events.size)
            ReportCapture.setSensitivePaused(false)
            ReportActionTrail.dataGap("frame_metrics_dropped", "count_4")
        } finally {
            ReportCapture.onScene = previous
            AppLogStore.stopReportRecording()
        }
        val actions = ReportActionTrail.collect(ReportRecording.completed(file.readText())!!.entries)
        assertEquals("count_4", actions.single { it.result == "frame_metrics_dropped" }.detail)
    }

    @Test fun reopeningRecordingKeepsTheRedactedPerformanceReportFromStop() {
        val file = directory.newFile()
        val writer = ReportSceneWriter(file, 10)
        PerfProbeCore.install(
            nowUs = { 0L }, readCost = { PerfCostReading(null, null) }, refreshRateHz = { 60.0 },
            metaProvider = { mapOf("appVersion" to "recorded-version", "deviceModel" to "token=private-token") },
        )
        try {
            writer.capture("stop", 20, "c1.week", "Phone", emptyMap(), emptyMap(), null, emptyMap(), null, null)
        } finally {
            PerfProbeCore.debugReset()
        }

        val recording = ReportRecording(10, 20, "manual", emptyList(), scenes = ReportScenes.read(file))
        val reopened = ProblemReportBundle.fromRecording(recording, emptyList())
        val perf = reopened.files.single { it.name == "perf-report.txt" }.text
        assertTrue(perf.contains("recorded-version"))
        assertFalse(perf.contains("private-token"))
        assertTrue(reopened.files.single { it.name == "report.json" }.text.contains("\"hasPerfReport\":true"))
        val immediate = ProblemReportBundle.build(
            recording, ReportEnvironment("1", "Phone", 36), TimetableSettingsModel(), TimetableSettings(),
        )
        assertEquals(perf, immediate.files.single { it.name == "perf-report.txt" }.text)
    }

    @Test fun reopeningRecordingOnlyUsesItsOwnEnvironmentAndSnapshots() {
        AppLogStore.initialize(directory.root, "3.1.2")
        val file = AppLogStore.startReportRecording()!!
        ReportActionTrail.action("sys_sdkInt", phase = "state", result = "34")
        ReportActionTrail.action("sys_buildType", phase = "state", result = "release")
        ReportActionTrail.action("settings", phase = "snapshot", result = "WEEK")
        ReportActionTrail.action("nav_back_prefs", phase = "snapshot", result = "miuix")
        AppLogStore.stopReportRecording()
        AppLogStore.initialize(directory.root, "3.2.0")

        val recording = ReportRecording.completed(file.readText())!!
        val bundle = ProblemReportBundle.fromRecording(recording, listOf("shot.jpg" to byteArrayOf(1)))
        assertEquals(ReportEnvironment("3.1.2", "unknown", 34, "release"), bundle.environment)
        assertEquals("shot.jpg", bundle.attachments.single().name)
        val files = bundle.files.associate { it.name to it.text }
        assertFalse("perf-report.txt" in files)
        assertEquals(
            mapOf("homeViewMode" to "WEEK", "backAnimationMode" to "miuix"),
            MiniJson.tryParse(files.getValue("settings.json")),
        )
    }

    @Test fun settingsJsonPinsOnlyStructuralFields() {
        val recording = ReportRecording.recent("time=10\nmessage=test", 10, 20)
        val bundle = ProblemReportBundle.build(
            recording, ReportEnvironment("1", "Phone", 36), TimetableSettingsModel(), TimetableSettings(),
            extraSettings = linkedMapOf("buildType" to "debug", "enablePredictiveBack" to true),
        )
        val settings = MiniJson.tryParse(bundle.files.first { it.name == "settings.json" }.text) as Map<*, *>
        assertEquals(
            setOf(
                "semesterWeekCount", "hasSemesterStartDate", "sectionCount", "classReminderCount",
                "hideWeekends", "homeViewMode", "liveLocalLogEnabled", "buildType", "enablePredictiveBack",
            ),
            settings.keys,
        )
    }
}
