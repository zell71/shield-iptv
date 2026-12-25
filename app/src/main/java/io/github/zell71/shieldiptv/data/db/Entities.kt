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
    /** The latest programme end time saved for this source's guide. */
    val guideCoversUntil: Long? = null,
    val guideCheckedAt: Long? = null,
    val guideError: String? = null,
    /** The guide address an M3U playlist names in its header, used when no guide address was typed. */
    val playlistGuideUrl: String? = null,
    /** Movies and series (Xtream only), refreshed separately from the channels. */
    val mediaRefreshedAt: Long? = null,
    val movieCount: Int = 0,
    val seriesCount: Int = 0,
    val mediaError: String? = null,
    /** Xtream only: the provider's time zone, for catch-up start times. */
    val serverTimeZone: String? = null,
    /** The same on every TV this playlist is synced to, so favourites and groups find it. */
    val syncId: String = "",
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
    indices = [Index(value = ["sourceId", "categoryId"]), Index(value = ["sourceId", "channelKey"])],
)
data class ChannelEntity(
    val sourceId: Long,
    val streamId: String,
    val name: String,
    val baseName: String,
    /** Country and tidied name (see ChannelKeys), which favourites, groups and history refer to. */
    val channelKey: String,
    val qualities: String,
    val categoryId: String,
    val logoUrl: String?,
    val epgChannelId: String?,
    val sortOrder: Int,
    val directUrl: String?,
    /** The guide channel this channel was matched to, by guide id or by name. */
    val guideId: String? = null,
    /** Days of past shows the provider keeps (catch-up), 0 for none. */
    val archiveDays: Int = 0,
    /** M3U only: how to build a catch-up address (catchup and catchup-source tags). */
    val catchupMode: String? = null,
    val catchupSource: String? = null,
)

@Entity(tableName = "category_prefs", primaryKeys = ["sourceId", "mergedKey"])
data class CategoryPrefEntity(
    val sourceId: Long,
    val mergedKey: String,
    val hidden: Boolean,
)

@Entity(tableName = "programmes", primaryKeys = ["sourceId", "channelId", "start"])
data class ProgrammeEntity(
    val sourceId: Long,
    val channelId: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val subtitle: String?,
    val description: String?,
)

/** A favourite channel, kept by its key so every version of it counts. */
@Entity(tableName = "favourites", primaryKeys = ["sourceId", "channelKey"])
data class FavouriteEntity(
    val sourceId: Long,
    val channelKey: String,
    val name: String,
    val addedAt: Long,
)

/** One stretch of watching a channel, for the Recently watched and Most watched rows. */
@Entity(tableName = "watch_events", indices = [Index(value = ["sourceId", "startedAt"])])
data class WatchEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: Long,
    val channelKey: String,
    val channelName: String,
    val startedAt: Long,
    val endedAt: Long,
)

/** A guide channel's id and names, kept so a playlist refresh can match channels to the guide again. */
@Entity(tableName = "guide_channels", primaryKeys = ["sourceId", "id"])
data class GuideChannelEntity(
    val sourceId: Long,
    val id: String,
    val displayNames: String,
)

/** A reminder for a show that hasn't started yet. Kept by channel and start time. */
@Entity(tableName = "reminders", primaryKeys = ["sourceId", "channelKey", "start"])
data class ReminderEntity(
    val sourceId: Long,
    val channelKey: String,
    val start: Long,
    val stop: Long,
    val channelName: String,
    val title: String,
)

/** A channel group you made yourself, shown as a tab in the guide. */
@Entity(tableName = "custom_groups", indices = [Index("sourceId")])
data class CustomGroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sourceId: Long,
    val name: String,
    val createdAt: Long,
)

/** A channel in one of your groups, by its key so every version of it counts. */
@Entity(tableName = "custom_group_channels", primaryKeys = ["groupId", "channelKey"], indices = [Index("sourceId")])
data class CustomGroupChannelEntity(
    val groupId: Long,
    val sourceId: Long,
    val channelKey: String,
    val addedAt: Long,
)
