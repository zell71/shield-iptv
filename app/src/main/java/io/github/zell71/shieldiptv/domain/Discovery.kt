package io.github.zell71.shieldiptv.domain

import java.text.Normalizer

/** A title from TMDB or Trakt: its TMDB number when known, its name and year. */
data class ListedTitle(val tmdbId: String?, val title: String, val year: Int?, val posterUrl: String?, val releaseDate: String? = null)

/** Something in your playlist that a list can be matched to. */
data class CatalogTitle(val id: String, val tmdbId: String?, val title: String, val year: Int?)

object Discovery {
    private val nonAlnum = Regex("[^a-z0-9]")

    /** "The Long Road!" and "long road" both become "longroad", so small differences still match. */
    fun key(title: String): String {
        val plain = Normalizer.normalize(title.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return plain.removePrefix("the ").replace("&", "and").replace(nonAlnum, "")
    }

    /**
     * Matches each listed title to your playlist, in the list's order: first by TMDB number, then by title with a
     * year that's the same or one off. Titles your playlist doesn't have are left out.
     */
    fun <T> match(list: List<ListedTitle>, catalog: List<T>, view: (T) -> CatalogTitle): List<Pair<ListedTitle, T>> {
        val byTmdb = catalog.filter { view(it).tmdbId != null }.groupBy { view(it).tmdbId!! }
        val byKey = catalog.groupBy { key(view(it).title) }
        val used = mutableSetOf<String>()
        return list.mapNotNull { item ->
            val viaId = item.tmdbId?.let { byTmdb[it] }?.firstOrNull { view(it).id !in used }
            val viaTitle = viaId ?: byKey[key(item.title)]?.filter { view(it).id !in used }?.firstOrNull { c ->
                val y = view(c).year
                item.year == null || y == null || kotlin.math.abs(y - item.year) <= 1
            }
            viaTitle?.let { used += view(it).id; item to it }
        }
    }
}
