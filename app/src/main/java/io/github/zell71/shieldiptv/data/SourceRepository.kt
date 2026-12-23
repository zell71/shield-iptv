package io.github.zell71.shieldiptv.data

import io.github.zell71.shieldiptv.data.db.AppDatabase
import io.github.zell71.shieldiptv.data.db.CategoryEntity
import io.github.zell71.shieldiptv.data.db.CategoryPrefEntity
import io.github.zell71.shieldiptv.data.db.ChannelEntity
import io.github.zell71.shieldiptv.data.db.SourceEntity
import io.github.zell71.shieldiptv.data.remote.M3uClient
import io.github.zell71.shieldiptv.data.remote.SourceException
import io.github.zell71.shieldiptv.data.remote.XtreamClient
import io.github.zell71.shieldiptv.data.remote.XtreamLogin
import io.github.zell71.shieldiptv.data.remote.XtreamUrls
import io.github.zell71.shieldiptv.data.secure.SecretStore
import io.github.zell71.shieldiptv.data.secure.SourceSecrets
import io.github.zell71.shieldiptv.domain.CategoryInfo
import io.github.zell71.shieldiptv.domain.ChannelInfo
import io.github.zell71.shieldiptv.domain.ChannelVariant
import io.github.zell71.shieldiptv.domain.ChannelVersion
import io.github.zell71.shieldiptv.domain.MergedChannel
import io.github.zell71.shieldiptv.domain.NameParser
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SourceRepository(
    private val db: AppDatabase,
    private val secrets: SecretStore,
    private val xtream: XtreamClient,
    private val m3u: M3uClient,
) {
    private val refreshLock = Mutex()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    val sources: Flow<List<SourceEntity>> = db.sources().observeAll()

    fun categories(sourceId: Long) = db.channels().observeCategories(sourceId)
    fun channels(sourceId: Long, categoryIds: List<String>) = db.channels().observeChannels(sourceId, categoryIds)
    fun categoryPrefs(sourceId: Long) = db.channels().observePrefs(sourceId)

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
        val id = db.sources().insert(SourceEntity(name = name.ifBlank { "Xtream" }, type = SourceEntity.TYPE_XTREAM))
        secrets.put(id, SourceSecrets(serverUrl = serverUrl.trim(), username = username.trim(), password = password))
        return id
    }

    suspend fun addM3u(name: String, playlistUrl: String, guideUrl: String?): Long {
        val id = db.sources().insert(SourceEntity(name = name.ifBlank { "Playlist" }, type = SourceEntity.TYPE_M3U))
        secrets.put(id, SourceSecrets(playlistUrl = playlistUrl.trim(), guideUrl = guideUrl?.trim()?.ifBlank { null }))
        return id
    }

    suspend fun remove(sourceId: Long) {
        db.channels().deleteSourceData(sourceId)
        db.sources().delete(sourceId)
        secrets.remove(sourceId)
    }

    /** Refreshes every source. Skips one refreshed in the last few minutes unless forced. */
    suspend fun refreshAll(force: Boolean = false) {
        db.sources().getAll().forEach { refresh(it.id, force) }
    }

    suspend fun refresh(sourceId: Long, force: Boolean = true) = refreshLock.withLock {
        val source = db.sources().get(sourceId) ?: return@withLock
        val last = source.lastRefreshedAt
        if (!force && last != null && System.currentTimeMillis() - last < MIN_REFRESH_GAP_MS) return@withLock
        _refreshing.value = true
        try {
            val stored = secrets.get(sourceId) ?: throw SourceException("The saved login couldn't be read. Remove and add this source again.")
            val (categories, channels) = when (source.type) {
                SourceEntity.TYPE_XTREAM -> loadXtream(sourceId, stored)
                else -> loadM3u(sourceId, stored)
            }
            db.channels().replaceAll(sourceId, categories, channels)
            db.sources().update(
                source.copy(lastRefreshedAt = System.currentTimeMillis(), lastError = null, channelCount = channels.size)
            )
        } catch (e: Exception) {
            db.sources().update(source.copy(lastError = safeMessage(e)))
        } finally {
            _refreshing.value = false
        }
    }

    /** Builds the address to play a channel. The result contains the login, so it is never logged. */
    suspend fun streamUrl(sourceId: Long, variant: ChannelVariant): String? {
        variant.directUrl?.let { return it }
        val source = db.sources().get(sourceId) ?: return null
        val stored = secrets.get(sourceId) ?: return null
        val login = stored.toLogin() ?: return null
        return XtreamUrls.live(login, variant.streamId, source.liveExtension)
    }

    private suspend fun loadXtream(sourceId: Long, stored: SourceSecrets): Pair<List<CategoryEntity>, List<ChannelEntity>> {
        val login = stored.toLogin() ?: throw SourceException("The saved login is incomplete")
        val account = xtream.account(login)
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
            )
        }
        return categories to channels
    }

    private suspend fun loadM3u(sourceId: Long, stored: SourceSecrets): Pair<List<CategoryEntity>, List<ChannelEntity>> {
        val playlistUrl = stored.playlistUrl ?: throw SourceException("The saved playlist address is missing")
        val playlist = m3u.fetch(playlistUrl)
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
                directUrl = e.url,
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
)
