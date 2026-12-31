package com.mutx163.qingyu.report

import com.mutx163.qingyu.app.TimetableSettingsModel
import com.mutx163.qingyu.app.TimetableSnapshot
import com.mutx163.qingyu.calendar.HolidayData
import com.mutx163.qingyu.calendar.HolidayEntry
import com.mutx163.qingyu.calendar.HolidayType
import com.mutx163.qingyu.core.ClassReminderEntry
import com.mutx163.qingyu.core.Course
import com.mutx163.qingyu.core.LocationKeyword
import com.mutx163.qingyu.core.LocationTimeGroup
import com.mutx163.qingyu.core.LocationTimeMatchLogic
import com.mutx163.qingyu.core.ScheduleDateRule
import com.mutx163.qingyu.core.SectionTime
import com.mutx163.qingyu.core.TimeScheme
import com.mutx163.qingyu.core.TimetableProfile
import com.mutx163.qingyu.core.TimetableSettings
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.ReportActionTrail
import com.mutx163.qingyu.infra.ReportCapture
import com.mutx163.qingyu.pages.diagnostics.GitHubIssueSubmitter
import com.mutx163.qingyu.pages.diagnostics.ProblemReportBundle
import com.mutx163.qingyu.pages.diagnostics.ReportRecording
import com.mutx163.qingyu.pages.diagnostics.ReportSceneWriter
import com.mutx163.qingyu.pages.diagnostics.ReportScenes
import com.mutx163.qingyu.pages.diagnostics.ReportTimetable
import com.mutx163.qingyu.pages.diagnostics.reportDisplaySettings
import com.mutx163.qingyu.pages.transfer.DataTransferApplyLogic
import com.mutx163.qingyu.pages.transfer.DataTransferImportLogic
import com.mutx163.qingyu.pages.transfer.TransferImportParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.util.zip.ZipInputStream

class ReportScenesL2Test {
    @get:Rule val temp = TemporaryFolder()
    private val now = LocalDateTime.of(2026, 9, 1, 0, 0)
    private val course = Course("secret-id", "secret-name", teacher = "secret-teacher", location = "secret-room",
        dayOfWeek = 2, startSection = 1, endSection = 2, startTime = "08:00", endTime = "09:40",
        isOddWeek = true, suspendedWeeks = listOf(3), note = "secret-note", shortName = "secret-short")
    private val settings = TimetableSettings(
        sections = listOf(SectionTime("08:00", "08:45"), SectionTime("08:55", "09:40")),
        activeTimeSchemeId = "secret-scheme", semesterStartDate = now,
        classReminders = listOf(ClassReminderEntry(course.id, "2026-09-01", 450)),
    )
    private val profile = TimetableProfile("secret-profile", "secret-title", listOf(course), settings = settings,
        currentWeek = 1, createdAt = now, lastUsedAt = now)
    private val snapshot = TimetableSnapshot(
        profiles = listOf(profile, profile.copy(id = "secret-other")), activeProfileId = profile.id,
        courses = profile.courses, settings = settings, currentWeek = 5,
        timeSchemes = listOf(TimeScheme("secret-scheme", "secret-name", settings.sections, now, now)),
        scheduleDateRules = listOf(ScheduleDateRule("secret-rule", "secret-title", "secret-scheme", "2026-09-01", "2026-09-10")),
        locationTimeGroups = listOf(LocationTimeGroup("secret-group", "secret-area", "secret-scheme",
            keywords = listOf(LocationKeyword("secret")), sourceSchoolId = "secret-school")),
    )

    @Test fun snapshotImportsAsIndependentTimetableWithConsistentReferences() {
        val display = reportDisplaySettings(TimetableSettingsModel(homePageWallpaperPath = "secret-path"))
        val profiles = ReportTimetable(now).packages(snapshot, display)
        assertEquals(2, profiles.size)
        assertFalse(profiles.toString().contains("secret"))
        val result = DataTransferImportLogic.parse(profiles.single { it.active }.json) as TransferImportParseResult.Valid
        assertFalse(result.info.isFullBackup)
        assertEquals(0, result.info.droppedTotal)
        val plan = result.plan
        assertNull(DataTransferApplyLogic.importAsNewRejectionCode(plan))
        val item = plan.courses.single()
        assertEquals(5, plan.currentWeek)
        assertEquals(settings.sections, plan.settings?.sections)
        assertEquals(now, plan.settings?.semesterStartDate)
        assertEquals(item.id, plan.settings?.classReminders?.single()?.courseId)
        assertEquals(course.activeWeeks, item.activeWeeks)
        assertEquals(course.endSection, item.endSection)
        val scheme = plan.timeSchemes.single().id
        assertEquals(scheme, plan.settings?.activeTimeSchemeId)
        assertEquals(scheme, plan.scheduleDateRules.single().timeSchemeId)
        assertEquals(scheme, LocationTimeMatchLogic.match(item.location, plan.locationTimeGroups)?.timeSchemeId)
    }

