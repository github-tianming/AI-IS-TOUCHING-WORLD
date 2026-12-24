package com.aitouchingworld.app.data

import com.aitouchingworld.app.core.AppJson
import com.aitouchingworld.app.domain.SensorNote
import com.aitouchingworld.app.domain.SensorNotesFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import java.io.File

/** Small persistent cache of AI-generated Chinese explanations for unknown sensors. */
class SensorNoteStore(private val file: File) {
    private val mutex = Mutex()
    private val _notes = MutableStateFlow(loadInitial())
    val notes: StateFlow<Map<String, SensorNote>> = _notes.asStateFlow()

    fun snapshot(): Map<String, SensorNote> = _notes.value

    private fun loadInitial(): Map<String, SensorNote> {
        if (!file.exists()) return emptyMap()
        return try {
            val parsed = AppJson.decodeFromString(
                SensorNotesFile.serializer(),
                file.readText(Charsets.UTF_8)
            )
            parsed.notes.filter { it.key.isNotBlank() }.associateBy { it.key }
        } catch (e: Exception) {
            runCatching {
                file.copyTo(File(file.parentFile, "sensor_notes.corrupt.json"), overwrite = true)
            }
            emptyMap()
        }
    }

    private fun persist(notes: List<SensorNote>) {
        AtomicFiles.writeText(file, AppJson.encodeToString(SensorNotesFile.serializer(), SensorNotesFile(notes = notes)))
    }

    suspend fun putAll(newNotes: List<SensorNote>) = mutex.withLock {
        if (newNotes.isEmpty()) return@withLock
        val merged = _notes.value.toMutableMap()
        for (note in newNotes) merged[note.key] = note
        val list = merged.values.sortedBy { it.key }
        persist(list)
        _notes.value = merged
    }

    suspend fun clear() = mutex.withLock {
        runCatching { if (file.exists()) file.delete() }
        runCatching { File(file.parentFile, file.name + ".tmp").delete() }
        _notes.value = emptyMap()
    }
}
