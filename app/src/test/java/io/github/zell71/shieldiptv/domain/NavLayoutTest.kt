package io.github.zell71.shieldiptv.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class NavLayoutTest {
    private val all = listOf("Home", "Search", "Favourites", "LiveTv", "Recordings", "Settings")
    private val locked = setOf("Home", "Settings")

    @Test fun defaultShowsEverythingInOrder() {
        assertEquals(all, NavLayout.Default.pinned(all))
        assertEquals(emptyList<String>(), NavLayout.Default.more(all))
    }

    @Test fun unpinMovesAnItemToMore() {
        val layout = NavLayout.Default.unpin("Recordings", locked)
        assertEquals(listOf("Home", "Search", "Favourites", "LiveTv", "Settings"), layout.pinned(all))
        assertEquals(listOf("Recordings"), layout.more(all))
        assertEquals(all, layout.pin("Recordings").pinned(all))
    }

    @Test fun homeAndSettingsStayPinned() {
        val layout = NavLayout.Default.unpin("Home", locked).unpin("Settings", locked)
        assertEquals(all, layout.pinned(all))
    }

    @Test fun moveSwapsWithTheNextVisibleItem() {
        val layout = NavLayout.Default.unpin("Recordings", locked).move("LiveTv", +1, all)
        // Recordings is hidden, so Live TV swaps with Settings.
        assertEquals(listOf("Home", "Search", "Favourites", "Settings", "LiveTv"), layout.pinned(all))
        val up = NavLayout.Default.move("LiveTv", -1, all).move("LiveTv", -1, all)
        assertEquals(listOf("Home", "LiveTv", "Search", "Favourites", "Recordings", "Settings"), up.pinned(all))
    }

    @Test fun moveStopsAtTheEnds() {
        assertEquals(NavLayout.Default, NavLayout.Default.move("Home", -1, all))
        assertEquals(NavLayout.Default, NavLayout.Default.move("Settings", +1, all))
    }

    @Test fun savedLayoutSurvivesNewAndRemovedItems() {
        val saved = NavLayout.decode("LiveTv,Home,OldItem", setOf("Recordings"))
        assertEquals(listOf("LiveTv", "Home", "Search", "Favourites", "Settings"), saved.pinned(all))
    }
}
