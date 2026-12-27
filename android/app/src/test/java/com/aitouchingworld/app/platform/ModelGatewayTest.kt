package com.aitouchingworld.app.platform

import com.aitouchingworld.app.core.AppJson
import com.aitouchingworld.app.data.ModelSettings
import com.aitouchingworld.app.domain.PromptPayload
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ModelGatewayTest {

    private lateinit var server: MockWebServer
    private lateinit var gateway: ModelGateway

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        gateway = ModelGateway(OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun baseUrl(): String = server.url("/v1").toString().trimEnd('/')

    private fun settings(model: String = "mock-vl", sendAudio: Boolean = true) = ModelSettings(
        apiUrl = baseUrl(),
        model = model,
        sendAudio = sendAudio,
        maxCaptureSeconds = 30,
        hasKey = true
    )

    private fun prompt() = PromptPayload("system rules", "user observation")

    private fun completion(content: String): String = buildJsonObject {
        put("id", "cmpl-1")
        put("object", "chat.completion")
        putJsonArray("choices") {
            addJsonObject {
                put("index", 0)
                putJsonObject("message") {
                    put("role", "assistant")
                    put("content", content)
                }
                put("finish_reason", "stop")
            }
        }
    }.toString()

    private fun okCompletion(content: String): MockResponse =
        MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json")
            .setBody(completion(content))

    private fun parseBody(request: RecordedRequest): JsonObject =
        AppJson.parseToJsonElement(request.body.readUtf8()).jsonObject

    private fun userText(body: JsonObject): String {
        val content = body["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        return content.filter { it.jsonObject["type"]?.jsonPrimitive?.contentOrNull == "text" }
            .joinToString("") { it.jsonObject["text"]!!.jsonPrimitive.content }
    }

    @Test
    fun fetchModelsParsesIdsAndSendsBearerHeader() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"object":"list","data":[{"id":"mock-vl"},{"id":"mock-vl-mini"},{"id":"mock-vl"}]}"""
            )
        )
        val models = gateway.fetchModels(baseUrl(), "sk-test-key")
        assertEquals(listOf("mock-vl", "mock-vl-mini"), models)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/v1/models", request.path)
        assertEquals("Bearer sk-test-key", request.getHeader("Authorization"))
    }

    @Test
    fun testConnectionUsesModelsEndpointFirst() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":[{"id":"a"},{"id":"b"}]}"""))
        val result = gateway.testConnection(settings(), "sk-test")
        assertTrue(result.success)
        assertTrue(result.message.contains("发现 2 个模型"))
        assertEquals(listOf("a", "b"), result.models)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun testConnectionFallsBackToMinimalChatProbe() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"message":"not found"}}"""))
        server.enqueue(okCompletion("pong"))
        val result = gateway.testConnection(settings(model = "mock-vl"), "sk-test")
        assertTrue(result.success)
        assertTrue(result.message.contains("对话探测成功"))
        server.takeRequest()
        val probe = server.takeRequest()
        assertEquals("/v1/chat/completions", probe.path)
        val body = parseBody(probe)
        assertEquals("mock-vl", body["model"]?.jsonPrimitive?.contentOrNull)
        assertEquals(1, body["max_tokens"]?.jsonPrimitive?.contentOrNull?.toInt())
        assertTrue(body["messages"]!!.jsonArray.isNotEmpty())
    }

    @Test
    fun testConnectionReportsAuthFailureWithoutRetry() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"bad key"}}"""))
        val result = gateway.testConnection(settings(), "sk-wrong")
        assertFalse(result.success)
        assertTrue(result.message.contains("API Key 无效或无权限"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun analyzeSendsFramesAudioAndTextInOpenAiCompatibleBody() = runBlocking {
        server.enqueue(okCompletion("""{"ok":true}"""))
        val stages = mutableListOf<String>()
        val result = gateway.analyze(
            settings = settings(sendAudio = true),
            apiKey = "sk-secret",
            prompt = prompt(),
            framesBase64 = listOf("RlJBTUUx", "RlJBTUUy", "RlJBTUUz"),
            audioWavBase64 = "UklGRg==",
            accept = { true },
            onStage = { stages.add(it) }
        )
        assertEquals("""{"ok":true}""", result.content)
        assertTrue(result.usedAudio)
        assertFalse(result.audioRejected)
        assertTrue(stages.isNotEmpty())

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("Bearer sk-secret", request.getHeader("Authorization"))
        assertTrue(request.getHeader("Content-Type").orEmpty().startsWith("application/json"))

        val body = parseBody(request)
        assertEquals("mock-vl", body["model"]?.jsonPrimitive?.contentOrNull)
        assertEquals(0.2, body["temperature"]?.jsonPrimitive?.contentOrNull?.toDouble()!!, 1e-9)
        assertEquals(2000, body["max_tokens"]?.jsonPrimitive?.contentOrNull?.toInt())
        val messages = body["messages"]!!.jsonArray
        assertEquals(2, messages.size)
        assertEquals("system", messages[0].jsonObject["role"]?.jsonPrimitive?.contentOrNull)
        assertEquals("system rules", messages[0].jsonObject["content"]?.jsonPrimitive?.contentOrNull)
        assertEquals("user", messages[1].jsonObject["role"]?.jsonPrimitive?.contentOrNull)
        val parts = messages[1].jsonObject["content"]!!.jsonArray
        assertEquals(5, parts.size)
        assertEquals("text", parts[0].jsonObject["type"]?.jsonPrimitive?.contentOrNull)
        assertTrue(parts[0].jsonObject["text"]!!.jsonPrimitive.content.contains("user observation"))
        val firstImage = parts[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content
        assertEquals("data:image/jpeg;base64,RlJBTUUx", firstImage)
        assertEquals(3, parts.count { it.jsonObject["type"]?.jsonPrimitive?.contentOrNull == "image_url" })
        val audio = parts[4].jsonObject["input_audio"]!!.jsonObject
        assertEquals("UklGRg==", audio["data"]?.jsonPrimitive?.contentOrNull)
        assertEquals("wav", audio["format"]?.jsonPrimitive?.contentOrNull)
    }

    @Test
    fun audioOffOmitsAudioPart() = runBlocking {
        server.enqueue(okCompletion("""{"ok":true}"""))
        val result = gateway.analyze(
            settings = settings(sendAudio = false),
            apiKey = "sk-secret",
            prompt = prompt(),
            framesBase64 = listOf("RlJBTUUx"),
            audioWavBase64 = "UklGRg=="
        )
        assertFalse(result.usedAudio)
        val body = parseBody(server.takeRequest())
        val parts = body["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        assertEquals(0, parts.count { it.jsonObject["type"]?.jsonPrimitive?.contentOrNull == "input_audio" })
        assertEquals(2, parts.size)
    }

    @Test
    fun audioRejected400RetriesOnceWithoutAudio() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(400)
                .setBody("""{"error":{"message":"input_audio is not supported by this model"}}""")
        )
        server.enqueue(okCompletion("""{"ok":true}"""))

        val result = gateway.analyze(
            settings = settings(sendAudio = true),
            apiKey = "sk-secret",
            prompt = prompt(),
            framesBase64 = listOf("RlJBTUUx", "RlJBTUUy"),
            audioWavBase64 = "UklGRg=="
        )
        assertFalse(result.usedAudio)
        assertTrue(result.audioRejected)
        assertTrue(result.stages.contains("audio_fallback"))
        assertEquals(2, server.requestCount)

        val first = parseBody(server.takeRequest())
        val firstParts = first["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        assertTrue(firstParts.any { it.jsonObject["type"]?.jsonPrimitive?.contentOrNull == "input_audio" })

        val second = parseBody(server.takeRequest())
        val secondParts = second["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        assertFalse(secondParts.any { it.jsonObject["type"]?.jsonPrimitive?.contentOrNull == "input_audio" })
        assertTrue(userText(second).contains("未接受音频"))
        assertTrue(userText(second).contains("不要臆测声音"))
    }

    @Test
    fun parameterRejected400RetriesOnceWithMinimalBody() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(400)
                .setBody("""{"error":{"message":"Unsupported parameter: temperature"}}""")
        )
        server.enqueue(okCompletion("""{"ok":true}"""))

        val result = gateway.analyze(
            settings = settings(sendAudio = false),
            apiKey = "sk-secret",
            prompt = prompt(),
            framesBase64 = listOf("RlJBTUUx"),
            audioWavBase64 = null
        )
        assertEquals("""{"ok":true}""", result.content)
        assertTrue(result.stages.contains("param_fallback"))
        assertEquals(2, server.requestCount)

        val first = parseBody(server.takeRequest())
        assertTrue(first.containsKey("temperature"))
        assertTrue(first.containsKey("max_tokens"))

        val second = parseBody(server.takeRequest())
        assertEquals(setOf("model", "messages"), second.keys)
        assertEquals("mock-vl", second["model"]?.jsonPrimitive?.contentOrNull)
    }

    @Test
    fun audioFallbackThenParamFallbackIsBounded() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"input_audio unsupported"}}"""))
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":{"message":"Unsupported parameter: temperature"}}"""))
        server.enqueue(okCompletion("""{"ok":true}"""))

        val result = gateway.analyze(
            settings = settings(sendAudio = true),
            apiKey = "sk-secret",
            prompt = prompt(),
            framesBase64 = listOf("RlJBTUUx"),
            audioWavBase64 = "UklGRg=="
        )
        assertEquals(3, server.requestCount)
        assertTrue(result.audioRejected)
        assertTrue(result.stages.contains("audio_fallback"))
        assertTrue(result.stages.contains("param_fallback"))
    }

    @Test
    fun formatFailureRetriesOnceWithCorrectiveMessage() = runBlocking {
        val good = """{"scene":{"title":"地铁","summary":"闸机前"},"options":[]}"""
        server.enqueue(okCompletion("抱歉，我这次没有按 JSON 输出"))
        server.enqueue(okCompletion(good))

        val result = gateway.analyze(
            settings = settings(sendAudio = false),
            apiKey = "sk-secret",
            prompt = prompt(),
            framesBase64 = listOf("RlJBTUUx"),
            audioWavBase64 = null,
            accept = { it.trim().startsWith("{") }
        )
        assertEquals(good, result.content)
        assertTrue(result.stages.contains("format_retry"))
        assertEquals(2, server.requestCount)

        server.takeRequest()
        val second = parseBody(server.takeRequest())
        val messages = second["messages"]!!.jsonArray
        assertEquals(4, messages.size)
        assertEquals("assistant", messages[2].jsonObject["role"]?.jsonPrimitive?.contentOrNull)
        assertEquals("user", messages[3].jsonObject["role"]?.jsonPrimitive?.contentOrNull)
        val corrective = messages[3].jsonObject["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(corrective.contains("只输出一个符合系统要求的 JSON 对象"))
    }

    @Test
    fun formatFailureStopsAfterSingleCorrection() = runBlocking {
        server.enqueue(okCompletion("still not json"))
        server.enqueue(okCompletion("again not json"))
        val result = gateway.analyze(
            settings = settings(sendAudio = false),
            apiKey = "sk-secret",
            prompt = prompt(),
            framesBase64 = listOf("RlJBTUUx"),
            audioWavBase64 = null,
            accept = { it.trim().startsWith("{") }
        )
        assertEquals("again not json", result.content)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun unconfiguredRequestsNeverHitTheNetwork() = runBlocking {
        var thrown: GatewayException? = null
        try {
            gateway.analyze(
                settings = settings(),
                apiKey = "",
                prompt = prompt(),
                framesBase64 = listOf("RlJBTUUx"),
                audioWavBase64 = null
            )
        } catch (e: GatewayException) {
            thrown = e
        }
        assertNotNull(thrown)
        assertEquals(GatewayErrorKind.NOT_CONFIGURED, thrown!!.kind)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun httpErrorsAreMappedToReadableKinds() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"bad key"}}"""))
        val auth = runCatching {
            gateway.analyze(settings(), "sk-bad", prompt(), listOf("RlJBTUUx"), null)
        }.exceptionOrNull() as GatewayException
        assertEquals(GatewayErrorKind.AUTH, auth.kind)
        assertTrue(auth.message!!.contains("API Key 无效或无权限"))
        assertEquals(1, server.requestCount)

        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"quota"}}"""))
        val rate = runCatching {
            gateway.analyze(settings(sendAudio = false), "sk-ok", prompt(), listOf("RlJBTUUx"), null)
        }.exceptionOrNull() as GatewayException
        assertEquals(GatewayErrorKind.RATE_LIMIT, rate.kind)

        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"message":"no route"}}"""))
        val notFound = runCatching {
            gateway.analyze(settings(sendAudio = false), "sk-ok", prompt(), listOf("RlJBTUUx"), null)
        }.exceptionOrNull() as GatewayException
        assertEquals(GatewayErrorKind.REQUEST, notFound.kind)

        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":{"message":"overloaded"}}"""))
        val serverError = runCatching {
            gateway.analyze(settings(sendAudio = false), "sk-ok", prompt(), listOf("RlJBTUUx"), null)
        }.exceptionOrNull() as GatewayException
        assertEquals(GatewayErrorKind.SERVER, serverError.kind)
    }

    @Test
    fun nonJsonCompletionBodyMapsToFormatError() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html>gateway error</html>"))
        val error = runCatching {
            gateway.analyze(settings(sendAudio = false), "sk-ok", prompt(), listOf("RlJBTUUx"), null)
        }.exceptionOrNull() as GatewayException
        assertEquals(GatewayErrorKind.FORMAT, error.kind)
    }

    @Test
    fun emptyChoicesMapsToServerErrorWithMessage() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"error":{"message":"upstream rejected"}}"""))
        val error = runCatching {
            gateway.analyze(settings(sendAudio = false), "sk-ok", prompt(), listOf("RlJBTUUx"), null)
        }.exceptionOrNull() as GatewayException
        assertEquals(GatewayErrorKind.SERVER, error.kind)
        assertTrue(error.message!!.contains("upstream rejected"))
    }

    @Test
    fun contentPartsArrayIsAlsoSupported() = runBlocking {
        val response = buildJsonObject {
            put("choices", JsonArray(listOf(buildJsonObject {
                put("message", buildJsonObject {
                    put("role", "assistant")
                    put("content", JsonArray(listOf(
                        buildJsonObject { put("type", "text"); put("text", """{"scene":""") },
                        buildJsonObject { put("type", "text"); put("text", """{"title":"x"}}""") }
                    )))
                })
            })))
        }.toString()
        server.enqueue(MockResponse().setResponseCode(200).setBody(response))
        val result = gateway.analyze(settings(sendAudio = false), "sk-ok", prompt(), listOf("RlJBTUUx"), null)
        assertEquals("""{"scene":{"title":"x"}}""", result.content)
    }

    @Test
    fun analyzeRecordsRedactedRequestAndResponseTrace() = runBlocking {
        val store = DebugTraceStore(enabledProvider = { true })
        val traced = ModelGateway(OkHttpClient(), store)
        server.enqueue(okCompletion("""{"ok":true}"""))
        val frame = "A".repeat(120)
        val audio = "B".repeat(120)
        traced.analyze(
            settings = settings(sendAudio = true),
            apiKey = "sk-secret-trace",
            prompt = prompt(),
            framesBase64 = listOf(frame),
            audioWavBase64 = audio,
            accept = { true }
        )
        val trace = store.traces.value.single()
        assertEquals("主模型分析", trace.stage)
        assertEquals("POST", trace.method)
        assertEquals(200, trace.responseStatus)
        assertEquals("mock-vl", trace.model)
        assertTrue(trace.url.endsWith("/v1/chat/completions"))
        assertTrue(trace.requestBody.contains("system rules"))
        assertTrue(trace.requestBody.contains("<base64 已省略 120 字符>"))
        assertFalse(trace.requestBody.contains(frame))
        assertFalse(trace.requestBody.contains(audio))
        assertFalse(trace.requestBody.contains("sk-secret-trace"))
        assertTrue(trace.responseBody!!.contains("choices"))
        assertTrue(trace.responseBody!!.contains("ok"))
    }

    @Test
    fun audioFallbackRetryRecordsBothAttemptsWithDistinctStages() = runBlocking {
        val store = DebugTraceStore(enabledProvider = { true })
        val traced = ModelGateway(OkHttpClient(), store)
        server.enqueue(
            MockResponse().setResponseCode(400)
                .setBody("""{"error":{"message":"input_audio is not supported by this model"}}""")
        )
        server.enqueue(okCompletion("""{"ok":true}"""))
        val result = traced.analyze(
            settings = settings(sendAudio = true),
            apiKey = "sk-test",
            prompt = prompt(),
            framesBase64 = listOf("RlJBTUUx"),
            audioWavBase64 = "UklGRg==",
            accept = { true }
        )
        assertFalse(result.usedAudio)
        assertTrue(result.audioRejected)
        val traces = store.traces.value
        assertEquals(2, traces.size)
        assertEquals("主模型分析（去掉音频重试）", traces[0].stage)
        assertEquals(200, traces[0].responseStatus)
        assertEquals("主模型分析", traces[1].stage)
        assertEquals(400, traces[1].responseStatus)
        assertTrue(traces[1].responseBody!!.contains("input_audio is not supported"))
    }

    @Test
    fun emptyCompletionErrorIncludesFinishReasonAndTrace() = runBlocking {
        val store = DebugTraceStore(enabledProvider = { true })
        val traced = ModelGateway(OkHttpClient(), store)
        val body = buildJsonObject {
            put("id", "x")
            putJsonArray("choices") {
                addJsonObject {
                    put("index", 0)
                    putJsonObject("message") {
                        put("role", "assistant")
                        put("content", "")
                    }
                    put("finish_reason", "length")
                }
            }
        }.toString()
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(body))
        val error = runCatching {
            traced.analyze(settings(sendAudio = false), "sk-ok", prompt(), listOf("RlJBTUUx"), null)
        }.exceptionOrNull() as GatewayException
        assertEquals(GatewayErrorKind.FORMAT, error.kind)
        assertTrue(error.message!!.contains("finish_reason=length"))
        assertTrue(error.detail!!.contains("choices"))
        val trace = store.traces.value.single()
        assertEquals(200, trace.responseStatus)
        assertTrue(trace.responseBody!!.contains("finish_reason"))
        assertTrue(trace.responseBody!!.contains("length"))
    }

    @Test
    fun completeTextSendsTextOnlyAndRecordsTrace() = runBlocking {
        val store = DebugTraceStore(enabledProvider = { true })
        val traced = ModelGateway(OkHttpClient(), store)
        server.enqueue(okCompletion("""{"items":[]}"""))
        val content = traced.completeText(
            settings = settings(),
            apiKey = "sk-test",
            systemPrompt = "传感器科普系统提示",
            userText = "传感器元数据",
            stage = "传感器解释"
        )
        assertEquals("""{"items":[]}""", content)
        val request = server.takeRequest()
        assertEquals("/v1/chat/completions", request.path)
        val body = parseBody(request)
        val messages = body["messages"]!!.jsonArray
        assertEquals(2, messages.size)
        assertEquals("system", messages[0].jsonObject["role"]?.jsonPrimitive?.contentOrNull)
        assertEquals("传感器科普系统提示", messages[0].jsonObject["content"]?.jsonPrimitive?.contentOrNull)
        assertEquals("user", messages[1].jsonObject["role"]?.jsonPrimitive?.contentOrNull)
        assertEquals("传感器元数据", messages[1].jsonObject["content"]?.jsonPrimitive?.contentOrNull)
        assertEquals(900, body["max_tokens"]?.jsonPrimitive?.contentOrNull?.toInt())
        val trace = store.traces.value.single()
        assertEquals("传感器解释", trace.stage)
        assertEquals(200, trace.responseStatus)
        assertTrue(trace.requestBody.contains("传感器科普系统提示"))
    }
}