    @Test fun historyPreservesMarkerAndChangedProfilesAndRequiresOptInForBothChannels() {
        val file = temp.newFile()
        assertNull(ReportScenes.read(file))
        val writer = ReportSceneWriter(file, 1_800_000_000_000L)
        val calendar = HolidayData(2026, 1, listOf(HolidayEntry(now.plusDays(4), "secret-day", HolidayType.AdjustedWorkday)))
        fun capture(event: String, time: Long, data: TimetableSnapshot) {
            writer.capture(event, time, "c1.week", "device", mapOf("hideWeekends" to (time > 1)),
                mapOf("notifications" to false, "sdkInt" to "35", "version" to "3.2.0"), data, emptyMap(), 6, 2, calendar)
        }
        capture("start", 1, snapshot)
        capture("marker", 2, snapshot)
        val changed = snapshot.copy(courses = listOf(course.copy(dayOfWeek = 4)))
        capture("change", 3, changed)
        assertTrue(ReportScenes.read(file)!!.incomplete)
        capture("stop", 4, changed)
        val scenes = ReportScenes.read(file)!!
        assertFalse(scenes.incomplete)
        assertEquals(3, scenes.timetable.count { it.name.endsWith(".mikcb") })
        val recording = ReportRecording(1, 4, "manual", emptyList(), scenes = scenes)
        val bundle = ProblemReportBundle.fromRecording(recording, emptyList())
        assertEquals("device", bundle.environment.model)
        assertEquals(35, bundle.environment.sdk)
        assertEquals("3.2.0", bundle.environment.version)
        fun zip(report: ProblemReportBundle): Map<String, String> {
            val buffer = ByteArrayOutputStream()
            report.writeZip(buffer)
            return ZipInputStream(buffer.toByteArray().inputStream()).use { input ->
                generateSequence { input.nextEntry }.associate { it.name to input.readBytes().decodeToString() }
            }
        }
        val included = bundle.forExport(true)
        val files = zip(included)
        assertTrue(files.getValue("timetable.jsonl").contains("marker"))
        assertTrue(files.getValue("timetable.jsonl").contains("2026-09-05"))
        assertTrue(files.getValue("scene-summary.txt").contains("changed=[hideWeekends]"))
        assertTrue(files.getValue("settings.json").contains("hideWeekends"))
        val uploaded = GitHubIssueSubmitter.buildGistBody(included)
        assertTrue(uploaded.contains(".mikcb"))
        assertFalse(uploaded.contains("secret"))
        assertFalse(files.toString().contains("secret"))
        val excluded = bundle.forExport(false)
        for (text in listOf(zip(excluded).toString(), GitHubIssueSubmitter.buildGistBody(excluded))) {
            assertTrue(text.contains("environment.jsonl"))
            assertFalse(text.contains("timetable.jsonl"))
            assertFalse(text.contains(".mikcb"))
            assertFalse(text.contains("2026-09-01"))
            assertFalse(text.contains("2026-09-05"))
        }
    }

    @Test fun sensitivePageSkipsSnapshotsAndResumeKeepsOriginalRecording() {
        AppLogStore.initialize(temp.root)
        val events = mutableListOf<String>()
        val original = ReportCapture.onScene
        ReportCapture.onScene = { _, event -> events.add(event) }
        try {
            val file = AppLogStore.startReportRecording()!!
            ReportActionTrail.markProblem()
            ReportCapture.setSensitivePaused(true)
            ReportActionTrail.markProblem()
            ReportCapture.captureScene("change")
            ReportCapture.setSensitivePaused(false)
            ReportActionTrail.lifecycle("foreground")
            assertEquals(file, AppLogStore.stopReportRecording())
            assertEquals(listOf("start", "marker", "resume", "foreground", "stop"), events)
        } finally {
            ReportCapture.onScene = original
        }
    }
}
