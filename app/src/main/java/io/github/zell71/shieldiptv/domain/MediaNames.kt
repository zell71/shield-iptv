package io.github.zell71.shieldiptv.domain

import java.util.Locale

/**
 * A movie or series name from the provider, split up. "4K-D+ - The Lowdown (2025) (US)" gives the title
 * "The Lowdown", year 2025, country "US" and tags 4K and Disney+. [searchTitle] drops anything in brackets
 * too, for picture lookups.
 */
data class MediaName(
    val countryCode: String,
    val title: String,
    val year: Int?,
    val tags: List<String> = emptyList(),
    val searchTitle: String = title,
)

/** A movie or series category: which group it goes under (a language or a service), its tidy name and its tags. */
data class MediaCategoryName(val group: String, val name: String, val tags: List<String>)

object MediaNames {
    /** "EN - ", "4K-NF - ", "|UK| ", "NF: ". Capitals, digits and + only, so normal titles aren't cut. */
    private val prefix = Regex("""^\s*\|?\s*([A-Z0-9+]{1,6}(?:-[A-Z0-9+]{1,6})?)\s*(?:\||:|\s-\s|\]|-\s)\s*""")
    private val yearInBrackets = Regex("""[\(\[]\s*((?:19|20)\d{2})\s*[\)\]]""")
    private val yearAtEnd = Regex("""[\s\-]+((?:19|20)\d{2})\s*$""")
    private val countryAtEnd = Regex("""\s*\(([A-Z]{2})\)\s*$""")
    private val brackets = Regex("""\s*[\(\[][^\)\]]*[\)\]]""")
    private val qualityWords = Regex("""\b(4K|UHD|FHD|HD|SD|HEVC|H265|HDR10\+?|HDR|DV|3840P|2160P|1080P|720P|MULTI[- ]?SUB|VOD)\b""",
        RegexOption.IGNORE_CASE)

    private val services = mapOf(
        "NF" to "Netflix", "NETFLIX" to "Netflix", "D+" to "Disney+", "DSNP" to "Disney+", "A+" to "Apple TV+",
        "ATVP" to "Apple TV+", "AMZ" to "Prime Video", "PV" to "Prime Video", "HMAX" to "Max", "MAX" to "Max",
        "HBO" to "HBO", "P+" to "Paramount+", "HULU" to "Hulu", "PCOK" to "Peacock",
    )
    private val qualityTags = setOf("4K", "UHD", "FHD", "HD", "SD", "HEVC", "HDR", "8K")

    fun parse(raw: String): MediaName {
        var text = NameParser.normalize(raw)
        val tags = mutableListOf<String>()
        var code = ""
        prefix.find(text)?.let { match ->
            val parts = match.groupValues[1].split('-').filter { it.isNotBlank() }
            // Only treat it as a prefix if every part is a known tag, a service or a 2-3 letter code.
            if (parts.all { it in qualityTags || it in services || it.matches(Regex("[A-Z]{2,3}")) }) {
                text = text.substring(match.range.last + 1)
                for (p in parts) {
                    when {
                        p in qualityTags -> tags += p
                        p in services -> tags += services.getValue(p)
                        else -> code = p
                    }
                }
            }
        }
        while (true) {
            val m = countryAtEnd.find(text) ?: break
            if (code.isEmpty()) code = m.groupValues[1]
            text = text.substring(0, m.range.first)
        }
        var year = yearInBrackets.find(text)?.groupValues?.get(1)?.toIntOrNull()
        if (year != null) {
            text = text.replaceFirst(yearInBrackets, " ")
        } else {
            yearAtEnd.find(text)?.let { m ->
                year = m.groupValues[1].toIntOrNull()
                text = text.substring(0, m.range.first)
            }
        }
        qualityWords.findAll(text).forEach { tags += it.value.uppercase() }
        text = text.replace(qualityWords, " ").replace(Regex("""\s{2,}"""), " ").trim(' ', '-', '|', ':')
        val title = text.ifBlank { raw.trim() }
        val search = title.replace(brackets, " ").replace(Regex("""\s{2,}"""), " ").trim().ifBlank { title }
        return MediaName(code, title, year, tags.distinct(), search)
    }

