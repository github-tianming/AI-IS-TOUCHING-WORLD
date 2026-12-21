package com.aitouchingworld.app.platform

import com.aitouchingworld.app.core.AppJson
import com.aitouchingworld.app.core.AudioEndpoint
import com.aitouchingworld.app.core.AudioStageMode
import com.aitouchingworld.app.domain.ScenePromptBuilder
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.Base64

class SpeechClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: SpeechClient

    private val wavBytes: ByteArray = ByteArray(64).also {
        "RIFF".toByteArray().copyInto(it, 0)
        "WAVE".toByteArray().copyInto(it, 8)
        "data".toByteArray().copyInto(it, 36)
    }
    private val wavBase64: String = Base64.getEncoder().encodeToString(wavBytes)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = SpeechClient(OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun endpoint(path: String, mode: AudioStageMode) =
        AudioEndpoint(server.url(path).toString(), mode)

    private fun jsonResponse(body: String, code: Int = 200): MockResponse =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    private fun completion(content: String): String =
        """{"id":"cmpl-1","object":"chat.completion","choices":[{"index":0,"message":{"role":"assistant","content":$content},"finish_reason":"stop"}]}"""

    @Test
    fun transcribeSendsMultipartWavAndParsesText() = runBlocking {
        server.enqueue(
            jsonResponse("""{"text":"请帮我进站，我要坐地铁","duration":6.0,"trace_id":"t1"}""")
        )
        val result = client.analyze(
            endpoint("/v1/speech_to_text", AudioStageMode.TRANSCRIBE),
            "sk-asr",
            "asr-1.0",
            wavBase64
        )
        assertEquals(ScenePromptBuilder.AUDIO_KIND_ASR, result.kind)
        assertEquals("请帮我进站，我要坐地铁", result.text)

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1/speech_to_text", request.path)
        assertEquals("Bearer sk-asr", request.getHeader("Authorization"))
        assertTrue(request.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
        val bodyText = String(request.body.readByteArray(), Charsets.ISO_8859_1)
        assertTrue(bodyText.contains("name=\"model\""))
        assertTrue(bodyText.contains("asr-1.0"))
        assertTrue(bodyText.contains("name=\"file\""))
        assertTrue(bodyText.contains("filename=\"clip.wav\""))
        assertTrue(bodyText.contains("RIFF"))
        assertTrue(bodyText.contains("WAVE"))
    }

    @Test
    fun emptyTranscriptIsSuccessfulWithEmptyText() = runBlocking {
        server.enqueue(jsonResponse("""{"text":"   ","duration":6.0,"trace_id":"t1"}"""))
        val result = client.analyze(
            endpoint("/v1/speech_to_text", AudioStageMode.TRANSCRIBE),
            "sk-asr",
            "asr-1.0",
            wavBase64
        )
        assertEquals(ScenePromptBuilder.AUDIO_KIND_ASR, result.kind)
        assertEquals("", result.text)
    }

    @Test
    fun transcribeAuthFailureMapsToAuthError() = runBlocking {
        server.enqueue(jsonResponse("""{"error":{"message":"invalid api key"}}""", code = 401))
        try {
            client.analyze(
                endpoint("/v1/speech_to_text", AudioStageMode.TRANSCRIBE),
                "sk-bad",
                "asr-1.0",
                wavBase64
            )
            fail("expected GatewayException")
        } catch (e: GatewayException) {
            assertEquals(GatewayErrorKind.AUTH, e.kind)
            assertTrue(e.message!!.contains("声音分析模型"))
            assertEquals(401, e.httpCode)
        }
    }

    @Test
    fun transcribeServerErrorMapsToServerError() = runBlocking {
        server.enqueue(jsonResponse("""{"error":{"message":"boom"}}""", code = 500))
        try {
            client.analyze(
                endpoint("/v1/speech_to_text", AudioStageMode.TRANSCRIBE),
                "sk-asr",
                "asr-1.0",
                wavBase64
            )
            fail("expected GatewayException")
        } catch (e: GatewayException) {
            assertEquals(GatewayErrorKind.SERVER, e.kind)
            assertTrue(e.message!!.contains("boom"))
        }
    }

    @Test
    fun missingTextFieldMapsToFormatError() = runBlocking {
        server.enqueue(jsonResponse("""{"duration":6.0}"""))
        try {
            client.analyze(
                endpoint("/v1/speech_to_text", AudioStageMode.TRANSCRIBE),
                "sk-asr",
                "asr-1.0",
                wavBase64
            )
            fail("expected GatewayException")
        } catch (e: GatewayException) {
            assertEquals(GatewayErrorKind.FORMAT, e.kind)
            assertTrue(e.message!!.contains("text"))
        }
    }

    @Test
    fun understandSendsInputAudioAndParsesDescription() = runBlocking {
        server.enqueue(jsonResponse(completion("\"环境声：地铁铁轨摩擦声与报站广播；人声：提到进站。\"")))
        val result = client.analyze(
            endpoint("/v1/chat/completions", AudioStageMode.UNDERSTANDING),
            "sk-omni",
            "qwen3.8-omni-flash",
            wavBase64
        )
        assertEquals(ScenePromptBuilder.AUDIO_KIND_DESCRIPTION, result.kind)
        assertTrue(result.text.contains("铁轨摩擦声"))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/v1/chat/completions", request.path)
        assertEquals("Bearer sk-omni", request.getHeader("Authorization"))
        val body = AppJson.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("qwen3.8-omni-flash", body["model"]!!.jsonPrimitive.content)
        val content = body["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonArray
        val audioPart = content.map { it.jsonObject }.firstOrNull { it["type"]?.jsonPrimitive?.contentOrNull == "input_audio" }
        assertTrue(audioPart != null)
        val audio = audioPart!!["input_audio"]!!.jsonObject
        assertEquals(wavBase64, audio["data"]!!.jsonPrimitive.content)
        assertEquals("wav", audio["format"]!!.jsonPrimitive.content)
        val textPart = content.map { it.jsonObject }.firstOrNull { it["type"]?.jsonPrimitive?.contentOrNull == "text" }
        assertTrue(textPart != null && textPart!!["text"]!!.jsonPrimitive.content.contains("环境声"))
    }

    @Test
    fun understandBlankContentMapsToFormatError() = runBlocking {
        server.enqueue(jsonResponse(completion("\"   \"")))
        try {
            client.analyze(
                endpoint("/v1/chat/completions", AudioStageMode.UNDERSTANDING),
                "sk-omni",
                "qwen3.8-omni-flash",
                wavBase64
            )
            fail("expected GatewayException")
        } catch (e: GatewayException) {
            assertEquals(GatewayErrorKind.FORMAT, e.kind)
        }
    }
}
