package io.github.zell71.shieldiptv.domain

/** A movie or series name from the provider, split into its country code, clean title and year. */
data class MediaName(val countryCode: String, val title: String, val year: Int?)

object MediaNames {
    private val yearInBrackets = Regex("""[\(\[]\s*((?:19|20)\d{2})\s*[\)\]]""")
    private val yearAtEnd = Regex("""[\s\-]+((?:19|20)\d{2})\s*$""")
    private val prefix = Regex("""^\s*[|\[]?\s*([A-Za-z]{2,4})\s*[|\]:\-]\s*""")
    private val qualityTags = Regex("""\b(4K|UHD|FHD|HD|SD|HEVC|H265|MULTI[- ]?SUB|VOD)\b""", RegexOption.IGNORE_CASE)

    fun parse(raw: String): MediaName {
        var text = raw.trim()
        val code = prefix.find(text)?.let { match ->
            text = text.substring(match.range.last + 1)
            match.groupValues[1].uppercase()
        } ?: ""
        var year = yearInBrackets.find(text)?.groupValues?.get(1)?.toIntOrNull()
        if (year != null) {
            text = text.replace(yearInBrackets, " ")
        } else {
            yearAtEnd.find(text)?.let { match ->
                year = match.groupValues[1].toIntOrNull()
                text = text.substring(0, match.range.first)
            }
        }
        text = text.replace(qualityTags, " ").replace(Regex("""\s{2,}"""), " ").trim(' ', '-', '|', ':')
        return MediaName(code, text.ifBlank { raw.trim() }, year)
    }
}

/** Where you got to in a movie or an episode. */
data class WatchProgress(val positionMs: Long, val durationMs: Long, val updatedAt: Long) {
    val fraction: Float get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    /** Worth offering Resume: past the first minute, and not in the closing credits. */
    val canResume: Boolean get() = positionMs >= 60_000 && (durationMs <= 0 || fraction < 0.95f)

    val finished: Boolean get() = durationMs > 0 && fraction >= 0.95f
}
