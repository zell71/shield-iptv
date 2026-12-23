package io.github.zell71.shieldiptv.screenshots

import io.github.zell71.shieldiptv.data.guide.GuideProgramme
import io.github.zell71.shieldiptv.domain.CategoryGrouping
import io.github.zell71.shieldiptv.domain.CategoryInfo
import io.github.zell71.shieldiptv.domain.ChannelInfo
import io.github.zell71.shieldiptv.domain.ChannelMerging
import io.github.zell71.shieldiptv.domain.MergedChannel
import io.github.zell71.shieldiptv.domain.NameParser

/**
 * Data for the screenshots. Channel names come from the free Sydney list; the UK category names are
 * made up in the style of a typical Xtream provider. Programme titles are made up.
 */
object SampleData {
    // 7:10 PM on Dec 23, 2026 in Sydney (UTC+11).
    const val NOW = 1_798_013_400_000L
    private const val MIN = 60_000L

    private val sydney = listOf(
        "Seven", "7two", "7mate", "7flix", "Channel 9", "9Gem", "9Go!", "9Life", "ABC TV", "ABC Kids", "SBS", "10",
    )
    private val titles = listOf(
        "Seven News", "Home and Away", "Bridge Of Lies", "Escape to the Country", "A Current Affair", "Pointless",
        "Friends", "Chateau DIY", "Murdoch Mysteries", "Bluey", "World News", "The Project", "Outback Truckers",
        "The Amazing Race", "Gardening Australia", "Hot Seat",
    )

    private val blurbs = mapOf(
        "Seven News" to "The day's main stories from around Sydney and the rest of the country, with sport and weather.",
        "Bridge Of Lies" to "Four contestants answer quick-fire questions to stay on the bridge and build the prize fund.",
        "Escape to the Country" to "A couple looking for a quiet life search three country homes on a fixed budget.",
        "Outback Truckers" to "Drivers haul heavy loads across the outback, racing the weather and the clock.",
        "The Amazing Race" to "Teams race across three continents, with a new challenge at every stop.",
        "Gardening Australia" to "Practical tips for the summer garden, from watering to growing tomatoes in pots.",
    )
    private fun blurb(title: String) = blurbs[title] ?: "A made-up episode description, to show how the details look on screen."

    val channels: List<MergedChannel> = ChannelMerging.merge(
        sydney.mapIndexed { i, name -> ChannelInfo("s$i", name, name, emptyList(), null, "g$i", i, null, guideId = "g$i") }
    )

    /** UK-style duplicates, to show the version list. */
    val sportsVersions: MergedChannel = ChannelMerging.merge(
        listOf(
            ChannelInfo("u1", "UK: SAMPLE SPORTS NEWS HD", "SAMPLE SPORTS NEWS", listOf("HD"), null, null, 0, null),
            ChannelInfo("u2", "UK: SAMPLE SPORTS NEWS RAW", "SAMPLE SPORTS NEWS", listOf("RAW"), null, null, 1, null),
            ChannelInfo("u3", "UK: SAMPLE SPORTS NEWS HEVC", "SAMPLE SPORTS NEWS", listOf("HEVC"), null, null, 2, null),
        )
    ).single()

    fun programmes(windowStart: Long): List<GuideProgramme> = channels.flatMapIndexed { i, c ->
        var start = windowStart - (i % 3 + 1) * 20 * MIN
        val out = mutableListOf<GuideProgramme>()
        var n = 0
        while (start < windowStart + 3 * 60 * MIN) {
            val length = listOf(30, 60, 45, 90, 30)[(i + n) % 5] * MIN
            out += GuideProgramme(c.guideId!!, start, start + length, titles[(i * 3 + n) % titles.size],
                if (n % 2 == 0) "Season ${2 + i % 5}, episode ${3 + n}" else null, blurb(titles[(i * 3 + n) % titles.size]))
            start += length
            n++
        }
        out
    }

    val categoryNames = listOf(
        "UK| GENERAL ᴴᴰ/ᴿᴬᵂ", "UK| GENERAL ʰᵉᵛᶜ", "UK| NEWS ᴴᴰ/ᴿᴬᵂ", "UK| NEWS ʰᵉᵛᶜ", "UK| SPORTS ᴴᴰ/ᴿᴬᵂ",
        "UK| CINEMA ᴴᴰ", "UK| KIDS", "UK| DOCUMENTARIES ᴿᴬᵂ", "US| ENTERTAINMENT", "US| NEWS", "US| SPORTS ᴴᴰ",
        "CA| GENERAL", "IE| GENERAL", "Sydney", "Au", "World",
    )

    val groups = CategoryGrouping.group(
        categoryNames.mapIndexed { i, raw ->
            NameParser.parse(raw).let { CategoryInfo("c$i", it.countryCode, it.baseName, it.qualities, i) }
        },
        pinned = listOf("UK"),
        hiddenKeys = emptySet(),
        showHidden = false,
    )
}
