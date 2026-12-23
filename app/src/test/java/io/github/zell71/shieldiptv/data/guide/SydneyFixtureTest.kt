package io.github.zell71.shieldiptv.data.guide

import io.github.zell71.shieldiptv.data.remote.M3uParser
import io.github.zell71.shieldiptv.domain.CategoryGrouping
import io.github.zell71.shieldiptv.domain.CategoryInfo
import io.github.zell71.shieldiptv.domain.NameParser
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Names, groups and guide ids trimmed from the free Sydney free-to-air list (checked on Dec 23, 2026).
 * Stream addresses are replaced with example.invalid ones.
 */
class SydneyFixtureTest {
    private val playlist = M3uParser.parse(
        javaClass.getResource("/fixtures/sydney-trimmed.m3u8")!!.readText().lineSequence()
    )

    @Test fun readsTheTrimmedList() {
        assertEquals("https://i.mjh.nz/au/Sydney/epg.xml.gz", playlist.epgUrl)
        assertEquals(5, playlist.entries.size)
        assertEquals("Channel 9 (Newcastle)", playlist.entries[3].name)
    }

    @Test fun groupsWithoutCountryCodesFallBackToOther() {
        val groups = playlist.entries.map { it.group }.distinct()
        val grouped = CategoryGrouping.group(
            groups.mapIndexed { i, g -> NameParser.parse(g).let { CategoryInfo(g, it.countryCode, it.baseName, it.qualities, i) } },
            pinned = listOf("UK"), hiddenKeys = emptySet(), showHidden = false,
        )
        assertEquals(listOf(NameParser.OTHER), grouped.map { it.code })
        assertEquals(listOf("Sydney"), grouped.single().categories.map { it.name })
    }

    @Test fun everyChannelMatchesItsGuideEntry() {
        val guide = playlist.entries.map { GuideChannel(it.tvgId!!, listOf(it.name), null) }
        val matches = GuideMatcher.match(playlist.entries.map { it.tvgId to it.name }, guide)
        assertEquals(playlist.entries.map { it.tvgId }, matches)
    }
}
