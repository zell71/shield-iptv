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
import io.github.zell71.shieldiptv.data.guide.GuideFile
import io.github.zell71.shieldiptv.data.guide.GuideMatcher
import io.github.zell71.shieldiptv.data.guide.GuidePolicy
import io.github.zell71.shieldiptv.data.guide.GuideProgramme
import io.github.zell71.shieldiptv.data.remote.DuplicateSourceException
import io.github.zell71.shieldiptv.data.remote.M3uClient
import io.github.zell71.shieldiptv.data.remote.SourceException
import io.github.zell71.shieldiptv.data.remote.XtreamClient
import io.github.zell71.shieldiptv.data.remote.XtreamLogin
import io.github.zell71.shieldiptv.data.remote.XtreamParser
import io.github.zell71.shieldiptv.data.remote.XtreamUrls
import io.github.zell71.shieldiptv.data.remote.sourceIdentity
import io.github.zell71.shieldiptv.data.secure.FieldCipher
import io.github.zell71.shieldiptv.data.secure.KeyUnreadableException
import io.github.zell71.shieldiptv.data.secure.SecretVault
import io.github.zell71.shieldiptv.data.secure.SourceSecrets
import io.github.zell71.shieldiptv.domain.CategoryInfo
import io.github.zell71.shieldiptv.domain.ChannelInfo
import io.github.zell71.shieldiptv.domain.ChannelKeys
import io.github.zell71.shieldiptv.domain.ChannelMerging
import io.github.zell71.shieldiptv.domain.ChannelVariant
import io.github.zell71.shieldiptv.domain.ChannelVersion
import io.github.zell71.shieldiptv.domain.MergedChannel
import io.github.zell71.shieldiptv.domain.NameParser
import io.github.zell71.shieldiptv.domain.WatchEvent
import androidx.room.withTransaction
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.xmlpull.v1.XmlPullParserException

