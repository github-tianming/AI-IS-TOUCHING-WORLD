package com.aitouchingworld.app.platform

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import androidx.core.content.ContextCompat
import com.aitouchingworld.app.domain.SensorAccumulator
import com.aitouchingworld.app.domain.SensorAggregator
import com.aitouchingworld.app.domain.SensorMeta
import com.aitouchingworld.app.domain.SensorSnapshot
import com.aitouchingworld.app.domain.SensorUnits
import com.aitouchingworld.app.domain.SkippedSensor

class SensorCollector(context: Context) {
    private val appContext = context.applicationContext
    private val manager: SensorManager? =
        appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    fun listSensors(): List<SensorMeta> = rawSensors().map { toMeta(it) }

    private fun rawSensors(): List<Sensor> =
        runCatching { manager?.getSensorList(Sensor.TYPE_ALL) }.getOrNull().orEmpty()

    fun startSampling(): SensorSamplingSession {
        val sensors = rawSensors()
        val skipped = ArrayList<SkippedSensor>()
        val thread = HandlerThread("aitw-sensor-sampling").also { it.start() }
        val handler = Handler(thread.looper)
        val registrations = ArrayList<Pair<Sensor, SensorEventListener>>()
        val accumulators = ArrayList<SensorAccumulator>()
        var registered = 0

        for (sensor in sensors) {
            val typeName = typeName(sensor)
            val accumulator = SensorAccumulator(typeName, sensor.name, SensorUnits.unitFor(typeName))
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    accumulator.add(event.values)
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            try {
                val ok = manager?.registerListener(
                    listener,
                    sensor,
                    SensorManager.SENSOR_DELAY_GAME,
                    handler
                ) == true
                if (ok) {
                    registrations.add(sensor to listener)
                    accumulators.add(accumulator)
                    registered++
                } else {
                    skipped.add(SkippedSensor(sensor.name, typeName, "系统拒绝注册该传感器"))
                }
            } catch (e: SecurityException) {
                skipped.add(SkippedSensor(sensor.name, typeName, permissionSkipReason(sensor.type)))
            } catch (e: Exception) {
                skipped.add(SkippedSensor(sensor.name, typeName, "注册失败：${e.message.orEmpty().take(40)}"))
            }
        }
        return SensorSamplingSession(
            manager = manager,
            registrations = registrations,
            accumulators = accumulators,
            skipped = skipped,
            thread = thread,
            totalCount = sensors.size,
            registeredCount = registered
        )
    }

    private fun typeName(sensor: Sensor): String {
        val fromPlatform = runCatching { sensor.stringType }.getOrNull()
        return fromPlatform?.takeIf { it.isNotBlank() } ?: "android.sensor.type_${sensor.type}"
    }

    private fun permissionHint(sensor: Sensor): String? = when (sensor.type) {
        Sensor.TYPE_HEART_RATE, Sensor.TYPE_HEART_BEAT -> {
            if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.BODY_SENSORS) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                null
            } else {
                "需要身体传感器权限"
            }
        }
        Sensor.TYPE_STEP_COUNTER, Sensor.TYPE_STEP_DETECTOR -> "需要活动识别权限（未申请）"
        else -> null
    }

    private fun permissionSkipReason(type: Int): String = when (type) {
        Sensor.TYPE_HEART_RATE, Sensor.TYPE_HEART_BEAT -> "需要身体传感器权限（未授予）"
        Sensor.TYPE_STEP_COUNTER, Sensor.TYPE_STEP_DETECTOR -> "需要活动识别权限（未授予）"
        else -> "缺少运行时权限"
    }

    private fun toMeta(sensor: Sensor): SensorMeta {
        val typeName = typeName(sensor)
        val reportingMode = when (sensor.reportingMode) {
            Sensor.REPORTING_MODE_CONTINUOUS -> "连续"
            Sensor.REPORTING_MODE_ON_CHANGE -> "变化时"
            Sensor.REPORTING_MODE_ONE_SHOT -> "单次"
            Sensor.REPORTING_MODE_SPECIAL_TRIGGER -> "特殊触发"
            else -> "未知"
        }
        return SensorMeta(
            name = sensor.name,
            vendor = sensor.vendor,
            type = sensor.type,
            typeString = typeName,
            version = sensor.version,
            maxRange = sensor.maximumRange,
            resolution = sensor.resolution,
            power = sensor.power,
            minDelay = sensor.minDelay,
            wakeUp = sensor.isWakeUpSensor,
            reportingMode = reportingMode,
            permissionHint = permissionHint(sensor)
        )
    }
}

class SensorSamplingSession internal constructor(
    private val manager: SensorManager?,
    private val registrations: List<Pair<Sensor, SensorEventListener>>,
    private val accumulators: List<SensorAccumulator>,
    private val skipped: List<SkippedSensor>,
    private val thread: HandlerThread,
    private val totalCount: Int,
    private val registeredCount: Int
) {
    private val lock = Any()
    private var snapshot: SensorSnapshot? = null

    /** Unregisters every listener and returns the aggregated window snapshot. Idempotent. */
    fun stop(): SensorSnapshot = synchronized(lock) {
        snapshot ?: buildSnapshot().also { snapshot = it }
    }

    private fun buildSnapshot(): SensorSnapshot {
        for ((sensor, listener) in registrations) {
            runCatching { manager?.unregisterListener(listener, sensor) }
        }
        runCatching { thread.quitSafely() }
        return SensorAggregator.snapshot(accumulators, skipped, totalCount, registeredCount)
    }
}
