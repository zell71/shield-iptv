package io.github.zell71.shieldiptv.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelMergingTest {
    private fun ch(id: String, raw: String, order: Int): ChannelInfo {
        val p = NameParser.parse(raw)
        return ChannelInfo(id, raw, p.baseName, p.qualities, null, null, order, null)
    }

    private val sample = listOf(
        ch("10", "UK: SAMPLE ONE HEVC", 0),
        ch("11", "UK: SAMPLE ONE HD", 1),
        ch("12", "UK: SAMPLE TWO", 2),
    )

    @Test fun mergesQualityVersions() {
        val merged = ChannelMerging.merge(sample)
        assertEquals(listOf("SAMPLE ONE", "SAMPLE TWO"), merged.map { it.name })
        assertEquals(listOf("10", "11"), merged.first().variants.map { it.streamId })
    }

    @Test fun picksPreferredQuality() {
        val one = ChannelMerging.merge(sample).first()
        assertEquals(1, ChannelMerging.pickVariant(one, ChannelMerging.defaultQualityOrder))
        assertEquals(0, ChannelMerging.pickVariant(one, listOf("HEVC")))
    }

    @Test fun sameNameInAnotherCountryStaysApart() {
        val merged = ChannelMerging.merge(listOf(ch("1", "UK: MTV HD", 0), ch("2", "US: MTV", 1), ch("3", "UK: MTV", 2)))
        assertEquals(listOf("UK|mtv", "US|mtv"), merged.map { it.key })
        assertEquals(listOf("1", "3"), merged.first().variants.map { it.streamId })
    }

    @Test fun aChannelWithNoCountryTakesItsCategorys() {
        assertEquals("UK", ChannelKeys.country(NameParser.OTHER, "UK"))
        assertEquals("US", ChannelKeys.country("US", "UK"))
        assertEquals("UK|bbc one", ChannelKeys.of("UK", "BBC One"))
        assertEquals("UK", ChannelKeys.countryOf("UK|bbc one"))
        assertEquals("OTHER|étoile", ChannelKeys.of("OTHER", "ÉTOILE"))
    }

    private fun version(id: String, name: String = id) = ChannelVersion(ChannelVariant(id, name, emptyList(), null), name, null)

    @Test fun theFullVersionListReplacesTheQuickOne() {
        val all = listOf(version("1", "full one"), version("2"))
        assertEquals(all, ChannelMerging.combineVersions(listOf(version("1", "quick one")), all, playing = "1"))
    }

    @Test fun thePlayingVersionIsKeptWhenTheFullListLeavesItOut() {
        val list = ChannelMerging.combineVersions(listOf(version("9"), version("8")), listOf(version("1"), version("2")), playing = "9")
        assertEquals(listOf("9", "1", "2"), list.map { it.variant.streamId })
    }

    @Test fun noVersionIsListedTwice() {
        val list = ChannelMerging.combineVersions(listOf(version("1"), version("9")), listOf(version("1"), version("2"), version("1")), playing = "9")
        assertEquals(listOf("9", "1", "2"), list.map { it.variant.streamId })
        assertEquals(listOf("1", "2"), ChannelMerging.combineVersions(emptyList(), listOf(version("1"), version("2"), version("2")), "1").map { it.variant.streamId })
    }
}
