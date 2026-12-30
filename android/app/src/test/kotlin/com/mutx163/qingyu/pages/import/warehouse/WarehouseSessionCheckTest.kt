package com.mutx163.qingyu.pages.import.warehouse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WarehouseSessionProbeTest {
    private val entry = "http://jw.cqcst.edu.cn/cqdxcskjxy_jsxsd/"
    private val json = """{"version":1,"probe_url":"/cqdxcskjxy_jsxsd/xskb/xskb_list.do"}"""
    private val config = requireNotNull(parseWarehouseSessionProbeConfig(json, entry))
    private val ready = WarehouseSessionProbe(loading = false, config = config)
    private val running = ready.startIfReady(entry, 0)
    private val id = requireNotNull(running.requestId)
    private val active = """{"type":"sessionProbe","requestId":"$id","loginForm":false,"timetable":true}"""
    private val form = WarehouseWebLoginSessionState(
        hasPasswordField = true,
        autofillHostAllowed = true,
        rememberedAccount = WarehouseRememberedLogin(password = "fixture"),
    )

    private fun promptState(probe: WarehouseSessionProbe) = form.withSessionProbe(probe, eligible = true)

    @Test
    fun schoolConfigUsesSinglePrimaryRequestAndRegisteredOrigin() {
        val requests = mutableListOf<String>()
        val service = WarehouseRepositoryService(object : WarehouseFetch {
            override fun get(url: String): WarehouseHttpResponse {
                requests.add(url)
                return WarehouseHttpResponse(200, json)
            }
        })
        val result = service.loadSessionProbeConfig(WarehouseSchoolEntry("CQCST", "CQCST"), entry)
        assertTrue(requests.single().endsWith("qingyu_only/CQCST/session_probe.json"))
        assertEquals("http://jw.cqcst.edu.cn:80/cqdxcskjxy_jsxsd/xskb/xskb_list.do", result?.url)
        assertEquals("GET", result?.method)
        assertTrue(result!!.headers.isEmpty())
    }

    @Test
    fun malformedOrForeignConfigDoesNotProbeOrDelayPrompt() {
        for (raw in listOf("{", "{}", json.replace("1", "2"), """{"version":1,"probe_url":3}""")) {
            assertNull(parseWarehouseSessionProbeConfig(raw, entry))
        }
        for (url in listOf("", "//other.edu/test", "javascript:1", "https://jw.cqcst.edu.cn/", "http://other.edu/")) {
            assertNull(parseWarehouseSessionProbeConfig("""{"version":1,"probe_url":"$url"}""", entry))
        }
        val missing = ready.copy(config = null).startIfReady(entry, 0)
        assertNull(missing.requestId)
        assertTrue(promptState(missing).shouldPromptAutofill)
    }

    @Test
    fun configAndPageMayArriveInEitherOrderWithoutPrematurePrompt() {
        val pageFirst = WarehouseSessionProbe(loading = true).startIfReady(entry, 0)
        assertNull(pageFirst.requestId)
        assertFalse(promptState(pageFirst).shouldPromptAutofill)
        assertTrue(form.withSessionProbe(pageFirst, eligible = false).shouldPromptAutofill)
        assertTrue(pageFirst.copy(loading = false, config = config).startIfReady(entry, 0).pending)
        val configFirst = ready.startIfReady(null, 0)
        assertNull(configFirst.requestId)
        assertTrue(configFirst.startIfReady(entry, 0).pending)
        assertFalse(promptState(running).shouldPromptAutofill)
        assertFalse(promptState(running).sessionActive)
        assertEquals(running, running.startIfReady(entry, 30_000))
    }

    @Test
    fun onlyConfirmedTimetableSuppressesPromptAndShowsBanner() {
        val confirmed = running.receive(active, entry)
        val state = promptState(confirmed)
        assertTrue(state.sessionActive)
        assertFalse(state.shouldPromptAutofill)
        assertFalse(state.sessionProbePending)
        assertNull(confirmed.navigating(entry).startIfReady(entry, 30_000).requestId)
        assertFalse(promptState(confirmed.invalidate()).sessionActive)
        assertFalse(promptState(confirmed.navigating("https://other.edu/")).sessionActive)
    }

    @Test
    fun loginFormOrUncertainResponseRestoresOriginalDecision() {
        val login = running.receive(active.replace("false", "true"), entry)
        assertEquals(WarehouseSessionProbeVerdict.INACTIVE, login.verdict)
        assertTrue(promptState(login).shouldPromptAutofill)
        for (raw in listOf(active.replace("true", "false"), """{"requestId":"$id"}""")) {
            val failed = running.receive(raw, entry)
            assertEquals(WarehouseSessionProbeVerdict.UNKNOWN, failed.verdict)
            assertFalse(failed.pending)
            assertTrue(promptState(failed).shouldPromptAutofill)
            assertFalse(promptState(failed).copy(autofillHostAllowed = false).shouldPromptAutofill)
        }
    }

    @Test
    fun crossOriginNavigationAndLoginDiscardLateReplies() {
        for (url in listOf("https://jw.cqcst.edu.cn/", "http://jw.cqcst.edu.cn:8080/", "http://other.edu/")) {
            assertNull(ready.startIfReady(url, 0).requestId)
            assertEquals(WarehouseSessionProbeVerdict.UNKNOWN, running.receive(active, url).verdict)
        }
        for (reset in listOf(running.navigating(entry), running.invalidate())) {
            assertEquals(reset, reset.receive(active, entry))
        }
    }

    @Test
    fun timeoutReleasesPromptAndOldReplyCannotCompleteRetry() {
        val expired = running.timeout(id)
        assertEquals(WarehouseSessionProbeVerdict.TIMEOUT, expired.verdict)
        assertEquals(expired, running.receive("""{"requestId":"$id","timedOut":true}""", entry))
        assertTrue(promptState(expired).shouldPromptAutofill)
        assertEquals(expired, expired.receive(active, entry))
        assertNull(expired.startIfReady(entry, 19_999).requestId)
        val retry = expired.startIfReady(entry, 20_000)
        assertNotNull(retry.requestId)
        assertEquals(retry, retry.receive(active, entry))
        assertEquals(retry, retry.timeout(id))
    }
}
