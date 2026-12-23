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
import io.github.zell71.shieldiptv.ui.home.TabbedFrame
import io.github.zell71.shieldiptv.ui.home.buildHomeState
import io.github.zell71.shieldiptv.ui.live.FAVOURITES_KEY
import io.github.zell71.shieldiptv.ui.live.GuideRowModel
import io.github.zell71.shieldiptv.ui.live.LiveTvActions
import io.github.zell71.shieldiptv.ui.live.LiveTvContent
import io.github.zell71.shieldiptv.ui.live.LiveTvState
import io.github.zell71.shieldiptv.ui.live.NowPlayingModel
import io.github.zell71.shieldiptv.ui.player.FakeVideo
import io.github.zell71.shieldiptv.ui.player.PlayerOverlay
import io.github.zell71.shieldiptv.ui.player.PlayerOverlayState
import io.github.zell71.shieldiptv.ui.theme.ShieldIptvTheme
import java.util.TimeZone
import org.junit.Before
import org.junit.Rule
import org.junit.Test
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
    private val windowEnd = windowStart + 2 * 60 * 60 * 1000L
    private val programmes = SampleData.programmes(windowStart)
    private val byGuide = programmes.groupBy { it.channelId }

    @Before fun sydneyTime() {
        TimeZone.setDefault(TimeZone.getTimeZone("Australia/Sydney"))
    }

    private fun shot(name: String, content: @Composable () -> Unit) {
        compose.setContent { ShieldIptvTheme { content() } }
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    @Test fun home() = shot("1-home") {
        val c = SampleData.channels
        TabbedFrame(selected = 0, onSelect = {}) {
            HomeContent(
                buildHomeState(
                    hasSource = true,
                    favourites = listOf(c[0], c[4], c[8], c[10]),
                    recent = listOf(c[2], c[0], c[6], c[9]),
                    most = listOf(c[0], c[2], c[4], c[11], c[7]),
                    programmes = programmes,
                    now = SampleData.NOW,
                ),
                onWatch = {},
            )
        }
    }

    @Test fun guideWithPreview() = shot("2-guide") {
        val c = SampleData.channels
        TabbedFrame(selected = 1, onSelect = {}) {
            LiveTvContent(
                state = LiveTvState(
                    sources = listOf(1L to "Sydney free-to-air (test)"),
                    sourceId = 1L,
                    groups = SampleData.groups,
                    expandedCodes = emptySet(),
                    showHidden = false,
                    selectedKey = FAVOURITES_KEY,
                    favouriteCount = 6,
                    title = "Favourites",
                    rows = c.take(8).map { ch ->
                        GuideRowModel(ch, byGuide[ch.guideId].orEmpty(), favourite = true, playing = ch == c[2])
                    },
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    now = SampleData.NOW,
                    nowPlaying = NowPlayingModel("7mate", "Bridge Of Lies", 22, "Outback Truckers"),
                ),
                actions = LiveTvActions(),
                preview = { FakeVideo("7mate") },
            )
        }
    }

    @Test fun categoryGroups() = shot("3-category-groups") {
        val c = SampleData.channels
        val uk = SampleData.groups.first()
        TabbedFrame(selected = 1, onSelect = {}) {
            LiveTvContent(
                state = LiveTvState(
                    sources = listOf(1L to "Sample Xtream"),
                    sourceId = 1L,
                    groups = SampleData.groups,
                    expandedCodes = setOf("UK"),
                    showHidden = false,
                    selectedKey = uk.categories.first().key,
                    favouriteCount = 6,
                    title = uk.categories.first().name,
                    rows = c.take(8).map { ch -> GuideRowModel(ch, byGuide[ch.guideId].orEmpty(), favourite = false, playing = false) },
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    now = SampleData.NOW,
                    nowPlaying = null,
                ),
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
                pickerOpen = true,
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
                ),
                infoVisible = true,
                pickerOpen = false,
                versions = emptyList(),
                currentStreamId = ch.variants.first().streamId,
                onPick = {},
            )
        }
    }
}
