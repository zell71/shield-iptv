package io.github.zell71.shieldiptv.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.zell71.shieldiptv.LocalAppContainer
import io.github.zell71.shieldiptv.data.db.KIND_EPISODE
import io.github.zell71.shieldiptv.data.db.KIND_MOVIE
import io.github.zell71.shieldiptv.data.db.KIND_SERIES
import io.github.zell71.shieldiptv.data.db.MediaCategoryEntity
import io.github.zell71.shieldiptv.data.db.MovieEntity
import io.github.zell71.shieldiptv.data.db.ProgressEntity
import io.github.zell71.shieldiptv.data.db.SeriesEntity
import io.github.zell71.shieldiptv.data.db.SourceEntity
import io.github.zell71.shieldiptv.data.media.Artwork
import io.github.zell71.shieldiptv.data.remote.MovieDetails
import io.github.zell71.shieldiptv.data.remote.SeriesDetails
import io.github.zell71.shieldiptv.domain.MediaNames
import io.github.zell71.shieldiptv.domain.WatchProgress
import io.github.zell71.shieldiptv.ui.common.rememberOpenedCard

/** A category's full list, from See all. */
data class MediaGridRef(val sourceId: Long, val kind: String, val categoryId: String, val title: String)

/** Which movie or series to show. */
data class MediaRef(val sourceId: Long, val kind: String, val id: String)

/** What to play: a movie or an episode, and where to start. */
data class PlayRequest(
    val sourceId: Long,
    val kind: String,
    val id: String,
    val extension: String,
    val title: String,
    val posterUrl: String?,
    val startMs: Long = 0,
    val seriesId: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    /** The episodes after this one, so the player can go on to the next. */
    val next: List<PlayRequest> = emptyList(),
    /** Catch-up: a show that already aired, played from this address (it holds the login, so it's never shown). */
    val catchupUrl: String? = null,
    val subtitle: String? = null,
) {
    val isCatchup get() = catchupUrl != null
}

fun ProgressEntity.toProgress() = WatchProgress(positionMs, durationMs, updatedAt)

/** Countries from the category names, pinned ones first, then the ones with the most categories. */
fun mediaCountries(categories: List<MediaCategoryEntity>, pinned: List<String>): List<String> {
    val counts = categories.groupingBy { it.countryCode.ifBlank { "Other" } }.eachCount()
    return counts.keys.sortedWith(compareBy<String>({ code -> pinned.indexOf(code).let { if (it < 0) Int.MAX_VALUE else it } },
        { -(counts[it] ?: 0) }, { it }))
}

fun MovieEntity.card(progress: WatchProgress? = null) =
    MediaCard("m:$streamId", title, listOfNotNull(year?.toString(), ratingText(rating)).joinToString(" · ").ifBlank { null },
        posterUrl, progress?.takeIf { it.canResume }?.fraction)

fun SeriesEntity.card() =
    MediaCard("s:$seriesId", title, listOfNotNull(year?.toString(), genre?.substringBefore(',')).joinToString(" · ").ifBlank { null }, posterUrl)

fun ProgressEntity.card(): MediaCard {
    val progress = toProgress()
    val sub = if (kind == KIND_EPISODE && season != null && episode != null) "S$season E$episode · ${clockText(positionMs)}" else clockText(positionMs)
    return MediaCard("p:$kind:$itemId", title, sub, posterUrl, progress.fraction)
}


