package io.github.zell71.shieldiptv.domain

/**
 * Which menu items show, and in what order. Items are named by key so the saved layout survives
 * new items being added in later versions: unknown keys are dropped, new items go on the end.
 */
data class NavLayout(val order: List<String>, val unpinned: Set<String>) {

    /** Items in the menu, in the user's order. */
    fun pinned(all: List<String>): List<String> = sorted(all).filter { it !in unpinned }

    /** Items taken out of the menu, reachable from More. */
    fun more(all: List<String>): List<String> = sorted(all).filter { it in unpinned }

    fun unpin(key: String, locked: Set<String>): NavLayout =
        if (key in locked) this else copy(unpinned = unpinned + key)

    fun pin(key: String): NavLayout = copy(unpinned = unpinned - key)

    /** Moves an item up (delta -1) or down (+1) among the pinned items. */
    fun move(key: String, delta: Int, all: List<String>): NavLayout {
        val full = sorted(all).toMutableList()
        val visible = full.filter { it !in unpinned }
        val from = visible.indexOf(key)
        val to = from + delta
        if (from < 0 || to !in visible.indices) return this
        val other = visible[to]
        val a = full.indexOf(key)
        val b = full.indexOf(other)
        full[a] = other
        full[b] = key
        return copy(order = full)
    }

    private fun sorted(all: List<String>): List<String> {
        val known = order.filter { it in all }
        return known + all.filter { it !in known }
    }

    companion object {
        val Default = NavLayout(emptyList(), emptySet())

        fun decode(order: String?, unpinned: Set<String>?): NavLayout = NavLayout(
            order = order?.split(',')?.filter { it.isNotBlank() }.orEmpty(),
            unpinned = unpinned.orEmpty(),
        )
    }
}
