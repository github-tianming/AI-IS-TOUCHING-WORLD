package com.aitouchingworld.app.data

import kotlinx.serialization.Serializable

@Serializable
data class MemoryOption(
    val ref: String,
    val title: String,
    val subtitle: String = "",
    val isFallback: Boolean = false
)

@Serializable
data class ExecutionRecord(
    val kind: String,
    val success: Boolean,
    val message: String
)

@Serializable
data class MemoryRecord(
    val id: String,
    val createdAt: Long,
    val sceneTitle: String,
    val sceneSummary: String,
    val sceneTags: List<String> = emptyList(),
    val timeBucket: String = "",
    val locationLabel: String = "位置未知",
    val networkType: String = "未知",
    val options: List<MemoryOption> = emptyList(),
    val selectedRef: String? = null,
    val selectedTitle: String? = null,
    val execution: ExecutionRecord? = null
)

@Serializable
data class MemoryFile(
    val version: Int = 1,
    val records: List<MemoryRecord> = emptyList()
)
