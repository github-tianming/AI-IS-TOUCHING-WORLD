package com.aitouchingworld.app.domain

data class ComponentDeclaration(
    val packageName: String,
    val componentName: String,
    val componentType: String,
    val exported: Boolean,
    val actions: List<String> = emptyList(),
    val schemes: List<String> = emptyList(),
    val metadata: Map<String, String> = emptyMap()
)

data class McpFinding(
    val packageName: String,
    val componentName: String,
    val componentType: String,
    val endpoint: String?,
    val reason: String,
    val callable: Boolean
)

object McpDeclarationHeuristics {
    fun inspect(declaration: ComponentDeclaration): McpFinding? {
        if (!declaration.exported) return null

        val endpointEntry = declaration.metadata.entries.firstOrNull { (key, value) ->
            key.contains("mcp", ignoreCase = true) && isHttpUrl(value)
        }
        val actionHits = declaration.actions.filter { it.contains("mcp", ignoreCase = true) }
        val schemeHits = declaration.schemes.filter { it.contains("mcp", ignoreCase = true) }
        if (endpointEntry == null && actionHits.isEmpty() && schemeHits.isEmpty()) return null

        val endpoint = endpointEntry?.value?.trim()
        val reasons = buildList {
            if (endpoint != null) add("MCP 元数据端点")
            if (actionHits.isNotEmpty()) add("Action 含 mcp")
            if (schemeHits.isNotEmpty()) add("Scheme 含 mcp")
        }
        return McpFinding(
            packageName = declaration.packageName,
            componentName = declaration.componentName,
            componentType = declaration.componentType,
            endpoint = endpoint,
            reason = reasons.joinToString(" + "),
            callable = endpoint != null
        )
    }

    fun isHttpUrl(raw: String): Boolean {
        val text = raw.trim()
        val looksLikeHttp = text.startsWith("https://", ignoreCase = true) ||
            text.startsWith("http://", ignoreCase = true)
        return looksLikeHttp && text.length > 8 && text.none { it.isWhitespace() }
    }
}
