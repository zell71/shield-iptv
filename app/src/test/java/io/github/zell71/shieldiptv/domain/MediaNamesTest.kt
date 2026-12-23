package io.github.zell71.shieldiptv.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaNamesTest {
    @Test fun countryTitleAndYear() {
        assertEquals(MediaName("EN", "The Long Road", 2021), MediaNames.parse("EN - The Long Road (2021)"))
        assertEquals(MediaName("UK", "Harbour Lights", null), MediaNames.parse("|UK| Harbour Lights 4K"))
        assertEquals(MediaName("", "Blade Runner", 1982), MediaNames.parse("Blade Runner 1982"))
        assertEquals(MediaName("NF", "Quiet Valley", 2019), MediaNames.parse("NF: Quiet Valley [2019] HD"))
        assertEquals(MediaName("", "1917", null), MediaNames.parse("1917"))
    }

    @Test fun resumeRules() {
        assertFalse(WatchProgress(30_000, 6_000_000, 0).canResume)
        assertTrue(WatchProgress(600_000, 6_000_000, 0).canResume)
        assertFalse(WatchProgress(5_800_000, 6_000_000, 0).canResume)
        assertTrue(WatchProgress(5_800_000, 6_000_000, 0).finished)
    }
}
