package io.github.zell71.shieldiptv.data.guide

import io.github.zell71.shieldiptv.data.remote.SourceException
import java.io.InputStream
import java.text.Normalizer
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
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

/**
 * Reads an XMLTV guide as a stream, in two passes: the channels, then the programmes in batches, so even a
 * guide with hundreds of thousands of programmes never fills memory. The pull parser is passed in:
 * Android's on the device, xpp3 in tests.
 *
 * Guides in the wild are untidy, so small faults (a bare &, a tag inside a description, a missing end
 * time) are read around. A file that stops before its closing tag is refused, so half a download never
 * replaces a saved guide.
 */
object XmltvParser {
    const val BATCH = 500
    private const val RELAXED = "http://xmlpull.org/v1/doc/features.html#relaxed"
    private val hour = TimeUnit.HOURS.toMillis(1)

    /** A longer programme than this is a mistake in the guide, and would hide that the guide ran out. */
    private val longest = TimeUnit.HOURS.toMillis(24)

    fun parseChannels(parser: XmlPullParser, input: InputStream): List<GuideChannel> {
        start(parser, input)
        val channels = mutableListOf<GuideChannel>()
        var complete = false
        while (true) {
            when (parser.next()) {
                XmlPullParser.END_DOCUMENT -> break
                XmlPullParser.END_TAG -> if (parser.depth <= 1) complete = true
                XmlPullParser.START_TAG -> when (parser.name) {
                    "channel" -> channels += readChannel(parser)
                    "programme" -> skip(parser)
                }
            }
        }
        if (!complete) throw SourceException("The guide download stopped halfway, so the saved guide was kept")
        return channels
    }

