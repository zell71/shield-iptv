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

data class M3uPlaylist(
    val epgUrl: String?,
    val entries: List<M3uEntry>,
    /** Whether the text had the #EXTM3U line that every playlist starts with. */
    val hasHeader: Boolean = true,
)

/** Reads an M3U playlist line by line. Movies and series in it are skipped. */
object M3uParser {
    private val attribute = Regex("""([A-Za-z0-9_-]+)=(?:"([^"]*)"|'([^']*)')""")
    private val videoFiles = listOf(".mp4", ".mkv", ".avi")

    fun parse(lines: Sequence<String>, liveOnly: Boolean = true): M3uPlaylist {
        var epgUrl: String? = null
        val entries = mutableListOf<M3uEntry>()
        var pending: Map<String, String>? = null
        var pendingName = ""
        var pendingGroup: String? = null
        var header = emptyMap<String, String>()
        var hasHeader = false

        for (raw in lines) {
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTM3U") -> {
                    val attrs = attributes(line)
                    header = attrs
                    hasHeader = true
                    epgUrl = attrs["url-tvg"] ?: attrs["x-tvg-url"]
                }
                line.startsWith("#EXTINF") -> {
                    val comma = nameComma(line)
                    pending = attributes(if (comma >= 0) line.substring(0, comma) else line)
                    pendingName = if (comma >= 0) line.substring(comma + 1).trim() else ""
                    pendingGroup = null
                }
                line.startsWith("#EXTGRP:") -> pendingGroup = line.removePrefix("#EXTGRP:").trim()
                line.startsWith("#") -> Unit
                else -> {
                    val attrs = pending
                    if (attrs != null && (!liveOnly || isLive(line))) {
                        entries += M3uEntry(
                            name = pendingName.ifBlank { attrs["tvg-name"]?.takeIf { it.isNotBlank() } ?: "Channel" },
                            tvgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() },
                            logoUrl = attrs["tvg-logo"]?.takeIf { it.isNotBlank() },
                            group = attrs["group-title"]?.takeIf { it.isNotBlank() }
                                ?: pendingGroup?.takeIf { it.isNotBlank() } ?: "Uncategorised",
                            url = line,
                            catchupMode = (attrs["catchup"] ?: attrs["catchup-type"] ?: header["catchup"])?.takeIf { it.isNotBlank() },
                            catchupDays = (attrs["catchup-days"] ?: attrs["timeshift"] ?: header["catchup-days"])?.toIntOrNull()?.coerceIn(0, 30) ?: 0,
                            catchupSource = (attrs["catchup-source"] ?: header["catchup-source"])?.takeIf { it.isNotBlank() },
                        )
                    }
                    pending = null
                    pendingGroup = null
                }
            }
        }
        return M3uPlaylist(epgUrl?.substringBefore(',')?.takeIf { it.isNotBlank() }, entries, hasHeader)
    }

    fun isLive(url: String): Boolean {
        val path = url.substringBefore('?').lowercase()
        return !path.contains("/movie/") && !path.contains("/series/") && videoFiles.none { path.endsWith(it) }
    }

    private fun attributes(line: String): Map<String, String> =
        attribute.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2].ifEmpty { it.groupValues[3] } }

    /**
     * Where the name starts: the first comma that isn't inside a quoted value. Quotes in the name itself
     * come after it, so they don't matter. A line with a stray quote falls back to the comma after its last
     * complete value.
     */
    private fun nameComma(line: String): Int {
        var quote: Char? = null
        for (i in line.indices) {
            val c = line[i]
            when {
                quote != null -> if (c == quote) quote = null
                (c == '"' || c == '\'') && i > 0 && line[i - 1] == '=' -> quote = c
                c == ',' -> return i
            }
        }
        val afterValues = attribute.findAll(line).lastOrNull()?.range?.last ?: 0
        return line.indexOf(',', afterValues)
    }
}
