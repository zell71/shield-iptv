package io.github.zell71.shieldiptv.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class XtreamMovie(
    val streamId: String,
    val name: String,
    val categoryId: String,
    val posterUrl: String?,
    val rating: Double?,
    val addedAt: Long?,
    val extension: String,
    val tmdbId: String?,
)

data class XtreamSeries(
    val seriesId: String,
    val name: String,
    val categoryId: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val plot: String?,
    val genre: String?,
    val releaseDate: String?,
    val rating: Double?,
    val updatedAt: Long?,
    val tmdbId: String?,
)

data class MovieDetails(
    val plot: String?,
    val cast: String?,
    val director: String?,
    val genre: String?,
    val releaseDate: String?,
    val durationSecs: Int?,
    val rating: Double?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val tmdbId: String?,
)

data class Season(val number: Int, val name: String, val posterUrl: String?)

data class Episode(
    val id: String,
    val season: Int,
    val number: Int,
    val title: String,
    val extension: String,
    val plot: String?,
    val durationSecs: Int?,
    val imageUrl: String?,
)

data class SeriesDetails(
    val plot: String?,
    val cast: String?,
    val genre: String?,
    val releaseDate: String?,
    val backdropUrl: String?,
    val seasons: List<Season>,
    val episodes: List<Episode>,
)

/** Movies and series from Xtream's player_api.php. Providers differ a lot, so every field is optional. */
object MediaParser {
    private val json = Json { isLenient = true; ignoreUnknownKeys = true }

    fun parseMovies(body: String): List<XtreamMovie> = parseMovies(XtreamParser.objects(body.byteInputStream()))

    fun parseMovies(items: Sequence<JsonObject>): List<XtreamMovie> = items.mapNotNull { o ->
        val id = o.str("stream_id") ?: return@mapNotNull null
        XtreamMovie(
            streamId = id,
            name = o.str("name")?.takeIf { it.isNotBlank() } ?: "Movie $id",
            categoryId = o.str("category_id") ?: "",
            posterUrl = o.str("stream_icon").cleanUrl(),
            rating = o.str("rating")?.toDoubleOrNull()?.takeIf { it > 0 },
            addedAt = o.str("added")?.toLongOrNull()?.times(1000),
            extension = o.str("container_extension")?.takeIf { it.isNotBlank() } ?: "mp4",
            tmdbId = (o.str("tmdb") ?: o.str("tmdb_id"))?.takeIf { it.isNotBlank() && it != "0" },
        )
    }.toList()

    fun parseSeries(body: String): List<XtreamSeries> = parseSeries(XtreamParser.objects(body.byteInputStream()))

    fun parseSeries(items: Sequence<JsonObject>): List<XtreamSeries> = items.mapNotNull { o ->
        val id = o.str("series_id") ?: return@mapNotNull null
        XtreamSeries(
            seriesId = id,
            name = o.str("name")?.takeIf { it.isNotBlank() } ?: "Series $id",
            categoryId = o.str("category_id") ?: "",
            posterUrl = o.str("cover").cleanUrl(),
            backdropUrl = o.firstUrl("backdrop_path"),
            plot = o.str("plot")?.takeIf { it.isNotBlank() },
            genre = o.str("genre")?.takeIf { it.isNotBlank() },
            releaseDate = (o.str("releaseDate") ?: o.str("release_date"))?.takeIf { it.isNotBlank() },
            rating = o.str("rating")?.toDoubleOrNull()?.takeIf { it > 0 },
            updatedAt = o.str("last_modified")?.toLongOrNull()?.times(1000),
            tmdbId = (o.str("tmdb") ?: o.str("tmdb_id"))?.takeIf { it.isNotBlank() && it != "0" },
        )
    }.toList()

