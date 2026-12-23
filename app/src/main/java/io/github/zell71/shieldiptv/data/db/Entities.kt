package io.github.zell71.shieldiptv.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A source's non-secret details. Logins and playlist addresses live in the encrypted store. */
@Entity(tableName = "sources")
data class SourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    val liveExtension: String = "ts",
    val lastRefreshedAt: Long? = null,
    val lastError: String? = null,
    val channelCount: Int = 0,
) {
    companion object {
        const val TYPE_XTREAM = "xtream"
        const val TYPE_M3U = "m3u"
    }
}

@Entity(
    tableName = "categories",
    primaryKeys = ["sourceId", "categoryId"],
    indices = [Index("sourceId")],
)
data class CategoryEntity(
    val sourceId: Long,
    val categoryId: String,
    val rawName: String,
    val countryCode: String,
    val baseName: String,
    val qualities: String,
    val sortOrder: Int,
)

/** directUrl is set for M3U channels only. It stays in the app's private storage on the device. */
@Entity(
    tableName = "channels",
    primaryKeys = ["sourceId", "streamId"],
    indices = [Index(value = ["sourceId", "categoryId"])],
)
data class ChannelEntity(
    val sourceId: Long,
    val streamId: String,
    val name: String,
    val baseName: String,
    val qualities: String,
    val categoryId: String,
    val logoUrl: String?,
    val epgChannelId: String?,
    val sortOrder: Int,
    val directUrl: String?,
)

@Entity(tableName = "category_prefs", primaryKeys = ["sourceId", "mergedKey"])
data class CategoryPrefEntity(
    val sourceId: Long,
    val mergedKey: String,
    val hidden: Boolean,
)
