package io.github.zell71.shieldiptv.domain

import java.text.Normalizer

/** A title from TMDB or Trakt: its TMDB number when known, its name and year. */
data class ListedTitle(val tmdbId: String?, val title: String, val year: Int?, val posterUrl: String?, val releaseDate: String? = null)

/** Something in your playlist that a list can be matched to. */
data class CatalogTitle(val id: String, val tmdbId: String?, val title: String, val year: Int?)

object Discovery {
    private val nonAlnum = Regex("[^a-z0-9]")
    private val accents = Regex("\\p{M}+")

    /** "The Long Road!" and "long road" both become "longroad", so small differences still match. */
    fun key(title: String): String {
        val plain = Normalizer.normalize(title.lowercase(), Normalizer.Form.NFD).replace(accents, "")
        return plain.removePrefix("the ").replace("&", "and").replace(nonAlnum, "")
    }

    /**
     * A playlist's titles, looked up by TMDB number and by tidied name. Built once and used for every list,
     * because a playlist can have tens of thousands of titles.
     */
    class CatalogIndex<T>(catalog: List<T>, private val view: (T) -> CatalogTitle) {
        internal class Entry<T>(val item: T, val title: CatalogTitle)

        private val byTmdb = HashMap<String, MutableList<Entry<T>>>()
        private val byKey = HashMap<String, MutableList<Entry<T>>>()

        init {
            catalog.forEach { item ->
                val entry = Entry(item, view(item))
                entry.title.tmdbId?.let { byTmdb.getOrPut(it) { ArrayList(1) } += entry }
                // A name in another alphabet can come out empty, and would then match every other such name.
                key(entry.title.title).takeIf { it.isNotEmpty() }?.let { byKey.getOrPut(it) { ArrayList(1) } += entry }
            }
        }

        internal fun withNumber(tmdbId: String): List<Entry<T>> = byTmdb[tmdbId].orEmpty()
        internal fun withName(title: String): List<Entry<T>> = byKey[key(title)].orEmpty()
    }

    /**
     * Matches each listed title to your playlist, in the list's order: first by TMDB number, then by title with a
     * year that's the same or one off. Titles your playlist doesn't have are left out.
     */
    fun <T> match(list: List<ListedTitle>, index: CatalogIndex<T>): List<Pair<ListedTitle, T>> {
        val used = mutableSetOf<String>()
        return list.mapNotNull { item ->
            val viaId = item.tmdbId?.let { index.withNumber(it) }?.firstOrNull { it.title.id !in used }
            val found = viaId ?: index.withName(item.title).filter { it.title.id !in used }.firstOrNull { c ->
                val y = c.title.year
                item.year == null || y == null || kotlin.math.abs(y - item.year) <= 1
            }
            found?.let { used += it.title.id; item to it.item }
        }
    }
}
