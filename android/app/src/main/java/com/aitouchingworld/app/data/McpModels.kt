package com.aitouchingworld.app.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class McpTool(
    val name: String,
    val description: String = "",
    val inputSchema: JsonElement? = null
)

@Serializable
data class McpServer(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val origin: String = "manual",
    val sourcePackage: String? = null,
    val tools: List<McpTool> = emptyList(),
    val connected: Boolean = false,
    val lastError: String? = null,
    val lastConnectedAt: Long? = null
)

@Serializable
data class McpServerFile(
    val version: Int = 1,
    val servers: List<McpServer> = emptyList()
)

sealed interface AddServerResult {
    data class Success(val server: McpServer) : AddServerResult
    data class Failure(val message: String) : AddServerResult
}
