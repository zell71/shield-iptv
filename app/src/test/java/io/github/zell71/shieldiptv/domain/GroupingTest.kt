package io.github.zell71.shieldiptv.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupingTest {
    private fun info(id: String, raw: String, order: Int): CategoryInfo {
        val p = NameParser.parse(raw)
        return CategoryInfo(id, p.countryCode, p.baseName, p.qualities, order)
    }

    private val sample = listOf(
        info("1", "US| ENTERTAINMENT", 0),
        info("2", "UK| GENERAL ᴴᴰ/ᴿᴬᵂ", 1),
        info("3", "UK| GENERAL ʰᵉᵛᶜ", 2),
        info("4", "UK| NEWS ᴴᴰ", 3),
        info("5", "Kids", 4),
        info("6", "CA| NEWS", 5),
    )

    @Test fun pinnedCountryComesFirstAndOtherLast() {
        val groups = CategoryGrouping.group(sample, pinned = listOf("UK"), hiddenKeys = emptySet(), showHidden = false)
        assertEquals(listOf("UK", "CA", "US", "Other"), groups.map { it.code })
        assertTrue(groups.first().pinned)
    }

    @Test fun qualityCopiesMergeIntoOneCategory() {
        val uk = CategoryGrouping.group(sample, listOf("UK"), emptySet(), false).first()
        val general = uk.categories.first { it.name == "GENERAL" }
        assertEquals(listOf("2", "3"), general.categoryIds)
        assertEquals(listOf("HD", "RAW", "HEVC"), general.qualities)
        assertEquals(2, uk.categories.size)
    }

    @Test fun hiddenCategoriesDropOutUnlessShown() {
        val key = CategoryGrouping.mergedKey("UK", "NEWS")
        val hidden = CategoryGrouping.group(sample, listOf("UK"), setOf(key), showHidden = false)
        assertEquals(1, hidden.first().categories.size)
        val shown = CategoryGrouping.group(sample, listOf("UK"), setOf(key), showHidden = true)
        assertTrue(shown.first().categories.first { it.key == key }.hidden)
    }
}
