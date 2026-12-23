package io.github.zell71.shieldiptv.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceDao {
    @Query("SELECT * FROM sources ORDER BY id")
    fun observeAll(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources ORDER BY id")
    suspend fun getAll(): List<SourceEntity>

    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun get(id: Long): SourceEntity?

    @Insert
    suspend fun insert(source: SourceEntity): Long

    @Update
    suspend fun update(source: SourceEntity)

    @Query("DELETE FROM sources WHERE id = :id")
    suspend fun delete(id: Long)
}

/** A channel row with the raw name of the category it came from. */
data class ChannelWithCategory(
    @Embedded val channel: ChannelEntity,
    val categoryName: String?,
)

@Dao
abstract class ChannelDao {
    /** Every version of a channel in a source, across all categories, matched on its tidied name. */
    @Query(
        """
        SELECT ch.*, c.rawName AS categoryName FROM channels ch
        LEFT JOIN categories c ON c.sourceId = ch.sourceId AND c.categoryId = ch.categoryId
        WHERE ch.sourceId = :sourceId AND ch.baseName = :baseName COLLATE NOCASE
        ORDER BY c.sortOrder, ch.sortOrder
        """
    )
    abstract suspend fun versionsOf(sourceId: Long, baseName: String): List<ChannelWithCategory>

    @Query("SELECT * FROM categories WHERE sourceId = :sourceId ORDER BY sortOrder")
    abstract fun observeCategories(sourceId: Long): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND categoryId IN (:categoryIds) ORDER BY sortOrder")
    abstract fun observeChannels(sourceId: Long, categoryIds: List<String>): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM category_prefs WHERE sourceId = :sourceId")
    abstract fun observePrefs(sourceId: Long): Flow<List<CategoryPrefEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertPref(pref: CategoryPrefEntity)

    @Query("DELETE FROM channels WHERE sourceId = :sourceId")
    abstract suspend fun deleteChannels(sourceId: Long)

    @Query("DELETE FROM categories WHERE sourceId = :sourceId")
    abstract suspend fun deleteCategories(sourceId: Long)

    @Query("DELETE FROM category_prefs WHERE sourceId = :sourceId")
    abstract suspend fun deletePrefs(sourceId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertCategories(items: List<CategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertChannels(items: List<ChannelEntity>)

    /** Swaps a source's categories and channels in one go, so the lists never show half a refresh. */
    @Transaction
    open suspend fun replaceAll(sourceId: Long, categories: List<CategoryEntity>, channels: List<ChannelEntity>) {
        deleteChannels(sourceId)
        deleteCategories(sourceId)
        insertCategories(categories)
        channels.chunked(500).forEach { insertChannels(it) }
    }

    @Transaction
    open suspend fun deleteSourceData(sourceId: Long) {
        deleteChannels(sourceId)
        deleteCategories(sourceId)
        deletePrefs(sourceId)
    }
}
