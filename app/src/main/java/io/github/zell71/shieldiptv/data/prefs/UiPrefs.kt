package io.github.zell71.shieldiptv.data.prefs

import android.content.Context
import io.github.zell71.shieldiptv.domain.ChannelMerging
import io.github.zell71.shieldiptv.domain.NavLayout
import io.github.zell71.shieldiptv.domain.Regions
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UiState(
    val pinnedCountries: List<String>,
    val expandedGroups: Set<String>,
    val showHidden: Boolean,
    val preferredQualities: List<String>,
    val nav: NavLayout = NavLayout.Default,
    /** The playlist shown on Home, Live TV, Movies and Series. */
    val activeSourceId: Long? = null,
    /** Which Home rows show, and in what order. Hidden rows are the "unpinned" ones. */
    val homeRows: NavLayout = NavLayout.Default,
)

/** Small settings remembered between launches: pinned countries, open groups, preferred quality. */
class UiPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<UiState> = _state.asStateFlow()

    fun togglePinned(code: String) = update { s ->
        val pinned = if (code in s.pinnedCountries) s.pinnedCountries - code else s.pinnedCountries + code
        s.copy(pinnedCountries = pinned)
    }

    fun toggleExpanded(key: String) = update { s ->
        val expanded = if (key in s.expandedGroups) s.expandedGroups - key else s.expandedGroups + key
        s.copy(expandedGroups = expanded)
    }

    fun setShowHidden(show: Boolean) = update { it.copy(showHidden = show) }

    fun setNav(layout: NavLayout) = update { it.copy(nav = layout) }

    fun setActiveSource(id: Long) = update { it.copy(activeSourceId = id) }

    fun setHomeRows(layout: NavLayout) = update { it.copy(homeRows = layout) }

    /** Replaces everything at once, when settings arrive from another TV. */
    fun restore(next: UiState) = update { next }

    private fun update(change: (UiState) -> UiState) {
        val next = change(_state.value)
        _state.value = next
        prefs.edit()
            .putString(PINNED, next.pinnedCountries.joinToString(","))
            .putStringSet(EXPANDED, next.expandedGroups)
            .putBoolean(SHOW_HIDDEN, next.showHidden)
            .putString(QUALITIES, next.preferredQualities.joinToString(","))
            .putString(NAV_ORDER, next.nav.order.joinToString(","))
            .putStringSet(NAV_UNPINNED, next.nav.unpinned)
            .putLong(ACTIVE_SOURCE, next.activeSourceId ?: -1L)
            .putString(HOME_ORDER, next.homeRows.order.joinToString(","))
            .putStringSet(HOME_HIDDEN, next.homeRows.unpinned)
            .apply()
    }

    private fun load() = UiState(
        pinnedCountries = (prefs.getString(PINNED, null) ?: Regions.pinned(Locale.getDefault().country)).split(',').filter { it.isNotBlank() },
        expandedGroups = prefs.getStringSet(EXPANDED, null)?.toSet() ?: emptySet(),
        showHidden = prefs.getBoolean(SHOW_HIDDEN, false),
        preferredQualities = prefs.getString(QUALITIES, null)?.split(',')?.filter { it.isNotBlank() }
            ?: ChannelMerging.defaultQualityOrder,
        nav = NavLayout.decode(prefs.getString(NAV_ORDER, null), prefs.getStringSet(NAV_UNPINNED, null)?.toSet()),
        activeSourceId = prefs.getLong(ACTIVE_SOURCE, -1L).takeIf { it >= 0 },
        homeRows = NavLayout.decode(prefs.getString(HOME_ORDER, null), prefs.getStringSet(HOME_HIDDEN, null)?.toSet()),
    )

    private companion object {
        const val PINNED = "pinned_countries"
        const val EXPANDED = "expanded_groups"
        const val SHOW_HIDDEN = "show_hidden"
        const val QUALITIES = "preferred_qualities"
        const val NAV_ORDER = "nav_order"
        const val NAV_UNPINNED = "nav_unpinned"
        const val ACTIVE_SOURCE = "active_source"
        const val HOME_ORDER = "home_order"
        const val HOME_HIDDEN = "home_hidden"
    }
}
