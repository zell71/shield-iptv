package io.github.zell71.shieldiptv.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

/** Reads and replaces the settings that sync between TVs, all sources at once. */
@Dao
abstract class SyncDao {
    @Query("SELECT * FROM favourites") abstract suspend fun favourites(): List<FavouriteEntity>
    @Query("SELECT * FROM category_prefs") abstract suspend fun categoryPrefs(): List<CategoryPrefEntity>
    @Query("SELECT * FROM custom_groups") abstract suspend fun groups(): List<CustomGroupEntity>
    @Query("SELECT * FROM custom_group_channels") abstract suspend fun groupMembers(): List<CustomGroupChannelEntity>
    @Query("SELECT * FROM reminders WHERE stop > :after") abstract suspend fun reminders(after: Long): List<ReminderEntity>
    @Query("SELECT * FROM watch_events WHERE startedAt > :since") abstract suspend fun watch(since: Long): List<WatchEventEntity>
    @Query("SELECT * FROM progress") abstract suspend fun progress(): List<ProgressEntity>

    @Query("DELETE FROM favourites") abstract suspend fun clearFavourites()
    @Query("DELETE FROM category_prefs") abstract suspend fun clearCategoryPrefs()
    @Query("DELETE FROM custom_group_channels") abstract suspend fun clearGroupMembers()
    @Query("DELETE FROM custom_groups") abstract suspend fun clearGroups()
    @Query("DELETE FROM reminders") abstract suspend fun clearReminders()
    @Query("DELETE FROM watch_events") abstract suspend fun clearWatch()
    @Query("DELETE FROM progress") abstract suspend fun clearProgress()

    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertFavourites(items: List<FavouriteEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertCategoryPrefs(items: List<CategoryPrefEntity>)
    @Insert abstract suspend fun insertGroup(group: CustomGroupEntity): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertGroupMembers(items: List<CustomGroupChannelEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertReminders(items: List<ReminderEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertWatch(items: List<WatchEventEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) abstract suspend fun insertProgress(items: List<ProgressEntity>)

    @Transaction
    open suspend fun replaceFavourites(items: List<FavouriteEntity>) {
        clearFavourites()
        insertFavourites(items)
    }

    @Transaction
    open suspend fun replaceCategoryPrefs(items: List<CategoryPrefEntity>) {
        clearCategoryPrefs()
        insertCategoryPrefs(items)
    }

    /** Groups get new numbers on each TV, so the members are written against the new numbers. */
    @Transaction
    open suspend fun replaceGroups(groups: List<Pair<CustomGroupEntity, List<CustomGroupChannelEntity>>>) {
        clearGroupMembers()
        clearGroups()
        groups.forEach { (group, members) ->
            val id = insertGroup(group.copy(id = 0))
            insertGroupMembers(members.map { it.copy(groupId = id) })
        }
    }

    @Transaction
    open suspend fun replaceReminders(items: List<ReminderEntity>) {
        clearReminders()
        insertReminders(items)
    }

    @Transaction
    open suspend fun replaceHistory(watch: List<WatchEventEntity>, progress: List<ProgressEntity>) {
        clearWatch()
        watch.chunked(500).forEach { insertWatch(it.map { w -> w.copy(id = 0) }) }
        clearProgress()
        progress.chunked(500).forEach { insertProgress(it) }
    }
}
