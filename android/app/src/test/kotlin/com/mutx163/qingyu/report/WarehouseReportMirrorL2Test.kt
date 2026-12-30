package com.mutx163.qingyu.report

import com.mutx163.qingyu.pages.import.warehouse.WarehouseImportLog
import com.mutx163.qingyu.pages.import.warehouse.WarehouseLogCategory

import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.pages.diagnostics.ReportRecording
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WarehouseReportMirrorL2Test {
    @get:Rule val temp = TemporaryFolder()

    @After fun cleanUp() {
        AppLogStore.setReportSensitivePaused(false)
        AppLogStore.stopReportRecording()
        AppLogStore.resetGates()
    }

    @Test fun globalBufferMirrorsRedactedEntriesIntoRecordingEvenDuringSensitivePause() {
        AppLogStore.initialize(temp.root, "1.0")
        AppLogStore.configureGates(privacyAccepted = { true }, loggingEnabled = { false })
        val file = AppLogStore.startReportRecording()
        assertNotNull(file)
        AppLogStore.setReportSensitivePaused(true)
        WarehouseImportLog.buffer.beginRun("run 1", "某学校", "adapter_x")
        WarehouseImportLog.buffer.record(
            WarehouseLogCategory.GATE,
            linkedMapOf("step" to "open_login", "password" to "top-secret-pw", "url" to "https://jw.school.edu/login?token=abc12345"),
        )
        AppLogStore.setReportSensitivePaused(false)
        AppLogStore.stopReportRecording()
        val rec = ReportRecording.completed(file!!.readText())!!
        val lines = rec.entries.filter { it.category == "warehouse_import" }.map { it.rawBlock }
        assertTrue("mirrored lines=$lines", lines.isNotEmpty())
        val joined = lines.joinToString("\n")
        assertTrue("joined=" + joined, joined.contains("kind=GATE"))
        assertTrue("no-step joined=$joined", joined.contains("warehouse_step=open_login"))
        assertTrue("no-host joined=$joined", joined.contains("warehouse_url=host:jw.school.edu"))
        assertFalse("pw-leak joined=$joined", joined.contains("top-secret-pw"))
        assertFalse("tok-leak joined=$joined", joined.contains("abc12345"))
        assertFalse("path-leak joined=$joined", joined.contains("login?"))
    }
}
