package io.github.zell71.shieldiptv.data.guide

import android.util.Xml
import io.github.zell71.shieldiptv.data.remote.SourceException
import java.io.BufferedInputStream
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Downloads and reads an XMLTV guide, gzipped or not. The HTTP client has a cache, so a server that
 * sends ETag or Last-Modified gets a conditional request and an unchanged guide isn't downloaded again.
 * The whole file is read before anything is saved, so a download that breaks halfway changes nothing.
 */
class GuideClient(private val http: OkHttpClient) {
    suspend fun fetch(url: String, windowStart: Long, windowEnd: Long): Guide = withContext(Dispatchers.IO) {
        val address = url.trim().toHttpUrlOrNull() ?: throw SourceException("The guide address doesn't look right")
        http.newCall(Request.Builder().url(address).build()).execute().use { response ->
            if (!response.isSuccessful) throw SourceException("The guide server answered with error ${response.code}")
            val body = response.body ?: throw SourceException("The guide download was empty")
            val raw = BufferedInputStream(body.byteStream())
            raw.mark(4)
            val first = raw.read()
            val second = raw.read()
            raw.reset()
            val input = if (first == 0x1f && second == 0x8b) GZIPInputStream(raw) else raw
            input.use { XmltvParser.parse(Xml.newPullParser(), it, windowStart, windowEnd) }
        }
    }
}
