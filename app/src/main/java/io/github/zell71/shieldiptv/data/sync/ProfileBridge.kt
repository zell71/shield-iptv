package io.github.zell71.shieldiptv.data.sync

import io.github.zell71.shieldiptv.data.SourceRepository
import io.github.zell71.shieldiptv.data.db.AppDatabase
import io.github.zell71.shieldiptv.data.db.CategoryPrefEntity
import io.github.zell71.shieldiptv.data.db.CustomGroupChannelEntity
import io.github.zell71.shieldiptv.data.db.CustomGroupEntity
import io.github.zell71.shieldiptv.data.db.FavouriteEntity
import io.github.zell71.shieldiptv.data.db.ProgressEntity
import io.github.zell71.shieldiptv.data.db.ReminderEntity
import io.github.zell71.shieldiptv.data.db.SourceEntity
import io.github.zell71.shieldiptv.data.db.WatchEventEntity
import io.github.zell71.shieldiptv.data.media.MediaRepository
import io.github.zell71.shieldiptv.data.prefs.UiPrefs
import io.github.zell71.shieldiptv.data.secure.SecretVault
import io.github.zell71.shieldiptv.data.secure.SourceSecrets
import io.github.zell71.shieldiptv.domain.NavLayout
import java.util.UUID
import androidx.room.withTransaction
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement

/**
 * Reads this TV's settings into profile parts, and writes parts that came from another TV back in.
 * Playlists are matched by their sync id; anything tied to a playlist this TV doesn't have is left out.
 */