/** The Movies or Series screen, loaded from what's saved on the Shield. */
@Composable
fun MediaBrowseScreen(
    kind: String,
    onOpen: (MediaRef) -> Unit,
    onPlay: (PlayRequest) -> Unit,
    onSeeAll: (MediaGridRef) -> Unit = {},
    cameBack: Boolean = false,
) {
    val opened = rememberOpenedCard(cameBack)
    val container = LocalAppContainer.current
    val media = container.media
    val ui by container.uiPrefs.state.collectAsState()
    val source = io.github.zell71.shieldiptv.ui.common.activeSource()
    val heading = if (kind == KIND_MOVIE) "Movies" else "Series"
    if (source == null || source.type != SourceEntity.TYPE_XTREAM) {
        val why = if (source == null) "Add a playlist from the menu to get started."
        else "${source.name} is an M3U playlist, which has no ${heading.lowercase()}. Movies and series come from Xtream logins; switch playlist top left."
        MediaBrowseContent(MediaBrowseState(heading, emptyList(), null, emptyList(), why), {}, {})
        return
    }
    val sourceId = source.id
    val categories by remember(sourceId, kind) { media.categories(sourceId, kind) }.collectAsState(initial = emptyList())
    val countries = mediaCountries(categories, ui.pinnedCountries)
    var chosen by rememberSaveable(kind) { mutableStateOf<String?>(null) }
    val country = chosen?.takeIf { it in countries } ?: countries.firstOrNull()
    val progressKind = if (kind == KIND_MOVIE) KIND_MOVIE else KIND_EPISODE
    val progress by remember(sourceId, progressKind) { media.recentProgress(sourceId, progressKind) }.collectAsState(initial = emptyList())

    val rows by produceState<List<MediaRow>?>(null, sourceId, kind, country, categories) {
        val inCountry = categories.filter { it.countryCode.ifBlank { "Other" } == country }
        value = if (kind == KIND_MOVIE) {
            media.movieRows(sourceId, listOfNotNull(country), inCountry).map { r -> MediaRow(r.title, r.items.map { it.card() }, r.categoryId) }
        } else {
            media.seriesRows(sourceId, listOfNotNull(country), inCountry).map { r -> MediaRow(r.title, r.items.map { it.card() }, r.categoryId) }
        }
    }
    // Continue watching: one card per movie, or per series for the latest episode you were in.
    val resumable = progress.filter { it.toProgress().canResume }
        .let { list -> if (kind == KIND_MOVIE) list else list.distinctBy { it.seriesId } }
    // Trending, Popular and Coming soon from TMDB, matched to this playlist. Empty without a TMDB key.
    val discovery by produceState(emptyList<MediaRow>(), sourceId, kind, categories.size) {
        value = runCatching {
            if (kind == KIND_MOVIE) media.discoveryMovieRows(sourceId).map { r -> MediaRow(r.title, r.items.map { it.card() }) }
            else media.discoverySeriesRows(sourceId).map { r -> MediaRow(r.title, r.items.map { it.card() }) }
        }.getOrDefault(emptyList()).map { it.ranked() }
    }
    val allRows = buildList {
        if (resumable.isNotEmpty()) add(MediaRow("Continue watching", resumable.map { it.card() }))
        addAll(discovery)
        addAll(rows.orEmpty())
    }
    val refreshing by media.refreshing.collectAsState()
    val message = when {
        allRows.isNotEmpty() -> null
        rows == null || refreshing -> "Loading ${heading.lowercase()} from ${source.name}..."
        source.mediaError != null -> "${source.name}: ${source.mediaError}"
        else -> "No ${heading.lowercase()} yet. Refresh ${source.name} in Settings."
    }
    MediaBrowseContent(
        MediaBrowseState(heading, countries, country, allRows, message),
        onCountry = { chosen = it },
        onSeeAll = { row -> row.categoryId?.let { onSeeAll(MediaGridRef(sourceId, kind, it, row.title)) } },
        onOpen = { card ->
            val (prefix, id) = card.key.split(':', limit = 2).let { it[0] to it[1] }
            when (prefix) {
                "m" -> onOpen(MediaRef(sourceId, KIND_MOVIE, id))
                "s" -> onOpen(MediaRef(sourceId, KIND_SERIES, id))
                else -> {
                    val row = resumable.firstOrNull { "p:${it.kind}:${it.itemId}" == card.key } ?: return@MediaBrowseContent
                    if (row.kind == KIND_EPISODE && row.seriesId != null) onOpen(MediaRef(sourceId, KIND_SERIES, row.seriesId))
                    else onPlay(PlayRequest(sourceId, row.kind, row.itemId, row.extension, row.title, row.posterUrl, row.positionMs))
                }
            }
        },
        opened = opened,
    )
}

