package io.github.zell71.shieldiptv.domain

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Catch-up: playing a show that has already aired, on channels whose provider keeps an archive.
 * Xtream marks those channels with tv_archive and tv_archive_duration (days). M3U playlists use
 * catchup, catchup-days and catchup-source tags.
 */
object Catchup {
    private const val DAY = 24 * 60 * 60 * 1000L
    private val xtreamStart = DateTimeFormatter.ofPattern("yyyy-MM-dd:HH-mm")

    /** True when a show has finished and is still inside the channel's archive. */
    fun available(archiveDays: Int, start: Long, stop: Long, now: Long): Boolean =
        archiveDays > 0 && stop <= now && start >= now - archiveDays * DAY

    /**
     * The two parts of an Xtream timeshift address: the length in minutes and the start time, written
     * in the provider's own time zone as yyyy-MM-dd:HH-mm. A missing zone is read as UTC.
     */
    fun xtreamParts(start: Long, stop: Long, zone: String?): Pair<Int, String> {
        val id = zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneOffset.UTC
        val minutes = ((stop - start + 59_999) / 60_000).toInt().coerceAtLeast(1)
        return minutes to xtreamStart.format(Instant.ofEpochMilli(start).atZone(id))
    }

    /**
     * The address for a past show on an M3U channel, or null when the playlist doesn't say how.
     * "default" uses catchup-source as the whole address, "append" adds it to the channel's address,
     * "shift" adds utc and lutc, and "flussonic" rewrites the end of the address.
     */
    fun m3uUrl(streamUrl: String, mode: String?, template: String?, start: Long, stop: Long, now: Long): String? {
        val m = mode?.lowercase()?.trim()
        return when {
            m == "append" && !template.isNullOrBlank() -> streamUrl + fill(template, start, stop, now)
            (m == "default" || m == null) && !template.isNullOrBlank() -> fill(template, start, stop, now)
            m == "shift" || m == "timeshift" -> {
                val joiner = if ('?' in streamUrl) "&" else "?"
                "$streamUrl${joiner}utc=${start / 1000}&lutc=${now / 1000}"
            }
            m == "flussonic" || m == "fs" -> flussonic(streamUrl, start, stop)
            else -> null
        }
    }

    /** Fills the placeholders playlists use: {utc} and ${start}, {utcend} and ${end}, {duration}, {lutc}, {Y}{m}{d}{H}{M}{S}. */
    fun fill(template: String, start: Long, stop: Long, now: Long): String {
        val s = start / 1000
        val e = stop / 1000
        val n = now / 1000
        val t = Instant.ofEpochMilli(start).atZone(ZoneOffset.UTC)
        val values = mapOf(
            "utc" to s, "start" to s, "timestamp" to n, "lutc" to n, "now" to n,
            "utcend" to e, "end" to e, "duration" to (e - s), "offset" to (n - s),
        ).mapValues { it.value.toString() } + mapOf(
            "Y" to "%04d".format(t.year), "m" to "%02d".format(t.monthValue), "d" to "%02d".format(t.dayOfMonth),
            "H" to "%02d".format(t.hour), "M" to "%02d".format(t.minute), "S" to "%02d".format(t.second),
        )
        return Regex("""\$?\{([A-Za-z]+)}""").replace(template) { match -> values[match.groupValues[1]] ?: match.value }
    }

    private fun flussonic(url: String, start: Long, stop: Long): String? {
        val s = start / 1000
        val d = (stop - start) / 1000
        val path = url.substringBefore('?')
        val query = url.substringAfter('?', "").let { if (it.isEmpty()) "" else "?$it" }
        val slash = path.lastIndexOf('/')
        if (slash < 0) return null
        val base = path.substring(0, slash)
        val file = path.substring(slash + 1)
        return when {
            file.endsWith(".m3u8") -> "$base/${file.removeSuffix(".m3u8")}-$s-$d.m3u8$query"
            file == "mpegts" || file.endsWith(".ts") -> "$base/timeshift_abs-$s.ts$query"
            else -> null
        }
    }
}
