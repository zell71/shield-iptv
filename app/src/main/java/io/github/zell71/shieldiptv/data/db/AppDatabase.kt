package io.github.zell71.shieldiptv.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        SourceEntity::class, CategoryEntity::class, ChannelEntity::class, CategoryPrefEntity::class,
        ProgrammeEntity::class, FavouriteEntity::class, WatchEventEntity::class, GuideChannelEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sources(): SourceDao
    abstract fun channels(): ChannelDao
    abstract fun guide(): GuideDao
}
