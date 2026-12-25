package io.github.zell71.shieldiptv.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.zell71.shieldiptv.data.guide.GuideLayout
import io.github.zell71.shieldiptv.domain.ChannelVersion
import io.github.zell71.shieldiptv.ui.home.HomeContent
import io.github.zell71.shieldiptv.ui.home.buildHomeState
import io.github.zell71.shieldiptv.ui.live.FAVOURITES_KEY
import io.github.zell71.shieldiptv.ui.live.GUIDE_WINDOW_MS
import io.github.zell71.shieldiptv.ui.live.GuideRowModel
import io.github.zell71.shieldiptv.ui.live.LiveTvActions
import io.github.zell71.shieldiptv.ui.live.LiveTvContent
import io.github.zell71.shieldiptv.ui.live.LiveTvState
import io.github.zell71.shieldiptv.ui.live.NowPlayingModel
import io.github.zell71.shieldiptv.ui.live.focusedShow
import io.github.zell71.shieldiptv.ui.live.guideTabs
import io.github.zell71.shieldiptv.ui.player.FakeVideo
import io.github.zell71.shieldiptv.ui.player.PlayerOverlay
import io.github.zell71.shieldiptv.ui.player.PlayerOverlayState
import io.github.zell71.shieldiptv.ui.player.PlayerPanel
import io.github.zell71.shieldiptv.ui.media.MediaBrowseContent
import io.github.zell71.shieldiptv.ui.media.MediaGridContent
import io.github.zell71.shieldiptv.ui.media.card
import io.github.zell71.shieldiptv.ui.media.MediaDetailActions
import io.github.zell71.shieldiptv.ui.media.MediaDetailContent
import io.github.zell71.shieldiptv.ui.media.VodOverlay
import io.github.zell71.shieldiptv.ui.media.VodOverlayState
import io.github.zell71.shieldiptv.ui.media.movieDetailState
import io.github.zell71.shieldiptv.ui.media.seriesDetailState
import io.github.zell71.shieldiptv.domain.WatchProgress
import io.github.zell71.shieldiptv.ui.shell.AppFrame
import io.github.zell71.shieldiptv.ui.shell.Destination
import io.github.zell71.shieldiptv.ui.shell.LockedDestinations
import io.github.zell71.shieldiptv.ui.shell.NavUi
import io.github.zell71.shieldiptv.domain.NavLayout
import io.github.zell71.shieldiptv.ui.theme.ShieldIptvTheme
import java.util.TimeZone
import org.junit.Before
import org.junit.Rule
import io.github.zell71.shieldiptv.ui.live.ChannelMenuState
import io.github.zell71.shieldiptv.ui.live.guideDayLabel
import io.github.zell71.shieldiptv.ui.shell.ReminderCard
import io.github.zell71.shieldiptv.data.db.ReminderEntity
import io.github.zell71.shieldiptv.ui.sources.HomeRowsContent
import io.github.zell71.shieldiptv.ui.sources.XtreamForm
import io.github.zell71.shieldiptv.ui.sources.M3uForm
import io.github.zell71.shieldiptv.ui.sources.SourceRow
import io.github.zell71.shieldiptv.ui.sources.SourceRowActions
import io.github.zell71.shieldiptv.ui.media.MediaRow
import io.github.zell71.shieldiptv.data.EditableSource
import io.github.zell71.shieldiptv.data.db.SourceEntity
import io.github.zell71.shieldiptv.data.remote.DuplicateSourceException
import org.junit.Test
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import io.github.zell71.shieldiptv.ui.common.requestWhenReady
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import io.github.zell71.shieldiptv.data.update.UpdatePhase
import io.github.zell71.shieldiptv.data.update.UpdateUiState
import io.github.zell71.shieldiptv.ui.sources.UpdateActions
import io.github.zell71.shieldiptv.ui.sources.UpdateCard
import io.github.zell71.shieldiptv.data.sync.SyncPhase
import io.github.zell71.shieldiptv.data.sync.SyncUiState
import io.github.zell71.shieldiptv.ui.account.AccountActions
import io.github.zell71.shieldiptv.ui.account.AccountContent
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the main screens at TV size (1920 x 1080) with sample data. Saved under app/build/screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-xhdpi", application = android.app.Application::class)
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val windowStart = GuideLayout.windowStart(SampleData.NOW)
    private val windowEnd = windowStart + GUIDE_WINDOW_MS
    private val programmes = SampleData.programmes(windowStart)
    private val byGuide = programmes.groupBy { it.channelId }

    @Before fun sydneyTime() {
        TimeZone.setDefault(TimeZone.getTimeZone("Australia/Sydney"))
    }

    private fun shot(name: String, content: @Composable () -> Unit) {
        compose.setContent { ShieldIptvTheme { content() } }
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    private fun guideState(selectedKey: String, country: String?, pickerOpen: Boolean, favourites: Boolean, playing: Boolean): LiveTvState {
        val c = SampleData.channels
        val rows = c.take(7).map { ch ->
            GuideRowModel(ch, byGuide[ch.guideId].orEmpty(), favourite = favourites, playing = playing && ch == c[2])
        }
        return LiveTvState(
            sources = listOf(1L to "Sydney free-to-air (test)"),
            sourceId = 1L,
            countries = SampleData.groups,
            country = country,
            countryPickerOpen = pickerOpen,
            tabs = guideTabs(SampleData.groups, country, favouritesOnly = false),
            selectedKey = selectedKey,
            rows = rows,
            windowStart = windowStart,
            windowEnd = windowEnd,
            now = SampleData.NOW,
            nowPlaying = if (playing) NowPlayingModel("7mate", "Bridge Of Lies", 22, "Outback Truckers") else null,
        )
    }

    private fun LiveTvState.pointingAt(row: Int) = { focusedShow(rows, row, null, SampleData.NOW) }

    @Test fun home() = shot("1-home") {
        val c = SampleData.channels
        AppFrame(Destination.Home, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            HomeContent(
                buildHomeState(
                    hasSource = true,
                    favourites = listOf(c[0], c[4], c[8], c[10], c[2], c[6]),
                    recent = listOf(c[2], c[0], c[6], c[9]),
                    most = listOf(c[0], c[2], c[4], c[11], c[7]),
                    programmes = programmes,
                    now = SampleData.NOW,
                ),
                onWatch = {},
            )
        }
    }

    @Test fun guideWithPreview() = guideWith("2-guide")

    /** On a TV set to 24-hour time, every time follows it. */
    @Test fun guideOnA24HourTv() {
        android.provider.Settings.System.putString(
            org.robolectric.RuntimeEnvironment.getApplication().contentResolver, android.provider.Settings.System.TIME_12_24, "24",
        )
        guideWith("33-guide-24-hour")
    }

    private fun guideWith(name: String) = shot(name) {
        val guide = guideState(FAVOURITES_KEY, "UK", pickerOpen = false, favourites = true, playing = true)
        AppFrame(Destination.LiveTv, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            LiveTvContent(
                state = guide,
                actions = LiveTvActions(),
                focused = guide.pointingAt(1),
                preview = { FakeVideo("7mate") },
            )
        }
    }

    @Test fun countryPicker() = shot("3-category-groups") {
        val uk = SampleData.groups.first()
        AppFrame(Destination.LiveTv, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            LiveTvContent(
                state = guideState(uk.categories.first().key, "UK", pickerOpen = true, favourites = false, playing = false),
                actions = LiveTvActions(),
                preview = {},
            )
        }
    }

    @Test fun playerWithVersionList() = shot("4-player-versions") {
        val ch = SampleData.sportsVersions
        val versions = ch.variants.mapIndexed { i, v ->
            ChannelVersion(v, "UK: SAMPLE SPORTS NEWS ${v.label}", listOf("UK| SPORTS HD/RAW", "UK| SPORTS HD/RAW", "UK| SPORTS hevc")[i])
        }
        Box(Modifier.fillMaxSize()) {
            FakeVideo("Live video")
            PlayerOverlay(
                state = PlayerOverlayState(
                    channelName = ch.name,
                    categoryName = versions[1].categoryName,
                    versionLabel = "RAW",
                    versionPosition = 2,
                    versionCount = 3,
                    channelPosition = 4,
                    channelCount = 26,
                    nowTitle = "Sports News Live",
                    nowMinutesLeft = 35,
                    nextTitle = "The Debate",
                    error = null,
                ),
                infoVisible = true,
                panel = PlayerPanel.Versions,
                versions = versions,
                currentStreamId = versions[1].variant.streamId,
                onPick = {},
            )
        }
    }

    @Test fun playerInfoBar() = shot("5-player-info") {
        val ch = SampleData.sportsVersions
        Box(Modifier.fillMaxSize()) {
            FakeVideo("Live video")
            PlayerOverlay(
                state = PlayerOverlayState(
                    channelName = "Seven",
                    categoryName = "Sydney",
                    versionLabel = null,
                    versionPosition = 1,
                    versionCount = 1,
                    channelPosition = 1,
                    channelCount = 12,
                    nowTitle = "Seven News",
                    nowMinutesLeft = 20,
                    nextTitle = "Home and Away",
                    error = null,
                    nowProgress = 0.67f,
                    nowTimes = "6:00 PM – 7:00 PM",
                ),
                infoVisible = true,
                panel = PlayerPanel.None,
                versions = emptyList(),
                currentStreamId = ch.variants.first().streamId,
                onPick = {},
            )
        }
    }

    @Test fun playerMenu() = shot("30-player-menu") {
        Box(Modifier.fillMaxSize()) {
            FakeVideo("Live video")
            PlayerOverlay(
                state = PlayerOverlayState(
                    channelName = "UK: SAMPLE SPORTS NEWS",
                    categoryName = "UK| SPORTS HD/RAW",
                    versionLabel = "RAW",
                    versionPosition = 2,
                    versionCount = 3,
                    channelPosition = 4,
                    channelCount = 26,
                    nowTitle = "Sports News Live",
                    nowMinutesLeft = 35,
                    nextTitle = "The Debate",
                    error = null,
                    nowProgress = 0.42f,
                    nowTimes = "8:00 PM – 9:00 PM",
                    favourite = true,
                ),
                infoVisible = false,
                panel = PlayerPanel.Menu,
                versions = emptyList(),
                currentStreamId = null,
                onPick = {},
                previewFocusedButton = 0,
            )
        }
    }

    @Test fun guideTabFocus() = shot("31-guide-tab-focus") {
        AppFrame(Destination.LiveTv, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            LiveTvContent(
                state = guideState(FAVOURITES_KEY, "UK", pickerOpen = false, favourites = true, playing = true).copy(previewFocusedTab = 2),
                actions = LiveTvActions(),
                focused = guideState(FAVOURITES_KEY, "UK", pickerOpen = false, favourites = true, playing = true).pointingAt(1),
                preview = { FakeVideo("7mate") },
            )
        }
    }

    @Test fun updateAvailable() = shot("32-update-available") {
        AppFrame(Destination.Settings, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            Column {
                UpdateCard(
                    UpdateUiState(phase = UpdatePhase.Available, currentVersion = "0.9.38", newVersion = "0.9.41", checkedAt = SampleData.NOW),
                    UpdateActions(),
                )
                Spacer(Modifier.height(12.dp))
                UpdateCard(
                    UpdateUiState(phase = UpdatePhase.Downloading, currentVersion = "0.9.38", newVersion = "0.9.41", progress = 0.6f),
                    UpdateActions(),
                )
                Spacer(Modifier.height(12.dp))
                UpdateCard(UpdateUiState(phase = UpdatePhase.UpToDate, currentVersion = "0.9.41", checkedAt = SampleData.NOW, includeTests = true), UpdateActions())
            }
        }
    }

    private fun homeBehindMenu(layout: NavLayout, ui: NavUi) = shot(
        when {
            ui.optionsFor != null -> "7-menu-options"
            ui.reordering != null -> "8-menu-reorder"
            ui.playlistsOpen -> "15-playlist-switcher"
            ui.quitOpen -> "41-quit-question"
            else -> "6-menu-open"
        }
    ) {
        val c = SampleData.channels
        AppFrame(Destination.Home, layout = layout, clockOverride = SampleData.NOW, navUi = ui, playlists = SampleMedia.playlists, activePlaylist = 1) {
            HomeContent(
                buildHomeState(true, listOf(c[0], c[4], c[8], c[10]), listOf(c[2]), listOf(c[0]), programmes, SampleData.NOW),
                onWatch = {},
            )
        }
    }

    @Test fun menuOpenWithHandle() = homeBehindMenu(NavLayout.Default, NavUi(expanded = true, handleFor = Destination.Movies))

    @Test fun menuOptions() = homeBehindMenu(NavLayout.Default, NavUi(expanded = true, handleFor = Destination.Movies, optionsFor = Destination.Movies))

    @Test fun quitQuestion() = homeBehindMenu(NavLayout.Default, NavUi(expanded = true, quitOpen = true))

    /** Where the first Back from Movies lands. */
    @Test fun backToTheMenu() = shot("42-back-to-the-menu") {
        val menu = remember { FocusRequester() }
        LaunchedEffect(Unit) { menu.requestWhenReady() }
        AppFrame(Destination.Movies, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1, startFocus = menu) {
            MediaBrowseContent(SampleMedia.movieBrowse, {}, {})
        }
    }

    @Test fun menuReorder() = homeBehindMenu(
        NavLayout.Default.unpin(Destination.Series.name, LockedDestinations).unpin(Destination.Search.name, LockedDestinations),
        NavUi(expanded = true, reordering = Destination.LiveTv),
    )

    @Test fun movies() = shot("9-movies") {
        AppFrame(Destination.Movies, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            MediaBrowseContent(SampleMedia.movieBrowse, onCountry = {}, onOpen = {})
        }
    }

    @Test fun moviesTop10() = shot("16-movies-top-10") {
        AppFrame(Destination.Movies, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            MediaBrowseContent(SampleMedia.movieDiscovery, onCountry = {}, onOpen = {})
        }
    }

    @Test fun search() = shot("17-search") {
        AppFrame(Destination.Search, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            io.github.zell71.shieldiptv.ui.search.SearchContent(SampleMedia.search, onQuery = {}, onChannel = {}, onOpen = {})
        }
    }

    @Test fun series() = shot("10-series") {
        AppFrame(Destination.Series, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            MediaBrowseContent(SampleMedia.seriesBrowse, onCountry = {}, onOpen = {})
        }
    }

    @Test fun movieDetail() = shot("11-movie-detail") {
        AppFrame(Destination.Movies, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            MediaDetailContent(
                movieDetailState(SampleMedia.movie, SampleMedia.movieDetails, null, WatchProgress(2_530_000, 6_420_000, 0), false, false),
                MediaDetailActions(),
            )
        }
    }

    @Test fun seriesDetail() = shot("12-series-detail") {
        AppFrame(Destination.Series, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            MediaDetailContent(
                seriesDetailState(SampleMedia.show, SampleMedia.showDetails, null, SampleMedia.showProgress, 1, false),
                MediaDetailActions(),
            )
        }
    }

    @Test fun vodPlayer() = shot("13-movie-player") {
        Box(Modifier.fillMaxSize()) {
            FakeVideo("Movie playing")
            VodOverlay(VodOverlayState("Quiet Valley", "Season 2, episode 2", 1_000_000, 2_700_000, paused = true, error = null,
                nextLabel = "Up next: S2 E3"))
        }
    }

    /** Sample channels where the first five keep a week of past shows. */
    private fun catchupChannels() = SampleData.channels.mapIndexed { i, ch ->
        if (i < 5) ch.copy(variants = ch.variants.map { it.copy(archiveDays = 7) }) else ch
    }

    @Test fun guideReplay() = shot("18-guide-replay") {
        val pastStart = windowStart - GUIDE_WINDOW_MS
        val past = SampleData.programmes(pastStart).groupBy { it.channelId }
        val c = catchupChannels()
        val rows = c.take(7).map { ch -> GuideRowModel(ch, past[ch.guideId].orEmpty(), favourite = true, playing = false) }
        val focusedProgramme = rows[1].programmes.first { it.stop <= SampleData.NOW && it.start >= pastStart }
        AppFrame(Destination.LiveTv, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            LiveTvContent(
                state = LiveTvState(
                    sources = listOf(1L to "My IPTV"), sourceId = 1L, countries = SampleData.groups, country = "UK",
                    countryPickerOpen = false,
                    tabs = guideTabs(SampleData.groups, "UK", favouritesOnly = false, groups = listOf(7L to "Sport", 8L to "Kids")),
                    selectedKey = FAVOURITES_KEY, rows = rows, windowStart = pastStart, windowEnd = windowStart,
                    now = SampleData.NOW, nowPlaying = null,
                    dayLabel = guideDayLabel(pastStart, SampleData.NOW), movedFromNow = true,
                ),
                actions = LiveTvActions(),
                focused = { focusedShow(rows, 1, focusedProgramme, SampleData.NOW) },
                preview = {},
            )
        }
    }

    @Test fun channelMenu() = shot("19-channel-menu") {
        val c = catchupChannels()
        val rows = c.take(7).mapIndexed { i, ch ->
            val later = byGuide[ch.guideId].orEmpty().filter { it.start > SampleData.NOW }
            GuideRowModel(ch, byGuide[ch.guideId].orEmpty(), favourite = true, playing = false,
                reminderStarts = if (i == 3) later.take(1).map { it.start }.toSet() else emptySet())
        }
        AppFrame(Destination.LiveTv, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            LiveTvContent(
                state = LiveTvState(
                    sources = listOf(1L to "My IPTV"), sourceId = 1L, countries = SampleData.groups, country = "UK",
                    countryPickerOpen = false,
                    tabs = guideTabs(SampleData.groups, "UK", favouritesOnly = false, groups = listOf(7L to "Sport", 8L to "Kids")),
                    selectedKey = FAVOURITES_KEY, rows = rows, windowStart = windowStart, windowEnd = windowEnd,
                    now = SampleData.NOW, nowPlaying = null,
                    menu = ChannelMenuState(
                        channelName = c[2].name, favourite = true,
                        groups = listOf(Triple(7L, "Sport", false), Triple(8L, "Kids", true)),
                    ),
                ),
                actions = LiveTvActions(),
                focused = { focusedShow(rows, 3, rows[3].programmes.firstOrNull { it.start > SampleData.NOW }, SampleData.NOW) },
                preview = {},
            )
        }
    }

    @Test fun reminderBanner() = shot("20-reminder") {
        val c = SampleData.channels
        Box(Modifier.fillMaxSize()) {
            AppFrame(Destination.Home, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
                HomeContent(
                    buildHomeState(true, listOf(c[0], c[4], c[8], c[10]), listOf(c[2]), listOf(c[0]), programmes, SampleData.NOW),
                    onWatch = {},
                )
            }
            ReminderCard(
                ReminderEntity(1, c[4].key, SampleData.NOW + 2 * 60_000, SampleData.NOW + 62 * 60_000, c[4].name, "Saturday Night Footy"),
                SampleData.NOW, onWatch = {}, onDismiss = {},
            )
        }
    }

    @Test fun homeRows() = shot("21-home-rows") {
        AppFrame(Destination.Settings, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            HomeRowsContent(
                NavLayout(listOf("live_now", "most", "favourites", "continue"), setOf("continue")),
                onChange = {}, onDone = {},
                refreshNote = "Playlists, movies and series refresh in the background every 12 hours.",
            )
        }
    }

    @Test fun replayPlayer() = shot("22-replay-player") {
        Box(Modifier.fillMaxSize()) {
            FakeVideo("Replay")
            VodOverlay(VodOverlayState("Bridge Of Lies", "7mate · aired Wed 23 Dec, 5:00 PM", 900_000, 3_600_000, paused = false,
                error = null, nextLabel = null, replay = true))
        }
    }

    @Test fun seeAll() = shot("14-see-all") {
        AppFrame(Destination.Movies, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            MediaGridContent("New Release", (SampleMedia.movies("a", 0) + SampleMedia.movies("b", 4)).map { it.card() }) {}
        }
    }

    @Test fun playlistSwitcher() = homeBehindMenu(NavLayout.Default, NavUi(expanded = true, playlistsOpen = true))
    private fun account(name: String, state: SyncUiState, signingOut: Boolean = false, forgot: Boolean = false) = shot(name) {
        AppFrame(Destination.Settings, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            AccountContent(state, AccountActions(), now = SampleData.NOW, startSigningOut = signingOut, startForgot = forgot)
        }
    }

    @Test fun accountSignedOut() = account("23-account-sign-in", SyncUiState(SyncPhase.SignedOut))

    @Test fun accountCode() = account(
        "24-account-code",
        SyncUiState(SyncPhase.ShowingCode, userCode = "WDJB-MJHT", verificationUrl = "https://www.google.com/device",
            codeExpiresAt = SampleData.NOW + 30 * 60_000L),
    )

    @Test fun accountNewPassphrase() = account(
        "25-account-new-passphrase",
        SyncUiState(SyncPhase.Passphrase, email = "you@example.com", existingProfile = false),
    )

    @Test fun accountEnterPassphrase() = account(
        "26-account-enter-passphrase",
        SyncUiState(SyncPhase.Passphrase, email = "second@example.com", existingProfile = true,
            error = "That passphrase doesn't match the one set for this account."),
    )

    @Test fun accountSignedIn() = account(
        "27-account-synced",
        SyncUiState(SyncPhase.Ready, email = "you@example.com", syncOn = true, lastSyncAt = SampleData.NOW - 3 * 60_000L,
            versions = listOf(0L, 1L, 2L, 3L).map { SampleData.NOW - 3 * 60_000L - it * 26 * 60 * 60_000L }),
    )

    @Test fun accountSignOut() = account(
        "28-account-sign-out",
        SyncUiState(SyncPhase.Ready, email = "you@example.com", syncOn = true, lastSyncAt = SampleData.NOW - 3 * 60_000L),
        signingOut = true,
    )

    @Test fun plainHttpWarning() = shot("29-plain-http-warning") {
        AppFrame(Destination.AddPlaylist, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            XtreamForm(error = null, onCancel = {}, onSave = { _, _, _, _ -> },
                initialName = "My provider", initialServer = "http://example.invalid:8080", initialUsername = "sample")
        }
    }

    /** Two categories that tidy to the same name, and a category named like a TMDB row. */
    @Test fun rowsThatShareAName() = shot("34-rows-that-share-a-name") {
        AppFrame(Destination.Movies, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            MediaBrowseContent(
                SampleMedia.movieBrowse.copy(
                    rows = listOf(
                        MediaRow("Action · HD", SampleMedia.movies("a", 0).map { it.card() }, "11"),
                        MediaRow("Action · HD", SampleMedia.movies("b", 4).map { it.card() }, "12"),
                        MediaRow("Popular", SampleMedia.movies("c", 2).map { it.card() }),
                        MediaRow("Popular", SampleMedia.movies("d", 6).map { it.card() }, "13"),
                    ),
                ),
                onCountry = {}, onOpen = {},
            )
        }
    }

    private val provider = SourceEntity(1, "My IPTV", SourceEntity.TYPE_XTREAM, lastRefreshedAt = SampleData.NOW - 25 * 60_000L,
        channelCount = 4210, movieCount = 12040, seriesCount = 3105)
    private val sydney = SourceEntity(2, "Sydney free-to-air", SourceEntity.TYPE_M3U, lastRefreshedAt = SampleData.NOW - 25 * 60_000L, channelCount = 41)

    @Test fun playlistOpen() = shot("35-playlist-options") {
        AppFrame(Destination.Settings, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            Column {
                SourceRow(provider, open = true, syncOn = true, SourceRowActions(), now = SampleData.NOW)
                SourceRow(sydney, open = false, syncOn = true, SourceRowActions(), now = SampleData.NOW)
            }
        }
    }

    @Test fun removingAPlaylist() = shot("36-remove-playlist") {
        AppFrame(Destination.Settings, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            Column {
                SourceRow(provider, open = true, syncOn = true, SourceRowActions(), now = SampleData.NOW, startConfirming = true)
                SourceRow(sydney, open = false, syncOn = true, SourceRowActions(), now = SampleData.NOW)
            }
        }
    }

    @Test fun editingAPlaylist() = shot("37-edit-playlist") {
        AppFrame(Destination.Settings, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            XtreamForm(error = null, onCancel = {}, onSave = { _, _, _, _ -> }, syncOn = true,
                editing = EditableSource(1, SourceEntity.TYPE_XTREAM, "My IPTV", "https://example.invalid", "sample", null, null))
        }
    }

    @Test fun theSamePlaylistTwice() = shot("38-already-added") {
        AppFrame(Destination.AddPlaylist, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            M3uForm(error = DuplicateSourceException("Sydney free-to-air").message, onCancel = {}, onSave = { _, _, _ -> })
        }
    }

    /** Pictures that can't be loaded leave the name on its tile. */
    @Test fun missingPictures() = shot("39-missing-pictures") {
        AppFrame(Destination.Movies, clockOverride = SampleData.NOW, playlists = SampleMedia.playlists, activePlaylist = 1) {
            MediaGridContent("New Release", SampleMedia.movies("a", 0).map { it.card().copy(posterUrl = "file:///nowhere/${it.streamId}.jpg") }) {}
        }
    }

    @Test fun playerPaused() = shot("40-player-paused") {
        Box(Modifier.fillMaxSize()) {
            FakeVideo("Live video")
            PlayerOverlay(
                state = PlayerOverlayState("Seven", "Sydney", null, 1, 1, 1, 12, "Seven News", 20, "Home and Away", null,
                    nowProgress = 0.67f, nowTimes = "6:00 PM – 7:00 PM", paused = true),
                infoVisible = true, panel = PlayerPanel.None, versions = emptyList(), currentStreamId = null, onPick = {},
            )
        }
    }
}
