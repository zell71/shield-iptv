package io.github.zell71.shieldiptv.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

/** Every time this goes up, add a migration to Migrations.kt and commit the new file in app/schemas. */
const val DB_VERSION = 7

/** The first version whose data is kept. Databases older than this, from early test builds, start fresh. */
const val FIRST_KEPT_DB_VERSION = 7

@Database(
    entities = [
        SourceEntity::class, CategoryEntity::class, ChannelEntity::class, CategoryPrefEntity::class,
        ProgrammeEntity::class, FavouriteEntity::class, WatchEventEntity::class, GuideChannelEntity::class,
        MediaCategoryEntity::class, MovieEntity::class, SeriesEntity::class, ProgressEntity::class, ArtworkEntity::class,
        ReminderEntity::class, CustomGroupEntity::class, CustomGroupChannelEntity::class,
    ],
    version = DB_VERSION,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sources(): SourceDao
    abstract fun channels(): ChannelDao
    abstract fun guide(): GuideDao
    abstract fun media(): MediaDao
    abstract fun sync(): SyncDao
}
