package com.aitouchingworld.app.platform

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/** One captured model HTTP exchange (or a local pre-flight failure) for the debug screen. */
data class DebugHttpTrace(
    val id: Long,
    val timestampMs: Long,
    val stage: String,
    val method: String,
    val url: String,
    val model: String? = null,
    val requestBody: String = "",
    val responseStatus: Int? = null,
    val responseBody: String? = null,
    val durationMs: Long = 0L,
    val error: String? = null
)

/**
 * In-memory ring buffer of the most recent model request/response exchanges. Never written to
 * disk; large base64 media payloads are replaced with a length placeholder before storage.
 */
class DebugTraceStore(
    private val enabledProvider: () -> Boolean = { true },
    private val maxEntries: Int = MAX_ENTRIES,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val _traces = MutableStateFlow<List<DebugHttpTrace>>(emptyList())
    val traces: StateFlow<List<DebugHttpTrace>> = _traces.asStateFlow()
    private val nextId = AtomicLong(1L)

    fun record(
        stage: String,
        method: String,
        url: String,
        requestBody: String,
        model: String? = null,
        responseStatus: Int? = null,
        responseBody: String? = null,
        durationMs: Long = 0L,
        error: String? = null
    ) {
        if (!enabledProvider()) return
        val entry = DebugHttpTrace(
            id = nextId.getAndIncrement(),
            timestampMs = clock(),
            stage = stage.take(40),
            method = method,
            url = url.take(600),
            model = model?.take(120),
            requestBody = truncate(redactPayload(requestBody), MAX_REQUEST_CHARS),
            responseStatus = responseStatus,
            responseBody = responseBody?.let { truncate(redactPayload(it), MAX_RESPONSE_CHARS) },
            durationMs = durationMs,
            error = error?.let { truncate(redactPayload(it), 500) }
        )
        _traces.update { current -> (listOf(entry) + current).take(maxEntries) }
    }

    /** Records a failure that happened before any HTTP request was sent. */
    fun recordLocal(stage: String, message: String) {
        record(stage = stage, method = "LOCAL", url = "(未发起网络请求)", requestBody = "", error = message)
    }

    fun clear() {
        _traces.value = emptyList()
    }

    companion object {
        const val MAX_ENTRIES = 30
        const val MAX_REQUEST_CHARS = 20000
        const val MAX_RESPONSE_CHARS = 12000
        private val DATA_URL_B64 = Regex("(data:image/[a-zA-Z0-9.+-]+;base64,)([A-Za-z0-9+/=]{48,})")
        private val JSON_DATA_B64 = Regex("(\"data\"\\s*:\\s*\")([A-Za-z0-9+/=]{48,})(\")")

        /** Replaces inline image/audio base64 with a short placeholder so logs stay readable. */
        fun redactPayload(text: String): String {
            var out = DATA_URL_B64.replace(text) { m ->
                m.groupValues[1] + "<base64 已省略 ${m.groupValues[2].length} 字符>"
            }
            out = JSON_DATA_B64.replace(out) { m ->
                m.groupValues[1] + "<base64 已省略 ${m.groupValues[2].length} 字符>" + m.groupValues[3]
            }
            return out
        }

        fun truncate(text: String, max: Int): String =
            if (text.length <= max) text else text.take(max) + "\n…（已截断，原文共 ${text.length} 字符）"
    }
}
