package io.github.zell71.shieldiptv.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.data.db.SourceEntity

/** The playlist you picked top left, or the first one. Null while loading or when there are none. */
@Composable
fun activeSource(): SourceEntity? {
    val container = LocalAppContainer.current
    val sources by container.repository.sources.collectAsState(initial = null)
    val ui by container.uiPrefs.state.collectAsState()
    val list = sources ?: return null
    return list.firstOrNull { it.id == ui.activeSourceId } ?: list.firstOrNull()
}
