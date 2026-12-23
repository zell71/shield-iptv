package io.github.zell71.shieldiptv.data.remote

data class M3uEntry(
    val name: String,
    val tvgId: String?,
    val logoUrl: String?,
    val group: String,
    val url: String,
    /** Catch-up, from catchup, catchup-days and catchup-source (or the playlist header's defaults). */
    val catchupMode: String? = null,
    val catchupDays: Int = 0,
    val catchupSource: String? = null,
)

data class M3uPlaylist(val epgUrl: String?, val entries: List<M3uEntry>)

/** Reads an M3U playlist line by line. Movies and series are skipped in phase 2. */
object M3uParser {
    private val attribute = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")

    fun parse(lines: Sequence<String>, liveOnly: Boolean = true): M3uPlaylist {
        var epgUrl: String? = null
        val entries = mutableListOf<M3uEntry>()
        var pending: Map<String, String>? = null
        var pendingName = ""
        var header = emptyMap<String, String>()

        for (raw in lines) {
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTM3U") -> {
                    val attrs = attributes(line)
                    header = attrs
                    epgUrl = attrs["url-tvg"] ?: attrs["x-tvg-url"]
                }
                line.startsWith("#EXTINF") -> {
                    pending = attributes(line)
                    pendingName = nameOf(line)
                }
                line.startsWith("#") -> Unit
                else -> {
                    val attrs = pending
                    if (attrs != null && (!liveOnly || isLive(line))) {
                        entries += M3uEntry(
                            name = pendingName.ifBlank { attrs["tvg-name"] ?: "Channel" },
                            tvgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() },
                            logoUrl = attrs["tvg-logo"]?.takeIf { it.isNotBlank() },
                            group = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: "Uncategorised",
                            url = line,
                            catchupMode = (attrs["catchup"] ?: attrs["catchup-type"] ?: header["catchup"])?.takeIf { it.isNotBlank() },
                            catchupDays = (attrs["catchup-days"] ?: attrs["timeshift"] ?: header["catchup-days"])?.toIntOrNull()?.coerceIn(0, 30) ?: 0,
                            catchupSource = (attrs["catchup-source"] ?: header["catchup-source"])?.takeIf { it.isNotBlank() },
                        )
                    }
                    pending = null
                }
            }
        }
        return M3uPlaylist(epgUrl?.substringBefore(',')?.takeIf { it.isNotBlank() }, entries)
    }

    fun isLive(url: String): Boolean {
        val lower = url.lowercase()
        return !lower.contains("/movie/") && !lower.contains("/series/") &&
            !lower.endsWith(".mp4") && !lower.endsWith(".mkv") && !lower.endsWith(".avi")
    }

    private fun attributes(line: String): Map<String, String> =
        attribute.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }

    private fun nameOf(line: String): String {
        val lastQuote = line.lastIndexOf('"')
        val comma = line.indexOf(',', if (lastQuote >= 0) lastQuote else 0)
        return if (comma >= 0) line.substring(comma + 1).trim() else ""
    }
}
