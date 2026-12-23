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

    @Test fun matchesByNumberThenTitleAndYear() {
        val list = listOf(
            ListedTitle("550", "Fight Club (renamed)", 1999, null),
            ListedTitle("999", "Long Road", 2022, null),
            ListedTitle(null, "Amelie", 2001, null),
            ListedTitle(null, "Fast and Furious", 2009, null),
            ListedTitle(null, "Not In Your Playlist", 2024, null),
        )
        val matched = Discovery.match(list, catalog) { it }.map { it.second.id }
        assertEquals(listOf("1", "2", "4", "5"), matched)
    }

    @Test fun yearMustBeClose() {
        val matched = Discovery.match(listOf(ListedTitle(null, "Long Road", 1981, null)), catalog) { it }
        assertEquals("3", matched.single().second.id)
    }
}