class ProfileBridge(
    private val db: AppDatabase,
    private val secrets: SecretVault,
    private val repository: SourceRepository,
    private val media: MediaRepository,
    private val uiPrefs: UiPrefs,
) {
    /** Throws UnreadableLoginException rather than leave a playlist out. */
    suspend fun snapshot(now: Long): Map<String, JsonElement> {
        val sources = withSyncIds()
        val syncOf = sources.associate { it.id to it.syncId }
        val synced = sources.map { s ->
            SyncedSource(s.syncId, s.name, s.type, s.liveExtension, secrets.get(s.id) ?: throw UnreadableLoginException())
        }
        val dao = db.sync()
        val ui = uiPrefs.state.value
        val members = dao.groupMembers().groupBy { it.groupId }

        return mapOf(
            Sections.SOURCES to SectionCodec.sources(synced),
            Sections.UI to SectionCodec.ui(
                SyncedUi(
                    pinnedCountries = ui.pinnedCountries,
                    expandedGroups = ui.expandedGroups.toList(),
                    showHidden = ui.showHidden,
                    preferredQualities = ui.preferredQualities,
                    navOrder = ui.nav.order,
                    navUnpinned = ui.nav.unpinned.sorted(),
                    activeSource = ui.activeSourceId?.let(syncOf::get),
                    homeOrder = ui.homeRows.order,
                    homeHidden = ui.homeRows.unpinned.sorted(),
                )
            ),
            Sections.FAVOURITES to SectionCodec.favourites(
                dao.favourites().mapNotNull { f -> syncOf[f.sourceId]?.let { SyncedFavourite(it, f.channelKey, f.name, f.addedAt) } }
            ),
            Sections.HIDDEN to SectionCodec.hidden(
                dao.categoryPrefs().filter { it.hidden }
                    .mapNotNull { p -> syncOf[p.sourceId]?.let { SyncedHidden(it, p.mergedKey, p.hidden) } }
            ),
            Sections.GROUPS to SectionCodec.groups(
                dao.groups().mapNotNull { g ->
                    syncOf[g.sourceId]?.let { src ->
                        SyncedGroup(src, g.name, g.createdAt, members[g.id].orEmpty().map { SyncedMember(it.channelKey, it.addedAt) })
                    }
                }
            ),
            Sections.REMINDERS to SectionCodec.reminders(
                dao.reminders(now).mapNotNull { r ->
                    syncOf[r.sourceId]?.let { SyncedReminder(it, r.channelKey, r.start, r.stop, r.channelName, r.title) }
                }
            ),
            Sections.HISTORY to SectionCodec.history(
                SyncedHistory(
                    watch = dao.watch(now - HISTORY_DAYS * DAY).mapNotNull { w ->
                        syncOf[w.sourceId]?.let { SyncedWatch(it, w.channelKey, w.channelName, w.startedAt, w.endedAt) }
                    }.sortedByDescending { it.startedAt }.take(ProfileMerge.MAX_WATCH),
                    progress = dao.progress().mapNotNull { p ->
                        syncOf[p.sourceId]?.let {
                            SyncedProgress(it, p.kind, p.itemId, p.title, p.posterUrl, p.seriesId, p.season, p.episode,
                                p.extension, p.positionMs, p.durationMs, p.updatedAt)
                        }
                    }.sortedByDescending { it.updatedAt }.take(ProfileMerge.MAX_PROGRESS),
                )
            ),
            Sections.KEYS to SectionCodec.keys(SyncedKeys(tmdb = media.tmdbKey())),
        )
    }

    /**
     * Writes parts from the saved profile into this TV. Returns the playlists that are new or have a new
     * login, so they can be refreshed. Everything is read first and written together, so a part that can't
     * be read, or a write that fails, leaves this TV exactly as it was.
     */
    suspend fun apply(parts: Map<String, JsonElement>): List<Long> {
        fun <T> list(name: String, serializer: KSerializer<T>): List<T>? = parts[name]?.let { SectionCodec.requireList(serializer, it) }
        fun <T> one(name: String, serializer: KSerializer<T>): T? = parts[name]?.let { SectionCodec.require(serializer, it) }

        val sources = list(Sections.SOURCES, SyncedSource.serializer())
        val ui = one(Sections.UI, SyncedUi.serializer())
        val favourites = list(Sections.FAVOURITES, SyncedFavourite.serializer())
        val hidden = list(Sections.HIDDEN, SyncedHidden.serializer())
        val groups = list(Sections.GROUPS, SyncedGroup.serializer())
        val reminders = list(Sections.REMINDERS, SyncedReminder.serializer())
        val history = one(Sections.HISTORY, SyncedHistory.serializer())
        val keys = one(Sections.KEYS, SyncedKeys.serializer())

        val logins = LoginChanges()
        val idOf: Map<String, Long>
        try {
            idOf = db.withTransaction {
                sources?.let { applySources(it, logins) }
                val ids = withSyncIds().associate { it.syncId to it.id }
                val dao = db.sync()
                favourites?.let { items ->
                    dao.replaceFavourites(items.mapNotNull { f -> ids[f.source]?.let { FavouriteEntity(it, f.channelKey, f.name, f.addedAt) } })
                }
                hidden?.let { items ->
                    dao.replaceCategoryPrefs(items.mapNotNull { h -> ids[h.source]?.let { CategoryPrefEntity(it, h.mergedKey, h.hidden) } })
                }
                groups?.let { items ->
                    dao.replaceGroups(items.mapNotNull { g ->
                        ids[g.source]?.let { id ->
                            CustomGroupEntity(0, id, g.name.take(40), g.createdAt) to
                                g.members.map { CustomGroupChannelEntity(0, id, it.channelKey, it.addedAt) }
                        }
                    })
                }
                reminders?.let { items ->
                    dao.replaceReminders(items.mapNotNull { r ->
                        ids[r.source]?.let { ReminderEntity(it, r.channelKey, r.start, r.stop, r.channelName, r.title) }
                    })
                }
                history?.let { h ->
                    dao.replaceHistory(
                        h.watch.mapNotNull { w -> ids[w.source]?.let { WatchEventEntity(0, it, w.channelKey, w.channelName, w.startedAt, w.endedAt) } },
                        h.progress.mapNotNull { p ->
                            ids[p.source]?.let {
                                ProgressEntity(it, p.kind, p.itemId, p.title, p.posterUrl, p.seriesId, p.season, p.episode,
                                    p.extension, p.positionMs, p.durationMs, p.updatedAt)
                            }
                        },
                    )
                }
                ids
            }
        } catch (e: Throwable) {
            // Logins aren't part of the database, so they're put back by hand.
            logins.before.forEach { (id, old) -> if (old == null) secrets.remove(id) else secrets.put(id, old) }
            throw e
        }
        logins.removed.forEach { repository.forgetLogin(it) }

        ui?.let { u ->
            val current = uiPrefs.state.value
            uiPrefs.restore(
                current.copy(
                    pinnedCountries = u.pinnedCountries,
                    expandedGroups = u.expandedGroups.toSet(),
                    showHidden = u.showHidden,
                    preferredQualities = u.preferredQualities.ifEmpty { current.preferredQualities },
                    nav = NavLayout(u.navOrder, u.navUnpinned.toSet()),
                    activeSourceId = u.activeSource?.let(idOf::get) ?: current.activeSourceId?.takeIf { it in idOf.values },
                    homeRows = NavLayout(u.homeOrder, u.homeHidden.toSet()),
                )
            )
        }
        keys?.let { media.setTmdbKey(it.tmdb) }
        return logins.toRefresh
    }

    /** Signing out with "remove from this TV": playlists, their logins and everything tied to them. */
    suspend fun clearAll() {
        db.sources().getAll().forEach { repository.remove(it.id) }
        media.setTmdbKey(null)
    }

    private class LoginChanges {
        /** What each changed playlist's login was, or null for a playlist that's new here. */
        val before = mutableMapOf<Long, SourceSecrets?>()
        val toRefresh = mutableListOf<Long>()
        val removed = mutableListOf<Long>()
    }

    private suspend fun applySources(remote: List<SyncedSource>, logins: LoginChanges) {
        val local = withSyncIds().associateBy { it.syncId }
        for (r in remote) {
            val existing = local[r.syncId]
            if (existing == null) {
                val id = db.sources().insert(SourceEntity(name = r.name, type = r.type, liveExtension = r.liveExtension, syncId = r.syncId))
                // The new row can't be seen until all of this is saved, so its login is always there first.
                logins.before[id] = null
                secrets.put(id, r.secrets)
                logins.toRefresh += id
            } else {
                if (existing.name != r.name || existing.liveExtension != r.liveExtension || existing.type != r.type) {
                    db.sources().setDetails(existing.id, r.name, r.type, r.liveExtension)
                }
                val saved = secrets.get(existing.id)
                if (saved != r.secrets) {
                    logins.before[existing.id] = saved
                    secrets.put(existing.id, r.secrets)
                    logins.toRefresh += existing.id
                }
            }
        }
        val keep = remote.map { it.syncId }.toSet()
        local.values.filter { it.syncId !in keep }.forEach {
            repository.deleteRows(it.id)
            logins.removed += it.id
        }
    }

    /** Playlists added before sync existed get their sync id now. */
    private suspend fun withSyncIds(): List<SourceEntity> = db.sources().getAll().map { s ->
        if (s.syncId.isNotBlank()) s else s.copy(syncId = UUID.randomUUID().toString()).also { db.sources().setSyncId(it.id, it.syncId) }
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        const val HISTORY_DAYS = 90L
    }
}

/**
 * A playlist's login is saved but can't be opened. Syncing without it would look like you had removed the
 * playlist, and take it off your other TVs.
 */
class UnreadableLoginException : Exception(
    "A saved login on this TV couldn't be read, so nothing was synced. Remove that playlist and add it again."
)
