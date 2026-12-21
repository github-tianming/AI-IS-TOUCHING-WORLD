package com.aitouchingworld.app.domain

import com.aitouchingworld.app.core.TimeText
import java.time.ZoneId

object EnvironmentComposer {
    fun compose(
        nowMs: Long,
        zone: ZoneId,
        batteryPercent: Int?,
        charging: Boolean?,
        networkType: String,
        isWifi: Boolean
    ): EnvironmentInfo = EnvironmentInfo(
        localTimeIso = TimeText.isoOffset(nowMs, zone),
        epochMs = nowMs,
        weekday = TimeText.weekday(nowMs, zone),
        timeZoneId = zone.id,
        timeBucket = TimeText.timeBucket(nowMs, zone),
        batteryPercent = batteryPercent?.coerceIn(0, 100),
        charging = charging,
        networkType = networkType,
        isWifi = isWifi
    )
}
