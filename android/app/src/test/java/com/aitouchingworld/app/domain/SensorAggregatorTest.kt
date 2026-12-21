package com.aitouchingworld.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorAggregatorTest {

    @Test
    fun accumulatesCountMinMaxAvgLastAcrossAxes() {
        val acc = SensorAccumulator("accelerometer", "加速计", "m/s²")
        acc.add(floatArrayOf(1f, -2f, 0.5f))
        acc.add(floatArrayOf(3f, 0f, -1.5f))
        acc.add(floatArrayOf(2f, 4f, 2.5f))
        val stat = acc.toStat()!!
        assertEquals("accelerometer", stat.type)
        assertEquals("加速计", stat.name)
        assertEquals(3, stat.sampleCount)
        assertEquals(listOf(1f, -2f, -1.5f), stat.min)
        assertEquals(listOf(3f, 4f, 2.5f), stat.max)
        assertEquals(listOf(2f, 2f / 3f, 0.5f), stat.avg)
        assertEquals(listOf(2f, 4f, 2.5f), stat.last)
        assertEquals("m/s²", stat.unit)
    }

    @Test
    fun singleSampleHasIdenticalMinMaxAvgLast() {
        val acc = SensorAccumulator("light", "光线", "lx")
        acc.add(floatArrayOf(120f))
        val stat = acc.toStat()!!
        assertEquals(1, stat.sampleCount)
        assertEquals(listOf(120f), stat.min)
        assertEquals(listOf(120f), stat.max)
        assertEquals(listOf(120f), stat.avg)
        assertEquals(listOf(120f), stat.last)
    }

    @Test
    fun emptyAccumulatorProducesNoStat() {
        val acc = SensorAccumulator("gyroscope", "陀螺仪")
        assertEquals(0, acc.sampleCount())
        assertNull(acc.toStat())
    }

    @Test
    fun snapshotAggregatesSortsAndKeepsSkippedList() {
        val a = SensorAccumulator("accelerometer", "加速计")
        a.add(floatArrayOf(1f))
        val b = SensorAccumulator("light", "光线")
        b.add(floatArrayOf(10f))
        b.add(floatArrayOf(20f))
        val empty = SensorAccumulator("pressure", "气压")
        val skipped = listOf(
            SkippedSensor("心率", "heart_rate", "需要身体传感器权限（未授予）"),
            SkippedSensor("计步器", "step_counter", "需要活动识别权限（未授予）")
        )
        val snapshot = SensorAggregator.snapshot(
            accumulators = listOf(a, empty, b),
            skipped = skipped,
            totalCount = 5,
            registeredCount = 3
        )
        assertEquals(5, snapshot.totalCount)
        assertEquals(3, snapshot.registeredCount)
        assertEquals(2, snapshot.stats.size)
        // Higher sample count first.
        assertEquals("light", snapshot.stats[0].type)
        assertEquals("accelerometer", snapshot.stats[1].type)
        assertEquals(2, snapshot.skipped.size)
        assertEquals(listOf("heart_rate", "step_counter"), snapshot.skipped.map { it.type })
    }

    @Test
    fun snapshotWithNoSensorsIsEmptyButValid() {
        val snapshot = SensorAggregator.snapshot(emptyList(), emptyList(), totalCount = 0, registeredCount = 0)
        assertTrue(snapshot.stats.isEmpty())
        assertTrue(snapshot.skipped.isEmpty())
        assertEquals(0, snapshot.totalCount)
    }

    @Test
    fun unitLookupCoversCommonSensorTypes() {
        assertEquals("m/s²", SensorUnits.unitFor("android.sensor.accelerometer"))
        assertEquals("rad/s", SensorUnits.unitFor("android.sensor.gyroscope"))
        assertEquals("µT", SensorUnits.unitFor("android.sensor.magnetic_field"))
        assertEquals("lx", SensorUnits.unitFor("android.sensor.light"))
        assertEquals("hPa", SensorUnits.unitFor("android.sensor.pressure"))
        assertEquals("°C", SensorUnits.unitFor("android.sensor.ambient_temperature"))
        assertEquals("%", SensorUnits.unitFor("android.sensor.relative_humidity"))
        assertEquals("bpm", SensorUnits.unitFor("android.sensor.heart_rate"))
        assertEquals("步", SensorUnits.unitFor("android.sensor.step_counter"))
        assertEquals("dB", SensorUnits.unitFor("android.sensor.sound_level"))
        assertNull(SensorUnits.unitFor("android.sensor.unknown_type"))
    }
}
