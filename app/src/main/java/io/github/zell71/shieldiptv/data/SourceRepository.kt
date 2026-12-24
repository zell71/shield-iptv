package io.github.zell71.shieldiptv.data

import io.github.zell71.shieldiptv.data.db.AppDatabase
import io.github.zell71.shieldiptv.data.db.CategoryEntity
import io.github.zell71.shieldiptv.data.db.CategoryPrefEntity
import io.github.zell71.shieldiptv.data.db.ChannelEntity
import io.github.zell71.shieldiptv.data.db.FavouriteEntity
import io.github.zell71.shieldiptv.data.db.ReminderEntity
import io.github.zell71.shieldiptv.data.db.CustomGroupEntity
import io.github.zell71.shieldiptv.data.db.CustomGroupChannelEntity
import io.github.zell71.shieldiptv.domain.Catchup
import io.github.zell71.shieldiptv.data.db.GuideChannelEntity
import io.github.zell71.shieldiptv.data.db.ProgrammeEntity
import io.github.zell71.shieldiptv.data.db.SourceEntity
import io.github.zell71.shieldiptv.data.db.WatchEventEntity
import io.github.zell71.shieldiptv.data.guide.GuideChannel
import io.github.zell71.shieldiptv.data.guide.GuideClient
import io.github.zell71.shieldiptv.data.guide.GuideMatcher
import io.github.zell71.shieldiptv.data.guide.GuidePolicy
import io.github.zell71.shieldiptv.data.guide.GuideProgramme
import io.github.zell71.shieldiptv.data.remote.M3uClient
import io.github.zell71.shieldiptv.data.remote.SourceException
import io.github.zell71.shieldiptv.data.remote.XtreamClient
import io.github.zell71.shieldiptv.data.remote.XtreamLogin
import io.github.zell71.shieldiptv.data.remote.XtreamUrls
import io.github.zell71.shieldiptv.data.secure.FieldCipher
import io.github.zell71.shieldiptv.data.secure.SecretStore
import io.github.zell71.shieldiptv.data.secure.SourceSecrets
import io.github.zell71.shieldiptv.domain.CategoryInfo
import io.github.zell71.shieldiptv.domain.ChannelInfo
import io.github.zell71.shieldiptv.domain.ChannelMerging
import io.github.zell71.shieldiptv.domain.ChannelVariant
import io.github.zell71.shieldiptv.domain.ChannelVersion
import io.github.zell71.shieldiptv.domain.MergedChannel
import io.github.zell71.shieldiptv.domain.NameParser
import io.github.zell71.shieldiptv.domain.WatchEvent
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SourceRepository(
    private val db: AppDatabase,
    private val secrets: SecretStore,
    private val xtream: XtreamClient,
    private val m3u: M3uClient,
    private val guideClient: GuideClient,
    /** Stream addresses from M3U playlists are kept encrypted in the database. */
    private val fields: FieldCipher,
) {
    private val refreshLock = Mutex()
    private var lastTimeZone: String? = null
    private val guideLock = Mutex()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    val sources: Flow<List<SourceEntity>> = db.sources().observeAll()

    fun categories(sourceId: Long) = db.channels().observeCategories(sourceId)
    fun channels(sourceId: Long, categoryIds: List<String>) = db.channels().observeChannels(sourceId, categoryIds)
    fun categoryPrefs(sourceId: Long) = db.channels().observePrefs(sourceId)

    /**
     * Older Android allows about 999 values in one query, so a big category is asked for in parts
     * and put back together, rather than leaving channels past the first 900 without a guide.
     */
    fun programmes(sourceId: Long, guideIds: List<String>, from: Long, to: Long): Flow<List<GuideProgramme>> {
        val parts = guideIds.distinct().chunked(900).map { ids ->
            db.guide().observeProgrammes(sourceId, ids, from, to).map { rows -> rows.map { it.toGuide() } }
        }
        return when (parts.size) {
            0 -> flowOf(emptyList())
            1 -> parts.single()
            else -> combine(parts) { lists -> lists.flatMap { it } }
        }
    }

    fun favourites(sourceId: Long) = db.guide().observeFavourites(sourceId)

    fun reminders(sourceId: Long) = db.guide().observeReminders(sourceId, System.currentTimeMillis() - 6 * 60 * 60 * 1000L)
    fun allReminders() = db.guide().observeAllReminders(System.currentTimeMillis() - 6 * 60 * 60 * 1000L)

    /** Sets or clears a reminder for a show that hasn't started. Returns true when one is now set. */
    suspend fun toggleReminder(sourceId: Long, channel: MergedChannel, programme: GuideProgramme): Boolean {
        val existing = db.guide().allReminders(0).any { it.sourceId == sourceId && it.channelKey == channel.key && it.start == programme.start }
        if (existing) {
            db.guide().removeReminder(sourceId, channel.key, programme.start)
        } else {
            db.guide().addReminder(ReminderEntity(sourceId, channel.key, programme.start, programme.stop, channel.name, programme.title))
        }
        db.guide().trimReminders(System.currentTimeMillis() - 24 * 60 * 60 * 1000L)
        return !existing
    }

    suspend fun removeReminder(reminder: ReminderEntity) =
        db.guide().removeReminder(reminder.sourceId, reminder.channelKey, reminder.start)

    suspend fun upcomingReminders(): List<ReminderEntity> = db.guide().allReminders(System.currentTimeMillis())

    fun groups(sourceId: Long) = db.guide().observeGroups(sourceId)
    fun groupMembers(sourceId: Long) = db.guide().observeGroupMembers(sourceId)
    fun groupChannels(groupId: Long): Flow<List<MergedChannel>> =
        db.guide().observeGroupChannels(groupId).map { rows -> ChannelMerging.merge(rows.map { it.toInfo() }) }

    suspend fun createGroup(sourceId: Long, name: String, first: MergedChannel?): Long {
        val id = db.guide().insertGroup(CustomGroupEntity(sourceId = sourceId, name = name.trim().take(40), createdAt = System.currentTimeMillis()))
        if (first != null) db.guide().addToGroup(CustomGroupChannelEntity(id, sourceId, first.key, System.currentTimeMillis()))
        return id
    }

    suspend fun deleteGroup(groupId: Long) = db.guide().deleteGroup(groupId)

    suspend fun setInGroup(sourceId: Long, groupId: Long, channel: MergedChannel, inGroup: Boolean) {
        if (inGroup) db.guide().addToGroup(CustomGroupChannelEntity(groupId, sourceId, channel.key, System.currentTimeMillis()))
        else db.guide().removeFromGroup(groupId, channel.key)
    }

    /**
     * The address for a show that already aired, on a channel with catch-up. It carries the login,
     * so it is never logged or shown. Null when the channel or the show can't be replayed.
     */
    suspend fun catchupUrl(sourceId: Long, channel: MergedChannel, programme: GuideProgramme, now: Long): String? {
        val variant = channel.variants.filter { it.archiveDays > 0 }.maxByOrNull { it.archiveDays } ?: return null
        if (!Catchup.available(variant.archiveDays, programme.start, programme.stop, now)) return null
        val source = db.sources().get(sourceId) ?: return null
        variant.directUrl?.let { sealed ->
            val direct = fields.open(sealed) ?: return null
            return Catchup.m3uUrl(direct, variant.catchupMode, fields.open(variant.catchupSource), programme.start, programme.stop, now)
        }
        val login = secrets.get(sourceId)?.toLogin() ?: return null
        val (minutes, start) = Catchup.xtreamParts(programme.start, programme.stop, source.serverTimeZone)
        return XtreamUrls.timeshift(login, minutes, start, variant.streamId)
    }

    fun favouriteChannels(sourceId: Long): Flow<List<MergedChannel>> =
        db.guide().observeFavouriteChannels(sourceId).map { rows -> ChannelMerging.merge(rows.map { it.toInfo() }) }

    fun watchHistory(sourceId: Long, since: Long): Flow<List<WatchEvent>> =
        db.guide().observeWatch(sourceId, since).map { rows -> rows.map { WatchEvent(it.channelKey, it.startedAt, it.endedAt) } }

    /** Merged channels for the given keys (tidied names in lower case), in the order of the keys. */
    suspend fun channelsByKeys(sourceId: Long, keys: List<String>): List<MergedChannel> {
        if (keys.isEmpty()) return emptyList()
        val merged = ChannelMerging.merge(db.guide().channelsByKeys(sourceId, keys).map { it.toInfo() })
        val byKey = merged.associateBy { it.key }
        return keys.mapNotNull { byKey[it] }
    }

    suspend fun toggleFavourite(sourceId: Long, channel: MergedChannel, isFavourite: Boolean) {
        if (isFavourite) {
            db.guide().removeFavourite(sourceId, channel.key)
        } else {
            db.guide().addFavourite(FavouriteEntity(sourceId, channel.key, channel.name, System.currentTimeMillis()))
        }
    }

    suspend fun logWatch(sourceId: Long, channel: MergedChannel, startedAt: Long, endedAt: Long) {
        if (endedAt - startedAt < 30_000) return
        db.guide().insertWatch(WatchEventEntity(0, sourceId, channel.key, channel.name, startedAt, endedAt))
        db.guide().trimWatch(endedAt - 90L * 24 * 60 * 60 * 1000)
    }

    /**
     * All versions of a channel in this source, from every category, for the player's version list.
     * Only versions with the same country code are kept, so a UK channel doesn't pick up a US one.
     */
    suspend fun versionsOf(sourceId: Long, channel: MergedChannel, countryCode: String): List<ChannelVersion> {
        val rows = db.channels().versionsOf(sourceId, channel.name)
            .filter { NameParser.parse(it.channel.name).countryCode == countryCode }
        return rows.mapIndexed { index, row ->
            val qualities = row.channel.qualities.split(',').filter { it.isNotBlank() }
            ChannelVersion(
                variant = ChannelVariant(
                    streamId = row.channel.streamId,
                    label = qualities.joinToString(" ").ifEmpty { "Version ${index + 1}" },
                    qualities = qualities,
                    directUrl = row.channel.directUrl,
                ),
                channelName = row.channel.name,
                categoryName = row.categoryName,
            )
        }
    }

    suspend fun setHidden(sourceId: Long, mergedKey: String, hidden: Boolean) =
        db.channels().upsertPref(CategoryPrefEntity(sourceId, mergedKey, hidden))

    suspend fun addXtream(name: String, serverUrl: String, username: String, password: String): Long {
        XtreamUrls.base(serverUrl) // fails early on an address that can't work
        val id = db.sources().insert(SourceEntity(name = name.ifBlank { "Xtream" }, type = SourceEntity.TYPE_XTREAM, syncId = UUID.randomUUID().toString()))
        secrets.put(id, SourceSecrets(serverUrl = serverUrl.trim(), username = username.trim(), password = password))
        return id
    }

    suspend fun addM3u(name: String, playlistUrl: String, guideUrl: String?): Long {
        val id = db.sources().insert(SourceEntity(name = name.ifBlank { "Playlist" }, type = SourceEntity.TYPE_M3U, syncId = UUID.randomUUID().toString()))
        secrets.put(id, SourceSecrets(playlistUrl = playlistUrl.trim(), guideUrl = guideUrl?.trim()?.ifBlank { null }))
        return id
    }

    suspend fun remove(sourceId: Long) {
        db.channels().deleteSourceData(sourceId)
        db.guide().deleteProgrammes(sourceId)
        db.guide().deleteGuideChannels(sourceId)
        db.guide().deleteFavourites(sourceId)
        db.guide().deleteWatch(sourceId)
        db.guide().deleteReminders(sourceId)
        db.guide().deleteGroupMembers(sourceId)
        db.guide().deleteGroups(sourceId)
        db.media().replaceMovies(sourceId, emptyList(), emptyList())
        db.media().replaceSeries(sourceId, emptyList(), emptyList())
        db.media().deleteProgress(sourceId)
        db.sources().delete(sourceId)
        secrets.remove(sourceId)
    }

    /** On launch: refresh each playlist (unless done in the last few minutes), then each guide that's running low. */
    suspend fun refreshAll(force: Boolean = false) {
        db.sources().getAll().forEach { refresh(it.id, force) }
        refreshAllGuides(force = false)
    }

    /** One guide at a time, each only if it's running low, unless forced. */
    suspend fun refreshAllGuides(force: Boolean) {
        db.sources().getAll().forEach { refreshGuide(it.id, force) }
    }

    /** Refreshes one playlist's categories and channels. The saved guide is kept and re-matched. */
    suspend fun refresh(sourceId: Long, force: Boolean = true) = refreshLock.withLock {
        val source = db.sources().get(sourceId) ?: return@withLock
        val last = source.lastRefreshedAt
        if (!force && last != null && System.currentTimeMillis() - last < MIN_REFRESH_GAP_MS) return@withLock
        _refreshing.value = true
        try {
            lastTimeZone = null
            val stored = secrets.get(sourceId)
                ?: throw SourceException("The saved login couldn't be read. Remove and add this source again.")
            val (categories, channels) = when (source.type) {
                SourceEntity.TYPE_XTREAM -> loadXtream(sourceId, stored)
                else -> loadM3u(sourceId, stored)
            }
            val guideChannels = db.guide().guideChannels(sourceId).map {
                GuideChannel(it.id, it.displayNames.split('\n').filter { n -> n.isNotBlank() }, null)
            }
            db.channels().replaceAll(sourceId, categories, withGuideIds(channels, guideChannels))
            val fresh = db.sources().get(sourceId) ?: source
            db.sources().update(
                fresh.copy(lastRefreshedAt = System.currentTimeMillis(), lastError = null, channelCount = channels.size,
                    serverTimeZone = lastTimeZone ?: fresh.serverTimeZone)
            )
        } catch (e: Exception) {
            val fresh = db.sources().get(sourceId) ?: source
            db.sources().update(fresh.copy(lastError = safeMessage(e)))
        } finally {
            _refreshing.value = false
        }
        Unit
    }

    /**
     * Fetches a source's guide if it has less than a day left (or when forced) and merges it into the
     * saved guide. An empty, failed or broken download changes nothing except the error note.
     */
    suspend fun refreshGuide(sourceId: Long, force: Boolean) = guideLock.withLock {
        val source = db.sources().get(sourceId) ?: return@withLock
        val now = System.currentTimeMillis()
        if (!GuidePolicy.shouldFetch(source.guideCoversUntil, source.guideCheckedAt, now, force)) return@withLock
        val stored = secrets.get(sourceId) ?: return@withLock
        val url = guideUrl(source, stored) ?: return@withLock
        try {
            val guide = guideClient.fetch(url, now - GuidePolicy.keepPast, now + GuidePolicy.readAhead)
            if (guide.programmes.isEmpty()) throw SourceException("The guide download was empty, so the saved guide was kept")

            db.guide().upsertGuideChannels(
                guide.channels.map { GuideChannelEntity(sourceId, it.id, it.displayNames.joinToString("\n")) }
            )
            val channels = db.channels().allChannels(sourceId)
            val matched = withGuideIds(channels, guide.channels)
            db.channels().insertChannels(matched)
            val wanted = matched.mapNotNull { it.guideId }.toSet()
            db.guide().mergeProgrammes(
                sourceId,
                guide.programmes.filter { it.channelId in wanted }.map { it.toEntity(sourceId) },
                keepAfter = now - GuidePolicy.keepPast,
            )
            val fresh = db.sources().get(sourceId) ?: source
            db.sources().update(
                fresh.copy(guideCoversUntil = db.guide().latestStop(sourceId), guideCheckedAt = now, guideError = null)
            )
        } catch (e: Exception) {
            val fresh = db.sources().get(sourceId) ?: source
            db.sources().update(fresh.copy(guideCheckedAt = now, guideError = safeMessage(e)))
        }
        Unit
    }

    /** Builds the address to play a channel. The result contains the login, so it is never logged. */
    suspend fun streamUrl(sourceId: Long, variant: ChannelVariant): String? {
        variant.directUrl?.let { return fields.open(it) }
        val source = db.sources().get(sourceId) ?: return null
        val stored = secrets.get(sourceId) ?: return null
        val login = stored.toLogin() ?: return null
        return XtreamUrls.live(login, variant.streamId, source.liveExtension)
    }

    /** The Xtream login for a source, for movies and series. Never logged. */
    internal fun xtreamLogin(sourceId: Long): XtreamLogin? = secrets.get(sourceId)?.toLogin()

    private fun guideUrl(source: SourceEntity, stored: SourceSecrets): String? = when (source.type) {
        SourceEntity.TYPE_XTREAM -> stored.toLogin()?.let { XtreamUrls.guide(it).toString() }
        else -> stored.guideUrl ?: fields.open(source.playlistGuideUrl)
    }

    private fun withGuideIds(channels: List<ChannelEntity>, guide: List<GuideChannel>): List<ChannelEntity> {
        if (guide.isEmpty()) return channels
        val byName = GuideMatcher.match(channels.map { it.epgChannelId to it.name }, guide)
        val byBase = GuideMatcher.match(channels.map { null to it.baseName }, guide)
        return channels.mapIndexed { i, c -> c.copy(guideId = byName[i] ?: byBase[i]) }
    }

    private suspend fun loadXtream(sourceId: Long, stored: SourceSecrets): Pair<List<CategoryEntity>, List<ChannelEntity>> {
        val login = stored.toLogin() ?: throw SourceException("The saved login is incomplete")
        val account = xtream.account(login)
        lastTimeZone = account.timeZone
        if (!account.status.equals("Active", ignoreCase = true)) {
            throw SourceException("The provider says this account is ${account.status.lowercase()}")
        }
        val rawCategories = xtream.liveCategories(login)
        val streams = xtream.liveStreams(login)
        val known = rawCategories.map { it.id }.toSet()

        val categories = rawCategories.mapIndexed { index, c -> category(sourceId, c.id, c.name, index) }.toMutableList()
        if (streams.any { it.categoryId !in known }) {
            categories += category(sourceId, "", "Uncategorised", categories.size)
        }
        val channels = streams.map { s ->
            val parsed = NameParser.parse(s.name)
            ChannelEntity(
                sourceId = sourceId,
                streamId = s.streamId,
                name = s.name,
                baseName = parsed.baseName,
                qualities = parsed.qualities.joinToString(","),
                categoryId = if (s.categoryId in known) s.categoryId else "",
                logoUrl = s.logoUrl,
                epgChannelId = s.epgChannelId,
                sortOrder = s.num,
                directUrl = null,
                archiveDays = s.archiveDays,
            )
        }
        return categories to channels
    }

    private suspend fun loadM3u(sourceId: Long, stored: SourceSecrets): Pair<List<CategoryEntity>, List<ChannelEntity>> {
        val playlistUrl = stored.playlistUrl ?: throw SourceException("The saved playlist address is missing")
        val playlist = m3u.fetch(playlistUrl)
        if (stored.guideUrl == null && playlist.epgUrl != null) {
            db.sources().get(sourceId)?.let { db.sources().update(it.copy(playlistGuideUrl = fields.seal(playlist.epgUrl))) }
        }
        val groups = playlist.entries.map { it.group }.distinct()
        val categories = groups.mapIndexed { index, g -> category(sourceId, g, g, index) }
        val channels = playlist.entries.mapIndexed { index, e ->
            val parsed = NameParser.parse(e.name)
            ChannelEntity(
                sourceId = sourceId,
                streamId = UUID.nameUUIDFromBytes(e.url.toByteArray()).toString(),
                name = e.name,
                baseName = parsed.baseName,
                qualities = parsed.qualities.joinToString(","),
                categoryId = e.group,
                logoUrl = e.logoUrl,
                epgChannelId = e.tvgId,
                sortOrder = index,
                directUrl = fields.seal(e.url),
                // A playlist that marks catch-up without saying how long is read as a week.
                archiveDays = if (e.catchupMode != null || e.catchupSource != null) e.catchupDays.takeIf { it > 0 } ?: 7 else 0,
                catchupMode = e.catchupMode,
                catchupSource = fields.seal(e.catchupSource),
            )
        }.distinctBy { it.streamId }
        return categories to channels
    }

    private fun category(sourceId: Long, id: String, name: String, order: Int): CategoryEntity {
        val parsed = NameParser.parse(name)
        return CategoryEntity(sourceId, id, name, parsed.countryCode, parsed.baseName, parsed.qualities.joinToString(","), order)
    }

    private fun SourceSecrets.toLogin(): XtreamLogin? {
        val server = serverUrl ?: return null
        val user = username ?: return null
        val pass = password ?: return null
        return XtreamLogin(server, user, pass)
    }

    private fun safeMessage(e: Exception): String = when (e) {
        is SourceException -> e.message ?: "Refresh failed"
        is IOException -> "Couldn't reach the server"
        is IllegalArgumentException -> "The server's reply couldn't be read"
        else -> "Refresh failed"
    }

    private companion object {
        const val MIN_REFRESH_GAP_MS = 5 * 60 * 1000L
    }
}

fun CategoryEntity.toInfo() = CategoryInfo(
    id = categoryId,
    countryCode = countryCode,
    baseName = baseName,
    qualities = qualities.split(',').filter { it.isNotBlank() },
    sortOrder = sortOrder,
)

fun ChannelEntity.toInfo() = ChannelInfo(
    streamId = streamId,
    name = name,
    baseName = baseName,
    qualities = qualities.split(',').filter { it.isNotBlank() },
    logoUrl = logoUrl,
    epgChannelId = epgChannelId,
    sortOrder = sortOrder,
    directUrl = directUrl,
    guideId = guideId,
    archiveDays = archiveDays,
    catchupMode = catchupMode,
    catchupSource = catchupSource,
)

fun ProgrammeEntity.toGuide() = GuideProgramme(channelId, start, stop, title, subtitle, description)

fun GuideProgramme.toEntity(sourceId: Long) = ProgrammeEntity(sourceId, channelId, start, stop, title, subtitle, description)