/** A movie's or series' page. */
@Composable
fun MediaDetailScreen(ref: MediaRef, onPlay: (PlayRequest) -> Unit) {
    val media = LocalAppContainer.current.media
    val hasTmdbKey by media.hasTmdbKey.collectAsState()
    if (ref.kind == KIND_MOVIE) {
        val movie by produceState<MovieEntity?>(null, ref) { value = media.movie(ref.sourceId, ref.id) }
        val details by produceState<MovieDetails?>(null, ref) { value = media.movieDetails(ref.sourceId, ref.id) }
        val progress by remember(ref) { media.progress(ref.sourceId, KIND_MOVIE, ref.id) }.collectAsState(initial = null)
        val m = movie ?: return
        val art by produceState<Artwork?>(null, ref, details) {
            if (details != null && (details?.posterUrl ?: m.posterUrl) != null && details?.backdropUrl != null) return@produceState
            value = media.artwork(false, MediaNames.parse(m.name).searchTitle, m.year, details?.tmdbId ?: m.tmdbId)
        }
        val state = movieDetailState(m, details, art, progress?.toProgress(), loading = details == null, hasTmdbKey = hasTmdbKey)
        val play = { start: Long -> onPlay(PlayRequest(ref.sourceId, KIND_MOVIE, m.streamId, m.extension, m.title, state.posterUrl, start)) }
        MediaDetailContent(state, MediaDetailActions(play = { play(0) }, resume = { play(progress?.positionMs ?: 0) }))
    } else {
        val series by produceState<SeriesEntity?>(null, ref) { value = media.series(ref.sourceId, ref.id) }
        val details by produceState<SeriesDetails?>(null, ref) { value = media.seriesDetails(ref.sourceId, ref.id) }
        val progress by remember(ref) { media.seriesProgress(ref.sourceId, ref.id) }.collectAsState(initial = emptyList())
        val s = series ?: return
        val art by produceState<Artwork?>(null, ref) {
            if (s.posterUrl != null && s.backdropUrl != null) return@produceState
            value = media.artwork(true, MediaNames.parse(s.name).searchTitle, s.year, s.tmdbId)
        }
        val latest = progress.maxByOrNull { it.updatedAt }
        var season by remember(ref) { mutableStateOf<Int?>(null) }
        LaunchedEffect(details, latest) {
            if (season == null && details != null) {
                season = details!!.seasons.indexOfFirst { it.number == latest?.season }.takeIf { it >= 0 } ?: 0
            }
        }
        val state = seriesDetailState(s, details, art, progress, season ?: 0, hasTmdbKey = hasTmdbKey)
        fun request(episodeId: String, start: Long): PlayRequest? {
            val all = details?.episodes ?: return null
            val index = all.indexOfFirst { it.id == episodeId }.takeIf { it >= 0 } ?: return null
            fun req(i: Int, from: Long) = all[i].let { e ->
                PlayRequest(ref.sourceId, KIND_EPISODE, e.id, e.extension, s.title, state.posterUrl, from, s.seriesId, e.season, e.number)
            }
            return req(index, start).copy(next = (index + 1 until all.size).take(20).map { req(it, 0) })
        }
        MediaDetailContent(
            state,
            MediaDetailActions(
                play = { details?.episodes?.firstOrNull()?.let { e -> request(e.id, 0)?.let(onPlay) } },
                resume = { latest?.let { p -> request(p.itemId, if (p.toProgress().canResume) p.positionMs else 0)?.let(onPlay) } },
                selectSeason = { season = it },
                playEpisode = { id ->
                    val saved = progress.firstOrNull { it.itemId == id }?.toProgress()
                    request(id, if (saved?.canResume == true) saved.positionMs else 0)?.let(onPlay)
                },
            ),
        )
    }
}

private const val TMDB_CREDIT = "Some pictures and details from TMDB. This product uses the TMDB API but is not endorsed or certified by TMDB."

