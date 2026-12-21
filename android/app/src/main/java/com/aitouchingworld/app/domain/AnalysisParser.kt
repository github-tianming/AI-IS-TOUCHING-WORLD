package com.aitouchingworld.app.domain

import com.aitouchingworld.app.core.AppJson
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class AnalysisParseException(message: String) : Exception(message)

object AnalysisParser {
    fun parse(raw: String, allowedRefs: Set<String>): ParsedAnalysis {
        val jsonText = extractJsonObject(raw)
            ?: throw AnalysisParseException("模型返回中找不到 JSON 对象")
        val rawAnalysis = try {
            AppJson.decodeFromString(RawAnalysis.serializer(), jsonText)
        } catch (e: Exception) {
            throw AnalysisParseException("模型返回不是合法 JSON：${e.message.orEmpty().take(120)}")
        }

        val rawScene = rawAnalysis.scene ?: throw AnalysisParseException("模型返回缺少 scene")
        val title = rawScene.title.trim()
        if (title.isEmpty()) throw AnalysisParseException("模型返回的 scene.title 为空")
        val summary = rawScene.summary.trim().ifEmpty { "模型没有给出场景摘要" }.take(300)
        val confidence = parseConfidence(rawScene.confidence) ?: 0.0
        val signals = rawScene.signals.orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(6)
        val scene = SceneInsight(title = title.take(40), summary = summary, confidence = confidence, signals = signals)

        val selected = mutableListOf<AnalysisOption>()
        val seenRefs = mutableSetOf<String>()
        var dropped = 0
        for (option in rawAnalysis.options.orEmpty()) {
            val ref = option.ref.trim()
            val optionTitle = option.title.trim()
            if (ref.isEmpty() || ref !in allowedRefs || optionTitle.isEmpty() || !seenRefs.add(ref)) {
                dropped++
                continue
            }
            if (selected.size >= 3) {
                dropped++
                continue
            }
            selected.add(
                AnalysisOption(
                    ref = ref,
                    title = optionTitle.take(40),
                    subtitle = option.subtitle.trim().take(80),
                    reason = option.reason.trim().take(160),
                    confidence = parseConfidence(option.confidence),
                    arguments = option.arguments as? JsonObject
                )
            )
        }
        return ParsedAnalysis(scene = scene, options = selected, droppedCount = dropped)
    }

    private fun parseConfidence(element: JsonElement?): Double? {
        if (element == null || element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        val value = primitive.content.trim().toDoubleOrNull() ?: return null
        if (!value.isFinite()) return null
        return value.coerceIn(0.0, 1.0)
    }

    /** Extracts the first complete JSON object from plain text, a code fence, or prose-wrapped output. */
    fun extractJsonObject(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        if (text.startsWith("{")) {
            runCatching { AppJson.parseToJsonElement(text) }.getOrNull()?.let { return text }
        }

        val fence = Regex("```(?:json|JSON)?\\s*([\\s\\S]*?)```").find(text)
        if (fence != null) {
            val inner = fence.groupValues[1].trim()
            runCatching { AppJson.parseToJsonElement(inner) }.getOrNull()?.let { return inner }
        }

        val start = text.indexOf('{')
        if (start < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in start until text.length) {
            val c = text[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
            } else {
                when (c) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return text.substring(start, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }
}
