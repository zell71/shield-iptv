package io.github.zell71.shieldiptv.data.db

import androidx.room.Entity
import androidx.room.Index

/**
 * A movie or series category. kind is "movie" or "series". countryCode holds the group it's shown under:
 * a language code like EN, or a service like Netflix. baseName is the tidy name, tags the quality words.
 */
@Entity(tableName = "media_categories", primaryKeys = ["sourceId", "kind", "categoryId"])
data class MediaCategoryEntity(
    val sourceId: Long,
    val kind: String,
    val categoryId: String,
    val rawName: String,
    val countryCode: String,
    val baseName: String,
    val sortOrder: Int,
    val tags: String = "",
)

@Entity(
    tableName = "movies",
    primaryKeys = ["sourceId", "streamId"],
    indices = [Index(value = ["sourceId", "categoryId"]), Index(value = ["sourceId", "addedAt"])],
)
data class MovieEntity(
    val sourceId: Long,
    val streamId: String,
    val name: String,
    val title: String,
    val year: Int?,
    val countryCode: String,
    val categoryId: String,
    val posterUrl: String?,
    val rating: Double?,
    val addedAt: Long?,
    val extension: String,
    val tmdbId: String?,
)

@Entity(
    tableName = "series",
    primaryKeys = ["sourceId", "seriesId"],
    indices = [Index(value = ["sourceId", "categoryId"]), Index(value = ["sourceId", "updatedAt"])],
)
data class SeriesEntity(
    val sourceId: Long,
    val seriesId: String,
    val name: String,
    val title: String,
    val year: Int?,
    val countryCode: String,
    val categoryId: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val plot: String?,
    val genre: String?,
    val rating: Double?,
    val updatedAt: Long?,
    val tmdbId: String?,
)

/**
 * Where you stopped in a movie or episode. For an episode, itemId is the episode id and
 * seriesId says which series it belongs to, so the series can show Resume S2 E4.
 */
@Entity(tableName = "progress", primaryKeys = ["sourceId", "kind", "itemId"], indices = [Index(value = ["sourceId", "updatedAt"])])
data class ProgressEntity(
    val sourceId: Long,
    val kind: String,
    val itemId: String,
    val title: String,
    val posterUrl: String?,
    val seriesId: String?,
    val season: Int?,
    val episode: Int?,
    val extension: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
)

/** Pictures found on TMDB or TVmaze for a title, so each lookup happens once. Empty means nothing found. */
@Entity(tableName = "artwork", primaryKeys = ["key"])
data class ArtworkEntity(
    val key: String,
    val posterUrl: String?,
    val backdropUrl: String?,
    val overview: String?,
    val checkedAt: Long,
)

const val KIND_MOVIE = "movie"
const val KIND_SERIES = "series"
const val KIND_EPISODE = "episode"

/** Just enough of a title to match it to a TMDB list. */
data class CatalogRow(val id: String, val tmdbId: String?, val title: String, val year: Int?)
