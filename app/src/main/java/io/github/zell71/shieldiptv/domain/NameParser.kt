package io.github.zell71.shieldiptv.domain

import java.text.Normalizer

/** A provider category or channel name split into its country code, base name and quality tags. */
data class ParsedName(
    val countryCode: String,
    val baseName: String,
    val qualities: List<String>,
)

/**
 * Reads names like "UK| GENERAL ᴴᴰ/ᴿᴬᵂ" or "UK: BBC ONE HEVC".
 *
 * Providers give categories nothing but a name, so the country code is whatever comes before the
 * first | or : and the quality tags are known words such as HD, RAW, HEVC and 4K, often written in
 * superscript characters.
 */
object NameParser {
    const val OTHER = "Other"

    private val countryPrefix = Regex("""^\s*\|?\s*([A-Za-z]{2,3})\s*[|:]\s*(.*)$""")
    private val whitespace = Regex("""\s+""")
    private val qualityTokens = setOf(
        "UHD", "4K", "FHD", "HD", "SD", "RAW", "HEVC", "H265", "H.265", "H264", "H.264",
        "60FPS", "50FPS", "FPS",
    )

    fun parse(raw: String): ParsedName {
        val text = normalize(raw)
        val match = countryPrefix.matchEntire(text)
        val country = match?.groupValues?.get(1)?.uppercase() ?: OTHER
        val rest = (match?.groupValues?.get(2) ?: text).trim()

        val kept = mutableListOf<String>()
        val qualities = mutableListOf<String>()
        for (token in rest.split(whitespace)) {
            if (token.isBlank()) continue
            val parts = token.split('/').filter { it.isNotBlank() }
            if (parts.isNotEmpty() && parts.all { isQuality(it) }) {
                parts.forEach { qualities += canonical(it) }
            } else {
                kept += token
            }
        }
        val base = kept.joinToString(" ").trim().trimEnd('|', ':', '-').trim()
        return ParsedName(country, base.ifEmpty { rest }, qualities.distinct())
    }

    /** Puts a space in front of a run of superscript characters, then folds them to plain text. */
    internal fun normalize(raw: String): String {
        val spaced = StringBuilder(raw.length + 4)
        var previousWasSmall = false
        for (ch in raw) {
            val small = isSmallForm(ch)
            if (small && !previousWasSmall && spaced.isNotEmpty()) {
                val last = spaced.last()
                if (!last.isWhitespace() && last != '/') spaced.append(' ')
            }
            spaced.append(ch)
            previousWasSmall = small
        }
        return Normalizer.normalize(spaced.toString(), Normalizer.Form.NFKC).trim()
    }

    private fun isSmallForm(ch: Char): Boolean {
        val type = Character.getType(ch)
        val modifierOrSuperscript = type == Character.MODIFIER_LETTER.toInt() ||
            type == Character.OTHER_NUMBER.toInt()
        return modifierOrSuperscript &&
            Normalizer.normalize(ch.toString(), Normalizer.Form.NFKC) != ch.toString()
    }

    private fun clean(token: String) = token.uppercase().trim('(', ')', '[', ']')

    private fun isQuality(token: String) = clean(token) in qualityTokens

    private fun canonical(token: String): String = when (val t = clean(token)) {
        "H265", "H.265" -> "HEVC"
        "H.264" -> "H264"
        else -> t
    }
}
