package com.aitouchingworld.app.platform

import com.aitouchingworld.app.core.AppJson
import com.aitouchingworld.app.data.McpServer
import com.aitouchingworld.app.data.McpTool
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class McpSession(
    val serverUrl: String,
    val protocolVersion: String,
    val sessionId: String?,
    val tools: List<McpTool> = emptyList()
)

data class McpToolResult(
    val text: String,
    val isError: Boolean
)

data class McpCallOutcome(
    val result: McpToolResult,
    val session: McpSession
)

open class McpException(message: String, val httpCode: Int? = null) : Exception(message)

class McpAuthException(message: String) : McpException(message, 401)

class McpSessionExpiredException(message: String) : McpException(message, 404)

class McpRpcException(val rpcCode: Int, message: String) : McpException("MCP 错误 $rpcCode：$message")

class McpHttpClient(
    private val client: OkHttpClient = defaultClient()
) {
    private val nextId = AtomicLong(1)

    private data class HttpResult(
        val code: Int,
        val body: String,
        val contentType: String?,
        val headers: Headers
    )

    private data class RpcEnvelope(
        val result: JsonObject,
        val sessionId: String?
    )

    suspend fun connect(server: McpServer, token: String?): McpSession {
        val requestedVersion = "2025-03-26"
        val initId = nextId.getAndIncrement()
        val initPayload = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", initId)
            put("method", "initialize")
            put(
                "params",
                buildJsonObject {
                    put("protocolVersion", requestedVersion)
                    put("capabilities", buildJsonObject { })
                    put(
                        "clientInfo",
                        buildJsonObject {
                            put("name", "ai-is-touching-world")
                            put("version", "1.0.0")
                        }
                    )
                }
            )
        }.toString()
        val init = post(
            url = server.url,
            token = token,
            sessionId = null,
            protocolVersion = null,
            body = initPayload,
            expectedId = initId,
            isInitialize = true,
            isNotification = false
        )
        val negotiated = (init.result["protocolVersion"] as? JsonPrimitive)?.contentOrNull
            ?.takeIf { it.isNotBlank() } ?: requestedVersion
        val session = McpSession(
            serverUrl = server.url,
            protocolVersion = negotiated,
            sessionId = init.sessionId
        )

        val initializedNotification = buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", "notifications/initialized")
        }.toString()
        post(
            url = server.url,
            token = token,
            sessionId = session.sessionId,
            protocolVersion = session.protocolVersion,
            body = initializedNotification,
            expectedId = null,
            isInitialize = false,
            isNotification = true
        )

        val tools = mutableListOf<McpTool>()
        val seenCursors = mutableSetOf<String>()
        var cursor: String? = null
        while (true) {
            val params = buildJsonObject {
                if (cursor != null) put("cursor", cursor)
            }
            val result = rpc(session, token, "tools/list", params)
            val toolsArray = result["tools"] as? JsonArray
            toolsArray?.forEach { element -> parseTool(element)?.let { tools.add(it) } }
            val next = (result["nextCursor"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            if (next == null || !seenCursors.add(next)) break
            cursor = next
        }
        val deduped = LinkedHashMap<String, McpTool>()
        for (tool in tools) deduped.putIfAbsent(tool.name, tool)
        return session.copy(tools = deduped.values.take(100))
    }

    /**
     * Calls a tool. If the server reports an expired session (HTTP 404), the client re-initializes
     * once and retries the call once, returning the refreshed [McpSession] in the outcome.
     */
    suspend fun callTool(
        server: McpServer,
        token: String?,
        session: McpSession?,
        toolName: String,
        arguments: JsonObject
    ): McpCallOutcome {
        val active = session ?: connect(server, token)
        return try {
            val result = rpc(
                active,
                token,
                "tools/call",
                buildJsonObject {
                    put("name", toolName)
                    put("arguments", arguments)
                }
            )
            McpCallOutcome(parseToolResult(result), active)
        } catch (e: McpSessionExpiredException) {
            val fresh = connect(server, token)
            val result = rpc(
                fresh,
                token,
                "tools/call",
                buildJsonObject {
                    put("name", toolName)
                    put("arguments", arguments)
                }
            )
            McpCallOutcome(parseToolResult(result), fresh)
        }
    }

    private suspend fun rpc(
        session: McpSession,
        token: String?,
        method: String,
        params: JsonObject
    ): JsonObject {
        val id = nextId.getAndIncrement()
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            put("params", params)
        }.toString()
        val envelope = post(
            url = session.serverUrl,
            token = token,
            sessionId = session.sessionId,
            protocolVersion = session.protocolVersion,
            body = body,
            expectedId = id,
            isInitialize = false,
            isNotification = false
        )
        return envelope.result
    }

    private suspend fun post(
        url: String,
        token: String?,
        sessionId: String?,
        protocolVersion: String?,
        body: String,
        expectedId: Long?,
        isInitialize: Boolean,
        isNotification: Boolean
    ): RpcEnvelope {
        val builder = try {
            Request.Builder()
                .url(url)
                .header("Accept", "application/json, text/event-stream")
                .header("Content-Type", "application/json")
                .post(body.toRequestBody(JSON_MEDIA))
        } catch (e: IllegalArgumentException) {
            throw McpException("MCP 服务器 URL 格式不正确")
        }
        if (!token.isNullOrBlank()) builder.header("Authorization", "Bearer $token")
        if (!isInitialize && !sessionId.isNullOrBlank()) builder.header("Mcp-Session-Id", sessionId)
        if (!isInitialize && !protocolVersion.isNullOrBlank()) builder.header("MCP-Protocol-Version", protocolVersion)

        val response = execute(builder.build())
        if (response.code in 200..299) {
            if (isNotification || response.body.isBlank() || response.code == 202 || response.code == 204) {
                return RpcEnvelope(buildJsonObject { }, response.headers["Mcp-Session-Id"])
            }
            val result = parseRpcResult(response, expectedId)
            return RpcEnvelope(result, response.headers["Mcp-Session-Id"])
        }

        val message = extractMessage(response.body)
        when (response.code) {
            401, 403 -> throw McpAuthException("MCP 鉴权失败（HTTP ${response.code}），请检查 Token")
            404 -> throw McpSessionExpiredException("MCP 会话不存在或已过期（HTTP 404）")
            else -> throw McpException(
                "MCP 请求失败（HTTP ${response.code}）${if (message.isNotBlank()) "：$message" else ""}",
                response.code
            )
        }
    }

    private fun parseRpcResult(response: HttpResult, expectedId: Long?): JsonObject {
        val type = response.contentType?.lowercase().orEmpty()
        val trimmed = response.body.trim()
        val looksLikeSse = "text/event-stream" in type ||
            trimmed.startsWith("event:") ||
            trimmed.startsWith("data:") ||
            trimmed.startsWith("id:")
        var messages: List<JsonElement> = if (looksLikeSse) parseSseMessages(response.body) else emptyList()

        if (messages.isEmpty()) {
            val root = try {
                AppJson.parseToJsonElement(trimmed)
            } catch (e: Exception) {
                throw McpException("MCP 响应不是合法 JSON")
            }
            messages = if (root is JsonArray) root.toList() else listOf(root)
        }

        val objects = messages.filterIsInstance<JsonObject>()
        val matched = objects.firstOrNull { obj -> matchesId(obj, expectedId) }
            ?: objects.firstOrNull { obj -> obj["id"] == null && obj["result"] != null && obj["error"] == null }
            ?: throw McpException("MCP 响应中没有匹配的 JSON-RPC 消息")

        val error = matched["error"]
        if (error != null && error !is JsonNull) {
            val errorObj = error as? JsonObject
            val code = (errorObj?.get("code") as? JsonPrimitive)?.intOrNull ?: -1
            val message = (errorObj?.get("message") as? JsonPrimitive)?.contentOrNull
                ?: error.toString().take(200)
            throw McpRpcException(code, message)
        }
        return matched["result"] as? JsonObject
            ?: throw McpRpcException(-1, "MCP 响应缺少 result 对象")
    }

    private fun matchesId(obj: JsonObject, expectedId: Long?): Boolean {
        if (expectedId == null) return false
        val id = obj["id"] as? JsonPrimitive ?: return false
        return id.content == expectedId.toString()
    }

    /** Splits a text/event-stream body into data payloads and parses each as JSON. */
    fun parseSseMessages(body: String): List<JsonElement> {
        val messages = mutableListOf<JsonElement>()
        val data = StringBuilder()

        fun flush() {
            if (data.isEmpty()) return
            val payload = data.toString().trim()
            data.setLength(0)
            if (payload.isEmpty() || payload == "[DONE]") return
            runCatching {
                val element = AppJson.parseToJsonElement(payload)
                if (element is JsonArray) messages.addAll(element.toList()) else messages.add(element)
            }
        }

        for (rawLine in body.split('\n')) {
            val line = rawLine.trimEnd('\r')
            when {
                line.isEmpty() -> flush()
                line.startsWith("data:") -> {
                    val chunk = line.removePrefix("data:").let { if (it.startsWith(" ")) it.drop(1) else it }
                    if (chunk.trim() == "[DONE]") {
                        // 流结束哨兵：先把此前累积的消息落盘，不把 [DONE] 拼进 JSON。
                        flush()
                    } else {
                        if (data.isNotEmpty()) data.append('\n')
                        data.append(chunk)
                    }
                }
                // event:, id:, retry: and ":" comments do not carry JSON-RPC payloads.
            }
        }
        flush()
        return messages
    }

    private fun parseTool(element: JsonElement): McpTool? {
        val obj = element as? JsonObject ?: return null
        val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        if (name.isEmpty()) return null
        val description = (obj["description"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val schema = obj["inputSchema"] ?: obj["input_schema"]
        return McpTool(name = name.take(100), description = description, inputSchema = schema)
    }

    private fun parseToolResult(result: JsonObject): McpToolResult {
        val isError = (result["isError"] as? JsonPrimitive)?.booleanOrNull ?: false
        val texts = mutableListOf<String>()
        val content = result["content"] as? JsonArray
        content?.forEach { element ->
            val obj = element as? JsonObject ?: return@forEach
            val type = (obj["type"] as? JsonPrimitive)?.contentOrNull
            if (type == null || type == "text") {
                (obj["text"] as? JsonPrimitive)?.contentOrNull?.let { texts.add(it) }
            }
        }
        val structured = result["structuredContent"]
        if (texts.isEmpty() && structured != null && structured !is JsonNull) {
            texts.add(structured.toString())
        }
        if (texts.isEmpty()) texts.add(result.toString())
        val text = texts.joinToString("\n").trim().take(1500)
        return McpToolResult(
            text = text.ifBlank { if (isError) "工具返回错误" else "调用成功" },
            isError = isError
        )
    }

    private suspend fun execute(request: Request): HttpResult = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isActive) return
                val mapped = when (e) {
                    is SocketTimeoutException, is InterruptedIOException ->
                        McpException("MCP 请求超时", null)
                    else -> McpException("无法连接 MCP 服务器：${e.message.orEmpty().take(100)}")
                }
                cont.resumeWithException(mapped)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (cont.isActive) {
                            cont.resume(
                                HttpResult(
                                    code = resp.code,
                                    body = body,
                                    contentType = resp.header("Content-Type"),
                                    headers = resp.headers
                                )
                            )
                        }
                    }
                } catch (e: IOException) {
                    if (cont.isActive) {
                        cont.resumeWithException(McpException("读取 MCP 响应失败：${e.message.orEmpty().take(80)}"))
                    }
                }
            }
        })
    }

    private fun extractMessage(body: String): String {
        val text = body.trim()
        if (text.isEmpty()) return ""
        runCatching {
            val root = AppJson.parseToJsonElement(text).jsonObject
            val error = root["error"]
            val message = when (error) {
                is JsonObject -> (error["message"] as? JsonPrimitive)?.contentOrNull
                is JsonPrimitive -> error.contentOrNull
                else -> null
            } ?: (root["message"] as? JsonPrimitive)?.contentOrNull
            if (!message.isNullOrBlank()) return message.trim().take(200)
        }
        if (text.startsWith("<")) return "非 JSON 响应（可能是错误页面）"
        return text.replace(Regex("\\s+"), " ").take(200)
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .build()
    }
}
