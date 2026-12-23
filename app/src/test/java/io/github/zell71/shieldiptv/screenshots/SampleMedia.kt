package io.github.zell71.shieldiptv.screenshots

import io.github.zell71.shieldiptv.data.db.KIND_EPISODE
import io.github.zell71.shieldiptv.data.db.MovieEntity
import io.github.zell71.shieldiptv.data.db.ProgressEntity
import io.github.zell71.shieldiptv.data.db.SeriesEntity
import io.github.zell71.shieldiptv.data.remote.Episode
import io.github.zell71.shieldiptv.data.remote.MovieDetails
import io.github.zell71.shieldiptv.data.remote.Season
import io.github.zell71.shieldiptv.data.remote.SeriesDetails
import io.github.zell71.shieldiptv.domain.WatchProgress
import io.github.zell71.shieldiptv.ui.media.MediaBrowseState
import io.github.zell71.shieldiptv.ui.media.MediaRow
import io.github.zell71.shieldiptv.ui.shell.PlaylistChoice
import io.github.zell71.shieldiptv.ui.media.card
import io.github.zell71.shieldiptv.ui.media.ranked
import io.github.zell71.shieldiptv.ui.search.SearchChannel
import io.github.zell71.shieldiptv.ui.search.SearchState

/** Made-up movies and shows for the screenshots. No real titles or artwork. */
object SampleMedia {
    private val movieTitles = listOf(
        "The Long Road", "Harbour Lights", "Paper Kites", "Night Shift", "Salt and Iron", "The Quiet Year",
        "Blue Mountain", "Second Wind", "Northbound", "Glass House", "Echo Point", "The Last Ferry",
    )
    private val showTitles = listOf(
        "Quiet Valley", "Station Seven", "The Orchard", "Coastline", "Night Market", "Fieldwork", "Lantern Street", "Afterhours",
    )

    fun movies(category: String, offset: Int) = movieTitles.indices.map { i ->
        val t = movieTitles[(i + offset) % movieTitles.size]
        MovieEntity(1, "$category$i", t, t, 2015 + (i + offset) % 10, "UK", category, null, 6.1 + ((i * 3 + offset) % 30) / 10.0,
            null, "mkv", null)
    }

    fun series(category: String, offset: Int) = showTitles.indices.map { i ->
        val t = showTitles[(i + offset) % showTitles.size]
        SeriesEntity(1, "$category$i", t, t, 2016 + i % 8, "UK", category, null, null, null,
            listOf("Drama", "Comedy", "Crime", "Documentary")[(i + offset) % 4], 7.0 + i / 10.0, null, null)
    }

    val movieBrowse = MediaBrowseState(
        heading = "Movies",
        countries = listOf("EN", "AR", "FR", "Other"),
        country = "EN",
        rows = listOf(
            MediaRow("Continue watching", movies("cw", 3).take(3).mapIndexed { i, m -> m.card(WatchProgress(listOf(2_000_000L, 4_100_000L, 900_000L)[i], 6_000_000, 0)) }),
            MediaRow("Recently added", movies("ra", 0).map { it.card() }),
            MediaRow("New Release", movies("nr", 5).map { it.card() }, "nr"),
        ),
    )

    /** Movies with the TMDB rows on, as they look once you've added your key. */
    val movieDiscovery = MediaBrowseState(
        heading = "Movies",
        countries = listOf("EN", "AR", "FR", "Other"),
        country = "EN",
        rows = listOf(
            MediaRow("Top 10 this week", movies("tt", 2).take(10).map { it.card() }).ranked(),
            MediaRow("Popular", movies("po", 6).map { it.card() }),
            MediaRow("Coming soon", movies("cs", 9).take(4).map { it.card() }),
            MediaRow("New Release", movies("nr", 5).map { it.card() }, "nr"),
        ),
    )

    val search = SearchState(
        query = "night",
        playlist = "Pulse",
        channels = listOf(
            SearchChannel("Night Owl TV", null, null),
            SearchChannel("Nightline News", null, null),
            SearchChannel("Night Sports", null, null),
        ),
        movies = movies("sm", 3).filter { it.title.contains("Night") || it.title.contains("Northbound") }.map { it.card() },
        series = series("ss", 4).filter { it.title.startsWith("Night") }.map { it.card() },
    )

    val seriesBrowse = MediaBrowseState(
        heading = "Series",
        countries = listOf("Netflix", "Disney+", "Discovery+", "EN", "Other"),
        country = "Netflix",
        rows = listOf(
            MediaRow("Recently updated", series("ru", 0).map { it.card() }),
            MediaRow("Netflix Series · Dolby Audio · 4K", (series("nf", 3) + series("nf2", 1)).map { it.card() }, "nf"),
            MediaRow("Netflix Docu-Series", series("nd", 5).map { it.card() }),
        ),
    )

    val playlists = listOf(PlaylistChoice(1, "Pulse", "xtream"), PlaylistChoice(2, "Sydney free-to-air (test)", "m3u"))

    val movie = movies("dr", 0).first()
    val movieDetails = MovieDetails(
        plot = "Two estranged brothers drive across the country to scatter their father's ashes, and find out how little they knew him. A made-up film for the screenshots.",
        cast = "A. Actor, B. Actor, C. Actor", director = "D. Director", genre = "Drama", releaseDate = "2021-06-11",
        durationSecs = 6420, rating = 7.4, posterUrl = null, backdropUrl = null, tmdbId = null,
    )

    val show = series("cr", 0).first()
    val showDetails = SeriesDetails(
        plot = "When a stranger arrives in a small valley town, an old secret starts to come out. A made-up show for the screenshots.",
        cast = "E. Actor, F. Actor", genre = "Drama, Mystery", releaseDate = "2019-04-02", backdropUrl = null,
        seasons = listOf(Season(1, "Season 1", null), Season(2, "Season 2", null), Season(3, "Season 3", null)),
        episodes = (1..3).flatMap { s ->
            (1..8).map { e ->
                Episode("$s-$e", s, e, "Quiet Valley - S0${s}E0$e - " + listOf("Arrival", "The Well", "Old Roads", "Fire Season",
                    "Letters", "The Fair", "Flood", "Home")[e - 1], "mkv", "Episode $e of season $s, made up for the screenshots.", 2700, null)
            }
        },
    )
    val showProgress = listOf(
        ProgressEntity(1, KIND_EPISODE, "2-1", "Quiet Valley", null, show.seriesId, 2, 1, "mkv", 2_700_000, 2_700_000, 1),
        ProgressEntity(1, KIND_EPISODE, "2-2", "Quiet Valley", null, show.seriesId, 2, 2, "mkv", 1_000_000, 2_700_000, 2),
    )
}
