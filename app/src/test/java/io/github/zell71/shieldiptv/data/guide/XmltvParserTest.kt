package io.github.zell71.shieldiptv.data.guide

import org.junit.Assert.assertEquals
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
        val guide = XmltvParser.parse(MXParser(), sample.byteInputStream(), windowStart, windowEnd)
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
}
