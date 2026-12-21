package com.aitouchingworld.app.data

import com.aitouchingworld.app.core.AppJson
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class McpServerStoreTest {

    @Test
    fun sameUrlIgnoresWhitespaceTrailingSlashAndCase() {
        assertTrue(McpServerStore.sameUrl("https://mcp.example.com/mcp", "  https://MCP.example.com/mcp/  "))
        assertTrue(McpServerStore.sameUrl("https://mcp.example.com/mcp", "https://mcp.example.com/mcp///"))
        assertFalse(McpServerStore.sameUrl("https://mcp.example.com/mcp", "https://mcp.example.com/other"))
        assertFalse(McpServerStore.sameUrl("http://10.0.2.2:8788/mcp", "https://10.0.2.2:8788/mcp"))
    }

    @Test
    fun serverFileRoundTripsToolCacheAndRuntimeFields() {
        val schema = buildJsonObject {
            put("type", "object")
            put("properties", buildJsonObject { put("gate", "string") })
        }
        val server = McpServer(
            id = "srv1",
            name = "本地出行",
            url = "http://10.0.2.2:8788/mcp",
            enabled = true,
            origin = "discovered",
            sourcePackage = "com.example.mcp",
            tools = listOf(McpTool(name = "metro_gate", description = "打开闸机", inputSchema = schema)),
            connected = true,
            lastConnectedAt = 123456L
        )
        val file = McpServerFile(servers = listOf(server))
        val encoded = AppJson.encodeToString(McpServerFile.serializer(), file)
        val decoded = AppJson.decodeFromString(McpServerFile.serializer(), encoded)

        assertEquals(1, decoded.version)
        assertEquals(1, decoded.servers.size)
        val restored = decoded.servers.single()
        assertEquals(server, restored)
        assertEquals("metro_gate", restored.tools.single().name)
        assertEquals(schema, restored.tools.single().inputSchema)
        assertEquals("discovered", restored.origin)
        assertEquals("com.example.mcp", restored.sourcePackage)
    }

    @Test
    fun fileWithoutServersDefaultsToEmptyList() {
        val decoded = AppJson.decodeFromString(McpServerFile.serializer(), "{}")
        assertEquals(1, decoded.version)
        assertTrue(decoded.servers.isEmpty())
    }
}
