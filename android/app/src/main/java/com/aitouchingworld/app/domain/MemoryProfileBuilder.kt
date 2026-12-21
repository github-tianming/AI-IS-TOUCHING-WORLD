package com.aitouchingworld.app.domain

import com.aitouchingworld.app.data.MemoryRecord
import java.util.Locale

data class ActionStats(
    val ref: String,
    val offered: Int,
    val selected: Int,
    val lastSelectedAt: Long?
) {
    /** Smoothed preference score in (-1, 1). */
    val preference: Double
        get() = ((selected + 1.0) / (offered + 2.0)) * 2.0 - 1.0

    val hasEnoughHistory: Boolean get() = offered >= 2
}

data class RecentChoice(
    val sceneTitle: String,
    val selectedTitle: String,
    val selectedRef: String,
    val timeBucket: String,
    val createdAt: Long
)

data class MemoryProfile(
    val totalRecords: Int,
    val selectedCount: Int,
    val stats: Map<String, ActionStats>,
    val recentSelected: List<RecentChoice>,
    val topActions: List<ActionStats>,
    val promptText: String
)

object MemoryProfileBuilder {
    const val MAX_PROMPT_CHARS = 1200

    fun build(records: List<MemoryRecord>): MemoryProfile {
        val offered = mutableMapOf<String, Int>()
        val selected = mutableMapOf<String, Int>()
        val lastSelected = mutableMapOf<String, Long>()

        for (record in records) {
            val seen = mutableSetOf<String>()
            for (option in record.options) {
                if (option.isFallback || option.ref.startsWith("local:")) continue
                if (seen.add(option.ref)) offered.merge(option.ref, 1, Int::plus)
            }
            val chosen = record.selectedRef?.takeIf { it.isNotBlank() && !it.startsWith("local:") } ?: continue
            selected.merge(chosen, 1, Int::plus)
            lastSelected[chosen] = maxOf(lastSelected[chosen] ?: 0L, record.createdAt)
        }

        val refs = offered.keys + selected.keys
        val stats = refs.associateWith { ref ->
            ActionStats(
                ref = ref,
                offered = offered[ref] ?: 0,
                selected = selected[ref] ?: 0,
                lastSelectedAt = lastSelected[ref]
            )
        }
        val totalSelected = records.count { !it.selectedRef.isNullOrBlank() }
        val recent = records
            .filter { !it.selectedRef.isNullOrBlank() && !it.selectedRef.startsWith("local:") }
            .sortedByDescending { it.createdAt }
            .take(8)
            .map {
                RecentChoice(
                    sceneTitle = it.sceneTitle,
                    selectedTitle = it.selectedTitle ?: it.selectedRef.orEmpty(),
                    selectedRef = it.selectedRef.orEmpty(),
                    timeBucket = it.timeBucket,
                    createdAt = it.createdAt
                )
            }
        val top = stats.values
            .filter { it.selected > 0 }
            .sortedWith(
                compareByDescending<ActionStats> { it.selected }
                    .thenByDescending { it.lastSelectedAt ?: 0L }
                    .thenBy { it.ref }
            )
            .take(5)

        val promptText = buildPromptText(records, totalSelected, stats, top, recent)
        return MemoryProfile(
            totalRecords = records.size,
            selectedCount = totalSelected,
            stats = stats,
            recentSelected = recent,
            topActions = top,
            promptText = promptText
        )
    }

    private fun buildPromptText(
        records: List<MemoryRecord>,
        totalSelected: Int,
        stats: Map<String, ActionStats>,
        top: List<ActionStats>,
        recent: List<RecentChoice>
    ): String {
        val sb = StringBuilder()
        if (totalSelected == 0) {
            sb.append("暂无历史选择，请仅依据本次感官与通用常识判断。")
            if (records.isNotEmpty()) {
                sb.append("（已有 ${records.size} 次触碰记录，但用户尚未点选过任何能力。）")
            }
            return sb.toString().take(MAX_PROMPT_CHARS)
        }

        sb.appendLine("历史共 ${records.size} 次触碰，其中 $totalSelected 次有明确选择。")
        sb.appendLine("最常被选择的能力（引用｜选择次数/展示次数｜选择率）：")
        for (item in top) {
            val rate = if (item.offered > 0) {
                String.format(Locale.US, "%.0f%%", item.selected * 100.0 / item.offered)
            } else {
                "—"
            }
            sb.appendLine("- ${item.ref}｜${item.selected}/${item.offered}｜$rate")
        }
        val buckets = records
            .filter { !it.selectedRef.isNullOrBlank() && !it.selectedRef.startsWith("local:") }
            .groupingBy { it.timeBucket }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(3)
            .joinToString("、") { "${it.key} ${it.value} 次" }
        if (buckets.isNotBlank()) sb.appendLine("选择发生的时间段：$buckets")
        sb.appendLine("最近选择：")
        for (choice in recent) {
            sb.appendLine(
                "- [${choice.timeBucket}] ${choice.sceneTitle.take(24)} → ${choice.selectedTitle.take(30)}（${choice.selectedRef}）"
            )
        }
        sb.appendLine("提示：若当前场景与历史相似，可把用户偏好的能力排在前面；当前感官与历史冲突时，以本次为准。")

        val text = sb.toString().trim()
        return if (text.length <= MAX_PROMPT_CHARS) text else text.take(MAX_PROMPT_CHARS - 8) + "\n…（已截断）"
    }
}
