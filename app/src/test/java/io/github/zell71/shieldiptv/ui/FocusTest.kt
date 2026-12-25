package io.github.zell71.shieldiptv.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.tv.material3.Button
import androidx.tv.material3.Text
import io.github.zell71.shieldiptv.data.db.ReminderEntity
import io.github.zell71.shieldiptv.data.db.SourceEntity
import io.github.zell71.shieldiptv.data.guide.GuideLayout
import io.github.zell71.shieldiptv.data.guide.GuideProgramme
import io.github.zell71.shieldiptv.domain.NavLayout
import io.github.zell71.shieldiptv.screenshots.SampleData
import io.github.zell71.shieldiptv.screenshots.SampleMedia
import io.github.zell71.shieldiptv.ui.common.rememberOpenedCard
import io.github.zell71.shieldiptv.ui.live.ChannelMenuState
import io.github.zell71.shieldiptv.ui.live.FAVOURITES_KEY
import io.github.zell71.shieldiptv.ui.live.FocusedShow
import io.github.zell71.shieldiptv.ui.live.GUIDE_WINDOW_MS
import io.github.zell71.shieldiptv.ui.live.GuideRowInputs
import io.github.zell71.shieldiptv.ui.live.GuideRowModel
import io.github.zell71.shieldiptv.ui.live.LiveTvActions
import io.github.zell71.shieldiptv.ui.live.LiveTvContent
import io.github.zell71.shieldiptv.ui.live.LiveTvState
import io.github.zell71.shieldiptv.ui.live.focusedShow
import io.github.zell71.shieldiptv.ui.live.guideRows
import io.github.zell71.shieldiptv.ui.live.guideTabs
import io.github.zell71.shieldiptv.ui.live.rememberGuideRows
import io.github.zell71.shieldiptv.ui.media.MediaBrowseContent
import io.github.zell71.shieldiptv.ui.media.MediaCard
import io.github.zell71.shieldiptv.ui.media.MediaDetailActions
import io.github.zell71.shieldiptv.ui.media.MediaDetailContent
import io.github.zell71.shieldiptv.ui.media.MediaGridContent
import io.github.zell71.shieldiptv.ui.media.MediaRow
import io.github.zell71.shieldiptv.ui.media.card
import io.github.zell71.shieldiptv.ui.media.movieDetailState
import io.github.zell71.shieldiptv.ui.shell.AppFrame
import io.github.zell71.shieldiptv.ui.shell.Destination
import io.github.zell71.shieldiptv.ui.shell.NavActions
import io.github.zell71.shieldiptv.ui.shell.PlaylistChoice
import io.github.zell71.shieldiptv.ui.shell.ReminderCard
import io.github.zell71.shieldiptv.ui.sources.SourceRow
import io.github.zell71.shieldiptv.ui.sources.SourceRowActions
import io.github.zell71.shieldiptv.ui.theme.ShieldIptvTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Where focus goes, pressed through as with a remote. A TV app with focus nowhere can't be used. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi", application = android.app.Application::class)
class FocusTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { ShieldIptvTheme { content() } }
        compose.waitForIdle()
    }

    private fun press(first: Key, second: Key? = null, third: Key? = null) = listOfNotNull(first, second, third).forEach { key ->
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun holdOk() {
        compose.onNode(isFocused()).performKeyInput {
            keyDown(Key.DirectionCenter)
            advanceEventTime(900)
        }
        compose.waitForIdle()
        // The release lands on whatever has focus by then, as it does with a remote.
        compose.onNode(isFocused()).performKeyInput { if (isKeyDown(Key.DirectionCenter)) keyUp(Key.DirectionCenter) }
        compose.waitForIdle()
    }

    /** The words on whatever has focus. Fails if nothing has. */
    private fun focused(): String {
        val node = compose.onNode(isFocused()).fetchSemanticsNode()
        return node.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text } +
            node.config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
    }

    // ---- The guide ----

    private val windowStart = GuideLayout.windowStart(SampleData.NOW)
    private val programmes = SampleData.programmes(windowStart)
    private val channels = SampleData.channels.take(5)

    private fun guide(rows: List<GuideRowModel>, from: Long = windowStart) = LiveTvState(
        sources = listOf(1L to "My IPTV"), sourceId = 1L, countries = SampleData.groups, country = "UK", countryPickerOpen = false,
        tabs = guideTabs(SampleData.groups, "UK", favouritesOnly = false), selectedKey = FAVOURITES_KEY, rows = rows,
        windowStart = from, windowEnd = from + GUIDE_WINDOW_MS, now = SampleData.NOW, nowPlaying = null,
    )

    private val rows = guideRows(GuideRowInputs(channels, programmes, emptySet(), emptyMap(), null))

    @Composable
    private fun GuideWithMenus(startOn: String) {
        var list by remember { mutableStateOf(rows) }
        var menuFor by remember { mutableStateOf<Int?>(null) }
        var naming by remember { mutableStateOf(false) }
        var picker by remember { mutableStateOf(false) }
        LiveTvContent(
            guide(list).copy(
                menu = menuFor?.let { ChannelMenuState(list[it].channel.name, true, listOf(Triple(7L, "Sport", false)), naming = naming) },
                countryPickerOpen = picker,
                restoreFocusKey = startOn,
            ),
            LiveTvActions(
                openMenu = { menuFor = it; naming = false },
                closeMenu = { menuFor = null },
                menuFavourite = { list = list.filterIndexed { i, _ -> i != menuFor }; menuFor = null },
                menuStartNewGroup = { naming = true },
                openCountryPicker = { picker = true },
                closeCountryPicker = { picker = false },
                chooseCountry = { picker = false },
            ),
        ) {}
    }

    @Test fun holdingOkMovesIntoTheMenuAndTheArrowsStayThere() {
        show { GuideWithMenus(channels[1].key) }
        holdOk()
        assertEquals("Remove from Favourites", focused())
        press(Key.DirectionRight, Key.DirectionLeft, Key.DirectionUp)
        assertEquals("Remove from Favourites", focused())
        repeat(6) { press(Key.DirectionDown) }
        press(Key.DirectionRight)
        assertEquals("Cancel", focused())
        press(Key.DirectionCenter)
        assertTrue("back on the channel's logo, not on ${focused()}", focused().startsWith(channels[1].name))
    }

    @Test fun aNewGroupStartsInItsNameBox() {
        show { GuideWithMenus(channels[1].key) }
        holdOk()
        press(Key.DirectionDown, Key.DirectionDown)
        assertEquals("New group…", focused())
        press(Key.DirectionCenter)
        assertTrue(compose.onNode(isFocused()).fetchSemanticsNode().config.contains(SemanticsProperties.EditableText))
    }

    @Test fun takingAChannelOutOfTheListKeepsFocusInIt() {
        show { GuideWithMenus(channels[1].key) }
        holdOk()
        press(Key.DirectionCenter)
        assertTrue("on the channel after it, not on ${focused()}", focused().startsWith(channels[2].name))
    }

    @Test fun theCountryPickerStartsOnYourCountryAndReturnsToItsTab() {
        show { GuideWithMenus(channels[0].key) }
        // Focus always enters the tabs on the one that's showing, and the country is above it.
        compose.onNodeWithText("Favourites").requestFocus()
        press(Key.DirectionUp)
        assertEquals("UK ▾", focused())
        press(Key.DirectionCenter)
        assertTrue(focused(), focused().startsWith("UK"))
        assertTrue(focused(), focused().contains("categories"))
        press(Key.DirectionRight, Key.DirectionLeft)
        assertTrue(focused(), focused().contains("categories"))
        press(Key.DirectionCenter)
        assertEquals("UK ▾", focused())
    }

    @Test fun movingInTimeToAnEmptyGuideKeepsFocusOnTheChannel() {
        var steps = 0
        show {
            var step by remember { mutableStateOf(0) }
            LiveTvContent(
                guide(rows, windowStart + step * GUIDE_WINDOW_MS).copy(restoreFocusKey = channels[2].key.takeIf { step == 0 }),
                // Nothing is saved four days back.
                LiveTvActions(shiftWindow = { step += it * 48; steps++ }),
            ) {}
        }
        press(Key.DirectionLeft)
        compose.onNode(isFocused()).performKeyInput {
            keyDown(Key.DirectionLeft)
            advanceEventTime(1_100)
            keyUp(Key.DirectionLeft)
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitForIdle()
        assertTrue("it moved", steps > 0)
        assertTrue("on the logo, not on ${focused()}", focused().startsWith(channels[2].name))
    }

    @Test fun movingAroundBuildsNoRows() {
        var built = 0
        var header: FocusedShow? = null
        show {
            // As the screen does it: what has focus is kept as state, and only the header reads it.
            var row by remember { mutableStateOf(0) }
            var programme by remember { mutableStateOf<GuideProgramme?>(null) }
            val list = rememberGuideRows(GuideRowInputs(channels, programmes, emptySet(), emptyMap(), null)) { built++; guideRows(it) }
            LiveTvContent(
                guide(list).copy(restoreFocusKey = channels[0].key),
                LiveTvActions(focusShow = { i, p -> row = i; programme = p }),
                focused = { focusedShow(list, row, programme, SampleData.NOW).also { header = it } },
            ) {}
        }
        repeat(4) { press(Key.DirectionDown) }
        press(Key.DirectionLeft)
        assertEquals(channels[4].name, header?.channelName)
        assertEquals(1, built)
    }

    // ---- The menu ----

    @Test fun twoPlaylistsWithOneNameCanBothBePicked() {
        var picked: Long? = null
        val playlists = listOf(PlaylistChoice(1, "Xtream", "xtream"), PlaylistChoice(2, "Xtream", "xtream"))
        show {
            AppFrame(Destination.Home, actions = NavActions(choosePlaylist = { picked = it }), playlists = playlists, activePlaylist = 1) {}
        }
        compose.onNodeWithText("X").requestFocus()
        compose.waitForIdle()
        press(Key.DirectionCenter)
        assertEquals("✓  Xtream", focused())
        press(Key.DirectionDown, Key.DirectionDown, Key.DirectionRight)
        assertEquals("Xtream", focused())
        press(Key.DirectionCenter)
        assertEquals(2L, picked)
        assertTrue("back on the playlist's name, not on ${focused()}", focused().startsWith("Xtream"))
    }

    // ---- Back ----

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    /** A screen with two buttons, one of which opens something that Back closes. */
    @Composable
    private fun FrameWithButtons(selected: Destination, layout: NavLayout = NavLayout.Default, quit: () -> Unit = {}) {
        AppFrame(selected, layout, NavActions(quit = quit)) {
            var open by remember { mutableStateOf(false) }
            if (open) BackHandler { open = false }
            Column {
                Button(onClick = { open = true }) { Text("Open it") }
                if (open) Text("It's open")
            }
        }
    }

    @Test fun backGoesToTheMenuAndThenAsks() {
        var quits = 0
        show { FrameWithButtons(Destination.Movies, quit = { quits++ }) }
        compose.onNodeWithText("Open it").requestFocus()
        back()
        assertTrue("on Movies in the menu, not on ${focused()}", focused().contains("Movies"))
        compose.onNodeWithText("Are you sure you want to quit?").assertDoesNotExist()
        // From another item, so it's clear that No goes back to where you were.
        press(Key.DirectionUp)
        val item = focused()
        back()
        compose.onNodeWithText("Are you sure you want to quit?").assertExists()
        assertEquals("No", focused())
        press(Key.DirectionLeft, Key.DirectionRight, Key.DirectionDown)
        assertEquals("No", focused())
        press(Key.DirectionCenter)
        compose.onNodeWithText("Are you sure you want to quit?").assertDoesNotExist()
        assertEquals(item, focused())
        assertEquals(0, quits)
        back()
        back()
        compose.onNodeWithText("Are you sure you want to quit?").assertDoesNotExist()
        assertEquals("Back on the question means No", item, focused())
        assertEquals(0, quits)
        back()
        press(Key.DirectionUp)
        assertEquals("Yes", focused())
        press(Key.DirectionCenter)
        assertEquals(1, quits)
    }

    @Test fun backClosesWhatTheScreenHasOpenFirst() {
        show { FrameWithButtons(Destination.Home) }
        compose.onNodeWithText("Open it").requestFocus()
        press(Key.DirectionCenter)
        compose.onNodeWithText("It's open").assertExists()
        back()
        compose.onNodeWithText("It's open").assertDoesNotExist()
        assertEquals("Open it", focused())
        back()
        assertTrue("on Home in the menu, not on ${focused()}", focused().contains("Home"))
    }

    @Test fun backFromAnUnpinnedScreenGoesToMore() {
        show { FrameWithButtons(Destination.Movies, NavLayout.Default.unpin(Destination.Movies.name, emptySet())) }
        compose.onNodeWithText("Open it").requestFocus()
        back()
        assertTrue("on More, not on ${focused()}", focused().contains("More"))
    }

    // ---- Movies ----

    private val action = MediaRow("Action", SampleMedia.movies("a", 0).map { it.card() }, "1")
    private val drama = MediaRow("Drama", SampleMedia.movies("d", 3).map { it.card() }, "2")

    @Composable
    private fun Browse() {
        var open by remember { mutableStateOf<MediaCard?>(null) }
        var cameBack by remember { mutableStateOf(false) }
        val screens = rememberSaveableStateHolder()
        if (open != null) {
            BackHandler { open = null; cameBack = true }
            MediaDetailContent(
                movieDetailState(SampleMedia.movie, SampleMedia.movieDetails, null, null, loading = false, hasTmdbKey = false),
                MediaDetailActions(),
            )
        } else screens.SaveableStateProvider("movies") {
            var country by rememberSaveable { mutableStateOf("EN") }
            MediaBrowseContent(
                SampleMedia.movieBrowse.copy(country = country, rows = if (country == "FR") listOf(action, drama) else SampleMedia.movieBrowse.rows),
                onCountry = { country = it }, onOpen = { open = it }, opened = rememberOpenedCard(cameBack),
            )
        }
    }

    @Test fun backFromATitleReturnsToItsCard() {
        show { Box(Modifier.fillMaxSize()) { Browse() } }
        compose.onNodeWithText("EN").requestFocus()
        press(Key.DirectionRight, Key.DirectionRight, Key.DirectionCenter)
        press(Key.DirectionDown, Key.DirectionDown)
        // Along the second row, to a card that's off the screen when the row starts from its beginning.
        repeat(7) { press(Key.DirectionRight) }
        val card = focused()
        assertTrue("far along the second row, not on $card", drama.cards.drop(7).any { card.contains(it.title) })
        press(Key.DirectionCenter)
        assertTrue("Play has focus on the title's page", focused().contains("Play"))
        back()
        compose.onNodeWithText("Drama").assertExists()
        assertEquals(card, focused())
    }

    @Test fun aTitlesPageStartsOnResume() {
        show {
            MediaDetailContent(
                movieDetailState(SampleMedia.movie, SampleMedia.movieDetails, null,
                    io.github.zell71.shieldiptv.domain.WatchProgress(2_530_000, 6_420_000, 0), loading = false, hasTmdbKey = false),
                MediaDetailActions(),
            )
        }
        assertTrue(focused(), focused().contains("Resume from"))
    }

    @Test fun seeAllStartsOnTheFirstPoster() {
        show { MediaGridContent("Action", action.cards) {} }
        assertTrue(focused(), focused().contains(action.cards[0].title))
    }

    // ---- Settings and reminders ----

    @Test fun removingAsksFirstAndStartsOnCancel() {
        var removed = 0
        show {
            SourceRow(SourceEntity(1, "My IPTV", SourceEntity.TYPE_XTREAM), open = true, syncOn = true, SourceRowActions(remove = { removed++ }))
        }
        compose.onNodeWithText("Remove playlist").requestFocus()
        press(Key.DirectionCenter)
        compose.onNode(hasText("other TVs", substring = true)).assertExists()
        assertEquals("Cancel", focused())
        press(Key.DirectionCenter)
        assertEquals(0, removed)
        assertTrue(focused(), focused().startsWith("My IPTV"))
        compose.onNodeWithText("Remove playlist").requestFocus()
        press(Key.DirectionCenter, Key.DirectionRight, Key.DirectionCenter)
        assertEquals(1, removed)
    }

    @Test fun aReminderStartsOnWatch() {
        show {
            ReminderCard(ReminderEntity(1, "UK|bbc one", SampleData.NOW, SampleData.NOW + 1, "BBC One", "News"), SampleData.NOW, {}, {})
        }
        assertEquals("Watch", focused())
    }
}