class SourceRepository(
    private val db: AppDatabase,
    private val secrets: SecretVault,
    private val xtream: XtreamClient,
    private val m3u: M3uClient,
    private val guideClient: GuideClient,
    /** Stream addresses from M3U playlists are kept encrypted in the database. */
    private val fields: FieldCipher,
) {
    private val refreshLock = Mutex()
    private val guideLock = Mutex()
    /** One add or edit at a time, so pressing Add twice can't slip the same playlist in twice. */
    private val editLock = Mutex()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    val sources: Flow<List<SourceEntity>> = db.sources().observeAll()

    fun categories(sourceId: Long) = db.channels().observeCategories(sourceId)

    /** Channels in these categories, with their quality versions merged, worked out off the screen's thread. */
    fun mergedChannels(sourceId: Long, categoryIds: List<String>): Flow<List<MergedChannel>> =
        db.channels().observeChannels(sourceId, categoryIds).merged()

    /** How many days back the guide can go on this playlist: as far as its longest catch-up. */
    fun guideDaysBack(sourceId: Long): Flow<Int> =
        db.channels().observeLongestArchive(sourceId).map { GuidePolicy.keepPastDays(it) }.distinctUntilChanged()

    private fun Flow<List<ChannelEntity>>.merged(): Flow<List<MergedChannel>> =
        map { rows -> ChannelMerging.merge(rows.map { it.toInfo() }) }.flowOn(Dispatchers.Default)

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
        val existing = hasReminder(sourceId, channel.key, programme.start)
        if (existing) {
            db.guide().removeReminder(sourceId, channel.key, programme.start)
        } else {
            db.guide().addReminder(ReminderEntity(sourceId, channel.key, programme.start, programme.stop, channel.name, programme.title))
        }
        db.guide().trimReminders(System.currentTimeMillis() - 24 * 60 * 60 * 1000L)
        return !existing
    }

    suspend fun hasReminder(sourceId: Long, channelKey: String, start: Long): Boolean =
        db.guide().countReminder(sourceId, channelKey, start) > 0

    suspend fun removeReminder(reminder: ReminderEntity) =
        db.guide().removeReminder(reminder.sourceId, reminder.channelKey, reminder.start)

    suspend fun upcomingReminders(): List<ReminderEntity> = db.guide().allReminders(System.currentTimeMillis())

    fun groups(sourceId: Long) = db.guide().observeGroups(sourceId)
    fun groupMembers(sourceId: Long) = db.guide().observeGroupMembers(sourceId)
    fun groupChannels(groupId: Long): Flow<List<MergedChannel>> =
        db.guide().observeGroupChannels(groupId).merged()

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
     * so it is never logged or shown. Null when the channel or the show can't be replayed. Throws
     * KeyUnreadableException when the TV can't unlock its saved addresses.
     */
    suspend fun catchupUrl(sourceId: Long, channel: MergedChannel, programme: GuideProgramme, now: Long): String? = withContext(Dispatchers.IO) {
        val variant = channel.variants.filter { it.archiveDays > 0 }.maxByOrNull { it.archiveDays } ?: return@withContext null
        if (!Catchup.available(variant.archiveDays, programme.start, programme.stop, now)) return@withContext null
        val source = db.sources().get(sourceId) ?: return@withContext null
        variant.directUrl?.let { sealed ->
            val direct = fields.open(sealed) ?: return@withContext null
            return@withContext Catchup.m3uUrl(direct, variant.catchupMode, fields.open(variant.catchupSource), programme.start, programme.stop, now)
        }
        val login = secrets.get(sourceId)?.toLogin() ?: return@withContext null
        val (minutes, start) = Catchup.xtreamParts(programme.start, programme.stop, source.serverTimeZone)
        XtreamUrls.timeshift(login, minutes, start, variant.streamId)
    }

    fun favouriteChannels(sourceId: Long): Flow<List<MergedChannel>> =
        db.guide().observeFavouriteChannels(sourceId).merged()

    fun watchHistory(sourceId: Long, since: Long): Flow<List<WatchEvent>> =
        db.guide().observeWatch(sourceId, since).map { rows -> rows.map { WatchEvent(it.channelKey, it.startedAt, it.endedAt) } }

    /** Merged channels for the given keys (see ChannelKeys), in the order of the keys. */
    suspend fun channelsByKeys(sourceId: Long, keys: List<String>): List<MergedChannel> {
        if (keys.isEmpty()) return emptyList()
        val rows = db.guide().channelsByKeys(sourceId, keys)
        return withContext(Dispatchers.Default) {
            val byKey = ChannelMerging.merge(rows.map { it.toInfo() }).associateBy { it.key }
            keys.mapNotNull { byKey[it] }
        }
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
     * The key holds the country, so a UK channel doesn't pick up a US one.
     */
    suspend fun versionsOf(sourceId: Long, channel: MergedChannel): List<ChannelVersion> {
        val rows = db.channels().versionsOf(sourceId, channel.key)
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

    /** Saves an Xtream login. Throws DuplicateSourceException when you already have it. */
    suspend fun addXtream(name: String, serverUrl: String, username: String, password: String): Long {
        XtreamUrls.base(serverUrl) // fails early on an address that can't work
        return add(name.ifBlank { "Xtream" }, SourceEntity.TYPE_XTREAM,
            SourceSecrets(serverUrl = serverUrl.trim(), username = username.trim(), password = password))
    }

    /** Saves an M3U playlist. Throws DuplicateSourceException when you already have it. */
    suspend fun addM3u(name: String, playlistUrl: String, guideUrl: String?): Long =
        add(name.ifBlank { "Playlist" }, SourceEntity.TYPE_M3U,
            SourceSecrets(playlistUrl = checkedAddress(playlistUrl, "playlist"), guideUrl = guideUrl?.let { optionalAddress(it) }))

    private suspend fun add(name: String, type: String, login: SourceSecrets): Long = editLock.withLock {
        withContext(Dispatchers.IO) {
            refuseDuplicate(type, login, except = null)
            db.withTransaction {
                val taken = db.sources().getAll().map { it.name }.toSet()
                val id = db.sources().insert(SourceEntity(name = freeName(name.trim(), taken), type = type, syncId = UUID.randomUUID().toString()))
                // Saved before the row can be seen, so nothing ever finds a playlist without its login.
                secrets.put(id, login)
                id
            }
        }
    }

    /**
     * Changes a playlist's name or login and keeps everything tied to it. A blank password keeps the
     * saved one.
     */
    suspend fun updateXtream(sourceId: Long, name: String, serverUrl: String, username: String, password: String) {
        XtreamUrls.base(serverUrl)
        change(sourceId, name) { old ->
            old.copy(serverUrl = serverUrl.trim(), username = username.trim(), password = password.ifBlank { old.password })
        }
    }

    /** The same for an M3U playlist. A blank address keeps the saved one. */
    suspend fun updateM3u(sourceId: Long, name: String, playlistUrl: String, guideUrl: String) = change(sourceId, name) { old ->
        old.copy(
            playlistUrl = if (playlistUrl.isBlank()) old.playlistUrl else checkedAddress(playlistUrl, "playlist"),
            guideUrl = optionalAddress(guideUrl) ?: old.guideUrl,
        )
    }

    private suspend fun change(sourceId: Long, name: String, edit: (SourceSecrets) -> SourceSecrets) = editLock.withLock {
        withContext(Dispatchers.IO) {
            val source = db.sources().get(sourceId) ?: throw SourceException("That playlist is no longer here")
            // A login that can't be read any more can still be replaced by typing all of it again.
            val login = edit(secrets.get(sourceId) ?: SourceSecrets())
            val complete = if (source.type == SourceEntity.TYPE_XTREAM) login.toLogin() != null else login.playlistUrl != null
            if (!complete) throw SourceException("The saved login couldn't be read, so type all of it again")
            refuseDuplicate(source.type, login, except = sourceId)
            val taken = db.sources().getAll().filter { it.id != sourceId }.map { it.name }.toSet()
            secrets.put(sourceId, login)
            db.sources().setDetails(sourceId, freeName(name.trim().ifBlank { source.name }, taken), source.type, source.liveExtension)
        }
    }

    /** What the Edit form shows of a saved login: never the password, and only an address's host name. */
    suspend fun editable(sourceId: Long): EditableSource? = withContext(Dispatchers.IO) {
        val source = db.sources().get(sourceId) ?: return@withContext null
        val login = secrets.get(sourceId)
        EditableSource(
            id = sourceId,
            type = source.type,
            name = source.name,
            server = login?.serverUrl.orEmpty(),
            username = login?.username.orEmpty(),
            playlistHost = login?.playlistUrl?.toHttpUrlOrNull()?.host,
            guideHost = login?.guideUrl?.toHttpUrlOrNull()?.host,
        )
    }

    private suspend fun refuseDuplicate(type: String, login: SourceSecrets, except: Long?) {
        val identity = sourceIdentity(type, login)
        db.sources().getAll().filter { it.id != except && it.type == type }.forEach { other ->
            if (secrets.get(other.id)?.let { sourceIdentity(type, it) } == identity) throw DuplicateSourceException(other.name)
        }
    }

    private fun checkedAddress(address: String, what: String): String =
        address.trim().also { it.toHttpUrlOrNull() ?: throw SourceException("The $what address doesn't look right") }

    private fun optionalAddress(address: String): String? = address.ifBlank { null }?.let { checkedAddress(it, "guide") }

    /** Removes a playlist, its login and everything tied to it. */
    suspend fun remove(sourceId: Long) {
        deleteRows(sourceId)
        forgetLogin(sourceId)
    }

    /** Everything in the database that belongs to a playlist, all at once or not at all. */
    internal suspend fun deleteRows(sourceId: Long) = db.withTransaction {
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
    }

    /** The login of a playlist whose rows are gone. With no playlists left, the address key goes too. */
    internal suspend fun forgetLogin(sourceId: Long) = withContext(Dispatchers.IO) {
        secrets.remove(sourceId)
        editLock.withLock {
            if (db.sources().count() == 0) fields.dropKey { secrets.removeFieldKey() }
        }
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

    /**
     * Refreshes one playlist's categories and channels. The saved guide is kept and matched again. An empty
     * or failed reply changes nothing except the error note.
     */
    suspend fun refresh(sourceId: Long, force: Boolean = true) {
        val foundGuides = refreshLock.withLock { refreshLocked(sourceId, force) }
        // A channel that has just been matched has no programmes yet, because they were left out of the last download.
        if (foundGuides) refreshGuide(sourceId, force = true)
    }

    /** Returns true when channels were matched to guide channels that no channel was matched to before. */
    private suspend fun refreshLocked(sourceId: Long, force: Boolean): Boolean {
        val source = db.sources().get(sourceId) ?: return false
        val last = source.lastRefreshedAt
        if (!force && last != null && System.currentTimeMillis() - last in 0 until MIN_REFRESH_GAP_MS) return false
        _refreshing.value = true
        try {
            val stored = withContext(Dispatchers.IO) { secrets.get(sourceId) }
                ?: throw SourceException("The saved login couldn't be read. Press Edit and type it again.")
            val loaded = withContext(Dispatchers.Default) {
                if (source.type == SourceEntity.TYPE_XTREAM) loadXtream(sourceId, stored) else loadM3u(sourceId, stored)
            }
            if (loaded.channels.isEmpty()) throw SourceException("The provider sent an empty channel list, so the saved one was kept")
            return db.withTransaction {
                // Removed while its list was downloading: save nothing.
                if (db.sources().get(sourceId) == null) return@withTransaction false
                val guide = db.guide().guideChannels(sourceId).map {
                    GuideChannel(it.id, it.displayNames.split('\n').filter { n -> n.isNotBlank() }, null)
                }
                val before = db.channels().allChannels(sourceId).mapNotNull { it.guideId }.toSet()
                val matched = withGuideIds(loaded.channels, guide)
                db.channels().replaceAll(sourceId, loaded.categories, matched)
                if (source.type == SourceEntity.TYPE_M3U) db.sources().setPlaylistGuideUrl(sourceId, loaded.sealedGuideUrl)
                db.sources().markRefreshed(sourceId, System.currentTimeMillis(), matched.size, loaded.timeZone)
                matched.any { it.guideId != null && it.guideId !in before }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            db.sources().markRefreshFailed(sourceId, safeMessage(e))
            return false
        } finally {
            _refreshing.value = false
        }
    }

    /**
     * Fetches a source's guide if too few channels have a day left (or when forced) and merges it into the
     * saved guide. An empty, failed or broken download changes nothing except the error note.
     */
    suspend fun refreshGuide(sourceId: Long, force: Boolean) = guideLock.withLock {
        val source = db.sources().get(sourceId) ?: return@withLock
        val now = System.currentTimeMillis()
        val coverage = db.guide().coverage(sourceId, now + GuidePolicy.refetchWhenLeft)
        if (!GuidePolicy.shouldFetch(coverage.channels, coverage.covered, source.guideCheckedAt, now, force)) return@withLock
        try {
            val stored = withContext(Dispatchers.IO) { secrets.get(sourceId) } ?: return@withLock
            val url = guideUrl(source, stored) ?: return@withLock
            guideClient.withGuide(sourceId, url) { file -> importGuide(sourceId, file, now) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            db.sources().markGuideFailed(sourceId, now, guideMessage(e))
        }
        Unit
    }

    /** Saves a downloaded guide in one go: either all of it goes in, or the saved guide stays as it was. */
    private suspend fun importGuide(sourceId: Long, file: GuideFile, now: Long) {
        val guideChannels = file.channels()
        db.withTransaction {
            if (db.sources().get(sourceId) == null) return@withTransaction
            db.guide().upsertGuideChannels(guideChannels.map { GuideChannelEntity(sourceId, it.id, it.displayNames.joinToString("\n")) })
            val channels = db.channels().allChannels(sourceId)
            val matched = withGuideIds(channels, guideChannels)
            matched.forEachIndexed { i, c ->
                if (c.guideId != channels[i].guideId) db.channels().setGuideId(sourceId, c.streamId, c.guideId)
            }
            // How far back each guide channel is kept: as long as the best catch-up of the channels that use it.
            val keepAfter = matched.filter { it.guideId != null }.groupBy({ it.guideId!! }, { it.archiveDays })
                .mapValues { (_, days) -> now - GuidePolicy.keepPast(days.max()) }
            var saved = 0
            val seen = HashSet<String>()
            if (keepAfter.isNotEmpty()) {
                file.programmes(keepAfter.values.min(), now + GuidePolicy.readAhead, keepAfter.keys) { batch ->
                    // The first time a channel turns up, what it was going to show is cleared, so a show that moved
                    // doesn't stay at its old time as well. Channels missing from the download keep what they had.
                    batch.forEach { if (seen.add(it.channelId)) db.guide().deleteUpcoming(sourceId, it.channelId, now) }
                    val rows = batch.filter { it.stop > keepAfter.getValue(it.channelId) }.map { it.toEntity(sourceId) }
                    db.guide().upsertProgrammeChunk(rows)
                    saved += rows.size
                }
            }
            if (saved == 0) {
                throw SourceException(
                    if (matched.any { it.guideId != null }) "The guide download was empty, so the saved guide was kept"
                    else "None of this playlist's channels are in the guide"
                )
            }
            db.guide().trimProgrammes(sourceId, now - GuidePolicy.keepPast(0), now - GuidePolicy.keepPast(Int.MAX_VALUE))
            db.sources().markGuide(sourceId, db.guide().latestStop(sourceId), now)
        }
    }

    /**
     * Builds the address to play a channel. The result contains the login, so it is never logged. Throws
     * KeyUnreadableException when the TV can't unlock its saved addresses.
     */
    suspend fun streamUrl(sourceId: Long, variant: ChannelVariant): String? = withContext(Dispatchers.IO) {
        variant.directUrl?.let { return@withContext fields.open(it) }
        val source = db.sources().get(sourceId) ?: return@withContext null
        val login = secrets.get(sourceId)?.toLogin() ?: return@withContext null
        XtreamUrls.live(login, variant.streamId, source.liveExtension)
    }

    /** The Xtream login for a source, for movies and series. Never logged. */
    internal suspend fun xtreamLogin(sourceId: Long): XtreamLogin? =
        withContext(Dispatchers.IO) { secrets.get(sourceId)?.toLogin() }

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

    /** What a refresh downloaded, ready to save. */
    private class Loaded(
        val categories: List<CategoryEntity>,
        val channels: List<ChannelEntity>,
        val timeZone: String? = null,
        val sealedGuideUrl: String? = null,
    )

    private suspend fun loadXtream(sourceId: Long, stored: SourceSecrets): Loaded {
        val login = stored.toLogin() ?: throw SourceException("The saved login is incomplete")
        val account = xtream.account(login)
        XtreamParser.refusal(account)?.let { throw SourceException(it) }
        val rawCategories = xtream.liveCategories(login)
        val streams = xtream.liveStreams(login)
        val known = rawCategories.map { it.id }.toSet()

        val categories = rawCategories.mapIndexed { index, c -> category(sourceId, c.id, c.name, index) }.toMutableList()
        if (streams.any { it.categoryId !in known }) {
            categories += category(sourceId, "", "Uncategorised", categories.size)
        }
        val countries = categories.associate { it.categoryId to it.countryCode }
        val channels = streams.map { s ->
            val parsed = NameParser.parse(s.name)
            ChannelEntity(
                sourceId = sourceId,
                streamId = s.streamId,
                name = s.name,
                baseName = parsed.baseName,
                channelKey = ChannelKeys.of(ChannelKeys.country(parsed.countryCode, countries[s.categoryId]), parsed.baseName),
                qualities = parsed.qualities.joinToString(","),
                categoryId = if (s.categoryId in known) s.categoryId else "",
                logoUrl = s.logoUrl,
                epgChannelId = s.epgChannelId,
                sortOrder = s.num,
                directUrl = null,
                archiveDays = s.archiveDays,
            )
        }
        return Loaded(categories, channels, timeZone = account.timeZone)
    }

    private suspend fun loadM3u(sourceId: Long, stored: SourceSecrets): Loaded {
        val playlistUrl = stored.playlistUrl ?: throw SourceException("The saved playlist address is missing")
        val playlist = m3u.fetch(playlistUrl)
        val groups = playlist.entries.map { it.group }.distinct()
        val categories = groups.mapIndexed { index, g -> category(sourceId, g, g, index) }
        val countries = categories.associate { it.categoryId to it.countryCode }
        val channels = playlist.entries.mapIndexed { index, e ->
            val parsed = NameParser.parse(e.name)
            ChannelEntity(
                sourceId = sourceId,
                streamId = UUID.nameUUIDFromBytes(e.url.toByteArray()).toString(),
                name = e.name,
                baseName = parsed.baseName,
                channelKey = ChannelKeys.of(ChannelKeys.country(parsed.countryCode, countries[e.group]), parsed.baseName),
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
        return Loaded(categories, channels, sealedGuideUrl = fields.seal(playlist.epgUrl))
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
        is SourceException, is KeyUnreadableException -> e.message ?: "Refresh failed"
        is IOException -> "Couldn't reach the server"
        is IllegalArgumentException -> "The server's reply couldn't be read"
        else -> "Refresh failed"
    }

    private fun guideMessage(e: Exception): String = when (e) {
        is XmlPullParserException -> "The guide couldn't be read, so the saved one was kept"
        else -> safeMessage(e)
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
    countryCode = ChannelKeys.countryOf(channelKey),
)

/** A saved playlist as the Edit form shows it. Holds no password and no playlist address. */
data class EditableSource(
    val id: Long,
    val type: String,
    val name: String,
    val server: String,
    val username: String,
    val playlistHost: String?,
    val guideHost: String?,
)

/** "Xtream", then "Xtream 2", "Xtream 3" and so on, so two playlists never look the same in the menu. */
internal fun freeName(name: String, taken: Set<String>): String =
    if (name !in taken) name else generateSequence(2) { it + 1 }.map { "$name $it" }.first { it !in taken }

fun ProgrammeEntity.toGuide() = GuideProgramme(channelId, start, stop, title, subtitle, description)

fun GuideProgramme.toEntity(sourceId: Long) = ProgrammeEntity(sourceId, channelId, start, stop, title, subtitle, description)
