package io.github.zell71.shieldiptv.data.guide

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.xmlpull.mxp1.MXParser

// A made-up guide in XMLTV form.
class XmltvParserTest {
    private val sample = """
        <?xml version="1.0" encoding="UTF-8"?>
        <tv>
          <channel id="sample.one"><display-name>Sample One</display-name><icon src="http://example.invalid/1.png"/></channel>
          <channel id="sample.two"><display-name>Sample Two HD</display-name></channel>
          <programme channel="sample.one" start="20261223190000 +1100" stop="20261223200000 +1100">
            <title lang="en">Evening News</title><sub-title>Tuesday</sub-title><desc>The day's news.</desc>
          </programme>
          <programme channel="sample.one" start="20261201190000 +1100" stop="20261201200000 +1100"><title>Old Show</title></programme>
          <programme channel="sample.two" start="20261223080000 +0000" stop="20261223090000 +0000"><title>Quiz &amp; Games</title></programme>
        </tv>
    """.trimIndent()

    @Test fun readsChannelsAndProgrammesInsideTheWindow() {
        val windowStart = XmltvParser.parseTime("20261223000000 +0000")!!
        val windowEnd = XmltvParser.parseTime("20261224000000 +0000")!!
        val guide = readGuide(sample, windowStart, windowEnd)
        assertEquals(listOf("sample.one", "sample.two"), guide.channels.map { it.id })
        assertEquals("http://example.invalid/1.png", guide.channels[0].iconUrl)
        assertEquals(listOf("Evening News", "Quiz & Games"), guide.programmes.map { it.title })
        assertEquals("Tuesday", guide.programmes[0].subtitle)
    }

    @Test fun timesUseTheirOwnOffset() {
        // 19:00 in Sydney summer time is 08:00 UTC
        assertEquals(XmltvParser.parseTime("20261223080000 +0000"), XmltvParser.parseTime("20261223190000 +1100"))
        assertEquals(XmltvParser.parseTime("20261223080000 +0000"), XmltvParser.parseTime("20261223080000"))
    }

    @Test fun matchesByIdThenName() {
        val guide = listOf(
            GuideChannel("sample.one", listOf("Sample One"), null),
            GuideChannel("sample.two", listOf("Sample Two HD"), null),
        )
        val result = GuideMatcher.match(
            listOf("sample.one" to "Anything", null to "SAMPLE TWO HD", "missing" to "Nope"),
            guide,
        )
        assertEquals(listOf("sample.one", "sample.two", null), result)
    }

    private fun match(channel: Pair<String?, String>, vararg guide: Pair<String, String>) =
        GuideMatcher.match(listOf(channel), guide.map { (id, name) -> GuideChannel(id, listOf(name), null) }).single()

    @Test fun anHourLateIsAnotherChannel() {
        assertEquals("itv1", match(null to "ITV1", "itv.plus1" to "ITV +1", "itv1" to "ITV1"))
        assertEquals("itv.plus1", match(null to "ITV+1", "itv1" to "ITV1", "itv.plus1" to "ITV +1"))
    }

    @Test fun otherAlphabetsAndAccentsMatch() {
        assertEquals("ru24", match(null to "РОССИЯ 24", "ru1" to "Россия 1", "ru24" to "Россия 24"))
        assertEquals("fr", match(null to "ETOILE", "fr" to "Étoile"))
        assertEquals("ar", match(null to "الجزيرة", "x" to "العربية", "ar" to "الجزيرة"))
        assertEquals("names with nothing to compare don't match", null, match(null to "***", "x" to "---"))
    }

    @Test fun idsMatchWhateverTheirCapitals() = assertEquals("BBC.One.uk", match("bbc.one.UK" to "Nope", "BBC.One.uk" to "Something"))