fun movieDetailState(m: MovieEntity, d: MovieDetails?, art: Artwork?, progress: WatchProgress?, loading: Boolean, hasTmdbKey: Boolean): MediaDetailState {
    val year = m.year ?: d?.releaseDate?.take(4)?.toIntOrNull()
    val meta = listOfNotNull(year?.toString(), lengthText(d?.durationSecs), d?.genre, ratingText(d?.rating ?: m.rating)).joinToString("   ")
    val credits = listOfNotNull(d?.director?.let { "Director: $it" }, d?.cast?.let { "Cast: $it" }).joinToString("   ").ifBlank { null }
    return MediaDetailState(
        title = m.title,
        meta = meta,
        plot = d?.plot ?: art?.overview,
        credits = credits,
        posterUrl = d?.posterUrl ?: m.posterUrl ?: art?.posterUrl,
        backdropUrl = d?.backdropUrl ?: art?.backdropUrl,
        resumeLabel = progress?.takeIf { it.canResume }?.let { "Resume from ${clockText(it.positionMs)}" },
        playLabel = if (progress?.canResume == true) "Start over" else "Play",
        loading = loading,
        credit = TMDB_CREDIT.takeIf { hasTmdbKey && art != null },
    )
}

fun seriesDetailState(
    s: SeriesEntity,
    d: SeriesDetails?,
    art: Artwork?,
    progress: List<ProgressEntity>,
    seasonIndex: Int,
    hasTmdbKey: Boolean,
): MediaDetailState {
    val seasons = d?.seasons.orEmpty()
    val season = seasons.getOrNull(seasonIndex)
    val byId = progress.associateBy { it.itemId }
    val latest = progress.maxByOrNull { it.updatedAt }
    val episodeCount = d?.episodes?.size
    val meta = listOfNotNull(s.year?.toString(), (d?.genre ?: s.genre), ratingText(s.rating),
        seasons.size.takeIf { it > 0 }?.let { if (it == 1) "1 season" else "$it seasons" },
        episodeCount?.let { if (it == 1) "1 episode" else "$it episodes" }).joinToString("   ")
    return MediaDetailState(
        title = s.title,
        meta = meta,
        plot = d?.plot ?: s.plot ?: art?.overview,
        credits = d?.cast?.let { "Cast: $it" },
        posterUrl = s.posterUrl ?: art?.posterUrl,
        backdropUrl = d?.backdropUrl ?: s.backdropUrl ?: art?.backdropUrl,
        resumeLabel = latest?.let { p ->
            val label = "S${p.season} E${p.episode}"
            if (p.toProgress().canResume) "Resume $label" else null
        },
        playLabel = "Play S${seasons.firstOrNull()?.number ?: 1} E1",
        seasons = seasons.map { it.name },
        selectedSeason = seasonIndex.coerceIn(0, (seasons.size - 1).coerceAtLeast(0)),
        episodes = d?.episodes.orEmpty().filter { it.season == season?.number }.map { e ->
            val p = byId[e.id]?.toProgress()
            EpisodeRow(e.id, "Episode ${e.number}", e.title.substringAfterLast(" - ").ifBlank { e.title }, e.plot,
                lengthText(e.durationSecs), e.imageUrl ?: s.backdropUrl, p?.fraction?.takeIf { p.positionMs > 0 })
        },
        loading = d == null,
        credit = TMDB_CREDIT.takeIf { hasTmdbKey && art != null },
    )
}

/** Everything in one category, as a grid. */
@Composable
fun MediaGridScreen(ref: MediaGridRef, onOpen: (MediaRef) -> Unit, cameBack: Boolean = false) {
    val opened = rememberOpenedCard(cameBack)
    val media = LocalAppContainer.current.media
    val cards by produceState<List<MediaCard>?>(null, ref) {
        value = if (ref.kind == KIND_MOVIE) media.allMoviesIn(ref.sourceId, ref.categoryId).map { it.card() }
        else media.allSeriesIn(ref.sourceId, ref.categoryId).map { it.card() }
    }
    MediaGridContent(ref.title, cards, opened) { card ->
        val id = card.key.substringAfter(':')
        onOpen(MediaRef(ref.sourceId, if (ref.kind == KIND_MOVIE) KIND_MOVIE else KIND_SERIES, id))
    }
}

/** Numbers the cards of a Top 10 row. */
fun MediaRow.ranked(): MediaRow =
    if (title.startsWith("Top 10")) copy(cards = cards.mapIndexed { i, c -> c.copy(rank = i + 1) }) else this
