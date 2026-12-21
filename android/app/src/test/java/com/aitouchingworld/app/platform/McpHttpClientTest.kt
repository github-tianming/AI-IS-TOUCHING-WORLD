package com.aitouchingworld.app.platform

import com.aitouchingworld.app.core.AppJson
import com.aitouchingworld.app.data.McpServer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class McpHttpClientTest {

    private data class Seen(
        val method: String?,
        val id: String?,
        val sessionHeader: String?,
        val protocolHeader: String?,
        val authHeader: String?,
        val json: JsonObject
    )

    private lateinit var server: MockWebServer
    private lateinit var client: McpHttpClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = McpHttpClient(OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun serverModel() = McpServer(
        id = "srv1",
        name = "Mock MCP",
        url = server.url("/mcp").toString()
    )

    private fun tool(name: String, description: String = "desc"): JsonObject = buildJsonObject {
        put("name", name)
        put("description", description)
        put("inputSchema", buildJsonObject { put("type", "object") })
    }

    private fun rpcOk(
        id: String?,
        result: JsonObject,
        sessionId: String? = null,
        sse: Boolean = false,
        preamble: String = ""
    ): MockResponse {
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id ?: "0")
            put("result", result)
        }.toString()
        val response = MockResponse().setResponseCode(200)
        if (sse) {
            response.setHeader("Content-Type", "text/event-stream")
            response.setBody("$preamble" + "event: message\ndata: $body\n\n: keepalive\n\n")
        } else {
            response.setHeader("Content-Type", "application/json")
            response.setBody(body)
        }
        if (sessionId != null) response.setHeader("Mcp-Session-Id", sessionId)
        return response
    }

    private fun rpcError(id: String?, code: Int, message: String): MockResponse {
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id ?: "0")
            put("error", buildJsonObject {
                put("code", code)
                put("message", message)
            })
        }.toString()
        return MockResponse().setResponseCode(200)
            .setHeader("Content-Type", "application/json")
            .setBody(body)
    }

    private fun parseRequest(request: RecordedRequest): Seen {
        val raw = request.body.readUtf8()
        val json = AppJson.parseToJsonElement(raw).jsonObject
        return Seen(
            method = json["method"]?.jsonPrimitive?.contentOrNull,
            id = json["id"]?.jsonPrimitive?.contentOrNull,
            sessionHeader = request.getHeader("Mcp-Session-Id"),
            protocolHeader = request.getHeader("MCP-Protocol-Version"),
            authHeader = request.getHeader("Authorization"),
            json = json
        )
    }

    @Test
    fun jsonHandshakePaginatesAndDedupesTools() = runBlocking {
        val seen = CopyOnWriteArrayList<Seen>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val req = parseRequest(request)
                seen.add(req)
                return when (req.method) {
                    "initialize" -> rpcOk(
                        req.id,
                        buildJsonObject {
                            put("protocolVersion", "2025-03-26")
                            put("capabilities", buildJsonObject { })
                            put("serverInfo", buildJsonObject { put("name", "mock") })
                        },
                        sessionId = "s1"
                    )
                    "notifications/initialized" -> MockResponse().setResponseCode(202)
                    "tools/list" -> {
                        val cursor = req.json["params"]?.jsonObject?.get("cursor")?.jsonPrimitive?.contentOrNull
                        if (cursor == null) {
                            rpcOk(
                                req.id,
                                buildJsonObject {
                                    put("tools", JsonArray(listOf(tool("alpha"), tool("beta"))))
                                    put("nextCursor", "p2")
                                }
                            )
                        } else {
                            rpcOk(
                                req.id,
                                buildJsonObject {
                                    put("tools", JsonArray(listOf(tool("gamma"), tool("alpha", "duplicate"))))
                                }
                            )
                        }
                    }
                    else -> MockResponse().setResponseCode(400)
                }
            }
        }

        val session = client.connect(serverModel(), "tok-123")
        assertEquals("s1", session.sessionId)
        assertEquals("2025-03-26", session.protocolVersion)
        assertEquals(listOf("alpha", "beta", "gamma"), session.tools.map { it.name })
        assertEquals("desc", session.tools[0].description)
        assertEquals(4, seen.size)

        val init = seen[0]
        assertEquals("initialize", init.method)
        assertEquals("Bearer tok-123", init.authHeader)
        assertNull(init.sessionHeader)
        val params = init.json["params"]!!.jsonObject
        assertEquals("2025-03-26", params["protocolVersion"]?.jsonPrimitive?.contentOrNull)
        val clientInfo = params["clientInfo"]!!.jsonObject
        assertEquals("ai-is-touching-world", clientInfo["name"]?.jsonPrimitive?.contentOrNull)
        assertEquals("1.0.0", clientInfo["version"]?.jsonPrimitive?.contentOrNull)

        val notification = seen[1]
        assertEquals("notifications/initialized", notification.method)
        assertNull(notification.json["id"])
        assertEquals("Bearer tok-123", notification.authHeader)

        val list1 = seen[2]
        assertEquals("tools/list", list1.method)
        assertEquals("s1", list1.sessionHeader)
        assertEquals("2025-03-26", list1.protocolHeader)
        assertEquals("Bearer tok-123", list1.authHeader)
        assertNull(list1.json["params"]?.jsonObject?.get("cursor"))

        val list2 = seen[3]
        assertEquals("tools/list", list2.method)
        assertEquals("p2", list2.json["params"]?.jsonObject?.get("cursor")?.jsonPrimitive?.contentOrNull)
        assertEquals("s1", list2.sessionHeader)
    }

    @Test
    fun sseResponsesAreParsedAndMatchedById() = runBlocking {
        val seen = CopyOnWriteArrayList<Seen>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val req = parseRequest(request)
                seen.add(req)
                return when (req.method) {
                    "initialize" -> rpcOk(
                        req.id,
                        buildJsonObject { put("protocolVersion", "2025-03-26") },
                        sessionId = "sse-session",
                        sse = true,
                        preamble = "event: message\ndata: {\"jsonrpc\":\"2.0\",\"method\":\"notifications/progress\",\"params\":{}}\n\n"
                    )
                    "notifications/initialized" -> MockResponse().setResponseCode(202)
                    "tools/list" -> rpcOk(
                        req.id,
                        buildJsonObject { put("tools", JsonArray(listOf(tool("metro_gate")))) },
                        sse = true
                    )
                    else -> MockResponse().setResponseCode(400)
                }
            }
        }
        val session = client.connect(serverModel(), null)
        assertEquals("sse-session", session.sessionId)
        assertEquals(listOf("metro_gate"), session.tools.map { it.name })
        assertNull(seen[0].authHeader)
        assertEquals(3, seen.size)
    }

    @Test
    fun parseSseMessagesHandlesCommentsDoneAndArrays() {
        val body = ": keepalive\n\n" +
            "event: message\ndata: {\"a\":1}\n\n" +
            "data: {\"b\":2}\n" +
            "data: [DONE]\n\n" +
            "data: [{\"c\":3},{\"d\":4}]\n\n"
        val messages = client.parseSseMessages(body)
        assertEquals(4, messages.size)
        assertEquals("1", messages[0].jsonObject["a"]?.jsonPrimitive?.contentOrNull)
        assertEquals("2", messages[1].jsonObject["b"]?.jsonPrimitive?.contentOrNull)
        assertEquals("3", messages[2].jsonObject["c"]?.jsonPrimitive?.contentOrNull)
        assertEquals("4", messages[3].jsonObject["d"]?.jsonPrimitive?.contentOrNull)
    }

    @Test
    fun parseSseMessagesJoinsMultilineData() {
        val body = "data: {\"k\":\ndata: \"v\"}\n\n"
        val messages = client.parseSseMessages(body)
        assertEquals(1, messages.size)
        assertEquals("v", messages[0].jsonObject["k"]?.jsonPrimitive?.contentOrNull)
    }

    @Test
    fun callToolSendsArgumentsAndReadsTextAndIsError() = runBlocking {
        val seen = CopyOnWriteArrayList<Seen>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val req = parseRequest(request)
                seen.add(req)
                return when (req.method) {
                    "initialize" -> rpcOk(
                        req.id,
                        buildJsonObject { put("protocolVersion", "2025-03-26") },
                        sessionId = "s1"
                    )
                    "notifications/initialized" -> MockResponse().setResponseCode(202)
                    "tools/list" -> rpcOk(req.id, buildJsonObject { put("tools", JsonArray(listOf(tool("open_gate")))) })
                    "tools/call" -> {
                        val args = req.json["params"]?.jsonObject?.get("arguments")?.jsonObject
                        val fail = args?.get("fail")?.jsonPrimitive?.contentOrNull == "true"
                        if (fail) {
                            rpcOk(
                                req.id,
                                buildJsonObject {
                                    put("content", JsonArray(listOf(buildJsonObject {
                                        put("type", "text")
                                        put("text", "闸机拒绝通行")
                                    })))
                                    put("isError", true)
                                }
                            )
                        } else {
                            rpcOk(
                                req.id,
                                buildJsonObject {
                                    put("content", JsonArray(listOf(
                                        buildJsonObject { put("type", "text"); put("text", "闸机已打开") },
                                        buildJsonObject { put("type", "image"); put("data", "ignored") }
                                    )))
                                    put("isError", false)
                                }
                            )
                        }
                    }
                    else -> MockResponse().setResponseCode(400)
                }
            }
        }

        val session = client.connect(serverModel(), "tok")
        val ok = client.callTool(
            server = serverModel(),
            token = "tok",
            session = session,
            toolName = "open_gate",
            arguments = buildJsonObject {
                put("gate", "entry")
                put("fail", "false")
            }
        )
        assertFalse(ok.result.isError)
        assertEquals("闸机已打开", ok.result.text)
        assertEquals("s1", ok.session.sessionId)

        val call = seen.last()
        assertEquals("tools/call", call.method)
        assertEquals("s1", call.sessionHeader)
        val params = call.json["params"]!!.jsonObject
        assertEquals("open_gate", params["name"]?.jsonPrimitive?.contentOrNull)
        assertEquals("entry", params["arguments"]?.jsonObject?.get("gate")?.jsonPrimitive?.contentOrNull)

        val failed = client.callTool(
            server = serverModel(),
            token = "tok",
            session = session,
            toolName = "open_gate",
            arguments = buildJsonObject { put("fail", "true") }
        )
        assertTrue(failed.result.isError)
        assertEquals("闸机拒绝通行", failed.result.text)
    }

    @Test
    fun expiredSession404ReconnectsOnceAndRetries() = runBlocking {
        val initCount = AtomicInteger(0)
        val callCount = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val req = parseRequest(request)
                return when (req.method) {
                    "initialize" -> {
                        val n = initCount.incrementAndGet()
                        rpcOk(
                            req.id,
                            buildJsonObject { put("protocolVersion", "2025-03-26") },
                            sessionId = "s$n"
                        )
                    }
                    "notifications/initialized" -> MockResponse().setResponseCode(202)
                    "tools/list" -> rpcOk(
                        req.id,
                        buildJsonObject { put("tools", JsonArray(listOf(tool("open_gate")))) }
                    )
                    "tools/call" -> {
                        val n = callCount.incrementAndGet()
                        if (n == 1) {
                            MockResponse().setResponseCode(404)
                                .setHeader("Content-Type", "application/json")
                                .setBody("""{"jsonrpc":"2.0","error":{"code":-32000,"message":"session not found"}}""")
                        } else {
                            rpcOk(
                                req.id,
                                buildJsonObject {
                                    put("content", JsonArray(listOf(buildJsonObject {
                                        put("type", "text")
                                        put("text", "闸机已打开")
                                    })))
                                    put("isError", false)
                                }
                            )
                        }
                    }
                    else -> MockResponse().setResponseCode(400)
                }
            }
        }

        val first = client.connect(serverModel(), null)
        assertEquals("s1", first.sessionId)
        val outcome = client.callTool(
            server = serverModel(),
            token = null,
            session = first,
            toolName = "open_gate",
            arguments = buildJsonObject { }
        )
        assertEquals("闸机已打开", outcome.result.text)
        assertEquals("s2", outcome.session.sessionId)
        assertEquals(2, initCount.get())
        assertEquals(2, callCount.get())
    }

    @Test
    fun repeated404AfterReconnectIsReportedWithoutInfiniteRetry() = runBlocking {
        val initCount = AtomicInteger(0)
        val callCount = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val req = parseRequest(request)
                return when (req.method) {
                    "initialize" -> {
                        initCount.incrementAndGet()
                        rpcOk(
                            req.id,
                            buildJsonObject { put("protocolVersion", "2025-03-26") },
                            sessionId = "s${initCount.get()}"
                        )
                    }
                    "notifications/initialized" -> MockResponse().setResponseCode(202)
                    "tools/list" -> rpcOk(req.id, buildJsonObject { put("tools", JsonArray(emptyList())) })
                    "tools/call" -> {
                        callCount.incrementAndGet()
                        MockResponse().setResponseCode(404).setBody("""{"error":{"message":"session not found"}}""")
                    }
                    else -> MockResponse().setResponseCode(400)
                }
            }
        }
        val first = client.connect(serverModel(), null)
        val error = runCatching {
            client.callTool(serverModel(), null, first, "open_gate", buildJsonObject { })
        }.exceptionOrNull()
        assertTrue(error is McpSessionExpiredException)
        assertEquals(2, initCount.get())
        assertEquals(2, callCount.get())
    }

    @Test
    fun unauthorizedServerReportsAuthFailure() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(401)
                    .setBody("""{"error":{"message":"invalid token"}}""")
        }
        val error = runCatching { client.connect(serverModel(), "bad-token") }.exceptionOrNull()
        assertTrue(error is McpAuthException)
        assertTrue(error!!.message!!.contains("鉴权失败"))
    }

    @Test
    fun jsonRpcErrorBecomesRpcException() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val req = parseRequest(request)
                return when (req.method) {
                    "initialize" -> rpcOk(
                        req.id,
                        buildJsonObject { put("protocolVersion", "2025-03-26") },
                        sessionId = "s1"
                    )
                    "notifications/initialized" -> MockResponse().setResponseCode(202)
                    "tools/list" -> rpcError(req.id, -32601, "Method not found")
                    else -> MockResponse().setResponseCode(400)
                }
            }
        }
        val error = runCatching { client.connect(serverModel(), null) }.exceptionOrNull()
        assertTrue(error is McpRpcException)
        assertEquals(-32601, (error as McpRpcException).rpcCode)
        assertTrue(error.message!!.contains("Method not found"))
    }

    @Test
    fun callToolWithoutSessionConnectsFirst() = runBlocking {
        val methods = CopyOnWriteArrayList<String?>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val req = parseRequest(request)
                methods.add(req.method)
                return when (req.method) {
                    "initialize" -> rpcOk(
                        req.id,
                        buildJsonObject { put("protocolVersion", "2025-03-26") },
                        sessionId = "fresh"
                    )
                    "notifications/initialized" -> MockResponse().setResponseCode(202)
                    "tools/list" -> rpcOk(req.id, buildJsonObject { put("tools", JsonArray(listOf(tool("show_groupbuy")))) })
                    "tools/call" -> rpcOk(
                        req.id,
                        buildJsonObject {
                            put("content", JsonArray(listOf(buildJsonObject {
                                put("type", "text")
                                put("text", "附近商场团购：双人套餐 8 折")
                            })))
                            put("isError", false)
                        }
                    )
                    else -> MockResponse().setResponseCode(400)
                }
            }
        }
        val outcome = client.callTool(
            server = serverModel(),
            token = "tok",
            session = null,
            toolName = "show_groupbuy",
            arguments = buildJsonObject { }
        )
        assertEquals("附近商场团购：双人套餐 8 折", outcome.result.text)
        assertEquals(listOf("initialize", "notifications/initialized", "tools/list", "tools/call"), methods.toList())
    }

    @Test
    fun structuredContentIsUsedWhenNoTextParts() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val req = parseRequest(request)
                return when (req.method) {
                    "initialize" -> rpcOk(
                        req.id,
                        buildJsonObject { put("protocolVersion", "2025-03-26") },
                        sessionId = "s1"
                    )
                    "notifications/initialized" -> MockResponse().setResponseCode(202)
                    "tools/list" -> rpcOk(req.id, buildJsonObject { put("tools", JsonArray(listOf(tool("t")))) })
                    "tools/call" -> rpcOk(
                        req.id,
                        buildJsonObject {
                            put("structuredContent", buildJsonObject { put("status", "ordered") })
                        }
                    )
                    else -> MockResponse().setResponseCode(400)
                }
            }
        }
        val session = client.connect(serverModel(), null)
        val outcome = client.callTool(serverModel(), null, session, "t", buildJsonObject { })
        assertFalse(outcome.result.isError)
        assertTrue(outcome.result.text.contains("ordered"))
    }
}
