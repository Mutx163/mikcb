package com.mutx163.qingyu.pages.ai

import com.mutx163.qingyu.app.*
import com.mutx163.qingyu.core.MiniJson
import com.mutx163.qingyu.share.LanEditSession
import com.mutx163.qingyu.transfer.lan.LanEditHttpRequest
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class AiAgentControllerTest {
    private var now = 1000L
    private val repository = TimetableRepository(TimetableStore(InMemoryKeyValueStore())).apply {
        updateSettings(snapshot.settings.copy(semesterStartDate = LocalDate.now().atStartOfDay()))
    }
    private val session = LanEditSession.forTest("123456", "admin", now, now, clockMillis = { now })
    private val controller = AiAgentController(repository, session, AiChanges(repository, { it }, { it })) { now }
    private fun request(path: String, token: String, body: String = "{}", method: String = "POST") =
        LanEditHttpRequest(method, path, path, emptyMap(), mapOf("host" to "192.168.1.2:8080", "authorization" to "Bearer $token", "content-type" to "application/json"), body, "192.168.1.3")
    private fun create(mode: String): Pair<String, String> {
        val response = controller.route(request("/api/agent/v1/manage/connections", "admin", "{\"mode\":\"$mode\"}"))!!
        assertEquals(201, response.status)
        val data = MiniJson.parse(response.body.toString(Charsets.UTF_8)) as Map<*, *>
        return data["id"] as String to data["token"] as String
    }
    @Test fun readTokenCannotWriteOrUseLegacyApi() {
        val (_, token) = create("read")
        assertEquals(403, controller.route(request("/api/v1/courses", token))!!.status)
        assertEquals(403, controller.route(request("/api/agent/v1/proposals", token, "{\"changes\":[]}"))!!.status)
    }
    @Test fun directModeRequiresPhoneApprovalAndCanBeRevoked() {
        val (id, token) = create("direct")
        val path = "/api/agent/v1/capabilities"
        assertEquals(401, controller.route(request(path, token, method = "GET"))!!.status)
        controller.approve(id)
        assertEquals(200, controller.route(request(path, token, method = "GET"))!!.status)
        controller.revoke(id)
        assertEquals(401, controller.route(request(path, token, method = "GET"))!!.status)
    }
    @Test fun mcpInitializationAndToolListUseJsonRpcEnvelope() {
        val (_, token) = create("read")
        val response = controller.route(request("/mcp", token, """{"jsonrpc":"2.0","id":4,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}"""))!!
        val data = MiniJson.parse(response.body.toString(Charsets.UTF_8)) as Map<*, *>
        assertEquals(4L, data["id"])
        assertEquals("2025-06-18", (data["result"] as Map<*, *>)["protocolVersion"])
        assertEquals(202, controller.route(request("/mcp", token, """{"jsonrpc":"2.0","method":"notifications/initialized"}"""))!!.status)
    }
    @Test fun agentTokenCannotManageConnections() {
        val (_, token) = create("read")
        assertEquals(403, controller.route(request("/api/agent/v1/manage/connections", token))!!.status)
    }
    @Test fun grantExpiresWithoutAutomaticRenewal() {
        val (_, token) = create("read")
        now += 60 * 60 * 1000 + 1
        assertEquals(401, controller.route(request("/api/agent/v1/capabilities", token, method = "GET"))!!.status)
    }
}
