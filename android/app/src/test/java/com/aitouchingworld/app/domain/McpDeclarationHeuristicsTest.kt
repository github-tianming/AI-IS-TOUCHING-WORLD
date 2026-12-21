package com.aitouchingworld.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class McpDeclarationHeuristicsTest {

    private fun declaration(
        exported: Boolean = true,
        actions: List<String> = emptyList(),
        schemes: List<String> = emptyList(),
        metadata: Map<String, String> = emptyMap()
    ) = ComponentDeclaration(
        packageName = "com.example.transit",
        componentName = "com.example.transit.McpService",
        componentType = "service",
        exported = exported,
        actions = actions,
        schemes = schemes,
        metadata = metadata
    )

    @Test
    fun extractsEndpointFromMcpMetadata() {
        val finding = McpDeclarationHeuristics.inspect(
            declaration(metadata = mapOf("mcp.endpoint" to "https://mcp.example.com/mcp"))
        )
        assertNotNull(finding)
        assertEquals("https://mcp.example.com/mcp", finding!!.endpoint)
        assertTrue(finding.callable)
        assertTrue(finding.reason.contains("MCP 元数据端点"))
    }

    @Test
    fun metadataKeyMatchingIsCaseInsensitiveAndAcceptsHttp() {
        val finding = McpDeclarationHeuristics.inspect(
            declaration(metadata = mapOf("MyMCP_Server" to "http://10.0.2.2:8788/mcp"))
        )
        assertNotNull(finding)
        assertEquals("http://10.0.2.2:8788/mcp", finding!!.endpoint)
        assertTrue(finding.callable)
    }

    @Test
    fun metadataWithMcpKeyButNonHttpValueIsIgnored() {
        assertNull(
            McpDeclarationHeuristics.inspect(
                declaration(metadata = mapOf("mcp.endpoint" to "not-a-url"))
            )
        )
        assertNull(
            McpDeclarationHeuristics.inspect(
                declaration(metadata = mapOf("other.key" to "https://example.com/mcp"))
            )
        )
    }

    @Test
    fun mcpSchemeIsDeclarationOnlyWithoutEndpoint() {
        val finding = McpDeclarationHeuristics.inspect(
            declaration(schemes = listOf("mcp"))
        )
        assertNotNull(finding)
        assertNull(finding!!.endpoint)
        assertFalse(finding.callable)
        assertTrue(finding.reason.contains("Scheme 含 mcp"))
    }

    @Test
    fun actionContainingMcpIsCaseInsensitiveDeclaration() {
        val finding = McpDeclarationHeuristics.inspect(
            declaration(actions = listOf("com.example.action.MCP_INVOKE"))
        )
        assertNotNull(finding)
        assertNull(finding!!.endpoint)
        assertFalse(finding.callable)
        assertTrue(finding.reason.contains("Action 含 mcp"))
    }

    @Test
    fun endpointAndSchemeAreCombinedInReason() {
        val finding = McpDeclarationHeuristics.inspect(
            declaration(
                actions = listOf("android.intent.action.VIEW"),
                schemes = listOf("mcp"),
                metadata = mapOf("mcp.endpoint" to "https://mcp.example.com/mcp")
            )
        )
        assertNotNull(finding)
        assertTrue(finding!!.callable)
        assertTrue(finding.reason.contains("MCP 元数据端点"))
        assertTrue(finding.reason.contains("Scheme 含 mcp"))
    }

    @Test
    fun nonExportedComponentsAreIgnored() {
        assertNull(
            McpDeclarationHeuristics.inspect(
                declaration(
                    exported = false,
                    schemes = listOf("mcp"),
                    metadata = mapOf("mcp.endpoint" to "https://mcp.example.com/mcp")
                )
            )
        )
    }

    @Test
    fun unrelatedComponentsAreIgnored() {
        assertNull(
            McpDeclarationHeuristics.inspect(
                declaration(
                    actions = listOf("android.intent.action.VIEW"),
                    schemes = listOf("https"),
                    metadata = mapOf("com.example.key" to "value")
                )
            )
        )
    }

    @Test
    fun httpUrlHeuristic() {
        assertTrue(McpDeclarationHeuristics.isHttpUrl("https://mcp.example.com/mcp"))
        assertTrue(McpDeclarationHeuristics.isHttpUrl("HTTP://localhost:8788/mcp"))
        assertFalse(McpDeclarationHeuristics.isHttpUrl("https://"))
        assertFalse(McpDeclarationHeuristics.isHttpUrl("https://example .com/mcp"))
        assertFalse(McpDeclarationHeuristics.isHttpUrl("mcp://example.com"))
    }
}
