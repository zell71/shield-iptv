package io.github.zell71.shieldiptv.data.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidePolicyTest {
    private val hour = 3_600_000L
    private val now = 1_798_013_400_000L

    @Test fun noGuideYetFetches() = assertTrue(GuidePolicy.shouldFetch(null, null, now, force = false))

    @Test fun plentyLeftDoesNotFetch() =
        assertFalse(GuidePolicy.shouldFetch(now + 48 * hour, now - 3 * hour, now, force = false))

    @Test fun underADayLeftFetches() =
        assertTrue(GuidePolicy.shouldFetch(now + 20 * hour, now - 3 * hour, now, force = false))

    @Test fun openingAgainSoonAfterDoesNotFetch() =
        assertFalse(GuidePolicy.shouldFetch(now + 20 * hour, now - hour, now, force = false))

    @Test fun forceAlwaysFetches() = assertTrue(GuidePolicy.shouldFetch(now + 72 * hour, now, now, force = true))

    @Test fun blocksAndTimeLeft() {
        val start = GuideLayout.windowStart(now)
        val p = listOf(
            GuideProgramme("a", start - hour / 2, start + hour / 2, "Now show", null, null),
            GuideProgramme("a", start + hour / 2, start + 2 * hour, "Next show", null, null),
        )
        val blocks = GuideLayout.blocks(p, start, start + 2 * hour, now)
        assertEquals(0f, blocks[0].startFraction)
        assertEquals(0.25f, blocks[0].endFraction)
        assertTrue(blocks[0].isNow)
        assertEquals(20, blocks[0].minutesLeft)
        assertNull(blocks[1].minutesLeft)
        val (current, next) = GuideLayout.nowAndNext(p, now)
        assertEquals("Now show", current?.title)
        assertEquals("Next show", next?.title)
    }
}
