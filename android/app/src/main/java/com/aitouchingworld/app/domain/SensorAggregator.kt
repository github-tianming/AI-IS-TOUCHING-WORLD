package com.aitouchingworld.app.domain

import kotlin.math.max
import kotlin.math.min

class SensorAccumulator(
    val type: String,
    val name: String,
    val unit: String? = null
) {
    private var count = 0
    private var minValues: DoubleArray? = null
    private var maxValues: DoubleArray? = null
    private var sumValues: DoubleArray? = null
    private var lastValues: DoubleArray? = null

    @Synchronized
    fun add(values: FloatArray) {
        if (values.isEmpty()) return
        val doubles = DoubleArray(values.size) { values[it].toDouble() }
        val currentMin = minValues
        if (currentMin == null) {
            minValues = doubles.copyOf()
            maxValues = doubles.copyOf()
            sumValues = DoubleArray(doubles.size)
            lastValues = doubles.copyOf()
        } else if (currentMin.size != doubles.size) {
            minValues = resize(currentMin, doubles, true)
            maxValues = resize(maxValues!!, doubles, false)
            sumValues = resizeSum(sumValues!!, doubles.size)
            lastValues = doubles.copyOf()
        }
        val n = doubles.size
        for (i in 0 until n) {
            minValues!![i] = min(minValues!![i], doubles[i])
            maxValues!![i] = max(maxValues!![i], doubles[i])
            sumValues!![i] += doubles[i]
        }
        lastValues = doubles.copyOf()
        count++
    }

    private fun resize(old: DoubleArray, sample: DoubleArray, takeMin: Boolean): DoubleArray {
        val out = DoubleArray(sample.size)
        for (i in out.indices) {
            out[i] = when {
                i < old.size -> old[i]
                takeMin -> sample[i]
                else -> sample[i]
            }
        }
        return out
    }

    private fun resizeSum(old: DoubleArray, newSize: Int): DoubleArray = old.copyOf(newSize)

    @Synchronized
    fun sampleCount(): Int = count

    @Synchronized
    fun toStat(): SensorStat? {
        if (count == 0) return null
        val mins = minValues ?: return null
        val maxs = maxValues ?: return null
        val sums = sumValues ?: return null
        val lasts = lastValues ?: return null
        return SensorStat(
            type = type,
            name = name,
            sampleCount = count,
            min = mins.map { it.toFloat() },
            max = maxs.map { it.toFloat() },
            avg = sums.map { (it / count).toFloat() },
            last = lasts.map { it.toFloat() },
            unit = unit
        )
    }
}

object SensorAggregator {
    fun snapshot(
        accumulators: List<SensorAccumulator>,
        skipped: List<SkippedSensor>,
        totalCount: Int,
        registeredCount: Int
    ): SensorSnapshot {
        val stats = accumulators.mapNotNull { it.toStat() }
            .sortedWith(compareByDescending<SensorStat> { it.sampleCount }.thenBy { it.type }.thenBy { it.name })
        return SensorSnapshot(
            totalCount = totalCount,
            registeredCount = registeredCount,
            stats = stats,
            skipped = skipped.sortedWith(compareBy<SkippedSensor> { it.type }.thenBy { it.name })
        )
    }
}

object SensorUnits {
    fun unitFor(typeString: String): String? {
        val t = typeString.lowercase()
        return when {
            "accelerometer" in t || "linear_acceleration" in t || "gravity" in t -> "m/s²"
            "gyroscope" in t || t.endsWith("gyroscope") || t.endsWith("gyroscope_uncalibrated") -> "rad/s"
            "magnetic_field" in t || "geomagnetic" in t -> "µT"
            "rotation_vector" in t || "orientation" in t -> "rad"
            "light" in t -> "lx"
            "pressure" in t -> "hPa"
            "ambient_temperature" in t -> "°C"
            "relative_humidity" in t -> "%"
            "step_counter" in t || "step_detector" in t -> "步"
            "heart_rate" in t || "heart_beat" in t -> "bpm"
            "sound_level" in t -> "dB"
            else -> null
        }
    }
}
