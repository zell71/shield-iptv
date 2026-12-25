package io.github.zell71.shieldiptv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Query("SELECT * FROM media_categories WHERE sourceId = :sourceId AND kind = :kind ORDER BY sortOrder")
    fun observeCategories(sourceId: Long, kind: String): Flow<List<MediaCategoryEntity>>

    @Query("SELECT * FROM movies WHERE sourceId = :sourceId AND categoryId = :categoryId ORDER BY addedAt DESC LIMIT :limit")
    suspend fun moviesIn(sourceId: Long, categoryId: String, limit: Int): List<MovieEntity>

    @Query("SELECT * FROM movies WHERE sourceId = :sourceId AND countryCode IN (:codes) ORDER BY addedAt DESC LIMIT :limit")
    suspend fun recentMovies(sourceId: Long, codes: List<String>, limit: Int): List<MovieEntity>

    @Query("SELECT * FROM movies WHERE sourceId = :sourceId AND streamId = :streamId")
    suspend fun movie(sourceId: Long, streamId: String): MovieEntity?

    @Query("SELECT * FROM series WHERE sourceId = :sourceId AND categoryId = :categoryId ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun seriesIn(sourceId: Long, categoryId: String, limit: Int): List<SeriesEntity>

    @Query("SELECT * FROM series WHERE sourceId = :sourceId AND countryCode IN (:codes) ORDER BY updatedAt DESC LIMIT :limit")
    suspend fun recentSeries(sourceId: Long, codes: List<String>, limit: Int): List<SeriesEntity>

    @Query("SELECT * FROM series WHERE sourceId = :sourceId AND seriesId = :seriesId")
    suspend fun series(sourceId: Long, seriesId: String): SeriesEntity?

    @Query("SELECT streamId AS id, tmdbId, title, year FROM movies WHERE sourceId = :sourceId")
    suspend fun movieCatalog(sourceId: Long): List<CatalogRow>

    @Query("SELECT seriesId AS id, tmdbId, title, year FROM series WHERE sourceId = :sourceId")
    suspend fun seriesCatalog(sourceId: Long): List<CatalogRow>

    @Query("SELECT * FROM movies WHERE sourceId = :sourceId AND streamId IN (:ids)")
    suspend fun moviesByIds(sourceId: Long, ids: List<String>): List<MovieEntity>

    @Query("SELECT * FROM series WHERE sourceId = :sourceId AND seriesId IN (:ids)")
    suspend fun seriesByIds(sourceId: Long, ids: List<String>): List<SeriesEntity>

    @Query("SELECT * FROM movies WHERE sourceId = :sourceId AND title LIKE :pattern ESCAPE '\\' ORDER BY (title LIKE :prefix ESCAPE '\\') DESC, year DESC LIMIT :limit")
    suspend fun searchMovies(sourceId: Long, pattern: String, prefix: String, limit: Int): List<MovieEntity>

    @Query("SELECT * FROM series WHERE sourceId = :sourceId AND title LIKE :pattern ESCAPE '\\' ORDER BY (title LIKE :prefix ESCAPE '\\') DESC, year DESC LIMIT :limit")
    suspend fun searchSeries(sourceId: Long, pattern: String, prefix: String, limit: Int): List<SeriesEntity>

    @Query("SELECT COUNT(*) FROM movies WHERE sourceId = :sourceId")
    fun observeMovieCount(sourceId: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM series WHERE sourceId = :sourceId")
    fun observeSeriesCount(sourceId: Long): Flow<Int>

    @Query("DELETE FROM media_categories WHERE sourceId = :sourceId AND kind = :kind")
    suspend fun deleteCategories(sourceId: Long, kind: String)

    @Query("DELETE FROM movies WHERE sourceId = :sourceId")
    suspend fun deleteMovies(sourceId: Long)

    @Query("DELETE FROM series WHERE sourceId = :sourceId")
    suspend fun deleteSeries(sourceId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(rows: List<MediaCategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMovies(rows: List<MovieEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSeries(rows: List<SeriesEntity>)

    @Transaction
    suspend fun replaceMovies(sourceId: Long, categories: List<MediaCategoryEntity>, movies: List<MovieEntity>) {
        deleteCategories(sourceId, KIND_MOVIE)
        deleteMovies(sourceId)
        insertCategories(categories)
        movies.chunked(500).forEach { insertMovies(it) }
    }

    @Transaction
    suspend fun replaceSeries(sourceId: Long, categories: List<MediaCategoryEntity>, series: List<SeriesEntity>) {
        deleteCategories(sourceId, KIND_SERIES)
        deleteSeries(sourceId)
        insertCategories(categories)
        series.chunked(500).forEach { insertSeries(it) }
    }

    @Upsert
    suspend fun saveProgress(row: ProgressEntity)

    @Query("SELECT * FROM progress WHERE sourceId = :sourceId AND kind = :kind AND itemId = :itemId")
    suspend fun progress(sourceId: Long, kind: String, itemId: String): ProgressEntity?

    @Query("SELECT * FROM progress WHERE sourceId = :sourceId AND kind = :kind AND itemId = :itemId")
    fun observeProgress(sourceId: Long, kind: String, itemId: String): Flow<ProgressEntity?>

    @Query("SELECT * FROM progress WHERE sourceId = :sourceId AND seriesId = :seriesId")
    fun observeSeriesProgress(sourceId: Long, seriesId: String): Flow<List<ProgressEntity>>

    @Query("SELECT * FROM progress WHERE sourceId = :sourceId AND kind = :kind ORDER BY updatedAt DESC LIMIT 60")
    fun observeRecentProgress(sourceId: Long, kind: String): Flow<List<ProgressEntity>>

    @Query("DELETE FROM progress WHERE sourceId = :sourceId")
    suspend fun deleteProgress(sourceId: Long)

    @Query("SELECT * FROM artwork WHERE `key` = :key")
    suspend fun artwork(key: String): ArtworkEntity?

    @Upsert
    suspend fun saveArtwork(row: ArtworkEntity)

    /** Forgets titles that had no picture, so they're looked up again. */
    @Query("DELETE FROM artwork WHERE posterUrl IS NULL AND backdropUrl IS NULL")
    suspend fun deleteEmptyArtwork()
}
