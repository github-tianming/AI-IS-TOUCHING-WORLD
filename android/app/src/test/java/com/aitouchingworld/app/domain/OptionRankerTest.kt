package com.aitouchingworld.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptionRankerTest {

    private fun option(ref: String, confidence: Double? = null, title: String = ref) =
        AnalysisOption(
            ref = ref,
            title = title,
            subtitle = "",
            reason = "理由",
            confidence = confidence,
            arguments = null
        )

    private fun stats(ref: String, offered: Int, selected: Int) =
        ActionStats(ref = ref, offered = offered, selected = selected, lastSelectedAt = null)

    private fun profile(vararg items: ActionStats) = MemoryProfile(
        totalRecords = items.size,
        selectedCount = items.sumOf { it.selected },
        stats = items.associateBy { it.ref },
        recentSelected = emptyList(),
        topActions = emptyList(),
        promptText = ""
    )

    @Test
    fun preferenceMovesPreferredOptionToTop() {
        val options = listOf(
            option("B", 0.8),
            option("A", 0.8),
            option("C", 0.6)
        )
        val memory = profile(
            stats("A", offered = 4, selected = 4),
            stats("B", offered = 4, selected = 0)
        )
        val ranked = OptionRanker.rank(options, memory)
        assertEquals(listOf("A", "B", "C"), ranked.map { it.ref })
        assertTrue(ranked[0].memoryBoosted)
        assertEquals(4, ranked[0].memoryCount)
        assertFalse(ranked[1].memoryBoosted)
        assertEquals(0, ranked[1].memoryCount)
        // A: 0.8 + 0.3 * ((4+1)/(4+2)*2-1) = 0.8 + 0.3 * 0.6667 = 1.0
        assertEquals(1.0, ranked[0].finalScore, 1e-6)
        // B: 0.8 + 0.3 * ((0+1)/(4+2)*2-1) = 0.8 - 0.2 = 0.6; ties with C (0.6) keep original order B before C
        assertEquals(0.6, ranked[1].finalScore, 1e-6)
        assertEquals(0.6, ranked[2].finalScore, 1e-6)
        // Option set is unchanged.
        assertEquals(setOf("A", "B", "C"), ranked.map { it.ref }.toSet())
    }

    @Test
    fun historyShorterThanTwoOffersDoesNotRerankOrBadge() {
        val options = listOf(
            option("B", 0.8),
            option("A", 0.8),
            option("C", 0.6)
        )
        val memory = profile(
            stats("A", offered = 1, selected = 1),
            stats("B", offered = 1, selected = 0),
            stats("C", offered = 1, selected = 0)
        )
        val ranked = OptionRanker.rank(options, memory)
        assertEquals(listOf("B", "A", "C"), ranked.map { it.ref })
        assertTrue(ranked.none { it.memoryBoosted })
        assertEquals(0, ranked[0].memoryCount)
    }

    @Test
    fun missingConfidenceFallsBackToOriginalOrderWeights() {
        val options = listOf(option("X"), option("Y"), option("Z"))
        val ranked = OptionRanker.rank(options, profile())
        assertEquals(listOf("X", "Y", "Z"), ranked.map { it.ref })
        assertEquals(1.0, ranked[0].finalScore, 1e-6)
        assertEquals(0.9, ranked[1].finalScore, 1e-6)
        assertEquals(0.8, ranked[2].finalScore, 1e-6)
    }

    @Test
    fun missingConfidenceCanBeOvertakenByHistory() {
        val options = listOf(option("X"), option("Y"))
        val memory = profile(stats("Y", offered = 2, selected = 2))
        val ranked = OptionRanker.rank(options, memory)
        // Y: 0.9 + 0.3 * ((2+1)/(2+2)*2-1) = 0.9 + 0.3 * 0.5 = 1.05 > X 1.0
        assertEquals("Y", ranked[0].ref)
        assertTrue(ranked[0].memoryBoosted)
        assertEquals(2, ranked[0].memoryCount)
    }

    @Test
    fun padsWithRecordOnlyFallbackUpToThree() {
        val options = listOf(option("app:alipay_metro", 0.9))
        val ranked = OptionRanker.rank(options, profile())
        assertEquals(3, ranked.size)
        assertEquals("app:alipay_metro", ranked[0].ref)
        assertFalse(ranked[0].isFallback)
        assertEquals(LOCAL_RECORD_ONLY, ranked[1].ref)
        assertEquals("只记下这一刻", ranked[1].option.title)
        assertTrue(ranked[1].isFallback)
        assertTrue(ranked[2].isFallback)
        assertEquals(LOCAL_RECORD_ONLY, ranked[2].ref)
    }

    @Test
    fun zeroLegalOptionsYieldsThreeFallbackCards() {
        val ranked = OptionRanker.rank(emptyList(), profile())
        assertEquals(3, ranked.size)
        assertTrue(ranked.all { it.isFallback })
        assertTrue(ranked.all { it.ref == LOCAL_RECORD_ONLY })
    }

    @Test
    fun fallbackNeverOutranksLegalOptionsEvenWithLocalHistory() {
        val options = listOf(option("app:alipay", 0.1))
        val memory = profile(stats(LOCAL_RECORD_ONLY, offered = 50, selected = 50))
        val ranked = OptionRanker.rank(options, memory)
        assertEquals("app:alipay", ranked[0].ref)
        assertFalse(ranked[0].isFallback)
        assertTrue(ranked.drop(1).all { it.isFallback })
    }

    @Test
    fun capsAtThreeDistinctOptions() {
        val options = listOf(
            option("A", 0.9),
            option("A", 0.8),
            option("B", 0.7),
            option("C", 0.6),
            option("D", 0.5)
        )
        val ranked = OptionRanker.rank(options, profile())
        assertEquals(3, ranked.size)
        assertEquals(listOf("A", "B", "C"), ranked.map { it.ref })
    }
}
