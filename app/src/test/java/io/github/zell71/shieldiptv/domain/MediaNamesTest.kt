package io.github.zell71.shieldiptv.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaNamesTest {
    @Test fun titlesFromRealProviderNames() {
        assertEquals(MediaName("EN", "Poltergeist", 1982), MediaNames.parse("EN - Poltergeist (1982)"))
        assertEquals(MediaName("EN", "Paint Your Wagon", 1969), MediaNames.parse("EN - Paint Your Wagon (1969)"))
        val lowdown = MediaNames.parse("4K-D+ - The Lowdown (2025) (US)")
        assertEquals("The Lowdown", lowdown.title)
        assertEquals(2025, lowdown.year)
        assertEquals("US", lowdown.countryCode)
        assertEquals(listOf("4K", "Disney+"), lowdown.tags)
        val tiny = MediaNames.parse("4K-NF - Tiny Creatures (2020) (GB)")
        assertEquals("Tiny Creatures", tiny.title)
        assertEquals(listOf("4K", "Netflix"), tiny.tags)
        val legacy = MediaNames.parse("4K-A+ - Monarch: Legacy of Monsters (2023) (US)")
        assertEquals("Monarch: Legacy of Monsters", legacy.title)
        assertEquals(listOf("4K", "Apple TV+"), legacy.tags)
        val turkish = MediaNames.parse("EN - You are the One I Love (Sevdiğim Sensin) (TR)")
        assertEquals("You are the One I Love (Sevdiğim Sensin)", turkish.title)
        assertEquals("You are the One I Love", turkish.searchTitle)
        assertEquals("EN", turkish.countryCode)
        assertEquals("Vefa Sultan", MediaNames.parse("EN - Vefa Sultan (2025) (TR)").title)
    }

    @Test fun ordinaryTitlesAreLeftAlone() {
        assertEquals(MediaName("UK", "Harbour Lights", null, listOf("4K")), MediaNames.parse("|UK| Harbour Lights 4K"))
        assertEquals(MediaName("", "Blade Runner", 1982), MediaNames.parse("Blade Runner 1982"))
        assertEquals(MediaName("", "1917", null), MediaNames.parse("1917"))
        assertEquals("Spider-Man - Far From Home", MediaNames.parse("Spider-Man - Far From Home").title)
        assertEquals("Mission: Impossible", MediaNames.parse("Mission: Impossible (1996)").title)
    }

    @Test fun movieCategories() {
        assertEquals(MediaCategoryName("EN", "New Release", emptyList()), MediaNames.parseCategory("EN - NEW RELEASE"))
        assertEquals(MediaCategoryName("EN", "2020 & Old", emptyList()), MediaNames.parseCategory("EN - 2020 & OLD"))
        assertEquals(MediaCategoryName("EN", "Manga/Anime", emptyList()), MediaNames.parseCategory("EN - MANGA/ANIME"))
        assertEquals(MediaCategoryName("EN", "UFC", emptyList()), MediaNames.parseCategory("EN - UFC"))
        assertEquals(MediaCategoryName("EN", "Biblical", emptyList()), MediaNames.parseCategory("EN - Biblical"))
    }

    @Test fun seriesCategories() {
        assertEquals(MediaCategoryName("Disney+", "Disney+ Series MENA", listOf("4K")),
            MediaNames.parseCategory("DISNEY+ SERIES MENA ⁴ᴷ ³⁸⁴⁰ᴾ"))
        assertEquals(MediaCategoryName("Netflix", "Netflix Series", listOf("Dolby Audio", "4K")),
            MediaNames.parseCategory("NETFLIX SERIES ᴰᴼᴸᴮʸ ᴬᵁᴰᴵᴼ ⁴ᴷ ³⁸⁴⁰ᴾ"))
        assertEquals(MediaCategoryName("Netflix", "Netflix Series", emptyList()), MediaNames.parseCategory("NETFLIX  SERIES"))
        assertEquals(MediaCategoryName("Netflix", "Netflix Docu-Series", emptyList()), MediaNames.parseCategory("NETFLIX DOCU-SERIES"))
        assertEquals(MediaCategoryName("Discovery+", "Discovery+ Series MENA", emptyList()),
            MediaNames.parseCategory("DISCOVERY+ SERIES MENA"))
        assertEquals("Other", MediaNames.parseCategory("TURKSIH SERIES (SUB ENG)").group)
    }

    @Test fun resumeRules() {
        assertFalse(WatchProgress(30_000, 6_000_000, 0).canResume)
        assertTrue(WatchProgress(600_000, 6_000_000, 0).canResume)
        assertFalse(WatchProgress(5_800_000, 6_000_000, 0).canResume)
        assertTrue(WatchProgress(5_800_000, 6_000_000, 0).finished)
    }
}
