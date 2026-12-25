package io.github.zell71.shieldiptv.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class DiscoveryTest {
    private val catalog = listOf(
        CatalogTitle("1", "550", "Fight Club", 1999),
        CatalogTitle("2", null, "The Long Road", 2021),
        CatalogTitle("3", null, "Long Road", 1980),
        CatalogTitle("4", null, "Amélie", 2001),
        CatalogTitle("5", null, "Fast & Furious", 2009),
    )

    private val index = Discovery.CatalogIndex(catalog) { it }

    @Test fun matchesByNumberThenTitleAndYear() {
        val list = listOf(
            ListedTitle("550", "Fight Club (renamed)", 1999, null),
            ListedTitle("999", "Long Road", 2022, null),
            ListedTitle(null, "Amelie", 2001, null),
            ListedTitle(null, "Fast and Furious", 2009, null),
            ListedTitle(null, "Not In Your Playlist", 2024, null),
        )
        val matched = Discovery.match(list, index).map { it.second.id }
        assertEquals(listOf("1", "2", "4", "5"), matched)
    }

    @Test fun yearMustBeClose() {
        val matched = Discovery.match(listOf(ListedTitle(null, "Long Road", 1981, null)), index)
        assertEquals("3", matched.single().second.id)
    }

    @Test fun theCatalogIsReadOnceForEveryList() {
        var views = 0
        val counted = Discovery.CatalogIndex(catalog) { views++; it }
        repeat(3) { Discovery.match(listOf(ListedTitle("550", "Fight Club", 1999, null)), counted) }
        assertEquals(catalog.size, views)
    }

    @Test fun namesThatTidyToNothingDontMatchEachOther() {
        val other = Discovery.CatalogIndex(listOf(CatalogTitle("1", null, "千と千尋", 2001))) { it }
        assertEquals(0, Discovery.match(listOf(ListedTitle(null, "寄生獣", 2001, null)), other).size)
    }
}
