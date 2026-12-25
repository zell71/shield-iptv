package io.github.zell71.shieldiptv.data.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidePolicyTest {
    private val hour = 3_600_000L
    private val now = 1_798_013_400_000L

    private fun fetches(channels: Int, covered: Int, checked: Long? = now - 3 * hour, force: Boolean = false) =
        GuidePolicy.shouldFetch(channels, covered, checked, now, force)

    @Test fun noGuideYetFetches() = assertTrue(fetches(0, 0, checked = null))

    @Test fun fetchesByHowManyChannelsHaveADayLeft() {
        assertFalse("every channel", fetches(100, 100))
        assertFalse("just enough", fetches(100, 80))
        assertTrue("too few", fetches(100, 79))
        assertTrue("none", fetches(100, 0))
    }

    @Test fun openingAgainSoonAfterDoesNotFetch() {
        assertFalse(fetches(100, 0, checked = now - hour))
        assertTrue("a clock that was ahead doesn't hold it up", fetches(100, 0, checked = now + 48 * hour))
    }

    @Test fun forceAlwaysFetches() = assertTrue(fetches(100, 100, checked = now, force = true))

    @Test fun pastShowsAreKeptAsLongAsTheyCanBeReplayed() {
        assertEquals(listOf(2, 2, 3, 7, 7), listOf(0, 1, 3, 7, 30).map { GuidePolicy.keepPastDays(it) })
        assertEquals(72 * hour, GuidePolicy.keepPast(3))
    }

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
