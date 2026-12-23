package io.github.zell71.shieldiptv.data.remote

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
    /** Accepts "host:port", "http://host:port/" or a full player_api.php address. */
    fun base(serverUrl: String): HttpUrl {
        var text = serverUrl.trim()
        if (!text.startsWith("http://", ignoreCase = true) && !text.startsWith("https://", ignoreCase = true)) {
            text = "http://$text"
        }
        text = text.substringBefore('?').removeSuffix("/").removeSuffix("/player_api.php").removeSuffix("/")
        return text.toHttpUrlOrNull() ?: throw SourceException("The server address doesn't look right")
    }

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

    fun live(login: XtreamLogin, streamId: String, extension: String): String =
        base(login.serverUrl).newBuilder()
            .addPathSegment("live")
            .addPathSegment(login.username)
            .addPathSegment(login.password)
            .addPathSegment("$streamId.$extension")
            .build()
            .toString()
}

class XtreamClient(private val http: OkHttpClient) {
    suspend fun account(login: XtreamLogin) = XtreamParser.parseAccount(get(XtreamUrls.api(login, null)))
    suspend fun liveCategories(login: XtreamLogin) =
        XtreamParser.parseCategories(get(XtreamUrls.api(login, "get_live_categories")))
    suspend fun liveStreams(login: XtreamLogin) =
        XtreamParser.parseStreams(get(XtreamUrls.api(login, "get_live_streams")))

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
            reader.useLines { M3uParser.parse(it) }
        }
    }
}
