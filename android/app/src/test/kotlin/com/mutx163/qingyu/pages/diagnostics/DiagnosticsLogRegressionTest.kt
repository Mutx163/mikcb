package com.mutx163.qingyu.pages.diagnostics

import com.mutx163.qingyu.infra.AppLogStore
import com.mutx163.qingyu.infra.parseDiagnosticsLog
import com.mutx163.qingyu.infra.trimAppLogIfNeeded
import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class DiagnosticsLogRegressionTest {
    private val header = "log_export_title\nplatform=android\nversion=1\n----"
    private val block = "time=1700000000000\nlevel=info\nsource=app\ncategory=network\nmessage=hello"

    @Test fun emptyMergedLogHasNoPhantomEntry() {
        val root = Files.createTempDirectory("empty-log-regression").toFile()
        try {
            AppLogStore.initialize(root)
            assertTrue(parseDiagnosticsLog(AppLogStore.readMergedText()).entries.isEmpty())
        } finally { root.deleteRecursively() }
    }

    @Test fun partialEntryIsCompletedInsteadOfDuplicated() {
        val first = DiagnosticsLogFeedLogic.onLoaded(DiagnosticsLogFeedState.INITIAL, header + "\n" + block.dropLast(3), "logs")
        val completed = DiagnosticsLogFeedLogic.onLoaded(first, header + "\n" + block, "logs")
        assertEquals(listOf("hello"), completed.parsed.entries.map { it.message })
    }

    @Test fun partialDetailIsReplacedAndEarlierEntriesAreReused() {
        val firstText = header + "\n" + block + "\n\n" + block.replace("hello", "second") + "\nextras=\n  count=2"
        val first = DiagnosticsLogFeedLogic.onLoaded(DiagnosticsLogFeedState.INITIAL, firstText, "logs")
        val next = DiagnosticsLogFeedLogic.onLoaded(first, firstText + "00\n\n" + block.replace("hello", "third"), "logs")
        assertEquals(3, next.parsed.entries.size)
        assertSame(first.parsed.entries.first(), next.parsed.entries.first())
        assertEquals("count=200", next.parsed.entries[1].fields["extras"])
    }

    @Test fun listKeysDistinguishSourceLevelDetailsAndIdenticalOccurrences() {
        val parsed = parseDiagnosticsLog(header + "\n" + listOf(
            block, block, block.replace("level=info", "level=error"),
            block.replace("source=app", "source=native"), block + "\nextras=200",
        ).joinToString("\n\n"))
        assertEquals(5, parsed.entries.map { it.stableId }.distinct().size)
        val first = DiagnosticsLogFeedLogic.onLoaded(DiagnosticsLogFeedState.INITIAL, header + "\n" + block, "logs")
        val next = DiagnosticsLogFeedLogic.onLoaded(first, header + "\n" + block + "\n\n" + block, "logs")
        assertEquals(parsed.entries.take(2).map { it.stableId }, next.parsed.entries.map { it.stableId })
    }

    @Test fun numericDetailsAndVersionAreNotDates() {
        assertEquals("200", inlineDiagnosticsValue("200"))
        val parsed = parseDiagnosticsLog(header + "\n" + block + "\nstatusCode=200\nbytes=4096")
        val state = buildDiagnosticsLogViewState("logs", parsed, DiagnosticsLogViewport())
        assertEquals("1", state.headerRows.first { it.label == "version" }.value)
        assertEquals(listOf("200", "4096"), state.entries.single().detailRows.map { it.value })
    }

    @Test fun successfulUnchangedReadClearsError() {
        val loaded = header + "\n" + block
        val first = DiagnosticsLogFeedLogic.onLoaded(DiagnosticsLogFeedState.INITIAL, loaded, "logs")
        val recovered = DiagnosticsLogFeedLogic.onLoaded(DiagnosticsLogFeedLogic.onLoadError(first, "read failure"), loaded, "logs")
        assertNull(recovered.loadError)
        assertSame(first.parsed.entries, recovered.parsed.entries)
    }

    @Test fun headerOnlyChangeRefreshesMetadataAndExport() {
        val first = DiagnosticsLogFeedLogic.onLoaded(DiagnosticsLogFeedState.INITIAL, header + "\n" + block, "logs")
        val nextText = header.replace("version=1", "version=2") + "\n" + block
        val updated = DiagnosticsLogFeedLogic.onLoaded(first, nextText, "logs")
        assertEquals("2", updated.parsed.headerEntries["version"])
        assertEquals(nextText, updated.parsed.fullText)
        assertSame(first.parsed.entries, updated.parsed.entries)
    }

    @Test fun trimRetainsWholeUtf8RecordsWithinBudget() {
        val root = Files.createTempDirectory("trim-log-regression").toFile()
        try {
            val file = File(root, "cn.log")
            val records = (1..12).map { "time=$it\nmessage=" + "中😀".repeat(12) + "\n\n" }
            file.writeText(records.joinToString(""))
            assertTrue(trimAppLogIfNeeded(file, maxBytes = 600))
            assertTrue(file.length() <= 600)
            assertTrue(file.readText().startsWith("time="))
            assertFalse(file.readText().contains('\uFFFD'))
            assertEquals(records.last().trim(), parseDiagnosticsLog(file.readText()).entries.last().rawBlock)
        } finally { root.deleteRecursively() }
    }

    @Test fun viewerReadFailureIsVisibleAndCanRecoverWithoutNewLog() {
        val root = Files.createTempDirectory("read-log-regression").toFile()
        try {
            AppLogStore.initialize(root)
            val file = AppLogStore.appLogFile()!!
            assertTrue(file.mkdir())
            assertTrue(runCatching { AppLogStore.readViewerSnapshot() }.exceptionOrNull() is java.io.IOException)
            assertTrue(file.delete())
            file.writeText(block)
            val snapshot = AppLogStore.readViewerSnapshot()
            assertEquals("hello", parseDiagnosticsLog(snapshot.appText).entries.single().message)
            assertEquals("", snapshot.nativeText)
        } finally { root.deleteRecursively() }
    }

    @Test fun independentFeedsKeepNativeEntriesWhenAppAppends() {
        val app = DiagnosticsLogFeedLogic.onLoaded(DiagnosticsLogFeedState.INITIAL, header + "\n" + block, "logs", "app")
        val native = DiagnosticsLogFeedLogic.onLoaded(DiagnosticsLogFeedState.INITIAL, block, "logs", "native")
        val nextApp = DiagnosticsLogFeedLogic.onLoaded(app, header + "\n" + block + "\n\n" + block, "logs", "app")
        val merged = DiagnosticsLogFeedLogic.merge(nextApp, native)
        assertEquals(3, merged.parsed.entries.size)
        assertEquals(3, merged.parsed.entries.map { it.stableId }.distinct().size)
        assertSame(app.parsed.entries.first(), merged.parsed.entries.first())
        assertSame(native.parsed.entries.first(), merged.parsed.entries.last())
    }

    @Test fun latestEntryChangesWhenFullWindowKeepsSameSize() {
        val text = header + "\n" + (1..201).joinToString("\n\n") {
            block.replace("1700000000000", (1700000000000L + it).toString())
        }
        val first = parseDiagnosticsLog(text)
        val next = parseDiagnosticsLog(text + "\n\n" + block.replace("1700000000000", "1700000000202"))
        for (sort in DiagnosticsLogTimeSort.entries) {
            for (mode in DiagnosticsLogViewMode.entries) {
                val before = buildDiagnosticsLogViewState("logs", first, DiagnosticsLogViewport(), timeSort = sort, viewMode = mode)
                val after = buildDiagnosticsLogViewState("logs", next, DiagnosticsLogViewport(), timeSort = sort, viewMode = mode)
                assertEquals(200, before.entries.size)
                assertEquals(200, after.entries.size)
                assertNotEquals(before.latestEntryId, after.latestEntryId)
                for (entry in after.entries) {
                    val index = diagnosticsItemIndexOfEntry(after, entry.id)!!
                    assertEquals(entry.id, diagnosticsEntryIdAtItemIndex(after, index))
                }
            }
        }
    }

    @Test fun expansionAndDeviceToggleReusePreparedContent() {
        val parsed = parseDiagnosticsLog(header + "\n" + block)
        val content = buildDiagnosticsLogContent(parsed)
        val state = buildDiagnosticsLogViewState(
            "logs", parsed, DiagnosticsLogViewport(),
            content = content, isDeviceInfoExpanded = true,
            expandedEntryIds = setOf(parsed.entries.single().stableId),
        )
        assertTrue(state.entries.single().isExpanded)
        assertSame(content.headerRows, state.headerRows)
        assertSame(content.entries.single().detailRows, state.entries.single().detailRows)
    }

    @Test fun crlfHeaderAtEndIsEmptyAndAppendRefreshesHeader() {
        val crlfHeader = header.replace("\n", "\r\n")
        val empty = DiagnosticsLogFeedLogic.onLoaded(DiagnosticsLogFeedState.INITIAL, crlfHeader, "logs")
        assertTrue(empty.body.isEmpty())
        assertTrue(empty.parsed.entries.isEmpty())
        val first = DiagnosticsLogFeedLogic.onLoaded(empty, crlfHeader + "\r\n" + block, "logs")
        val next = DiagnosticsLogFeedLogic.onLoaded(
            first, crlfHeader.replace("version=1", "version=2") + "\r\n" + block + "\r\n\r\n" + block,
            "logs",
        )
        assertEquals("2", next.parsed.headerEntries["version"])
        assertEquals(2, next.parsed.entries.size)
        assertEquals(2, next.parsed.entries.map { it.stableId }.distinct().size)
        assertSame(first.parsed.entries.first(), next.parsed.entries.first())
    }
}
