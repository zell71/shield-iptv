package io.github.zell71.shieldiptv.data.media

import io.github.zell71.shieldiptv.data.remote.str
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

/**
 * Free picture lookups: TMDB (your own key, credited in Settings) for movies and shows, and TVmaze
 * (no key, CC BY-SA, credited too) as a second source for shows. Only titles are sent, never logins.
 */
class ArtworkClient(private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun tmdb(apiKey: String, isTv: Boolean, tmdbId: String?, title: String, year: Int?): Artwork? {
        val kind = if (isTv) "tv" else "movie"
        val base = "https://api.themoviedb.org/3".toHttpUrl()
        val url = if (tmdbId != null) {
            base.newBuilder().addPathSegment(kind).addPathSegment(tmdbId).build()
        } else {
            base.newBuilder().addPathSegment("search").addPathSegment(kind)
                .addQueryParameter("query", title)
                .apply { if (year != null) addQueryParameter(if (isTv) "first_air_date_year" else "year", year.toString()) }
                .build()
        }
        val body = get(withKey(url, apiKey), bearer = apiKey.takeIf { it.length > 60 }) ?: return null
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val hit = if (tmdbId != null) root else (root["results"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        return Artwork(
            posterUrl = hit.str("poster_path")?.let { "https://image.tmdb.org/t/p/w500$it" },
            backdropUrl = hit.str("backdrop_path")?.let { "https://image.tmdb.org/t/p/w1280$it" },
            overview = hit.str("overview")?.takeIf { it.isNotBlank() },
        )
    }

    /**
     * One of TMDB's lists, such as trending/movie/week or movie/upcoming, as titles with their TMDB number.
     * Only the key and the list's name are sent.
     */
    suspend fun tmdbList(apiKey: String, path: String, isTv: Boolean, region: String? = null, page: Int = 1): List<ListedTitle> {
        val url = "https://api.themoviedb.org/3".toHttpUrl().newBuilder().addPathSegments(path)
            .addQueryParameter("page", page.toString())
            .apply { if (region != null) addQueryParameter("region", region) }.build()
        val body = get(withKey(url, apiKey), bearer = apiKey.takeIf { it.length > 60 }) ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return emptyList()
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
    suspend fun tmdbKeyWorks(apiKey: String): Boolean {
        val url = withKey("https://api.themoviedb.org/3/configuration".toHttpUrl(), apiKey)
        return get(url, bearer = apiKey.takeIf { it.length > 60 }) != null
    }

    suspend fun tvmaze(title: String): Artwork? {
        val url = "https://api.tvmaze.com/singlesearch/shows".toHttpUrl().newBuilder().addQueryParameter("q", title).build()
        val body = get(url, bearer = null) ?: return null
        val show = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return null
        val image = show["image"] as? JsonObject
        val poster = (image?.str("original") ?: image?.str("medium"))?.replace("http://", "https://")
        return Artwork(poster, null, show.str("summary")?.replace(Regex("<[^>]+>"), "")?.trim()?.takeIf { it.isNotBlank() })
    }

    private fun withKey(url: HttpUrl, apiKey: String): HttpUrl =
        if (apiKey.length > 60) url else url.newBuilder().addQueryParameter("api_key", apiKey).build()

    private suspend fun get(url: HttpUrl, bearer: String?): String? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(url).apply { if (bearer != null) header("Authorization", "Bearer $bearer") }.build()
            http.newCall(request).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
        }.getOrNull()
    }
}
