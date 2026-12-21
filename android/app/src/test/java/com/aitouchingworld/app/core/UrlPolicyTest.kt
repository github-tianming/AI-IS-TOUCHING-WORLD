package com.aitouchingworld.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlPolicyTest {

    @Test
    fun acceptsHttpsAndLocalDebugHttp() {
        assertNull(UrlPolicy.validate("https://api.example.com/v1"))
        assertNull(UrlPolicy.validate("http://localhost:8787/v1"))
        assertNull(UrlPolicy.validate("http://127.0.0.1:8787/v1"))
        assertNull(UrlPolicy.validate("http://10.0.2.2:8787/v1"))
    }

    @Test
    fun rejectsNonLocalPlainHttp() {
        val error = UrlPolicy.validate("http://api.example.com/v1")
        assertNotNull(error)
        assertTrue(error!!.contains("HTTPS"))
        assertNotNull(UrlPolicy.validate("http://192.168.1.20:8787/v1"))
    }

    @Test
    fun rejectsInvalidSchemesAndMalformedUrls() {
        assertNotNull(UrlPolicy.validate(""))
        assertNotNull(UrlPolicy.validate("ftp://example.com/v1"))
        assertNotNull(UrlPolicy.validate("api.example.com/v1"))
        assertNotNull(UrlPolicy.validate("https://user:pass@example.com/v1"))
        assertNotNull(UrlPolicy.validate("https://example.com/v1#frag"))
    }

    @Test
    fun queryParametersRejectedForModelBaseButAllowedForMcp() {
        assertNotNull(UrlPolicy.validate("https://example.com/v1?key=1"))
        assertNull(UrlPolicy.validate("https://example.com/v1?key=1", allowQuery = true))
        assertNull(UrlPolicy.validate("https://mcp.example.com/mcp?token=abc", allowQuery = true))
    }

    @Test
    fun normalizeBaseTrimsWhitespaceAndTrailingSlashes() {
        assertEquals("https://api.example.com/v1", UrlPolicy.normalizeBase("  https://api.example.com/v1///  "))
    }

    @Test
    fun endpointResolverBuildsFromVersionBase() {
        val urls = EndpointUrlResolver.resolve("https://api.example.com/v1/")
        assertEquals("https://api.example.com/v1/models", urls.modelsUrl)
        assertEquals("https://api.example.com/v1/chat/completions", urls.chatUrl)
    }

    @Test
    fun endpointResolverHandlesChatCompletionsBase() {
        val urls = EndpointUrlResolver.resolve("https://api.example.com/v1/chat/completions")
        assertEquals("https://api.example.com/v1/models", urls.modelsUrl)
        assertEquals("https://api.example.com/v1/chat/completions", urls.chatUrl)
    }

    @Test
    fun endpointResolverWorksForLocalMockBase() {
        val urls = EndpointUrlResolver.resolve("http://10.0.2.2:8787/v1")
        assertEquals("http://10.0.2.2:8787/v1/models", urls.modelsUrl)
        assertEquals("http://10.0.2.2:8787/v1/chat/completions", urls.chatUrl)
    }

    @Test
    fun audioEndpointResolverDefaultsBaseToMiniMaxAsr() {
        val endpoint = AudioEndpointResolver.resolve("  https://api.minimax.cn/v1/  ")
        assertEquals("https://api.minimax.cn/v1/speech_to_text", endpoint.url)
        assertEquals(AudioStageMode.TRANSCRIBE, endpoint.mode)
    }

    @Test
    fun audioEndpointResolverKeepsTranscriptionEndpointsAsIs() {
        val minimax = AudioEndpointResolver.resolve("https://api.minimax.cn/v1/speech_to_text")
        assertEquals("https://api.minimax.cn/v1/speech_to_text", minimax.url)
        assertEquals(AudioStageMode.TRANSCRIBE, minimax.mode)

        val openai = AudioEndpointResolver.resolve("https://api.openai.com/v1/audio/transcriptions")
        assertEquals("https://api.openai.com/v1/audio/transcriptions", openai.url)
        assertEquals(AudioStageMode.TRANSCRIBE, openai.mode)
    }

    @Test
    fun audioEndpointResolverDetectsAudioUnderstandingChatEndpoint() {
        val endpoint = AudioEndpointResolver.resolve("https://dashscope.example.com/compatible-mode/v1/chat/completions")
        assertEquals("https://dashscope.example.com/compatible-mode/v1/chat/completions", endpoint.url)
        assertEquals(AudioStageMode.UNDERSTANDING, endpoint.mode)
    }
}
