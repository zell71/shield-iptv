package io.github.zell71.shieldiptv.domain

import kotlin.math.pow

data class WatchEvent(val channelKey: String, val startedAt: Long, val endedAt: Long)

/** Builds the Recently watched and Most watched rows from what you've watched. */
object WatchStats {
    private const val DAY_MS = 24 * 60 * 60 * 1000.0

    fun recent(events: List<WatchEvent>, limit: Int): List<String> =
        events.sortedByDescending { it.startedAt }.map { it.channelKey }.distinct().take(limit)

    /** Minutes watched, with each week-old minute counting half as much as today's. */
    fun mostWatched(events: List<WatchEvent>, now: Long, limit: Int, halfLifeDays: Double = 7.0): List<String> =
        events
            .groupBy { it.channelKey }
            .mapValues { (_, items) ->
                items.sumOf { e ->
                    val minutes = (e.endedAt - e.startedAt).coerceAtLeast(0) / 60_000.0
                    val ageDays = (now - e.endedAt).coerceAtLeast(0) / DAY_MS
                    minutes * 0.5.pow(ageDays / halfLifeDays)
                }
            }
            .filterValues { it >= 1.0 }
            .entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
}
