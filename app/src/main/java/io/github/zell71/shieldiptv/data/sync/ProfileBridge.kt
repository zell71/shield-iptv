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
import io.github.zell71.shieldiptv.data.secure.SecretStore
import io.github.zell71.shieldiptv.domain.NavLayout
import java.util.UUID
import kotlinx.serialization.json.JsonElement

/**
 * Reads this TV's settings into profile parts, and writes parts that came from another TV back in.
 * Playlists are matched by their sync id; anything tied to a playlist this TV doesn't have is left out.
 */
class ProfileBridge(
    private val db: AppDatabase,
    private val secrets: SecretStore,
    private val repository: SourceRepository,
    private val media: MediaRepository,
    private val uiPrefs: UiPrefs,
) {
    suspend fun snapshot(now: Long): Map<String, JsonElement> {
        val sources = withSyncIds()
        val syncOf = sources.associate { it.id to it.syncId }
        val synced = sources.mapNotNull { s ->
            secrets.get(s.id)?.let { SyncedSource(s.syncId, s.name, s.type, s.liveExtension, it) }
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
            Sections.KEYS to SectionCodec.keys(SyncedKeys(tmdb = media.tmdbKey)),
        )
    }

    /**
     * Writes parts from the saved profile into this TV. Returns the playlists that are new or have a new
     * login, so they can be refreshed.
     */
    suspend fun apply(parts: Map<String, JsonElement>): List<Long> {
        val changed = parts[Sections.SOURCES]?.let { applySources(SectionCodec.decodeList(SyncedSource.serializer(), it)) }.orEmpty()
        val idOf = withSyncIds().associate { it.syncId to it.id }
        val dao = db.sync()

        parts[Sections.UI]?.let { SectionCodec.decode(SyncedUi.serializer(), it) }?.let { u ->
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
        parts[Sections.FAVOURITES]?.let { e ->
            dao.replaceFavourites(SectionCodec.decodeList(SyncedFavourite.serializer(), e).mapNotNull { f ->
                idOf[f.source]?.let { FavouriteEntity(it, f.channelKey, f.name, f.addedAt) }
            })
        }
        parts[Sections.HIDDEN]?.let { e ->
            dao.replaceCategoryPrefs(SectionCodec.decodeList(SyncedHidden.serializer(), e).mapNotNull { h ->
                idOf[h.source]?.let { CategoryPrefEntity(it, h.mergedKey, h.hidden) }
            })
        }
        parts[Sections.GROUPS]?.let { e ->
            dao.replaceGroups(SectionCodec.decodeList(SyncedGroup.serializer(), e).mapNotNull { g ->
                idOf[g.source]?.let { id ->
                    CustomGroupEntity(0, id, g.name.take(40), g.createdAt) to
                        g.members.map { CustomGroupChannelEntity(0, id, it.channelKey, it.addedAt) }
                }
            })
        }
        parts[Sections.REMINDERS]?.let { e ->
            dao.replaceReminders(SectionCodec.decodeList(SyncedReminder.serializer(), e).mapNotNull { r ->
                idOf[r.source]?.let { ReminderEntity(it, r.channelKey, r.start, r.stop, r.channelName, r.title) }
            })
        }
        parts[Sections.HISTORY]?.let { SectionCodec.decode(SyncedHistory.serializer(), it) }?.let { h ->
            dao.replaceHistory(
                h.watch.mapNotNull { w -> idOf[w.source]?.let { WatchEventEntity(0, it, w.channelKey, w.channelName, w.startedAt, w.endedAt) } },
                h.progress.mapNotNull { p ->
                    idOf[p.source]?.let {
                        ProgressEntity(it, p.kind, p.itemId, p.title, p.posterUrl, p.seriesId, p.season, p.episode,
                            p.extension, p.positionMs, p.durationMs, p.updatedAt)
                    }
                },
            )
        }
        parts[Sections.KEYS]?.let { SectionCodec.decode(SyncedKeys.serializer(), it) }?.let { media.tmdbKey = it.tmdb }
        return changed
    }

    /** Signing out with "remove from this TV": playlists, their logins and everything tied to them. */
    suspend fun clearAll() {
        db.sources().getAll().forEach { repository.remove(it.id) }
        media.tmdbKey = null
    }

    private suspend fun applySources(remote: List<SyncedSource>): List<Long> {
        val local = withSyncIds().associateBy { it.syncId }
        val changed = mutableListOf<Long>()
        for (r in remote) {
            val existing = local[r.syncId]
            if (existing == null) {
                val id = db.sources().insert(SourceEntity(name = r.name, type = r.type, liveExtension = r.liveExtension, syncId = r.syncId))
                secrets.put(id, r.secrets)
                changed += id
            } else {
                if (existing.name != r.name || existing.liveExtension != r.liveExtension || existing.type != r.type) {
                    db.sources().update(existing.copy(name = r.name, liveExtension = r.liveExtension, type = r.type))
                }
                if (secrets.get(existing.id) != r.secrets) {
                    secrets.put(existing.id, r.secrets)
                    changed += existing.id
                }
            }
        }
        val keep = remote.map { it.syncId }.toSet()
        local.values.filter { it.syncId !in keep }.forEach { repository.remove(it.id) }
        return changed
    }

    /** Playlists added before sync existed get their sync id now. */
    private suspend fun withSyncIds(): List<SourceEntity> = db.sources().getAll().map { s ->
        if (s.syncId.isNotBlank()) s else s.copy(syncId = UUID.randomUUID().toString()).also { db.sources().update(it) }
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        const val HISTORY_DAYS = 90L
    }
}
