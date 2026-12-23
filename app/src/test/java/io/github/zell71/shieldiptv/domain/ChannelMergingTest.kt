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
}
