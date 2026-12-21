package com.aitouchingworld.app.domain

import kotlinx.serialization.Serializable

@Serializable
data class SensorStat(
    val type: String,
    val name: String,
    val sampleCount: Int,
    val min: List<Float>,
    val max: List<Float>,
    val avg: List<Float>,
    val last: List<Float>,
    val unit: String? = null
)

@Serializable
data class SkippedSensor(
    val name: String,
    val type: String,
    val reason: String
)

@Serializable
data class SensorSnapshot(
    val totalCount: Int = 0,
    val registeredCount: Int = 0,
    val stats: List<SensorStat> = emptyList(),
    val skipped: List<SkippedSensor> = emptyList()
)

@Serializable
data class LocationInfo(
    val available: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float? = null,
    val altitude: Double? = null,
    val speed: Double? = null,
    val provider: String? = null,
    val timestampMs: Long? = null,
    val address: String? = null,
    val note: String? = null
)

@Serializable
data class EnvironmentInfo(
    val localTimeIso: String = "",
    val epochMs: Long = 0L,
    val weekday: String = "",
    val timeZoneId: String = "",
    val timeBucket: String = "",
    val batteryPercent: Int? = null,
    val charging: Boolean? = null,
    val networkType: String = "未知",
    val isWifi: Boolean = false
)

@Serializable
data class ObservationContext(
    val capturedAtMs: Long,
    val durationMs: Long,
    val environment: EnvironmentInfo,
    val location: LocationInfo,
    val sensors: SensorSnapshot,
    val audioIncluded: Boolean,
    val audioNote: String? = null,
    val frameCount: Int = 0,
    /** `asr_transcript` / `audio_description` when a dedicated audio-analysis stage produced [audioAnalysis]. */
    val audioAnalysisKind: String? = null,
    /** Transcript or sound description returned by the audio-analysis model (untrusted data). */
    val audioAnalysis: String? = null
)

data class SensorMeta(
    val name: String,
    val vendor: String,
    val type: Int,
    val typeString: String,
    val version: Int,
    val maxRange: Float,
    val resolution: Float,
    val power: Float,
    val minDelay: Int,
    val wakeUp: Boolean,
    val reportingMode: String,
    val permissionHint: String?
)
