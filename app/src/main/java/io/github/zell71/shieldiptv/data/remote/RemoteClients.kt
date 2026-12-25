package io.github.zell71.shieldiptv.data.remote

import kotlinx.serialization.json.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** An Xtream login. Kept only in memory and in the encrypted store, never logged. */
data class XtreamLogin(val serverUrl: String, val username: String, val password: String) {
    override fun toString() = "XtreamLogin(***)"
}

object XtreamUrls {
    /** Accepts "host:port", "http://host:port/" or a full address such as one ending in player_api.php or get.php. */
    fun base(serverUrl: String): HttpUrl {
        var text = serverUrl.trim()
        if (!text.startsWith("http://", ignoreCase = true) && !text.startsWith("https://", ignoreCase = true)) {
            text = "http://$text"
        }
        text = text.substringBefore('?').trimEnd('/')
        if (text.endsWith(".php", ignoreCase = true)) text = text.substringBeforeLast('/').trimEnd('/')
        return text.toHttpUrlOrNull() ?: throw SourceException("The server address doesn't look right")
    }

    /**
     * Whether an address typed into a form is sent over plain http, where anyone in between can read the
     * login. An address with no http:// or https:// counts, because [base] uses http for it.
     */
    fun sendsPlainHttp(address: String): Boolean =
        address.isNotBlank() && !address.trim().startsWith("https://", ignoreCase = true)

    fun api(login: XtreamLogin, action: String?): HttpUrl =
        base(login.serverUrl).newBuilder()
            .addPathSegment("player_api.php")
            .addQueryParameter("username", login.username)
            .addQueryParameter("password", login.password)
            .apply { if (action != null) addQueryParameter("action", action) }
            .build()

    fun guide(login: XtreamLogin): HttpUrl =
        base(login.serverUrl).newBuilder()
            .addPathSegment("xmltv.php")
            .addQueryParameter("username", login.username)
            .addQueryParameter("password", login.password)
            .build()

    fun live(login: XtreamLogin, streamId: String, extension: String): String = play(login, "live", streamId, extension)

    fun movie(login: XtreamLogin, streamId: String, extension: String): String = play(login, "movie", streamId, extension)

    fun episode(login: XtreamLogin, episodeId: String, extension: String): String = play(login, "series", episodeId, extension)

    /** A past show on a catch-up channel. The start time is in the provider's time zone. */
    fun timeshift(login: XtreamLogin, minutes: Int, start: String, streamId: String): String =
        base(login.serverUrl).newBuilder()
            .addPathSegment("timeshift")
            .addPathSegment(login.username)
            .addPathSegment(login.password)
            .addPathSegment(minutes.toString())
            .addPathSegment(start)
            .addPathSegment("$streamId.ts")
            .build()
            .toString()

    /** Play addresses carry the login in their path, so they are never logged or shown. */
    private fun play(login: XtreamLogin, kind: String, id: String, extension: String): String =
        base(login.serverUrl).newBuilder()
            .addPathSegment(kind)
            .addPathSegment(login.username)
            .addPathSegment(login.password)
            .addPathSegment("$id.$extension")
            .build()
            .toString()

    fun withParam(url: HttpUrl, name: String, value: String): HttpUrl = url.newBuilder().addQueryParameter(name, value).build()
}

class XtreamClient(private val http: OkHttpClient) {
    suspend fun account(login: XtreamLogin) = XtreamParser.parseAccount(get(XtreamUrls.api(login, null)))
    suspend fun liveCategories(login: XtreamLogin) =
        stream(XtreamUrls.api(login, "get_live_categories")) { XtreamParser.parseCategories(it) }
    suspend fun liveStreams(login: XtreamLogin) =
        stream(XtreamUrls.api(login, "get_live_streams")) { XtreamParser.parseStreams(it) }
    suspend fun movieCategories(login: XtreamLogin) =
        stream(XtreamUrls.api(login, "get_vod_categories")) { XtreamParser.parseCategories(it) }
    suspend fun <T> movies(login: XtreamLogin, map: (XtreamMovie) -> T) =
        stream(XtreamUrls.api(login, "get_vod_streams")) { MediaParser.parseMovies(it, map) }
    suspend fun seriesCategories(login: XtreamLogin) =
        stream(XtreamUrls.api(login, "get_series_categories")) { XtreamParser.parseCategories(it) }
    suspend fun <T> series(login: XtreamLogin, map: (XtreamSeries) -> T) =
        stream(XtreamUrls.api(login, "get_series")) { MediaParser.parseSeries(it, map) }
    suspend fun movieInfo(login: XtreamLogin, streamId: String) =
        MediaParser.parseMovieInfo(get(XtreamUrls.withParam(XtreamUrls.api(login, "get_vod_info"), "vod_id", streamId)))
    suspend fun seriesInfo(login: XtreamLogin, seriesId: String) =
        MediaParser.parseSeriesInfo(get(XtreamUrls.withParam(XtreamUrls.api(login, "get_series_info"), "series_id", seriesId)))

    /** Big lists are read item by item as they download, rather than as one long text. */
    private suspend fun <T> stream(url: HttpUrl, read: (Sequence<JsonObject>) -> T): T = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw SourceException("The server answered with error ${response.code}")
            val body = response.body ?: return@use read(emptySequence())
            try {
                read(XtreamParser.objects(body.byteStream().buffered()))
            } catch (e: kotlinx.serialization.SerializationException) {
                throw SourceException("The server's reply couldn't be read")
            }
        }
    }

    private suspend fun get(url: HttpUrl): String = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw SourceException("The server answered with error ${response.code}")
            response.body?.string() ?: ""
        }
    }
}

class M3uClient(private val http: OkHttpClient) {
    suspend fun fetch(playlistUrl: String): M3uPlaylist = withContext(Dispatchers.IO) {
        val url = playlistUrl.trim().toHttpUrlOrNull()
            ?: throw SourceException("The playlist address doesn't look right")
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw SourceException("The server answered with error ${response.code}")
            val reader = response.body?.charStream()?.buffered()
                ?: throw SourceException("The playlist was empty")
            val playlist = reader.useLines { M3uParser.parse(it) }
            // A web page or an error message sent with status 200 has neither channels nor the header line.
            if (playlist.entries.isEmpty() && !playlist.hasHeader) throw SourceException("That address didn't return a playlist")
            playlist
        }
    }
}
