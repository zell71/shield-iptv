package io.github.zell71.shieldiptv.data.guide

import android.util.Xml
import io.github.zell71.shieldiptv.data.remote.SourceException
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser

/**
 * Downloads an XMLTV guide, gzipped or not, to a temporary file, and hands it over to be read. The file is
 * read twice (channels, then programmes) and never held in memory. It's deleted afterwards, whatever happens.
 */
class GuideClient(private val http: OkHttpClient, private val tempDir: File) {
    suspend fun <T> withGuide(sourceId: Long, url: String, read: suspend (GuideFile) -> T): T = withContext(Dispatchers.IO) {
        val address = url.trim().toHttpUrlOrNull() ?: throw SourceException("The guide address doesn't look right")
        tempDir.mkdirs()
        val file = File(tempDir, "guide-$sourceId.tmp")
        try {
            http.newCall(Request.Builder().url(address).build()).execute().use { response ->
                if (!response.isSuccessful) throw SourceException("The guide server answered with error ${response.code}")
                val body = response.body ?: throw SourceException("The guide download was empty")
                file.outputStream().use { out -> body.byteStream().use { it.copyTo(out) } }
            }
            read(GuideFile(file))
        } finally {
            file.delete()
        }
    }
}

/** A downloaded guide on disk. */
class GuideFile(private val file: File, private val newParser: () -> XmlPullParser = { Xml.newPullParser() }) {
    fun channels(): List<GuideChannel> = open().use { XmltvParser.parseChannels(newParser(), it) }

    suspend fun programmes(from: Long, to: Long, wanted: Set<String>, onBatch: suspend (List<GuideProgramme>) -> Unit) =
        open().use { XmltvParser.parseProgrammes(newParser(), it, from, to, wanted, onBatch) }

    private fun open(): InputStream {
        val raw = BufferedInputStream(file.inputStream(), 64 * 1024)
        raw.mark(4)
        val first = raw.read()
        val second = raw.read()
        raw.reset()
        return if (first == 0x1f && second == 0x8b) GZIPInputStream(raw, 64 * 1024) else raw
    }
}