    private val from = XmltvParser.parseTime("20261223000000 +0000")!!
    private val to = XmltvParser.parseTime("20261225000000 +0000")!!
    private fun programme(start: String, stop: String?, title: String, channel: String = "a", inside: String = "") =
        "<programme channel=\"$channel\" start=\"$start\"${stop?.let { " stop=\"$it\"" }.orEmpty()}><title>$title</title>$inside</programme>"
    private fun read(vararg programmes: String) = readGuide("<tv>${programmes.joinToString("")}</tv>", from, to).programmes

    @Test fun aMissingEndIsTheNextStart() {
        val list = read(programme("20261223100000 +0000", null, "One"), programme("20261223104500 +0000", null, "Two"))
        assertEquals(listOf("One", "Two"), list.map { it.title })
        assertEquals(45 * 60_000L, list[0].stop - list[0].start)
        assertEquals("the last one is given an hour", 60 * 60_000L, list[1].stop - list[1].start)
    }

    @Test fun impossibleTimesAreLeftOut() {
        val list = read(
            programme("20261223100000 +0000", "20261223090000 +0000", "Backwards"),
            programme("20261223100000 +0000", "20261226100000 +0000", "Three days long"),
            programme("rubbish", "20261223110000 +0000", "No start"),
            programme("20261223100000 +0000", "20261223110000 +0000", "Fine"),
        )
        assertEquals(listOf("Fine"), list.map { it.title })
    }

    @Test fun tagsInsideADescriptionAreReadThrough() {
        val list = read(
            programme("20261223100000 +0000", "20261223110000 +0000", "One", inside = "<desc>A <b>bold</b> start</desc><credits><actor>Someone</actor></credits>"),
            programme("20261223110000 +0000", "20261223120000 +0000", "Two"),
        )
        assertEquals("A bold start", list[0].description)
        assertEquals("Two", list[1].title)
    }

    @Test fun theFirstLanguageIsUsed() =
        assertEquals("Eerste", read(programme("20261223100000 +0000", "20261223110000 +0000", "Eerste", inside = "<title lang=\"en\">First</title>")).single().title)

    @Test fun unusualTimesAreRead() {
        val expected = XmltvParser.parseTime("20261223080000 +0000")
        listOf("202612230800 +0000", "202612230800", "20261223190000 +11:00", "20261223080000 Z", "20261223080000 GMT", " 20261223080000  +0000 ")
            .forEach { assertEquals(it, expected, XmltvParser.parseTime(it)) }
        listOf("", "2026", "20261399080000", "20261223080000 +9", null).forEach { assertEquals(it, null, XmltvParser.parseTime(it)) }
    }

    @Test fun halfADownloadIsRefused() {
        val whole = "<tv><channel id=\"a\"><display-name>A</display-name></channel>" + programme("20261223100000 +0000", "20261223110000 +0000", "One")
        assertTrue(runCatching { readGuide(whole, from, to) }.isFailure)
        assertEquals(1, readGuide("$whole</tv>", from, to).programmes.size)
    }

    @Test fun aHugeGuideComesInBatches() = runBlocking {
        val hour = 3_600_000L
        val xml = buildString {
            append("<tv>")
            // Fifty programmes on each of a thousand channels, an hour each.
            for (c in 0 until 1_000) for (p in 0 until 50) {
                val start = java.time.Instant.ofEpochMilli(from + p * hour).atZone(java.time.ZoneOffset.UTC)
                val time = java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
                append(programme(time.format(start) + " +0000", time.format(start.plusHours(1)) + " +0000", "P$p", channel = "c$c"))
            }
            append("</tv>")
        }
        val batches = mutableListOf<Int>()
        val channels = mutableSetOf<String>()
        XmltvParser.parseProgrammes(MXParser(), xml.byteInputStream(), from, from + 60 * hour, (0 until 12).map { "c$it" }.toSet()) { batch ->
            batches += batch.size
            batch.forEach { channels += it.channelId }
        }
        assertEquals(600, batches.sum())
        assertEquals(listOf(500, 100), batches)
        assertEquals(12, channels.size)
    }
}
