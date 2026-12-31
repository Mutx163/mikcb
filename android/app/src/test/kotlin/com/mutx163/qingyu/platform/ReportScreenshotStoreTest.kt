package com.mutx163.qingyu.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReportScreenshotStoreTest {
    @get:Rule val directory = TemporaryFolder()

    @Test
    fun consecutiveRecordingsOnlyIncludeTheirOwnScreenshots() {
        val from = 1_700_000_000_000L
        val to = from + 5_000
        val previous = directory.newFolder((from - 30_000).toString()).resolve("previous.jpg")
        previous.createNewFile()
        assertTrue(ReportScreenshotStore.listInWindow(directory.root, from, to).isEmpty())

        val first = directory.newFolder(from.toString()).resolve("first.jpg")
        val last = directory.newFolder(to.toString()).resolve("last.jpg")
        first.createNewFile()
        last.createNewFile()
        directory.newFolder((to + 1).toString()).resolve("next.jpg").createNewFile()
        val selected = ReportScreenshotStore.listInWindow(directory.root, from, to)
        assertEquals(listOf(first, last), selected.map { it.second })
    }
}
