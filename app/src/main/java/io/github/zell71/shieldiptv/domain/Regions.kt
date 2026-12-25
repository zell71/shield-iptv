package io.github.zell71.shieldiptv.domain

/** Defaults that follow the country the TV is set to, rather than one country for everyone. */
object Regions {
    private const val FALLBACK = "US"

    /** The two-letter country for TMDB's lists. US when the TV doesn't say. */
    fun tmdb(country: String): String = country.uppercase().takeIf { it.length == 2 && it.all(Char::isLetter) } ?: FALLBACK

    /** The country pinned to the top for someone new, as playlists write it: they say UK, not GB. */
    fun pinned(country: String): String = tmdb(country).let { if (it == "GB") "UK" else it }
}