    /**
     * Hands over the programmes of the [wanted] channels that overlap the time window, at most [BATCH] at a
     * time. A programme with no end time ends when the next one on its channel starts.
     */
    suspend fun parseProgrammes(
        parser: XmlPullParser,
        input: InputStream,
        windowStart: Long,
        windowEnd: Long,
        wanted: Set<String>,
        onBatch: suspend (List<GuideProgramme>) -> Unit,
    ) {
        start(parser, input)
        var batch = ArrayList<GuideProgramme>(BATCH)
        // At most one per channel: programmes waiting to learn when they end.
        val open = HashMap<String, GuideProgramme>()
        var complete = false

        suspend fun add(p: GuideProgramme) {
            if (p.stop <= p.start || p.stop - p.start > longest) return
            if (p.stop <= windowStart || p.start >= windowEnd) return
            batch += p
            if (batch.size >= BATCH) {
                onBatch(batch)
                batch = ArrayList(BATCH)
            }
        }

        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.END_TAG && parser.depth <= 1) complete = true
            if (event != XmlPullParser.START_TAG || parser.name != "programme") continue
            val channel = parser.getAttributeValue(null, "channel")
            val start = parseTime(parser.getAttributeValue(null, "start"))
            // Channels you don't have are passed over before any text is read.
            if (channel == null || channel !in wanted || start == null) {
                skip(parser)
                continue
            }
            val stop = parseTime(parser.getAttributeValue(null, "stop"))
            val programme = readProgramme(parser, channel, start, stop ?: start)
            open.remove(channel)?.let { add(it.copy(stop = if (start > it.start) start else it.start + hour)) }
            if (stop == null) open[channel] = programme else add(programme)
        }
        if (!complete) throw SourceException("The guide download stopped halfway, so the saved guide was kept")
        open.values.toList().forEach { add(it.copy(stop = it.start + hour)) }
        if (batch.isNotEmpty()) onBatch(batch)
    }

    private fun start(parser: XmlPullParser, input: InputStream) {
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        // Android's parser has a relaxed mode that reads past a bare & or an entity it doesn't know.
        runCatching { parser.setFeature(RELAXED, true) }
        parser.setInput(input, null)
    }

    private fun readChannel(p: XmlPullParser): GuideChannel {
        val id = p.getAttributeValue(null, "id") ?: ""
        val names = mutableListOf<String>()
        var icon: String? = null
        children(p) {
            when (p.name) {
                "display-name" -> names += text(p)
                "icon" -> { icon = p.getAttributeValue(null, "src"); skip(p) }
                else -> skip(p)
            }
        }
        return GuideChannel(id, names.filter { it.isNotEmpty() }, icon)
    }

    private fun readProgramme(p: XmlPullParser, channel: String, start: Long, stop: Long): GuideProgramme {
        var title: String? = null
        var subtitle: String? = null
        var description: String? = null
        children(p) {
            when (p.name) {
                "title" -> text(p).let { if (title == null) title = it }
                "sub-title" -> text(p).let { if (subtitle == null) subtitle = it }
                "desc" -> text(p).let { if (description == null) description = it }
                else -> skip(p)
            }
        }
        return GuideProgramme(channel, start, stop, title ?: "", subtitle, description)
    }

    /** Runs [read] at each tag directly inside the one the parser is on. [read] must use the whole tag up. */
    private inline fun children(p: XmlPullParser, read: () -> Unit) {
        val depth = p.depth
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.END_DOCUMENT || (e == XmlPullParser.END_TAG && p.depth <= depth)) return
            if (e == XmlPullParser.START_TAG) read()
        }
    }

    /** The text up to the matching end tag. Tags inside, such as <b>, are dropped and their text kept. */
    private fun text(p: XmlPullParser): String {
        val depth = p.depth
        val out = StringBuilder()
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.END_DOCUMENT || (e == XmlPullParser.END_TAG && p.depth <= depth)) break
            if (e == XmlPullParser.TEXT) out.append(p.text)
        }
        return out.toString().replace("&nbsp;", " ").trim()
    }

    private fun skip(p: XmlPullParser) {
        val depth = p.depth
        while (true) {
            val e = p.next()
            if (e == XmlPullParser.END_DOCUMENT || (e == XmlPullParser.END_TAG && p.depth <= depth)) return
        }
    }

    /**
     * XMLTV times look like "20261223193000 +1100", sometimes without the seconds. A missing offset is read
     * as UTC. Read by hand, because a guide has hundreds of thousands of them.
     */
    fun parseTime(value: String?): Long? {
        val text = value?.trim() ?: return null
        val digits = text.indexOfFirst { it !in '0'..'9' }.let { if (it < 0) text.length else it }
        if (digits != 12 && digits != 14) return null
        fun number(from: Int, to: Int) = text.substring(from, to).toInt()
        val offset = parseOffset(text.substring(digits).trim()) ?: return null
        return runCatching {
            LocalDateTime.of(number(0, 4), number(4, 6), number(6, 8), number(8, 10), number(10, 12), if (digits == 14) number(12, 14) else 0)
                .toEpochSecond(offset) * 1000
        }.getOrNull()
    }

    /** "+1100", "-05:30", "Z" or nothing. Named zones such as "GMT" are read as UTC. */
    private fun parseOffset(text: String): ZoneOffset? {
        val sign = when (text.firstOrNull()) {
            '+' -> 1
            '-' -> -1
            else -> return ZoneOffset.UTC
        }
        val n = text.drop(1).takeWhile { it in '0'..'9' || it == ':' }.replace(":", "")
        if (n.length != 4) return null
        val hours = n.substring(0, 2).toInt()
        val minutes = n.substring(2, 4).toInt()
        return runCatching { ZoneOffset.ofHoursMinutes(sign * hours, sign * minutes) }.getOrNull()
    }
}

/** Links playlist channels to guide channels: by tvg-id first, then by name. */
object GuideMatcher {
    private val accents = Regex("\\p{M}+")

    /**
     * Letters and digits of any alphabet, without accents or capitals. A + is kept as a word, so a channel
     * that runs an hour late ("ITV +1") never takes the guide of the one it follows ("ITV1").
     */
    fun normalise(name: String): String {
        val plain = Normalizer.normalize(name.replace("+", "plus"), Normalizer.Form.NFKD).replace(accents, "").lowercase()
        return buildString(plain.length) { plain.forEach { if (Character.isLetterOrDigit(it)) append(it) } }
    }

    /** Returns the guide channel id for each playlist channel that has one. */
    fun match(channels: List<Pair<String?, String>>, guide: List<GuideChannel>): List<String?> {
        val byId = guide.mapTo(HashSet()) { it.id }
        val byLowerId = HashMap<String, String>()
        val byName = HashMap<String, String>()
        guide.forEach { g ->
            byLowerId.putIfAbsent(g.id.lowercase(), g.id)
            g.displayNames.forEach { name -> normalise(name).takeIf { it.isNotEmpty() }?.let { byName.putIfAbsent(it, g.id) } }
        }
        return channels.map { (epgId, name) ->
            epgId?.takeIf { it in byId }
                ?: epgId?.let { byLowerId[it.lowercase()] }
                ?: normalise(name).takeIf { it.isNotEmpty() }?.let { byName[it] }
        }
    }
}
