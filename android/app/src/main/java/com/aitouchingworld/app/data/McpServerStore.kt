package com.aitouchingworld.app.data

import com.aitouchingworld.app.core.AppJson
import com.aitouchingworld.app.core.UrlPolicy
import com.aitouchingworld.app.platform.SecureBox
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.UUID

class McpServerStore(
    private val file: File,
    private val secure: SecureBox,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { UUID.randomUUID().toString().replace("-", "").take(8) }
) {
    private val mutex = Mutex()
    private val _servers = MutableStateFlow(loadInitial())
    val servers: StateFlow<List<McpServer>> = _servers.asStateFlow()

    fun snapshot(): List<McpServer> = _servers.value

    private fun loadInitial(): List<McpServer> {
        if (!file.exists()) return emptyList()
        return try {
            val decoded = AppJson.decodeFromString(McpServerFile.serializer(), file.readText(Charsets.UTF_8))
            // Runtime connections never survive process death; tools remain as a cache until reconnect.
            decoded.servers.map { it.copy(connected = false) }
        } catch (e: Exception) {
            runCatching { file.copyTo(File(file.parentFile, "mcp_servers.corrupt.json"), overwrite = true) }
            emptyList()
        }
    }

    private fun persist(servers: List<McpServer>) {
        AtomicFiles.writeText(file, AppJson.encodeToString(McpServerFile.serializer(), McpServerFile(servers = servers)))
    }

    private fun tokenKey(id: String): String = "mcp_token_$id"

    fun token(id: String): String? = secure.get(tokenKey(id))?.takeIf { it.isNotBlank() }

    suspend fun add(
        name: String,
        url: String,
        token: String? = null,
        origin: String = "manual",
        sourcePackage: String? = null
    ): AddServerResult = mutex.withLock {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return@withLock AddServerResult.Failure("请填写服务器名称")
        val cleanUrl = UrlPolicy.normalizeExact(url)
        val urlError = UrlPolicy.validate(cleanUrl, allowQuery = true)
        if (urlError != null) return@withLock AddServerResult.Failure(urlError)

        val current = _servers.value
        if (current.any { sameUrl(it.url, cleanUrl) }) {
            return@withLock AddServerResult.Failure("该 MCP 服务器已存在")
        }
        var id = idGenerator()
        while (current.any { it.id == id }) id = idGenerator()
        if (!token.isNullOrBlank()) secure.put(tokenKey(id), token.trim())

        val server = McpServer(
            id = id,
            name = cleanName.take(40),
            url = cleanUrl,
            enabled = true,
            origin = origin,
            sourcePackage = sourcePackage
        )
        val updated = current + server
        persist(updated)
        _servers.value = updated
        AddServerResult.Success(server)
    }

    suspend fun remove(id: String): Boolean = mutex.withLock {
        val current = _servers.value
        if (current.none { it.id == id }) return@withLock false
        secure.remove(tokenKey(id))
        val updated = current.filterNot { it.id == id }
        persist(updated)
        _servers.value = updated
        true
    }

    suspend fun setEnabled(id: String, enabled: Boolean): Boolean = mutate(id) { server ->
        server.copy(enabled = enabled, connected = if (enabled) server.connected else false)
    }

    suspend fun updateRuntime(
        id: String,
        connected: Boolean,
        tools: List<McpTool>? = null,
        error: String? = null
    ): Boolean = mutate(id) { server ->
        server.copy(
            connected = connected,
            tools = tools ?: server.tools,
            lastError = error?.take(200),
            lastConnectedAt = if (connected) clock() else server.lastConnectedAt
        )
    }

    private suspend fun mutate(id: String, transform: (McpServer) -> McpServer): Boolean = mutex.withLock {
        val current = _servers.value
        val index = current.indexOfFirst { it.id == id }
        if (index < 0) return@withLock false
        val updated = current.toMutableList()
        updated[index] = transform(updated[index])
        val list = updated.toList()
        persist(list)
        _servers.value = list
        true
    }

    companion object {
        /** URL 判重：忽略首尾空白、末尾斜杠与大小写差异。 */
        fun sameUrl(a: String, b: String): Boolean =
            UrlPolicy.normalizeExact(a).trimEnd('/').equals(
                UrlPolicy.normalizeExact(b).trimEnd('/'),
                ignoreCase = true
            )
    }
}
