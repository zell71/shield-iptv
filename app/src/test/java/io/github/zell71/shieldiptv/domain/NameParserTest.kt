package io.github.zell71.shieldiptv.domain

import org.junit.Assert.assertEquals
import org.junit.Test

// All names here are made up to look like a typical provider's, not taken from a real account.
class NameParserTest {
    @Test fun superscriptQualitiesAreSplitOff() {
        val parsed = NameParser.parse("UK| GENERAL ᴴᴰ/ᴿᴬᵂ")
        assertEquals("UK", parsed.countryCode)
        assertEquals("GENERAL", parsed.baseName)
        assertEquals(listOf("HD", "RAW"), parsed.qualities)
    }

    @Test fun superscriptWithNoSpaceBefore() {
        val parsed = NameParser.parse("UK| NEWSʰᵉᵛᶜ")
        assertEquals("NEWS", parsed.baseName)
        assertEquals(listOf("HEVC"), parsed.qualities)
    }

    @Test fun plainQualityWords() {
        val parsed = NameParser.parse("UK| CINE PRO 4K")
        assertEquals("CINE PRO", parsed.baseName)
        assertEquals(listOf("4K"), parsed.qualities)
    }

    @Test fun slashInsideTheNameStays() {
        val parsed = NameParser.parse("UK| 24/7 ᴴᴰ/ᴿᴬᵂ")
        assertEquals("24/7", parsed.baseName)
        assertEquals(listOf("HD", "RAW"), parsed.qualities)
    }

    @Test fun frameRateTag() {
        val parsed = NameParser.parse("UK| PRIME ᴿᴬᵂ ⁶⁰ᶠᵖˢ")
        assertEquals("PRIME", parsed.baseName)
        assertEquals(listOf("RAW", "60FPS"), parsed.qualities)
    }

    @Test fun colonSeparatorForChannels() {
        val parsed = NameParser.parse("US: SAMPLE SPORTS 1 FHD")
        assertEquals("US", parsed.countryCode)
        assertEquals("SAMPLE SPORTS 1", parsed.baseName)
        assertEquals(listOf("FHD"), parsed.qualities)
    }

    @Test fun noCountryGoesToOther() {
        val parsed = NameParser.parse("Documentaries")
        assertEquals(NameParser.OTHER, parsed.countryCode)
        assertEquals("Documentaries", parsed.baseName)
    }

    @Test fun vipIsNotAQuality() {
        assertEquals("ITV X VIP", NameParser.parse("UK| ITV X VIP").baseName)
    }
}
