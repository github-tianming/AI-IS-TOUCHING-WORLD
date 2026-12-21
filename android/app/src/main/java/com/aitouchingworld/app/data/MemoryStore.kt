package com.aitouchingworld.app.data

import com.aitouchingworld.app.core.AppJson
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import java.io.File

class MemoryStore(
    private val file: File,
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxRecords: Int = 200
) {
    private val mutex = Mutex()
    private val _data = MutableStateFlow(loadInitial())
    val data: StateFlow<MemoryFile> = _data.asStateFlow()

    fun snapshot(): MemoryFile = _data.value

    private fun loadInitial(): MemoryFile {
        if (!file.exists()) return MemoryFile()
        return try {
            AppJson.decodeFromString(MemoryFile.serializer(), file.readText(Charsets.UTF_8))
        } catch (e: Exception) {
            runCatching {
                file.copyTo(File(file.parentFile, "memory.corrupt.json"), overwrite = true)
            }
            MemoryFile()
        }
    }

    private fun persist(records: List<MemoryRecord>) {
        AtomicFiles.writeText(file, AppJson.encodeToString(MemoryFile.serializer(), MemoryFile(records = records)))
    }

    suspend fun recordOffered(
        sessionId: String,
        sceneTitle: String,
        sceneSummary: String,
        sceneTags: List<String>,
        timeBucket: String,
        locationLabel: String,
        networkType: String,
        options: List<MemoryOption>,
        createdAt: Long = clock()
    ): Boolean = mutex.withLock {
        val current = _data.value
        if (current.records.any { it.id == sessionId }) return@withLock false
        val record = MemoryRecord(
            id = sessionId,
            createdAt = createdAt,
            sceneTitle = sceneTitle.take(80),
            sceneSummary = sceneSummary.take(400),
            sceneTags = sceneTags.take(6),
            timeBucket = timeBucket,
            locationLabel = locationLabel.take(120),
            networkType = networkType,
            options = options.take(3)
        )
        val updated = (listOf(record) + current.records).take(maxRecords)
        persist(updated)
        _data.value = MemoryFile(records = updated)
        true
    }

    suspend fun recordSelection(sessionId: String, selectedRef: String, selectedTitle: String): Boolean =
        mutateRecord(sessionId) { record ->
            record.copy(selectedRef = selectedRef, selectedTitle = selectedTitle.take(60))
        }

    suspend fun recordExecution(sessionId: String, kind: String, success: Boolean, message: String): Boolean =
        mutateRecord(sessionId) { record ->
            record.copy(
                execution = ExecutionRecord(
                    kind = kind,
                    success = success,
                    message = message.take(160)
                )
            )
        }

    private suspend fun mutateRecord(
        sessionId: String,
        transform: (MemoryRecord) -> MemoryRecord
    ): Boolean = mutex.withLock {
        val current = _data.value
        val index = current.records.indexOfFirst { it.id == sessionId }
        if (index < 0) return@withLock false
        val updated = current.records.toMutableList()
        updated[index] = transform(updated[index])
        val list = updated.toList()
        persist(list)
        _data.value = MemoryFile(records = list)
        true
    }

    suspend fun clear() = mutex.withLock {
        runCatching { if (file.exists()) file.delete() }
        runCatching { File(file.parentFile, file.name + ".tmp").delete() }
        _data.value = MemoryFile()
    }
}
