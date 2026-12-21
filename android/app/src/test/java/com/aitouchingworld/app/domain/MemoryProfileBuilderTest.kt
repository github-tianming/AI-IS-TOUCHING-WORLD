package com.aitouchingworld.app.domain

import com.aitouchingworld.app.data.MemoryOption
import com.aitouchingworld.app.data.MemoryRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryProfileBuilderTest {

    private fun option(ref: String, title: String = ref, fallback: Boolean = false) =
        MemoryOption(ref = ref, title = title, subtitle = "", isFallback = fallback)

    private fun record(
        id: String,
        createdAt: Long,
        offered: List<MemoryOption>,
        selectedRef: String? = null,
        selectedTitle: String? = null,
        sceneTitle: String = "场景",
        timeBucket: String = "中午"
    ) = MemoryRecord(
        id = id,
        createdAt = createdAt,
        sceneTitle = sceneTitle,
        sceneSummary = "摘要",
        sceneTags = listOf("标签"),
        timeBucket = timeBucket,
        locationLabel = "位置未知",
        networkType = "Wi-Fi",
        options = offered,
        selectedRef = selectedRef,
        selectedTitle = selectedTitle,
        execution = null
    )

    @Test
    fun emptyHistoryUsesFixedPromptAndNoStats() {
        val profile = MemoryProfileBuilder.build(emptyList())
        assertEquals(0, profile.totalRecords)
        assertEquals(0, profile.selectedCount)
        assertTrue(profile.stats.isEmpty())
        assertTrue(profile.recentSelected.isEmpty())
        assertEquals("暂无历史选择，请仅依据本次感官与通用常识判断。", profile.promptText)
    }

    @Test
    fun buildsStatsAndSummaryFromHistory() {
        val meituan = option("app:meituan_home", "打开美团")
        val alipay = option("app:alipay_metro", "支付宝乘车码")
        val eleme = option("app:eleme_home", "打开饿了么")
        val records = listOf(
            record("r4", 4000, listOf(meituan, alipay, eleme), "app:meituan_home", "打开美团", "商场", "下午"),
            record("r3", 3000, listOf(meituan, alipay, eleme), "app:meituan_home", "打开美团", "商场", "下午"),
            record("r2", 2000, listOf(meituan, alipay, eleme), "app:meituan_home", "打开美团", "家", "中午"),
            record("r1", 1000, listOf(meituan, alipay), null, null, "家", "中午")
        )
        val profile = MemoryProfileBuilder.build(records)
        assertEquals(4, profile.totalRecords)
        assertEquals(3, profile.selectedCount)
        val stat = profile.stats.getValue("app:meituan_home")
        assertEquals(4, stat.offered)
        assertEquals(3, stat.selected)
        assertTrue(stat.hasEnoughHistory)
        assertEquals(((3 + 1.0) / (4 + 2.0)) * 2.0 - 1.0, stat.preference, 1e-9)
        assertEquals("app:meituan_home", profile.topActions.first().ref)
        assertEquals(3, profile.recentSelected.size)
        assertEquals("商场", profile.recentSelected.first().sceneTitle)
        assertEquals("app:meituan_home", profile.recentSelected.first().selectedRef)
        assertTrue(profile.promptText.contains("app:meituan_home"))
        assertTrue(profile.promptText.contains("3/4"))
        assertTrue(profile.promptText.contains("以本次为准"))
        assertTrue(profile.promptText.length <= MemoryProfileBuilder.MAX_PROMPT_CHARS)
    }

    @Test
    fun recentSelectionListIsClearestFirstAndCappedAtEight() {
        val o = option("app:alipay", "支付宝")
        val records = (1..12).map { i ->
            record("r$i", i * 1000L, listOf(o), "app:alipay", "支付宝", "场景$i", "晚上")
        }
        val profile = MemoryProfileBuilder.build(records)
        assertEquals(8, profile.recentSelected.size)
        assertEquals("场景12", profile.recentSelected.first().sceneTitle)
        assertEquals("场景5", profile.recentSelected.last().sceneTitle)
    }

    @Test
    fun fallbackAndLocalRefsAreIgnored() {
        val fallback = option(LOCAL_RECORD_ONLY, "只记下这一刻", fallback = true)
        val real = option("app:alipay", "支付宝")
        val records = listOf(
            record("r1", 1000, listOf(fallback, real), LOCAL_RECORD_ONLY, "只记下这一刻"),
            record("r2", 2000, listOf(fallback, real), "local:record_only", "只记下这一刻")
        )
        val profile = MemoryProfileBuilder.build(records)
        assertFalse(profile.stats.containsKey(LOCAL_RECORD_ONLY))
        assertFalse(profile.stats.containsKey("local:record_only"))
        assertTrue(profile.recentSelected.isEmpty())
        assertEquals(2, profile.stats.getValue("app:alipay").offered)
        // Selected count counts records with any selection, including local fallback.
        assertEquals(2, profile.selectedCount)
    }

    @Test
    fun duplicateOptionInSingleRecordCountsOnceAsOffered() {
        val o = option("app:alipay", "支付宝")
        val records = listOf(record("r1", 1000, listOf(o, o, o)))
        val profile = MemoryProfileBuilder.build(records)
        assertEquals(1, profile.stats.getValue("app:alipay").offered)
    }

    @Test
    fun recordsWithoutSelectionsUseEmptyHistoryPrompt() {
        val records = listOf(record("r1", 1000, listOf(option("app:alipay", "支付宝"))))
        val profile = MemoryProfileBuilder.build(records)
        assertTrue(profile.promptText.startsWith("暂无历史选择"))
        assertTrue(profile.promptText.contains("1 次触碰记录"))
        assertNotNull(profile.stats["app:alipay"])
    }

    @Test
    fun promptTextIsCappedAt1200Chars() {
        val longRef = "mcp:srv:tool_" + "x".repeat(60)
        val records = (1..80).map { i ->
            record(
                id = "r$i",
                createdAt = i * 1000L,
                offered = listOf(option(longRef)),
                selectedRef = longRef,
                selectedTitle = "非常长的标题".repeat(8),
                sceneTitle = "场景标题".repeat(8),
                timeBucket = "晚上"
            )
        }
        val profile = MemoryProfileBuilder.build(records)
        assertTrue(profile.promptText.length <= MemoryProfileBuilder.MAX_PROMPT_CHARS)
    }
}
