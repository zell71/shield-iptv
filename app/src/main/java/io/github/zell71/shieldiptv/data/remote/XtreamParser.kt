package io.github.zell71.shieldiptv.data.remote

import java.io.InputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeToSequence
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
        if (user.str("auth")?.lowercase() in setOf("0", "false")) throw SourceException("The provider rejected the login")
        return XtreamAccount(
            status = user.str("status")?.trim()?.takeIf { it.isNotEmpty() } ?: "Unknown",
            expiresAt = user.str("exp_date")?.toLongOrNull(),
            maxConnections = user.str("max_connections")?.toIntOrNull(),
            activeConnections = user.str("active_cons")?.toIntOrNull(),
            timeZone = (root["server_info"] as? JsonObject)?.str("timezone")?.takeIf { it.isNotBlank() },
        )
    }

    /**
     * Why an account can't be used, or null when it's fine to go on. Only statuses that clearly mean no
     * are refused: servers leave the field out, or use their own words such as Trial, for accounts that play.
     */
    fun refusal(account: XtreamAccount, zone: ZoneId = ZoneId.systemDefault()): String? = when (account.status.lowercase()) {
        "banned", "disabled" -> "The provider says this account is ${account.status.lowercase()}"
        "expired" -> {
            val ended = account.expiresAt?.takeIf { it > 0 }?.let { seconds ->
                runCatching { expiryDate.format(Instant.ofEpochSecond(seconds).atZone(zone)) }.getOrNull()
            }
            if (ended != null) "The provider says this account expired on $ended" else "The provider says this account has expired"
        }
        else -> null
    }

    private val expiryDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)

    fun parseCategories(body: String): List<XtreamCategory> = parseCategories(objects(body.byteInputStream()))

    fun parseCategories(items: Sequence<JsonObject>): List<XtreamCategory> =
        items.mapNotNull { o ->
            val id = o.str("category_id") ?: return@mapNotNull null
            XtreamCategory(id, o.str("category_name")?.takeIf { it.isNotBlank() } ?: id)
        }.toList()

    fun parseStreams(body: String): List<XtreamStream> = parseStreams(objects(body.byteInputStream()))

    fun parseStreams(items: Sequence<JsonObject>): List<XtreamStream> =
        items.mapIndexedNotNull { index, o ->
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
        }.toList()

    /**
     * Reads a reply one item at a time as it downloads, so a list of tens of thousands of channels
     * or movies never sits in memory as one big text and tree. Anything that isn't a list of
     * objects, such as {} for an empty account, comes out as no items.
     */
    @OptIn(ExperimentalSerializationApi::class)
    fun objects(input: InputStream): Sequence<JsonObject> =
        json.decodeToSequence<JsonElement>(input, DecodeSequenceMode.AUTO_DETECT).flatMap { element ->
            when (element) {
                is JsonArray -> element.asSequence().mapNotNull { it as? JsonObject }
                is JsonObject -> sequenceOf(element)
                else -> emptySequence()
            }
        }
}

internal fun JsonObject.str(key: String): String? = when (val value = this[key]) {
    null, JsonNull -> null
    is JsonPrimitive -> value.content
    else -> null
}
