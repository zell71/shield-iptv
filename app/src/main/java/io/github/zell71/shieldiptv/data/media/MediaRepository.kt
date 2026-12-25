package io.github.zell71.shieldiptv.data.media

import io.github.zell71.shieldiptv.domain.CatalogTitle
import io.github.zell71.shieldiptv.domain.Discovery
import io.github.zell71.shieldiptv.domain.ListedTitle
import io.github.zell71.shieldiptv.domain.ChannelMerging
import io.github.zell71.shieldiptv.domain.MergedChannel
import io.github.zell71.shieldiptv.data.db.CatalogRow
import io.github.zell71.shieldiptv.data.toInfo
import io.github.zell71.shieldiptv.data.SourceRepository
import io.github.zell71.shieldiptv.data.db.AppDatabase
import io.github.zell71.shieldiptv.data.db.ArtworkEntity
import io.github.zell71.shieldiptv.data.db.KIND_MOVIE
import io.github.zell71.shieldiptv.data.db.KIND_SERIES
import io.github.zell71.shieldiptv.data.db.MediaCategoryEntity
import io.github.zell71.shieldiptv.data.db.MovieEntity
import io.github.zell71.shieldiptv.data.db.ProgressEntity
import io.github.zell71.shieldiptv.data.db.SeriesEntity
import io.github.zell71.shieldiptv.data.db.SourceEntity
import io.github.zell71.shieldiptv.data.remote.MovieDetails
import io.github.zell71.shieldiptv.data.remote.SeriesDetails
import io.github.zell71.shieldiptv.data.remote.SourceException
import io.github.zell71.shieldiptv.data.remote.XtreamCategory
import io.github.zell71.shieldiptv.data.remote.XtreamClient
import io.github.zell71.shieldiptv.data.remote.XtreamUrls
import io.github.zell71.shieldiptv.data.secure.SecretVault
import io.github.zell71.shieldiptv.domain.MediaNames
import io.github.zell71.shieldiptv.domain.NameParser
import androidx.room.withTransaction
import io.github.zell71.shieldiptv.data.remote.XtreamLogin
import io.github.zell71.shieldiptv.domain.Regions
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A row on the Movies or Series screen. categoryId is set for a category's row, for See all. */
data class SearchResults(val channels: List<MergedChannel>, val movies: List<MovieEntity>, val series: List<SeriesEntity>) {
    val isEmpty get() = channels.isEmpty() && movies.isEmpty() && series.isEmpty()
}

data class MediaRowData<T>(val title: String, val items: List<T>, val categoryId: String? = null)

/** "Netflix Series" with tags 4K and Dolby Audio reads "Netflix Series · 4K · Dolby Audio". */
fun MediaCategoryEntity.label(): String = (listOf(baseName) + tags.split(',').filter { it.isNotBlank() }).joinToString(" · ")