    fun parseMovieInfo(body: String): MovieDetails {
        val root = json.parseToJsonElement(body) as? JsonObject ?: throw SourceException("The movie details couldn't be read")
        val info = root["info"] as? JsonObject ?: JsonObject(emptyMap())
        return MovieDetails(
            plot = (info.str("plot") ?: info.str("description"))?.takeIf { it.isNotBlank() },
            cast = (info.str("cast") ?: info.str("actors"))?.takeIf { it.isNotBlank() },
            director = info.str("director")?.takeIf { it.isNotBlank() },
            genre = info.str("genre")?.takeIf { it.isNotBlank() },
            releaseDate = (info.str("releasedate") ?: info.str("release_date"))?.takeIf { it.isNotBlank() },
            durationSecs = info.str("duration_secs")?.toIntOrNull()?.takeIf { it > 0 },
            rating = info.str("rating")?.toDoubleOrNull()?.takeIf { it > 0 },
            posterUrl = (info.str("movie_image") ?: info.str("cover_big")).cleanUrl(),
            backdropUrl = info.firstUrl("backdrop_path"),
            tmdbId = info.str("tmdb_id")?.takeIf { it.isNotBlank() && it != "0" },
        )
    }

    fun parseSeriesInfo(body: String): SeriesDetails {
        val root = json.parseToJsonElement(body) as? JsonObject ?: throw SourceException("The series details couldn't be read")
        val info = root["info"] as? JsonObject ?: JsonObject(emptyMap())
        val episodes = episodeObjects(root["episodes"]).mapNotNull { o ->
            val id = o.str("id") ?: return@mapNotNull null
            val epInfo = o["info"] as? JsonObject ?: JsonObject(emptyMap())
            Episode(
                id = id,
                season = o.str("season")?.toIntOrNull() ?: 1,
                number = o.str("episode_num")?.toIntOrNull() ?: 0,
                title = o.str("title")?.takeIf { it.isNotBlank() } ?: "Episode",
                extension = o.str("container_extension")?.takeIf { it.isNotBlank() } ?: "mp4",
                plot = epInfo.str("plot")?.takeIf { it.isNotBlank() },
                durationSecs = epInfo.str("duration_secs")?.toIntOrNull()?.takeIf { it > 0 },
                imageUrl = epInfo.str("movie_image").cleanUrl(),
            )
        }.sortedWith(compareBy({ it.season }, { it.number }))
        val listed = (root["seasons"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { s ->
            val number = s.str("season_number")?.toIntOrNull() ?: return@mapNotNull null
            Season(number, s.str("name")?.takeIf { it.isNotBlank() } ?: "Season $number", s.str("cover").cleanUrl())
        }
        // Some providers list no seasons, or list seasons with no episodes; go by the episodes.
        val withEpisodes = episodes.map { it.season }.distinct().sorted()
        val seasons = withEpisodes.map { n -> listed.firstOrNull { it.number == n } ?: Season(n, "Season $n", null) }
        return SeriesDetails(
            plot = info.str("plot")?.takeIf { it.isNotBlank() },
            cast = info.str("cast")?.takeIf { it.isNotBlank() },
            genre = info.str("genre")?.takeIf { it.isNotBlank() },
            releaseDate = (info.str("releaseDate") ?: info.str("release_date"))?.takeIf { it.isNotBlank() },
            backdropUrl = info.firstUrl("backdrop_path"),
            seasons = seasons,
            episodes = episodes,
        )
    }

    /** Episodes come as {"1": [..], "2": [..]} from most providers, and as [[..], [..]] from some. */
    private fun episodeObjects(element: JsonElement?): List<JsonObject> = when (element) {
        is JsonObject -> element.values.flatMap { (it as? JsonArray).orEmpty() }.mapNotNull { it as? JsonObject }
        is JsonArray -> element.flatMap { (it as? JsonArray) ?: listOf(it) }.mapNotNull { it as? JsonObject }
        else -> emptyList()
    }

    private fun objects(body: String): List<JsonObject> =
        (json.parseToJsonElement(body) as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

    private fun JsonObject.firstUrl(key: String): String? = when (val v = this[key]) {
        is JsonArray -> v.firstNotNullOfOrNull { (it as? JsonPrimitive)?.content.cleanUrl() }
        is JsonPrimitive -> v.content.cleanUrl()
        else -> null
    }

    private fun String?.cleanUrl(): String? = this?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) }
}
