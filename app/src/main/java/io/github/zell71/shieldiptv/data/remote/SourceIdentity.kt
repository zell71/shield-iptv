package io.github.zell71.shieldiptv.data.remote

import io.github.zell71.shieldiptv.data.db.SourceEntity
import io.github.zell71.shieldiptv.data.secure.SourceSecrets
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * What makes a playlist the same one again: an M3U list's address, or an Xtream server and username.
 * Small differences in how it was typed don't count. Holds a login, so it's never logged or shown.
 */
fun sourceIdentity(type: String, secrets: SourceSecrets): String = when (type) {
    SourceEntity.TYPE_XTREAM -> {
        val server = secrets.serverUrl.orEmpty()
        val base = runCatching { XtreamUrls.base(server).toString() }.getOrDefault(server.trim())
        "$type|${base.trimEnd('/')}|${secrets.username.orEmpty().trim()}"
    }
    else -> {
        val address = secrets.playlistUrl.orEmpty().trim()
        "$type|${address.toHttpUrlOrNull()?.toString() ?: address}"
    }
}

/** You already have this playlist under another name, or added it a moment ago. */
class DuplicateSourceException(existingName: String) : SourceException(
    "You already have this playlist, as \"$existingName\". To change its login, pick it in Settings and press Edit."
)
