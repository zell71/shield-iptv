package io.github.zell71.shieldiptv.data.media

import io.github.zell71.shieldiptv.data.remote.str
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import io.github.zell71.shieldiptv.domain.ListedTitle

data class Artwork(val posterUrl: String?, val backdropUrl: String?, val overview: String?) {
    val isEmpty get() = posterUrl == null && backdropUrl == null
}

/** What a lookup came to. A failure says nothing about the title, so it must never be saved as "no picture". */
sealed interface ArtworkResult {
    data class Found(val artwork: Artwork) : ArtworkResult
    data object None : ArtworkResult
    data object Failed : ArtworkResult
}

enum class KeyCheck { Works, Refused, Unreachable }

/**
 * Free picture lookups: TMDB (your own key, credited in Settings) for movies and shows, and TVmaze
 * (no key, CC BY-SA, credited too) as a second source for shows. Only titles are sent, never logins.
 */
class ArtworkClient(
    private val http: OkHttpClient,
    private val tmdbBase: HttpUrl = "https://api.themoviedb.org/3".toHttpUrl(),
    private val tvmazeBase: HttpUrl = "https://api.tvmaze.com".toHttpUrl(),
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun tmdb(apiKey: String, isTv: Boolean, tmdbId: String?, title: String, year: Int?): ArtworkResult {
        val kind = if (isTv) "tv" else "movie"
        val url = if (tmdbId != null) {
            tmdbBase.newBuilder().addPathSegment(kind).addPathSegment(tmdbId).build()
        } else {
            tmdbBase.newBuilder().addPathSegment("search").addPathSegment(kind)
                .addQueryParameter("query", title)
                .apply { if (year != null) addQueryParameter(if (isTv) "first_air_date_year" else "year", year.toString()) }
                .build()
        }
        val root = when (val reply = get(withKey(url, apiKey), bearer = apiKey.takeIf { it.length > 60 })) {
            is Reply.Body -> parse(reply.text) ?: return ArtworkResult.Failed
            Reply.NotFound -> return ArtworkResult.None
            Reply.Refused, Reply.Failed -> return ArtworkResult.Failed
        }
        val hit = if (tmdbId != null) root else (root["results"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return ArtworkResult.None
        return result(Artwork(
            posterUrl = hit.str("poster_path")?.let { "https://image.tmdb.org/t/p/w500$it" },
            backdropUrl = hit.str("backdrop_path")?.let { "https://image.tmdb.org/t/p/w1280$it" },
            overview = hit.str("overview")?.takeIf { it.isNotBlank() },
        ))
    }

    /**
     * One of TMDB's lists, such as trending/movie/week or movie/upcoming, as titles with their TMDB number.
     * Only the key and the list's name are sent.
     */
    suspend fun tmdbList(apiKey: String, path: String, isTv: Boolean, region: String? = null, page: Int = 1): List<ListedTitle> {
        val url = tmdbBase.newBuilder().addPathSegments(path)
            .addQueryParameter("page", page.toString())
            .apply { if (region != null) addQueryParameter("region", region) }.build()
        val reply = get(withKey(url, apiKey), bearer = apiKey.takeIf { it.length > 60 }) as? Reply.Body ?: return emptyList()
        val root = parse(reply.text) ?: return emptyList()
        return (root["results"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.mapNotNull { r ->
            val title = (if (isTv) r.str("name") ?: r.str("original_name") else r.str("title") ?: r.str("original_title")) ?: return@mapNotNull null
            val date = if (isTv) r.str("first_air_date") else r.str("release_date")
            ListedTitle(
                tmdbId = r.str("id"),
                title = title,
                year = date?.take(4)?.toIntOrNull(),
                posterUrl = r.str("poster_path")?.let { "https://image.tmdb.org/t/p/w500$it" },
                releaseDate = date?.takeIf { it.isNotBlank() },
            )
        }
    }

    /** Checks a key with TMDB's configuration call. */
    suspend fun checkTmdbKey(apiKey: String): KeyCheck {
        val url = withKey(tmdbBase.newBuilder().addPathSegment("configuration").build(), apiKey)
        return when (get(url, bearer = apiKey.takeIf { it.length > 60 })) {
            is Reply.Body -> KeyCheck.Works
            Reply.Refused, Reply.NotFound -> KeyCheck.Refused
            Reply.Failed -> KeyCheck.Unreachable
        }
    }

    suspend fun tvmaze(title: String): ArtworkResult {
        val url = tvmazeBase.newBuilder().addPathSegments("singlesearch/shows").addQueryParameter("q", title).build()
        val show = when (val reply = get(url, bearer = null)) {
            is Reply.Body -> parse(reply.text) ?: return ArtworkResult.Failed
            Reply.NotFound -> return ArtworkResult.None
            Reply.Refused, Reply.Failed -> return ArtworkResult.Failed
        }
        val image = show["image"] as? JsonObject
        val poster = (image?.str("original") ?: image?.str("medium"))?.replace("http://", "https://")
        return result(Artwork(poster, null, show.str("summary")?.replace(Regex("<[^>]+>"), "")?.trim()?.takeIf { it.isNotBlank() }))
    }

    private fun result(artwork: Artwork) = if (artwork.isEmpty) ArtworkResult.None else ArtworkResult.Found(artwork)

    private fun parse(body: String): JsonObject? = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject

    private fun withKey(url: HttpUrl, apiKey: String): HttpUrl =
        if (apiKey.length > 60) url else url.newBuilder().addQueryParameter("api_key", apiKey).build()

    private sealed interface Reply {
        data class Body(val text: String) : Reply
        data object NotFound : Reply
        /** The key isn't accepted. */
        data object Refused : Reply
        /** No connection, too many requests, or the service is having trouble. */
        data object Failed : Reply
    }

    private suspend fun get(url: HttpUrl, bearer: String?): Reply = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(url).apply { if (bearer != null) header("Authorization", "Bearer $bearer") }.build()
            http.newCall(request).execute().use { r ->
                when {
                    r.isSuccessful -> Reply.Body(r.body?.string().orEmpty())
                    r.code == 404 -> Reply.NotFound
                    r.code == 401 -> Reply.Refused
                    else -> Reply.Failed
                }
            }
        } catch (e: IOException) {
            Reply.Failed
        }
    }
}
