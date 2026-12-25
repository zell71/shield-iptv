package io.github.zell71.shieldiptv.data.guide

import java.util.concurrent.TimeUnit

/** When to fetch a guide again: by how much guide is left, not by how often the app opens. */
object GuidePolicy {
    /** A channel counts as covered while its saved guide has at least this long left. */
    val refetchWhenLeft = TimeUnit.HOURS.toMillis(24)

    /** After a failed or skipped try, wait at least this long before trying on its own again. */
    val retryGap = TimeUnit.HOURS.toMillis(2)

    /** Fetch again once fewer than this many in a hundred channels are covered. */
    private const val COVERED_PERCENT = 80

    private const val PAST_DAYS = 2
    private const val LONGEST_PAST_DAYS = 7

    /**
     * How many days of past programmes to keep for a channel: as many as you can replay, up to a week, and
     * two for context on every channel.
     */
    fun keepPastDays(archiveDays: Int): Int = archiveDays.coerceAtMost(LONGEST_PAST_DAYS).coerceAtLeast(PAST_DAYS)

    fun keepPast(archiveDays: Int): Long = TimeUnit.DAYS.toMillis(keepPastDays(archiveDays).toLong())

    /** How far ahead a download is read. */
    val readAhead = TimeUnit.DAYS.toMillis(8)

    /**
     * [channels] have any guide saved, and [covered] of those run past [refetchWhenLeft] from now. Counting
     * channels means one full channel can't hide that the rest have run out.
     */
    fun shouldFetch(channels: Int, covered: Int, lastChecked: Long?, now: Long, force: Boolean): Boolean {
        if (force) return true
        // A clock that was wrong and got put right can leave the last check in the future.
        if (lastChecked != null && now - lastChecked in 0 until retryGap) return false
        return channels == 0 || covered * 100 < channels * COVERED_PERCENT
    }
}

/** One programme block laid out across the guide's visible time window. */
data class GuideBlock(
    val programme: GuideProgramme,
    val startFraction: Float,
    val endFraction: Float,
    val isNow: Boolean,
    val minutesLeft: Int?,
)

object GuideLayout {
    private val halfHour = TimeUnit.MINUTES.toMillis(30)

    /** The guide starts at the half hour before now. */
    fun windowStart(now: Long) = now - (now % halfHour)

    fun fraction(time: Long, from: Long, to: Long): Float =
        ((time - from).toFloat() / (to - from).toFloat()).coerceIn(0f, 1f)

    fun blocks(programmes: List<GuideProgramme>, from: Long, to: Long, now: Long): List<GuideBlock> =
        programmes
            .filter { it.stop > from && it.start < to }
            .sortedBy { it.start }
            .map { p ->
                val isNow = p.start <= now && p.stop > now
                GuideBlock(
                    programme = p,
                    startFraction = fraction(p.start, from, to),
                    endFraction = fraction(p.stop, from, to),
                    isNow = isNow,
                    minutesLeft = if (isNow) ((p.stop - now + 59_999) / 60_000).toInt() else null,
                )
            }

    fun nowAndNext(programmes: List<GuideProgramme>, now: Long): Pair<GuideProgramme?, GuideProgramme?> {
        val sorted = programmes.sortedBy { it.start }
        val current = sorted.firstOrNull { it.start <= now && it.stop > now }
        val next = sorted.firstOrNull { it.start >= (current?.stop ?: now) }
        return current to next
    }
}
