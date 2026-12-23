package io.github.zell71.shieldiptv.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

data class XtreamAccount(
    val status: String,
    val expiresAt: Long?,
    val maxConnections: Int?,
    val activeConnections: Int?,
    /** The provider's time zone, which catch-up start times are written in. */
    val timeZone: String? = null,
)

data class XtreamCategory(val id: String, val name: String)

data class XtreamStream(
    val streamId: String,
    val name: String,
    val num: Int,
    val categoryId: String,
    val logoUrl: String?,
    val epgChannelId: String?,
    val hasArchive: Boolean,
    /** How many days of past shows the provider keeps for this channel, 0 for none. */
    val archiveDays: Int = 0,
)

/** Parses Xtream Codes player_api.php replies. Fields switch between numbers, strings and nulls. */
object XtreamParser {
    private val json = Json { isLenient = true; ignoreUnknownKeys = true }

    fun parseAccount(body: String): XtreamAccount {
        val root = json.parseToJsonElement(body) as? JsonObject
            ?: throw SourceException("The server's reply wasn't an Xtream login reply")
        val user = root["user_info"] as? JsonObject
            ?: throw SourceException("The provider rejected the login")
        if (user.str("auth") == "0") throw SourceException("The provider rejected the login")
        return XtreamAccount(
            status = user.str("status") ?: "Unknown",
            expiresAt = user.str("exp_date")?.toLongOrNull(),
            maxConnections = user.str("max_connections")?.toIntOrNull(),
            activeConnections = user.str("active_cons")?.toIntOrNull(),
            timeZone = (root["server_info"] as? JsonObject)?.str("timezone")?.takeIf { it.isNotBlank() },
        )
    }

    fun parseCategories(body: String): List<XtreamCategory> =
        objects(body).mapNotNull { o ->
            val id = o.str("category_id") ?: return@mapNotNull null
            XtreamCategory(id, o.str("category_name")?.takeIf { it.isNotBlank() } ?: id)
        }

    fun parseStreams(body: String): List<XtreamStream> =
        objects(body).mapIndexedNotNull { index, o ->
            val id = o.str("stream_id") ?: return@mapIndexedNotNull null
            XtreamStream(
                streamId = id,
                name = o.str("name")?.takeIf { it.isNotBlank() } ?: "Channel $id",
                num = o.str("num")?.toIntOrNull() ?: index,
                categoryId = o.str("category_id") ?: "",
                logoUrl = o.str("stream_icon")?.takeIf { it.isNotBlank() },
                epgChannelId = o.str("epg_channel_id")?.takeIf { it.isNotBlank() },
                hasArchive = o.str("tv_archive") == "1",
                archiveDays = if (o.str("tv_archive") == "1") o.str("tv_archive_duration")?.toIntOrNull()?.coerceIn(0, 30) ?: 1 else 0,
            )
        }

    private fun objects(body: String): List<JsonObject> {
        val element = json.parseToJsonElement(body)
        return (element as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()
    }
}

internal fun JsonObject.str(key: String): String? = when (val value = this[key]) {
    null, JsonNull -> null
    is JsonPrimitive -> value.content
    else -> null
}
