package io.github.zell71.shieldiptv.data.guide

import io.github.zell71.shieldiptv.data.remote.M3uParser
import io.github.zell71.shieldiptv.domain.CategoryGrouping
import io.github.zell71.shieldiptv.domain.CategoryInfo
import io.github.zell71.shieldiptv.domain.NameParser
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.xmlpull.mxp1.MXParser

/**
 * Checks the parsers against a real, free, no-login playlist and guide (Sydney free-to-air).
 * Runs only when SHIELD_LIVE_CHECK=1, from the Live source check workflow, never in the normal build.
 * Prints a summary and writes trimmed copies to app/build/livecheck for use as test fixtures.
 */
class LiveSourceCheck {
    private val playlistUrl = "https://i.mjh.nz/au/Sydney/raw-tv.m3u8"
    private val guideUrl = "https://i.mjh.nz/au/Sydney/epg.xml.gz"

    @Test fun sydneyFreeToAir() {
        assumeTrue(System.getenv("SHIELD_LIVE_CHECK") == "1")
        val http = OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build()

        val playlistText = http.newCall(Request.Builder().url(playlistUrl).build()).execute().use { it.body!!.string() }
        val playlist = M3uParser.parse(playlistText.lineSequence())
        println("LIVECHECK playlist entries=${playlist.entries.size} epgUrl=${playlist.epgUrl}")
        val groups = playlist.entries.map { it.group }.distinct()
        println("LIVECHECK groups=${groups.joinToString(" | ")}")
        val grouped = CategoryGrouping.group(
            groups.mapIndexed { i, g -> NameParser.parse(g).let { CategoryInfo(g, it.countryCode, it.baseName, it.qualities, i) } },
            pinned = listOf("UK"), hiddenKeys = emptySet(), showHidden = false,
        )
        println("LIVECHECK countryGroups=" + grouped.joinToString { "${it.code}(${it.categories.size})" })

        val now = System.currentTimeMillis()
        val guide = http.newCall(Request.Builder().url(guideUrl).build()).execute().use { response ->
            GZIPInputStream(response.body!!.byteStream()).use { stream ->
                XmltvParser.parse(MXParser(), stream, now - TimeUnit.HOURS.toMillis(6), now + TimeUnit.DAYS.toMillis(3))
            }
        }
        println("LIVECHECK guide channels=${guide.channels.size} programmesInWindow=${guide.programmes.size}")

        val matches = GuideMatcher.match(playlist.entries.map { it.tvgId to it.name }, guide.channels)
        val matched = matches.count { it != null }
        println("LIVECHECK matched=$matched of ${playlist.entries.size}")
        playlist.entries.zip(matches).take(12).forEach { (e, id) ->
            val nowOn = guide.programmes.firstOrNull { it.channelId == id && it.start <= now && it.stop > now }?.title
            println("LIVECHECK channel name=\"${e.name}\" group=\"${e.group}\" tvgId=${e.tvgId} guide=${id} nowOn=\"${nowOn ?: "-"}\"")
        }

        // Does the first stream answer? This checks the address responds, not that it plays.
        playlist.entries.firstOrNull()?.let { first ->
            runCatching {
                http.newCall(Request.Builder().url(first.url).build()).execute().use { r ->
                    val head = r.body?.source()?.let { s -> s.request(200); s.buffer.snapshot(minOf(200L, s.buffer.size).toInt()).utf8() } ?: ""
                    println("LIVECHECK stream status=${r.code} type=${r.header("Content-Type")} startsWithM3u=${head.startsWith("#EXTM3U")}")
                }
            }.onFailure { println("LIVECHECK stream error=${it.javaClass.simpleName}") }
        }

        writeFixtures(playlistText, playlist.entries.take(6).mapNotNull { it.tvgId }.toSet(), guide)

        assertTrue("playlist has channels", playlist.entries.isNotEmpty())
        assertTrue("guide has programmes", guide.programmes.isNotEmpty())
    }

    private fun writeFixtures(playlistText: String, keepIds: Set<String>, guide: Guide) {
        val dir = File("build/livecheck").apply { mkdirs() }
        val lines = playlistText.lines()
        val out = StringBuilder()
        var kept = 0
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.startsWith("#EXTM3U")) out.appendLine(line)
            if (line.startsWith("#EXTINF") && kept < 6 && i + 1 < lines.size) {
                out.appendLine(line); out.appendLine(lines[i + 1]); kept++; i++
            }
            i++
        }
        File(dir, "sydney-sample.m3u8").writeText(out.toString())
        val xml = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<tv>\n")
        guide.channels.filter { it.id in keepIds }.forEach { c ->
            xml.append("  <channel id=\"${esc(c.id)}\">")
            c.displayNames.forEach { xml.append("<display-name>${esc(it)}</display-name>") }
            xml.append("</channel>\n")
        }
        keepIds.forEach { id ->
            guide.programmes.filter { it.channelId == id }.sortedBy { it.start }.take(3).forEach { p ->
                xml.append("  <programme channel=\"${esc(id)}\" start=\"${p.start}\" stop=\"${p.stop}\"><title>${esc(p.title)}</title></programme>\n")
            }
        }
        xml.append("</tv>\n")
        File(dir, "sydney-sample-guide-epochms.xml").writeText(xml.toString())
        println("LIVECHECK-FIXTURE-M3U-BEGIN"); println(out); println("LIVECHECK-FIXTURE-M3U-END")
    }

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
