package io.github.zell71.shieldiptv.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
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

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId")
    abstract suspend fun allChannels(sourceId: Long): List<ChannelEntity>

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

@Dao
abstract class GuideDao {
    @Query(
        "SELECT * FROM programmes WHERE sourceId = :sourceId AND channelId IN (:channelIds) " +
            "AND stop > :from AND start < :to ORDER BY start"
    )
    abstract fun observeProgrammes(sourceId: Long, channelIds: List<String>, from: Long, to: Long): Flow<List<ProgrammeEntity>>

    @Query("DELETE FROM programmes WHERE sourceId = :sourceId")
    abstract suspend fun deleteProgrammes(sourceId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertProgrammeChunk(items: List<ProgrammeEntity>)

    @Query("DELETE FROM programmes WHERE sourceId = :sourceId AND stop < :before")
    abstract suspend fun trimProgrammes(sourceId: Long, before: Long)

    @Query("SELECT MAX(stop) FROM programmes WHERE sourceId = :sourceId")
    abstract suspend fun latestStop(sourceId: Long): Long?

    /** Merges a new download into the saved guide: same channel and start time are updated, the rest added. */
    @Transaction
    open suspend fun mergeProgrammes(sourceId: Long, items: List<ProgrammeEntity>, keepAfter: Long) {
        items.chunked(500).forEach { upsertProgrammeChunk(it) }
        trimProgrammes(sourceId, keepAfter)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun upsertGuideChannels(items: List<GuideChannelEntity>)

    @Query("SELECT * FROM guide_channels WHERE sourceId = :sourceId")
    abstract suspend fun guideChannels(sourceId: Long): List<GuideChannelEntity>

    @Query("DELETE FROM guide_channels WHERE sourceId = :sourceId")
    abstract suspend fun deleteGuideChannels(sourceId: Long)

    @Query("SELECT * FROM favourites WHERE sourceId = :sourceId ORDER BY addedAt")
    abstract fun observeFavourites(sourceId: Long): Flow<List<FavouriteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun addFavourite(favourite: FavouriteEntity)

    @Query("DELETE FROM favourites WHERE sourceId = :sourceId AND channelKey = :channelKey")
    abstract suspend fun removeFavourite(sourceId: Long, channelKey: String)

    @Query("DELETE FROM favourites WHERE sourceId = :sourceId")
    abstract suspend fun deleteFavourites(sourceId: Long)

    @Query(
        "SELECT ch.* FROM channels ch INNER JOIN favourites f " +
            "ON f.sourceId = ch.sourceId AND f.channelKey = lower(ch.baseName) " +
            "WHERE ch.sourceId = :sourceId ORDER BY f.addedAt, ch.sortOrder"
    )
    abstract fun observeFavouriteChannels(sourceId: Long): Flow<List<ChannelEntity>>

    @Query("SELECT * FROM reminders WHERE sourceId = :sourceId AND stop > :after ORDER BY start")
    abstract fun observeReminders(sourceId: Long, after: Long): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE stop > :after ORDER BY start")
    abstract fun observeAllReminders(after: Long): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE stop > :after ORDER BY start")
    abstract suspend fun allReminders(after: Long): List<ReminderEntity>

    @Upsert
    abstract suspend fun addReminder(reminder: ReminderEntity)

    @Query("DELETE FROM reminders WHERE sourceId = :sourceId AND channelKey = :channelKey AND start = :start")
    abstract suspend fun removeReminder(sourceId: Long, channelKey: String, start: Long)

    @Query("DELETE FROM reminders WHERE stop < :before")
    abstract suspend fun trimReminders(before: Long)

    @Query("DELETE FROM reminders WHERE sourceId = :sourceId")
    abstract suspend fun deleteReminders(sourceId: Long)

    @Query("SELECT * FROM custom_groups WHERE sourceId = :sourceId ORDER BY createdAt")
    abstract fun observeGroups(sourceId: Long): Flow<List<CustomGroupEntity>>

    @Insert
    abstract suspend fun insertGroup(group: CustomGroupEntity): Long

    @Query("DELETE FROM custom_groups WHERE id = :groupId")
    abstract suspend fun deleteGroupRow(groupId: Long)

    @Query("DELETE FROM custom_group_channels WHERE groupId = :groupId")
    abstract suspend fun clearGroup(groupId: Long)

    @Transaction
    open suspend fun deleteGroup(groupId: Long) {
        clearGroup(groupId)
        deleteGroupRow(groupId)
    }

    @Query("SELECT * FROM custom_group_channels WHERE sourceId = :sourceId")
    abstract fun observeGroupMembers(sourceId: Long): Flow<List<CustomGroupChannelEntity>>

    @Upsert
    abstract suspend fun addToGroup(member: CustomGroupChannelEntity)

    @Query("DELETE FROM custom_group_channels WHERE groupId = :groupId AND channelKey = :channelKey")
    abstract suspend fun removeFromGroup(groupId: Long, channelKey: String)

    @Query(
        "SELECT ch.* FROM channels ch INNER JOIN custom_group_channels g " +
            "ON g.sourceId = ch.sourceId AND g.channelKey = lower(ch.baseName) " +
            "WHERE g.groupId = :groupId ORDER BY g.addedAt, ch.sortOrder"
    )
    abstract fun observeGroupChannels(groupId: Long): Flow<List<ChannelEntity>>

    @Query("DELETE FROM custom_group_channels WHERE sourceId = :sourceId")
    abstract suspend fun deleteGroupMembers(sourceId: Long)

    @Query("DELETE FROM custom_groups WHERE sourceId = :sourceId")
    abstract suspend fun deleteGroups(sourceId: Long)

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND baseName LIKE :pattern ESCAPE '\\' ORDER BY (baseName LIKE :prefix ESCAPE '\\') DESC, sortOrder LIMIT :limit")
    abstract suspend fun searchChannels(sourceId: Long, pattern: String, prefix: String, limit: Int): List<ChannelEntity>

    @Query("SELECT * FROM channels WHERE sourceId = :sourceId AND lower(baseName) IN (:keys) ORDER BY sortOrder")
    abstract suspend fun channelsByKeys(sourceId: Long, keys: List<String>): List<ChannelEntity>

    @Insert
    abstract suspend fun insertWatch(event: WatchEventEntity)

    @Query("SELECT * FROM watch_events WHERE sourceId = :sourceId AND startedAt > :since ORDER BY startedAt DESC")
    abstract fun observeWatch(sourceId: Long, since: Long): Flow<List<WatchEventEntity>>

    @Query("DELETE FROM watch_events WHERE startedAt < :before")
    abstract suspend fun trimWatch(before: Long)

    @Query("DELETE FROM watch_events WHERE sourceId = :sourceId")
    abstract suspend fun deleteWatch(sourceId: Long)
}
