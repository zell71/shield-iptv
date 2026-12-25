package io.github.zell71.shieldiptv.data.db

import androidx.room.migration.Migration

/**
 * How to get from each database version to the next without losing anyone's playlists, favourites or
 * history. Every version bump adds a migration here and commits the new schema file in app/schemas;
 * MigrationsTest fails if either is missing.
 */
val ALL_MIGRATIONS: Array<Migration> = arrayOf()
