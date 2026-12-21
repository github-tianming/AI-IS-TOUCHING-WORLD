package com.aitouchingworld.app.domain

import com.aitouchingworld.app.core.TimeText
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnvironmentSamplerTest {

    private fun epochOf(year: Int, month: Int, day: Int, hour: Int, minute: Int, zone: ZoneId): Long =
        ZonedDateTime.of(year, month, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun composesIsoOffsetWeekdayAndTimeBucket() {
        val zone = ZoneId.of("Asia/Shanghai")
        val epoch = epochOf(2026, 7, 26, 12, 30, zone)
        val info = EnvironmentComposer.compose(
            nowMs = epoch,
            zone = zone,
            batteryPercent = 66,
            charging = false,
            networkType = "Wi-Fi",
            isWifi = true
        )
        assertEquals("2026-07-26T12:30:00+08:00", info.localTimeIso)
        assertEquals(epoch, info.epochMs)
        assertEquals("星期日", info.weekday)
        assertEquals("Asia/Shanghai", info.timeZoneId)
        assertEquals("中午", info.timeBucket)
        assertEquals(66, info.batteryPercent)
        assertEquals(false, info.charging)
        assertEquals("Wi-Fi", info.networkType)
        assertTrue(info.isWifi)
    }

    @Test
    fun timeBucketsCoverDayPhases() {
        assertEquals("深夜", TimeText.timeBucket(2))
        assertEquals("早上", TimeText.timeBucket(7))
        assertEquals("中午", TimeText.timeBucket(11))
        assertEquals("下午", TimeText.timeBucket(15))
        assertEquals("傍晚", TimeText.timeBucket(18))
        assertEquals("晚上", TimeText.timeBucket(22))
        assertEquals("深夜", TimeText.timeBucket(23))
    }

    @Test
    fun weekdayCoversAllSevenDays() {
        val zone = ZoneId.of("Asia/Shanghai")
        val expected = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")
        for (day in 20..26) {
            val epoch = epochOf(2026, 7, day, 9, 0, zone)
            assertEquals(expected[day - 20], TimeText.weekday(epoch, zone))
        }
    }

    @Test
    fun daylightSavingOffsetIsRespected() {
        val zone = ZoneId.of("America/New_York")
        val summer = epochOf(2026, 7, 26, 9, 0, zone)
        val winter = epochOf(2026, 1, 15, 9, 0, zone)
        assertTrue(TimeText.isoOffset(summer, zone).endsWith("-04:00"))
        assertTrue(TimeText.isoOffset(winter, zone).endsWith("-05:00"))
    }

    @Test
    fun batteryPercentIsClampedAndNullableValuesSurvive() {
        val zone = ZoneId.of("UTC")
        val epoch = epochOf(2026, 7, 26, 9, 0, zone)
        val clamped = EnvironmentComposer.compose(epoch, zone, 150, null, "蜂窝网络", false)
        assertEquals(100, clamped.batteryPercent)
        assertEquals(null, clamped.charging)
        assertFalse(clamped.isWifi)
        val missing = EnvironmentComposer.compose(epoch, zone, null, true, "离线", false)
        assertEquals(null, missing.batteryPercent)
        assertEquals("离线", missing.networkType)
    }

    @Test
    fun shortClockFormatsMonthDayHourMinute() {
        val zone = ZoneId.systemDefault()
        val epoch = epochOf(2026, 7, 26, 8, 5, zone)
        assertEquals("07-26 08:05", TimeText.shortClock(epoch))
    }
}