    private val categoryPrefix = Regex("""^\s*\|?\s*([A-Za-z]{2,3})\s*(?:\||:|\s-\s|-\s)\s*(.*)$""")
    private val categoryTags = linkedMapOf(
        Regex("""\bDOLBY\s+AUDIO\b""", RegexOption.IGNORE_CASE) to "Dolby Audio",
        Regex("""\bDOLBY\s+VISION\b""", RegexOption.IGNORE_CASE) to "Dolby Vision",
        Regex("""\bATMOS\b""", RegexOption.IGNORE_CASE) to "Atmos",
        Regex("""\b(4K|UHD|2160P|3840P)\b""", RegexOption.IGNORE_CASE) to "4K",
        Regex("""\bFHD\b|\b1080P\b""", RegexOption.IGNORE_CASE) to "FHD",
        Regex("""\bHDR10\+?|\bHDR\b""", RegexOption.IGNORE_CASE) to "HDR",
        Regex("""\bHEVC\b|\bH\.?265\b""", RegexOption.IGNORE_CASE) to "HEVC",
        Regex("""(?<![A-Z])HD\b|\bRAW\b""", RegexOption.IGNORE_CASE) to "HD",
    )
    private val serviceGroups = linkedMapOf(
        "NETFLIX" to "Netflix", "DISNEY+" to "Disney+", "DISCOVERY+" to "Discovery+", "APPLE+" to "Apple TV+",
        "APPLE TV+" to "Apple TV+", "AMAZON" to "Prime Video", "PRIME" to "Prime Video", "HBO" to "HBO", "MAX" to "Max",
        "PARAMOUNT+" to "Paramount+", "HULU" to "Hulu", "PEACOCK" to "Peacock", "STAN" to "Stan", "BINGE" to "Binge",
        "BRITBOX" to "BritBox", "SHOWTIME" to "Showtime", "STARZ" to "Starz", "SKY" to "Sky", "CRUNCHYROLL" to "Crunchyroll",
    )

    /** "EN - NEW RELEASE" -> EN / New Release. "NETFLIX SERIES ᴰᴼᴸᴮʸ ᴬᵁᴰᴵᴼ ⁴ᴷ" -> Netflix / Netflix Series [Dolby Audio, 4K]. */
    fun parseCategory(raw: String): MediaCategoryName {
        var text = NameParser.normalize(raw)
        val tags = mutableListOf<String>()
        for ((pattern, tag) in categoryTags) {
            if (pattern.containsMatchIn(text)) {
                tags += tag
                text = text.replace(pattern, " ")
            }
        }
        text = text.replace(Regex("""\s{2,}"""), " ").trim(' ', '-', '|', ':', '/')
        val coded = categoryPrefix.matchEntire(text)
        val group: String
        val name: String
        if (coded != null && coded.groupValues[2].isNotBlank()) {
            group = coded.groupValues[1].uppercase()
            name = coded.groupValues[2]
        } else {
            val upper = text.uppercase(Locale.ROOT)
            val service = serviceGroups.entries.firstOrNull { (key, _) -> upper == key || upper.startsWith("$key ") }
            group = service?.value ?: NameParser.OTHER
            name = text
        }
        return MediaCategoryName(group, tidyCase(name.trim()).ifBlank { raw.trim() }, tags.distinct())
    }

    private val keepUpper = setOf(
        "MENA", "EU", "US", "USA", "UK", "UFC", "WWE", "TV", "4K", "HD", "UHD", "NBA", "NFL", "MMA", "HBO", "EN", "AU",
        "NZ", "BBC", "ITV", "F1", "TR", "DC", "ESPN", "AEW", "NHL", "MLB",
    )

    /** Shouting names in a calmer case: "DISNEY+ SERIES MENA" -> "Disney+ Series MENA". Mixed-case names stay as they are. */
    fun tidyCase(name: String): String {
        if (name.any { it.isLowerCase() }) return name
        return name.split(' ').joinToString(" ") { word ->
            word.split('-').joinToString("-") { part ->
                part.split('/').joinToString("/") { piece ->
                    val bare = piece.trim('(', ')', '+', '&')
                    when {
                        piece.isEmpty() || bare.uppercase() in keepUpper -> piece
                        else -> piece.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
                    }
                }
            }
        }
    }
}

/** Where you got to in a movie or an episode. */
data class WatchProgress(val positionMs: Long, val durationMs: Long, val updatedAt: Long) {
    val fraction: Float get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    /** Worth offering Resume: past the first minute, and not in the closing credits. */
    val canResume: Boolean get() = positionMs >= 60_000 && (durationMs <= 0 || fraction < 0.95f)

    val finished: Boolean get() = durationMs > 0 && fraction >= 0.95f
}
