package io.github.zell71.shieldiptv.data.guide

import java.io.InputStream
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import org.xmlpull.v1.XmlPullParser

data class GuideChannel(val id: String, val displayNames: List<String>, val iconUrl: String?)

data class GuideProgramme(
    val channelId: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val subtitle: String?,
    val description: String?,
)

data class Guide(val channels: List<GuideChannel>, val programmes: List<GuideProgramme>)

/**
 * Reads an XMLTV guide as a stream, keeping only programmes inside a time window so a large guide
 * doesn't fill memory. The pull parser is passed in: Android's on the device, xpp3 in tests.
 */
object XmltvParser {
    fun parse(parser: XmlPullParser, input: InputStream, windowStart: Long, windowEnd: Long): Guide {
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)
        val channels = mutableListOf<GuideChannel>()
        val programmes = mutableListOf<GuideProgramme>()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "channel" -> channels += readChannel(parser)
                    "programme" -> readProgramme(parser)?.let {
                        if (it.stop > windowStart && it.start < windowEnd) programmes += it
                    }
                }
            }
            event = parser.next()
        }
        return Guide(channels, programmes)
    }

    private fun readChannel(p: XmlPullParser): GuideChannel {
        val id = p.getAttributeValue(null, "id") ?: ""
        val names = mutableListOf<String>()
        var icon: String? = null
        val depth = p.depth
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.END_DOCUMENT || (e == XmlPullParser.END_TAG && p.depth == depth)) break
            if (e == XmlPullParser.START_TAG) {
                when (p.name) {
                    "display-name" -> names += p.nextText().trim()
                    "icon" -> icon = p.getAttributeValue(null, "src")
                }
            }
        }
        return GuideChannel(id, names.filter { it.isNotEmpty() }, icon)
    }

    private fun readProgramme(p: XmlPullParser): GuideProgramme? {
        val channel = p.getAttributeValue(null, "channel")
        val start = parseTime(p.getAttributeValue(null, "start"))
        val stop = parseTime(p.getAttributeValue(null, "stop"))
        var title: String? = null
        var subtitle: String? = null
        var description: String? = null
        val depth = p.depth
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.END_DOCUMENT || (e == XmlPullParser.END_TAG && p.depth == depth)) break
            if (e == XmlPullParser.START_TAG) {
                when (p.name) {
                    "title" -> if (title == null) title = p.nextText().trim()
                    "sub-title" -> if (subtitle == null) subtitle = p.nextText().trim()
                    "desc" -> if (description == null) description = p.nextText().trim()
                }
            }
        }
        if (channel == null || start == null || stop == null) return null
        return GuideProgramme(channel, start, stop, title ?: "", subtitle, description)
    }

    private val timeWithOffset = DateTimeFormatter.ofPattern("yyyyMMddHHmmss Z")
    private val digits = Regex("""^(\d{14})\s*([+-]\d{4})?""")

    /** XMLTV times look like "20261223193000 +1100". A missing offset is read as UTC. */
    fun parseTime(value: String?): Long? {
        val match = digits.find(value?.trim() ?: return null) ?: return null
        val offset = match.groupValues[2].ifEmpty { "+0000" }
        return runCatching {
            OffsetDateTime.parse("${match.groupValues[1]} $offset", timeWithOffset).toInstant().toEpochMilli()
        }.getOrNull()
    }
}

/** Links playlist channels to guide channels: by tvg-id first, then by name. */
object GuideMatcher {
    private val nonAlnum = Regex("[^a-z0-9]")

    fun normalise(name: String) = name.lowercase().replace(nonAlnum, "")

    /** Returns the guide channel id for each playlist channel that has one. */
    fun match(channels: List<Pair<String?, String>>, guide: List<GuideChannel>): List<String?> {
        val byId = guide.associateBy { it.id }
        val byName = HashMap<String, String>()
        guide.forEach { g -> g.displayNames.forEach { byName.putIfAbsent(normalise(it), g.id) } }
        return channels.map { (epgId, name) ->
            epgId?.takeIf { it in byId } ?: byName[normalise(name)]
        }
    }
}
