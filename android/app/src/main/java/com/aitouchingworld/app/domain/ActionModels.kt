package com.aitouchingworld.app.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

const val LOCAL_RECORD_ONLY = "local:record_only"
const val KIND_ANDROID = "android_intent"
const val KIND_MCP = "mcp_tool"
const val KIND_RECORD_ONLY = "record_only"

@Serializable
data class CatalogEntry(
    val ref: String,
    val title: String,
    val description: String,
    val kind: String,
    val packageName: String? = null,
    val uri: String? = null,
    val serverId: String? = null,
    val serverName: String? = null,
    val toolName: String? = null,
    val inputSchema: JsonElement? = null
)

@Serializable
data class SceneInsight(
    val title: String,
    val summary: String,
    val confidence: Double = 0.0,
    val signals: List<String> = emptyList()
)

@Serializable
data class RawModelOption(
    val ref: String = "",
    val title: String = "",
    val subtitle: String = "",
    val reason: String = "",
    val confidence: JsonElement? = null,
    val arguments: JsonElement? = null
)

@Serializable
data class RawScene(
    val title: String = "",
    val summary: String = "",
    val confidence: JsonElement? = null,
    val signals: List<String>? = null
)

@Serializable
data class RawAnalysis(
    val scene: RawScene? = null,
    val answer: JsonElement? = null,
    val options: List<RawModelOption>? = null
)

data class AnalysisOption(
    val ref: String,
    val title: String,
    val subtitle: String,
    val reason: String,
    val confidence: Double?,
    val arguments: JsonObject?
)

data class RankedOption(
    val option: AnalysisOption,
    val originalIndex: Int,
    val finalScore: Double,
    val memoryCount: Int,
    val memoryBoosted: Boolean,
    val isFallback: Boolean = false
) {
    val ref: String get() = option.ref
}

data class AnswerInsight(
    val title: String,
    val content: String
)

data class ParsedAnalysis(
    val scene: SceneInsight,
    val options: List<AnalysisOption>,
    val droppedCount: Int = 0,
    val answer: AnswerInsight? = null
)

object FallbackOptions {
    fun recordOnly(): AnalysisOption = AnalysisOption(
        ref = LOCAL_RECORD_ONLY,
        title = "只记下这一刻",
        subtitle = "不调用任何外部能力，仅把这刻写入本地记忆",
        reason = "模型没有给出更多可执行选项",
        confidence = null,
        arguments = null
    )
}
