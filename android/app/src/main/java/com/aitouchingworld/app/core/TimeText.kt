package com.aitouchingworld.app.core

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object TimeText {
    private val ISO_OFFSET = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")
    private val WEEKDAYS = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")

    fun isoOffset(epochMs: Long, zone: ZoneId): String =
        OffsetDateTime.ofInstant(Instant.ofEpochMilli(epochMs), zone).format(ISO_OFFSET)

    fun weekday(epochMs: Long, zone: ZoneId): String {
        val day = Instant.ofEpochMilli(epochMs).atZone(zone).dayOfWeek.value
        return WEEKDAYS[day - 1]
    }

    fun timeBucket(hour: Int): String = when (hour) {
        in 5..10 -> "早上"
        in 11..13 -> "中午"
        in 14..16 -> "下午"
        in 17..20 -> "傍晚"
        in 21..22 -> "晚上"
        else -> "深夜"
    }

    fun timeBucket(epochMs: Long, zone: ZoneId): String =
        timeBucket(Instant.ofEpochMilli(epochMs).atZone(zone).hour)

    fun shortClock(epochMs: Long): String {
        val zdt = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
        return "%02d-%02d %02d:%02d".format(zdt.monthValue, zdt.dayOfMonth, zdt.hour, zdt.minute)
    }
}
