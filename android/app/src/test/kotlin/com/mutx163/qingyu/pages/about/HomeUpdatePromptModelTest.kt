package com.mutx163.qingyu.pages.about

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeUpdatePromptModelTest {

    private fun show(
        enabled: Boolean = true,
        homeActive: Boolean = true,
        promptEnabled: Boolean = true,
        hasUpdate: Boolean = true,
        releaseVersion: String? = "3.1",
        dismissedVersion: String? = null,
    ): Boolean = shouldShowHomeUpdatePrompt(
        enabled = enabled,
        homeActive = homeActive,
        promptEnabled = promptEnabled,
        hasUpdate = hasUpdate,
        releaseVersion = releaseVersion,
        dismissedVersion = dismissedVersion,
    )

    @Test
    fun `shows only when every precondition holds`() {
        assertTrue(show())
        assertFalse(show(enabled = false))
        assertFalse(show(homeActive = false))
        assertFalse(show(promptEnabled = false))
        assertFalse(show(hasUpdate = false))
        assertFalse(show(releaseVersion = null))
        assertFalse(show(releaseVersion = "  "))
    }

    @Test
    fun `dismissed version stays quiet until the release changes`() {
        assertFalse(show(dismissedVersion = "3.1"))
        assertTrue(show(releaseVersion = "3.2", dismissedVersion = "3.1"))
    }

    @Test
    fun `release title that only repeats the version is hidden`() {
        assertTrue(releaseTitleRepeatsVersion("v3.1", "3.1"))
        assertTrue(releaseTitleRepeatsVersion("V3.1", "3.1"))
        assertTrue(releaseTitleRepeatsVersion("", "3.1"))
        assertFalse(releaseTitleRepeatsVersion("周视图支持调课", "3.1"))
    }

    @Test
    fun `download size summary pairs downloaded and total bytes or falls back`() {
        assertEquals("12.4 MB / 32.0 MB", formatDownloadSizeSummary(12L * 1024 * 1024 + 420 * 1024, 32L * 1024 * 1024))
        assertEquals("512.0 KB", formatDownloadSizeSummary(512 * 1024L, null))
        assertEquals("512.0 KB", formatDownloadSizeSummary(512 * 1024L, 0L))
    }
}
