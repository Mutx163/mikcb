package com.mutx163.qingyu.platform

import com.mutx163.qingyu.infra.APP_LOG_DIR_NAME
import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.ReportCapture
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReportScreenshotStoreTest {
    @get:Rule val directory = TemporaryFolder()

    @Test
    fun clockRollbackAndIdenticalStartTimesNeverMixScreenshots() {
        AppLogStore.initialize(directory.root)
        val start = 1_700_000_000_000L
        val first = record(start)
        val previous = screenshot(first, 1, start)
        val second = record(start - 60_000)
        assertTrue(ReportScreenshotStore.listForRecording(second).isEmpty())
        val one = screenshot(second, 1, start)
        val two = screenshot(second, 2, start)
        val third = record(start)
        assertTrue(ReportScreenshotStore.listForRecording(third).isEmpty())
        assertEquals(previous, ReportScreenshotStore.listForRecording(first).single().second)
        val selected = ReportScreenshotStore.listForRecording(second)
        assertEquals(listOf(one, two), selected.map { it.second })
        assertTrue(selected.first().first.startsWith("screenshots/01-page-"))
    }

    @Test
    fun keepsLegacyTextAndRemovesScreenshotsWithExpiredRecordings() {
        val legacy = directory.newFolder(APP_LOG_DIR_NAME).resolve("report-recording-100.log")
        legacy.writeText("recordingStartedAt=100\nrecordingStoppedAt=200\n")
        val oldShots = directory.newFolder("report_screenshots", "150")
        oldShots.resolve("old.jpg").createNewFile()
        AppLogStore.initialize(directory.root)
        assertEquals(legacy, AppLogStore.latestReportRecording())
        assertTrue(ReportScreenshotStore.listForRecording(legacy).isEmpty())
        val first = record(300)
        val attachment = screenshot(first, 1, 300)
        repeat(ReportCapture.MAX_RECORDINGS - 1) { record(400L + it) }
        assertFalse(legacy.exists())
        assertFalse(oldShots.exists())
        assertTrue(attachment.exists())
        record(500)
        assertFalse(attachment.exists())
    }

    @Test
    fun refusesTheTwentyFirstScreenshotWithoutReplacingEvidence() {
        AppLogStore.initialize(directory.root)
        val recording = record(100)
        val shots = (1..20).map { index ->
            ReportScreenshotStore.writeJpeg(recording, "page") { output ->
                output.write(index)
                true
            }!!
        }
        val extra = ReportScreenshotStore.writeJpeg(recording, "page") { throw AssertionError("unexpected encoding") }
        assertNull(extra)
        assertEquals(shots.toSet(), ReportScreenshotStore.listForRecording(recording).map { it.second }.toSet())
        assertEquals(20, ReportCapture.screenshotDirectory(recording).listFiles()!!.size)
    }

    @Test
    fun includesOnlyLastTwentyCompletedScreenshots() {
        AppLogStore.initialize(directory.root)
        val recording = record(100)
        val shots = (1..21).map { screenshot(recording, it, 1_700_000_000_000L + it * 1000) }
        ReportCapture.screenshotDirectory(recording).resolve("pending.tmp").createNewFile()
        assertEquals(shots.drop(1), ReportScreenshotStore.listForRecording(recording).map { it.second })
    }

    private fun record(start: Long): File {
        val file = AppLogStore.startReportRecording(start)!!
        val token = ReportCapture.screenshotToken()!!
        AppLogStore.stopReportRecording()
        assertEquals(file, token.recording)
        return file
    }

    private fun screenshot(recording: File, index: Int, time: Long): File {
        val folder = ReportCapture.screenshotDirectory(recording).apply { mkdirs() }
        return folder.resolve("screenshot-page-$index.jpg").apply {
            createNewFile()
            assertTrue(setLastModified(time))
        }
    }
}
