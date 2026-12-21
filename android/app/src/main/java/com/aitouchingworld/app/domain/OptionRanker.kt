package com.aitouchingworld.app.domain

object OptionRanker {
    private const val PREFERENCE_WEIGHT = 0.3

    /**
     * Applies a light preference boost to model-proposed options and pads with
     * [LOCAL_RECORD_ONLY] fallback cards until there are exactly three options.
     * Fallback cards never take part in re-ranking and are always appended last.
     */
    fun rank(options: List<AnalysisOption>, profile: MemoryProfile): List<RankedOption> {
        val distinct = options.distinctBy { it.ref }.take(3)
        val scored = distinct.mapIndexed { index, option ->
            val confidence = option.confidence
                ?.takeIf { it.isFinite() }
                ?.coerceIn(0.0, 1.0)
                ?: (1.0 - index * 0.1)
            val stat = profile.stats[option.ref]
            val preference = if (stat != null && stat.hasEnoughHistory) stat.preference else 0.0
            Scored(option, index, confidence + PREFERENCE_WEIGHT * preference, stat)
        }.sortedWith(compareByDescending<Scored> { it.score }.thenBy { it.index })

        val result = scored.map { item ->
            val stat = item.stat
            val boosted = stat != null && stat.hasEnoughHistory && stat.preference > 0.0 && stat.selected > 0
            RankedOption(
                option = item.option,
                originalIndex = item.index,
                finalScore = item.score,
                memoryCount = stat?.selected ?: 0,
                memoryBoosted = boosted,
                isFallback = false
            )
        }.toMutableList()

        var fallbackIndex = distinct.size
        while (result.size < 3) {
            result.add(
                RankedOption(
                    option = FallbackOptions.recordOnly(),
                    originalIndex = fallbackIndex++,
                    finalScore = 0.0,
                    memoryCount = 0,
                    memoryBoosted = false,
                    isFallback = true
                )
            )
        }
        return result.take(3)
    }

    private data class Scored(
        val option: AnalysisOption,
        val index: Int,
        val score: Double,
        val stat: ActionStats?
    )
}