/** Movies and series from Xtream sources, where you stopped in each, and their pictures. */
class MediaRepository(
    private val db: AppDatabase,
    private val sources: SourceRepository,
    private val secrets: SecretVault,
    private val xtream: XtreamClient,
    private val artworkClient: ArtworkClient,
    /** The two-letter country whose cinema dates and popular titles TMDB should use. */
    private val region: String = Regions.tmdb(Locale.getDefault().country),
) {
    private val lock = Mutex()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()
    private val movieInfo = object : LinkedHashMap<String, MovieDetails>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MovieDetails>?) = size > 50
    }
    private val seriesInfo = object : LinkedHashMap<String, SeriesDetails>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SeriesDetails>?) = size > 20
    }

    fun categories(sourceId: Long, kind: String) = db.media().observeCategories(sourceId, kind)
    fun recentProgress(sourceId: Long, kind: String) = db.media().observeRecentProgress(sourceId, kind)
    fun progress(sourceId: Long, kind: String, itemId: String) = db.media().observeProgress(sourceId, kind, itemId)
    fun seriesProgress(sourceId: Long, seriesId: String) = db.media().observeSeriesProgress(sourceId, seriesId)

    suspend fun movie(sourceId: Long, streamId: String) = db.media().movie(sourceId, streamId)
    suspend fun series(sourceId: Long, seriesId: String) = db.media().series(sourceId, seriesId)

    suspend fun movieRows(sourceId: Long, codes: List<String>, categories: List<MediaCategoryEntity>, perRow: Int = 30) =
        buildList {
            val recent = db.media().recentMovies(sourceId, codes, perRow)
            if (recent.isNotEmpty()) add(MediaRowData("Recently added", recent))
            categories.forEach { c ->
                val items = db.media().moviesIn(sourceId, c.categoryId, perRow)
                if (items.isNotEmpty()) add(MediaRowData(c.label(), items, c.categoryId))
            }
        }

    suspend fun seriesRows(sourceId: Long, codes: List<String>, categories: List<MediaCategoryEntity>, perRow: Int = 30) =
        buildList {
            val recent = db.media().recentSeries(sourceId, codes, perRow)
            if (recent.isNotEmpty()) add(MediaRowData("Recently updated", recent))
            categories.forEach { c ->
                val items = db.media().seriesIn(sourceId, c.categoryId, perRow)
                if (items.isNotEmpty()) add(MediaRowData(c.label(), items, c.categoryId))
            }
        }

    /** Shared by Movies and Series, which can load at the same time. */
    private val lists = ConcurrentHashMap<String, Pair<Long, List<ListedTitle>>>()

    /**
     * TMDB's Trending, Popular and Coming soon lists matched to what this playlist has, in TMDB's order.
     * Needs your TMDB key; each list is fetched at most every 6 hours. Titles the playlist doesn't have are left out.
     */
    suspend fun discoveryMovieRows(sourceId: Long): List<MediaRowData<MovieEntity>> {
        val key = tmdbKey() ?: return emptyList()
        val catalog = db.media().movieCatalog(sourceId)
        if (catalog.isEmpty()) return emptyList()
        return discovery(key, false, catalog).map { (title, ids) ->
            val byId = db.media().moviesByIds(sourceId, ids).associateBy { it.streamId }
            MediaRowData(title, ids.mapNotNull { byId[it] })
        }.filter { it.items.isNotEmpty() }
    }

    suspend fun discoverySeriesRows(sourceId: Long): List<MediaRowData<SeriesEntity>> {
        val key = tmdbKey() ?: return emptyList()
        val catalog = db.media().seriesCatalog(sourceId)
        if (catalog.isEmpty()) return emptyList()
        return discovery(key, true, catalog).map { (title, ids) ->
            val byId = db.media().seriesByIds(sourceId, ids).associateBy { it.seriesId }
            MediaRowData(title, ids.mapNotNull { byId[it] })
        }.filter { it.items.isNotEmpty() }
    }

    private suspend fun discovery(key: String, isTv: Boolean, catalog: List<CatalogRow>): List<Pair<String, List<String>>> = withContext(Dispatchers.Default) {
        val specs = if (isTv) listOf(
            Triple(TOP_10, "trending/tv/week", null),
            Triple("Popular", "tv/popular", null),
            Triple("New episodes this week", "tv/on_the_air", null),
        ) else listOf(
            Triple(TOP_10, "trending/movie/week", null),
            Triple("Popular", "movie/popular", region),
            Triple("Coming soon", "movie/upcoming", region),
        )
        val index = Discovery.CatalogIndex(catalog) { CatalogTitle(it.id, it.tmdbId, it.title, it.year) }
        specs.map { (title, path, region) ->
            val list = cachedList(key, path, isTv, region)
            val matched = Discovery.match(list, index).map { it.second.id }
            title to if (title == TOP_10) matched.take(10) else matched.take(30)
        }
    }

    private suspend fun cachedList(key: String, path: String, isTv: Boolean, region: String?): List<ListedTitle> {
        val now = System.currentTimeMillis()
        lists[path]?.let { (at, list) -> if (now - at < 6 * HOUR && list.isNotEmpty()) return list }
        // Two pages give the matcher 40 titles to find in your playlist.
        val list = (artworkClient.tmdbList(key, path, isTv, region, 1) + artworkClient.tmdbList(key, path, isTv, region, 2))
            .distinctBy { it.tmdbId ?: it.title }
        lists[path] = now to list
        return list
    }

    /** Channels, movies and series in this playlist whose names contain the words typed, best matches first. */
    suspend fun search(sourceId: Long, query: String, limit: Int = 30): SearchResults {
        val q = query.trim()
        if (q.length < 2) return SearchResults(emptyList(), emptyList(), emptyList())
        val escaped = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        val pattern = "%$escaped%"
        val prefix = "$escaped%"
        val rows = db.guide().searchChannels(sourceId, pattern, prefix, limit * 3)
        val channels = withContext(Dispatchers.Default) { ChannelMerging.merge(rows.map { it.toInfo() }).take(limit) }
        return SearchResults(
            channels = channels,
            movies = db.media().searchMovies(sourceId, pattern, prefix, limit),
            series = db.media().searchSeries(sourceId, pattern, prefix, limit),
        )
    }

    suspend fun allMoviesIn(sourceId: Long, categoryId: String) = db.media().moviesIn(sourceId, categoryId, 3000)
    suspend fun allSeriesIn(sourceId: Long, categoryId: String) = db.media().seriesIn(sourceId, categoryId, 3000)

    /** Refreshes movies and series for every Xtream source, unless done in the last few hours. */
    suspend fun refreshAll(force: Boolean) {
        db.sources().getAll().filter { it.type == SourceEntity.TYPE_XTREAM }.forEach { refresh(it.id, force) }
    }

    suspend fun refresh(sourceId: Long, force: Boolean) = lock.withLock {
        val source = db.sources().get(sourceId) ?: return@withLock
        if (source.type != SourceEntity.TYPE_XTREAM) return@withLock
        val last = source.mediaRefreshedAt
        if (!force && last != null && System.currentTimeMillis() - last in 0 until MIN_GAP_MS) return@withLock
        _refreshing.value = true
        try {
            val login = sources.xtreamLogin(sourceId) ?: throw SourceException("The saved login couldn't be read")
            // One after the other, each in its own function, so the movies are let go before the series download.
            val movies = refreshMovies(source, login)
            val series = refreshSeries(source, login)
            val kept = listOfNotNull("movie".takeIf { movies == null }, "series".takeIf { series == null })
            if (kept.isEmpty()) {
                db.sources().markMedia(sourceId, System.currentTimeMillis(), movies!!, series!!)
            } else {
                throw SourceException("The provider sent an empty ${kept.joinToString(" and ")} list, so the saved one was kept")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            db.sources().markMediaFailed(sourceId, safeMessage(e))
        } finally {
            _refreshing.value = false
        }
        Unit
    }

    /** Returns how many movies were saved, or null when an empty reply was left out to keep the saved ones. */
    private suspend fun refreshMovies(source: SourceEntity, login: XtreamLogin): Int? {
        val cats = categories(source.id, KIND_MOVIE, xtream.movieCategories(login))
        val groups = cats.associate { it.categoryId to it.countryCode }
        val movies = xtream.movies(login) { m ->
            val name = MediaNames.parse(m.name)
            MovieEntity(source.id, m.streamId, m.name, name.title, name.year, groupOf(name.countryCode, m.categoryId, groups),
                m.categoryId, m.posterUrl, m.rating, m.addedAt, m.extension, m.tmdbId)
        }
        if (movies.isEmpty() && source.movieCount > 0) return null
        db.withTransaction {
            // Removed while its list was downloading: save nothing.
            if (db.sources().get(source.id) != null) db.media().replaceMovies(source.id, cats, movies)
        }
        return movies.size
    }

    private suspend fun refreshSeries(source: SourceEntity, login: XtreamLogin): Int? {
        val cats = categories(source.id, KIND_SERIES, xtream.seriesCategories(login))
        val groups = cats.associate { it.categoryId to it.countryCode }
        val series = xtream.series(login) { s ->
            val name = MediaNames.parse(s.name)
            SeriesEntity(source.id, s.seriesId, s.name, name.title, name.year ?: s.releaseDate?.take(4)?.toIntOrNull(),
                groupOf(name.countryCode, s.categoryId, groups), s.categoryId, s.posterUrl, s.backdropUrl,
                // The series' own page loads the full text, so the list keeps only the start.
                s.plot?.take(MAX_PLOT), s.genre, s.rating, s.updatedAt, s.tmdbId)
        }
        if (series.isEmpty() && source.seriesCount > 0) return null
        db.withTransaction {
            if (db.sources().get(source.id) != null) db.media().replaceSeries(source.id, cats, series)
        }
        return series.size
    }

    suspend fun movieDetails(sourceId: Long, streamId: String): MovieDetails? {
        val key = "$sourceId/$streamId"
        synchronized(movieInfo) { movieInfo[key] }?.let { return it }
        val login = sources.xtreamLogin(sourceId) ?: return null
        val details = runCatching { xtream.movieInfo(login, streamId) }.getOrNull() ?: return null
        synchronized(movieInfo) { movieInfo[key] = details }
        return details
    }

    suspend fun seriesDetails(sourceId: Long, seriesId: String): SeriesDetails? {
        val key = "$sourceId/$seriesId"
        synchronized(seriesInfo) { seriesInfo[key] }?.let { return it }
        val login = sources.xtreamLogin(sourceId) ?: return null
        val details = runCatching { xtream.seriesInfo(login, seriesId) }.getOrNull() ?: return null
        synchronized(seriesInfo) { seriesInfo[key] = details }
        return details
    }

    /** The address to play a movie or episode. It contains the login, so it is never logged or shown. */
    suspend fun playUrl(sourceId: Long, kind: String, id: String, extension: String): String? {
        val login = sources.xtreamLogin(sourceId) ?: return null
        return if (kind == KIND_MOVIE) XtreamUrls.movie(login, id, extension) else XtreamUrls.episode(login, id, extension)
    }

    suspend fun saveProgress(row: ProgressEntity) {
        if (row.positionMs < 5_000) return
        db.media().saveProgress(row)
    }

    suspend fun savedProgress(sourceId: Long, kind: String, itemId: String) = db.media().progress(sourceId, kind, itemId)

    // ---- Artwork ----

    private val _hasTmdbKey = MutableStateFlow(false)

    /** Whether a TMDB key is saved, for the screens, which must not read the key store themselves. */
    val hasTmdbKey: StateFlow<Boolean> = _hasTmdbKey.asStateFlow()

    /** Called once in the background when the app starts. */
    suspend fun loadTmdbKey() {
        _hasTmdbKey.value = tmdbKey() != null
    }

    suspend fun tmdbKey(): String? = withContext(Dispatchers.IO) { secrets.getText(TMDB_KEY) }

    /** Saves or removes the key. With a new key, titles that had no picture are looked up again. */
    suspend fun setTmdbKey(key: String?) = withContext(Dispatchers.IO) {
        secrets.putText(TMDB_KEY, key)
        _hasTmdbKey.value = !key.isNullOrBlank()
        lists.clear()
        if (!key.isNullOrBlank()) db.media().deleteEmptyArtwork()
    }

    suspend fun checkTmdbKey(key: String): KeyCheck = artworkClient.checkTmdbKey(key.trim())

    /**
     * Pictures for a title: the provider's own come first (the caller uses those when present), then TMDB
     * if you've added a key, then TVmaze for shows. Each lookup is saved, a found one for 30 days and a miss for 7.
     * A lookup that failed, because the TV was offline for one, isn't saved, so it's tried again next time.
     */
    suspend fun artwork(isTv: Boolean, title: String, year: Int?, tmdbId: String?): Artwork? {
        val key = "${if (isTv) "tv" else "movie"}:${tmdbId ?: "${title.lowercase()}|${year ?: ""}"}"
        val now = System.currentTimeMillis()
        db.media().artwork(key)?.let { saved ->
            val age = now - saved.checkedAt
            val found = saved.posterUrl != null || saved.backdropUrl != null
            if ((found && age < 30 * DAY) || (!found && age < 7 * DAY)) {
                return if (found) Artwork(saved.posterUrl, saved.backdropUrl, saved.overview) else null
            }
        }
        val fromTmdb = tmdbKey()?.let { artworkClient.tmdb(it, isTv, tmdbId, title, year) } ?: ArtworkResult.None
        val fromTvmaze = if (isTv && fromTmdb !is ArtworkResult.Found) artworkClient.tvmaze(title) else ArtworkResult.None
        val result = listOf(fromTmdb, fromTvmaze).firstNotNullOfOrNull { (it as? ArtworkResult.Found)?.artwork }
        if (result == null && (fromTmdb == ArtworkResult.Failed || fromTvmaze == ArtworkResult.Failed)) return null
        db.media().saveArtwork(ArtworkEntity(key, result?.posterUrl, result?.backdropUrl, result?.overview, now))
        return result
    }

    private fun categories(sourceId: Long, kind: String, raw: List<XtreamCategory>) = raw.mapIndexed { i, c ->
        val parsed = MediaNames.parseCategory(c.name)
        MediaCategoryEntity(sourceId, kind, c.id, c.name, parsed.group, parsed.name, i, parsed.tags.joinToString(","))
    }

    /** A title goes under its category's group (EN, Netflix...), so Recently added matches the tab you're on. */
    private fun groupOf(fromName: String, categoryId: String, groups: Map<String, String>): String =
        groups[categoryId] ?: fromName.ifBlank { NameParser.OTHER }

    private fun safeMessage(e: Exception): String = when (e) {
        is SourceException -> e.message ?: "Refresh failed"
        is IOException -> "Couldn't reach the server"
        else -> "Movies and series couldn't be read"
    }

    private companion object {
        const val TOP_10 = "Top 10 this week"
        const val MAX_PLOT = 500
        const val HOUR = 60 * 60 * 1000L
        const val MIN_GAP_MS = 6 * 60 * 60 * 1000L
        const val DAY = 24 * 60 * 60 * 1000L
        const val TMDB_KEY = "tmdb_key"
    }
}
