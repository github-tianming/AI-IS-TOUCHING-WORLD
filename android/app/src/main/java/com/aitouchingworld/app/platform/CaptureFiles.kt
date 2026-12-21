package com.aitouchingworld.app.platform

import com.aitouchingworld.app.domain.EnvironmentInfo
import com.aitouchingworld.app.domain.LocationInfo
import com.aitouchingworld.app.domain.SensorSnapshot
import java.io.File

/** The in-memory bundle produced by a finished recording, before frame/audio extraction. */
data class RawCapture(
    val sessionId: String,
    val cacheDir: File,
    val clipFile: File,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val sensorSnapshot: SensorSnapshot,
    val location: LocationInfo,
    val environment: EnvironmentInfo
)

object CaptureFiles {
    const val MAX_AGE_MS: Long = 24L * 60L * 60L * 1000L

    fun root(cacheDir: File): File = File(cacheDir, "captures")

    fun createSessionDir(cacheDir: File, sessionId: String): File {
        val dir = File(root(cacheDir), sessionId)
        dir.mkdirs()
        return dir
    }

    fun clipFile(sessionDir: File): File = File(sessionDir, "clip.mp4")

    /** Deletes capture directories older than [maxAgeMs] and returns how many were removed. */
    fun cleanupExpired(cacheDir: File, nowMs: Long, maxAgeMs: Long = MAX_AGE_MS): Int {
        val dirs = root(cacheDir).listFiles() ?: return 0
        var removed = 0
        for (dir in dirs) {
            if (nowMs - dir.lastModified() > maxAgeMs) {
                deleteRecursively(dir)
                removed++
            }
        }
        return removed
    }

    fun deleteRecursively(target: File) {
        if (target.isDirectory) {
            target.listFiles()?.forEach { child -> deleteRecursively(child) }
        }
        runCatching { target.delete() }
    }
}
