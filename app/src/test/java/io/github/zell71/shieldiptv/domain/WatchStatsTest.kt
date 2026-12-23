package io.github.zell71.shieldiptv.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchStatsTest {
    private val now = 1_798_013_400_000L
    private val min = 60_000L
    private val day = 24 * 60 * min

    private val events = listOf(
        WatchEvent("seven", now - 2 * day, now - 2 * day + 60 * min),
        WatchEvent("abc", now - 20 * day, now - 20 * day + 120 * min),
        WatchEvent("7mate", now - 30 * min, now - 5 * min),
        WatchEvent("seven", now - 3 * 60 * min, now - 2 * 60 * min),
    )

    @Test fun recentIsNewestFirstWithoutRepeats() =
        assertEquals(listOf("7mate", "seven", "abc"), WatchStats.recent(events, 10))

    @Test fun mostWatchedFavoursRecentMinutes() =
        assertEquals(listOf("seven", "7mate", "abc"), WatchStats.mostWatched(events, now, 10))
}
