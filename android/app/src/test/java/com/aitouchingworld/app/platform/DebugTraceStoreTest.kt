package com.aitouchingworld.app.platform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugTraceStoreTest {

    @Test
    fun redactsLargeBase64InRequestAndResponse() {
        val image = "A".repeat(200)
        val audio = "B".repeat(160)
        val request = """{"messages":[{"content":[{"type":"image_url","image_url":{"url":"data:image/jpeg;base64,$image"}},{"type":"input_audio","input_audio":{"data":"$audio","format":"wav"}}]}]}"""
        val redacted = DebugTraceStore.redactPayload(request)
        assertFalse(redacted.contains(image))
        assertFalse(redacted.contains(audio))
        assertTrue(redacted.contains("data:image/jpeg;base64,<base64 已省略 200 字符>"))
        assertTrue(redacted.contains("\"data\":\"<base64 已省略 160 字符>\""))
    }

    @Test
    fun keepsShortDataStringsUntouched() {
        val request = """{"text":"hello","data":"abc"}"""
        assertEquals(request, DebugTraceStore.redactPayload(request))
    }

    @Test
    fun dropsRecordsWhenDisabled() {
        val store = DebugTraceStore(enabledProvider = { false })
        store.record("主模型分析", "POST", "http://localhost/v1/chat/completions", "{}", responseStatus = 200, responseBody = "{}")
        store.recordLocal("分析前置检查", "未配置")
        assertTrue(store.traces.value.isEmpty())
    }

    @Test
    fun capsAtMaxEntriesAndKeepsNewestFirst() {
        var now = 1000L
        val store = DebugTraceStore(maxEntries = 3, clock = { now++ })
        for (i in 1..5) {
            store.record("stage$i", "POST", "http://localhost/v1/chat/completions", "{}", responseStatus = 200, responseBody = "{}")
        }
        val traces = store.traces.value
        assertEquals(3, traces.size)
        assertEquals(listOf("stage5", "stage4", "stage3"), traces.map { it.stage })
        assertEquals(listOf(5L, 4L, 3L), traces.map { it.id })
    }

    @Test
    fun truncatesLongBodiesAndMarksLength() {
        val longResponse = "x".repeat(DebugTraceStore.MAX_RESPONSE_CHARS + 50)
        val longRequest = "y".repeat(DebugTraceStore.MAX_REQUEST_CHARS + 10)
        val store = DebugTraceStore()
        store.record("主模型分析", "POST", "http://localhost/v1/chat/completions", longRequest, responseStatus = 200, responseBody = longResponse)
        val trace = store.traces.value.single()
        assertTrue(trace.requestBody.startsWith("y".repeat(DebugTraceStore.MAX_REQUEST_CHARS)))
        assertTrue(trace.requestBody.contains("已截断，原文共 ${longRequest.length} 字符"))
        assertTrue(trace.responseBody!!.contains("已截断，原文共 ${longResponse.length} 字符"))
    }

    @Test
    fun recordsLocalFailureAndClearEmptiesBuffer() {
        val store = DebugTraceStore()
        store.recordLocal("分析前置检查", "模型尚未配置完整")
        val trace = store.traces.value.single()
        assertEquals("LOCAL", trace.method)
        assertEquals("(未发起网络请求)", trace.url)
        assertEquals("模型尚未配置完整", trace.error)
        store.clear()
        assertTrue(store.traces.value.isEmpty())
    }
}
