package io.github.zell71.shieldiptv.data.prefs

import android.content.Context
import io.github.zell71.shieldiptv.domain.ChannelMerging
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UiState(
    val pinnedCountries: List<String>,
    val expandedGroups: Set<String>,
    val showHidden: Boolean,
    val preferredQualities: List<String>,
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

    private fun update(change: (UiState) -> UiState) {
        val next = change(_state.value)
        _state.value = next
        prefs.edit()
            .putString(PINNED, next.pinnedCountries.joinToString(","))
            .putStringSet(EXPANDED, next.expandedGroups)
            .putBoolean(SHOW_HIDDEN, next.showHidden)
            .putString(QUALITIES, next.preferredQualities.joinToString(","))
            .apply()
    }

    private fun load() = UiState(
        pinnedCountries = (prefs.getString(PINNED, null) ?: "UK").split(',').filter { it.isNotBlank() },
        expandedGroups = prefs.getStringSet(EXPANDED, null)?.toSet() ?: emptySet(),
        showHidden = prefs.getBoolean(SHOW_HIDDEN, false),
        preferredQualities = prefs.getString(QUALITIES, null)?.split(',')?.filter { it.isNotBlank() }
            ?: ChannelMerging.defaultQualityOrder,
    )

    private companion object {
        const val PINNED = "pinned_countries"
        const val EXPANDED = "expanded_groups"
        const val SHOW_HIDDEN = "show_hidden"
        const val QUALITIES = "preferred_qualities"
    }
}
