package io.github.zell71.shieldiptv.data.sync

import io.github.zell71.shieldiptv.data.remote.sourceIdentity
import io.github.zell71.shieldiptv.data.secure.SourceSecrets
import java.security.MessageDigest
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * Everything that follows you between TVs. Each part carries the time it last changed, so when two TVs
 * change the same part, the newer change wins. Watch history is combined instead, so nothing watched is lost.
 * Channel references use the channel's key and the playlist's sync id, which are the same on every TV.
 */
@Serializable
data class Profile(
    val format: Int = FORMAT,
    val savedAt: Long,
    val sections: Map<String, Section>,
) {
    companion object {
        /** 2: channels are kept by country and name. Goes up when an older app couldn't read the profile. */
        const val FORMAT = 2
    }
}

@Serializable
data class Section(val modifiedAt: Long, val data: JsonElement)

object Sections {
    const val SOURCES = "sources"
    const val UI = "ui"
    const val FAVOURITES = "favourites"
    const val HIDDEN = "hidden"
    const val GROUPS = "groups"
    const val REMINDERS = "reminders"
    const val HISTORY = "history"
    const val KEYS = "keys"
    val all = listOf(SOURCES, UI, FAVOURITES, HIDDEN, GROUPS, REMINDERS, HISTORY, KEYS)
}

@Serializable
data class SyncedSource(
    val syncId: String,
    val name: String,
    val type: String,
    val liveExtension: String = "ts",
    val secrets: SourceSecrets,
) {
    override fun toString() = "SyncedSource($name, $type)"
}

@Serializable
data class SyncedUi(
    val pinnedCountries: List<String> = emptyList(),
    val expandedGroups: List<String> = emptyList(),
    val showHidden: Boolean = false,
    val preferredQualities: List<String> = emptyList(),
    val navOrder: List<String> = emptyList(),
    val navUnpinned: List<String> = emptyList(),
    /** The sync id of the playlist shown, not the TV's own number for it. */
    val activeSource: String? = null,
    val homeOrder: List<String> = emptyList(),
    val homeHidden: List<String> = emptyList(),
)

@Serializable
data class SyncedFavourite(val source: String, val channelKey: String, val name: String, val addedAt: Long)

@Serializable
data class SyncedHidden(val source: String, val mergedKey: String, val hidden: Boolean)

@Serializable
data class SyncedMember(val channelKey: String, val addedAt: Long)

@Serializable
data class SyncedGroup(val source: String, val name: String, val createdAt: Long, val members: List<SyncedMember>)

@Serializable
data class SyncedReminder(
    val source: String,
    val channelKey: String,
    val start: Long,
    val stop: Long,
    val channelName: String,
    val title: String,
)

@Serializable
data class SyncedWatch(val source: String, val channelKey: String, val channelName: String, val startedAt: Long, val endedAt: Long)

@Serializable
data class SyncedProgress(
    val source: String,
    val kind: String,
    val itemId: String,
    val title: String,
    val posterUrl: String? = null,
    val seriesId: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val extension: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
)

@Serializable
data class SyncedHistory(val watch: List<SyncedWatch> = emptyList(), val progress: List<SyncedProgress> = emptyList())

@Serializable
data class SyncedKeys(val tmdb: String? = null) {
    override fun toString() = "SyncedKeys(***)"
}

/** Turns each part into JSON and back, always in the same order, so equal settings give equal hashes. */
object SectionCodec {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun sources(items: List<SyncedSource>) = encode(ListSerializer(SyncedSource.serializer()), items.sortedBy { it.syncId })
    fun ui(value: SyncedUi) = json.encodeToJsonElement(SyncedUi.serializer(), value.copy(expandedGroups = value.expandedGroups.sorted()))
    fun favourites(items: List<SyncedFavourite>) =
        encode(ListSerializer(SyncedFavourite.serializer()), items.sortedWith(compareBy({ it.source }, { it.addedAt }, { it.channelKey })))
    fun hidden(items: List<SyncedHidden>) =
        encode(ListSerializer(SyncedHidden.serializer()), items.sortedWith(compareBy({ it.source }, { it.mergedKey })))
    fun groups(items: List<SyncedGroup>) = encode(
        ListSerializer(SyncedGroup.serializer()),
        items.map { g -> g.copy(members = g.members.sortedWith(compareBy({ it.addedAt }, { it.channelKey }))) }
            .sortedWith(compareBy({ it.source }, { it.createdAt }, { it.name })),
    )
    fun reminders(items: List<SyncedReminder>) =
        encode(ListSerializer(SyncedReminder.serializer()), items.sortedWith(compareBy({ it.start }, { it.source }, { it.channelKey })))
    fun history(value: SyncedHistory) = json.encodeToJsonElement(
        SyncedHistory.serializer(),
        SyncedHistory(
            watch = value.watch.sortedWith(compareBy({ it.startedAt }, { it.source }, { it.channelKey })),
            progress = value.progress.sortedWith(compareBy({ it.updatedAt }, { it.source }, { it.kind }, { it.itemId })),
        ),
    )
    fun keys(value: SyncedKeys) = json.encodeToJsonElement(SyncedKeys.serializer(), value)

    /** Null when the part can't be read. That must never pass for an empty list, which would delete everything. */
    fun <T> decodeList(serializer: KSerializer<T>, element: JsonElement?): List<T>? =
        element?.let { runCatching { json.decodeFromJsonElement(ListSerializer(serializer), it) }.getOrNull() }

    fun <T> decode(serializer: KSerializer<T>, element: JsonElement?): T? =
        element?.let { runCatching { json.decodeFromJsonElement(serializer, it) }.getOrNull() }

    fun <T> requireList(serializer: KSerializer<T>, element: JsonElement): List<T> = decodeList(serializer, element) ?: throw unreadable()

    fun <T> require(serializer: KSerializer<T>, element: JsonElement): T = decode(serializer, element) ?: throw unreadable()

    private fun unreadable() = BadProfileException("The saved settings couldn't be read, so nothing on this TV was changed")

    private fun <T> encode(serializer: KSerializer<List<T>>, items: List<T>) = json.encodeToJsonElement(serializer, items)

    /** A fingerprint of one part. Kept on the TV only, to tell whether it changed since the last sync. */
    fun hash(element: JsonElement?): String {
        if (element == null) return "none"
        val digest = MessageDigest.getInstance("SHA-256").digest(json.encodeToString(JsonElement.serializer(), element).toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}

/** What a sync decided: what to change on this TV, what to upload, and the new fingerprints to remember. */
data class MergeResult(
    val applyLocally: Map<String, JsonElement>,
    val upload: Profile?,
    val newBase: Map<String, String>,
)

/**
 * Three-way merge of this TV's settings with the saved profile. "Base" is each part's fingerprint after
 * the last sync, so it's clear which side changed:
 *
 * - only one side changed: that side's version is kept
 * - both changed: the newer change wins
 * - first sync with settings on both sides: lists are combined, so nothing set up on either TV is lost,
 *   and everything else (the menu, Home rows, keys) comes from the saved profile
 * - watch history is always combined
 */
object ProfileMerge {
    fun merge(
        local: Map<String, JsonElement>,
        localStamps: Map<String, Long>,
        base: Map<String, String>,
        remote: Profile?,
        now: Long,
    ): MergeResult {
        val apply = mutableMapOf<String, JsonElement>()
        val out = mutableMapOf<String, Section>()
        val newBase = mutableMapOf<String, String>()
        var changedRemote = remote == null

        for (name in Sections.all) {
            val l = local[name] ?: continue
            val lHash = SectionCodec.hash(l)
            val r = remote?.sections?.get(name)
            val b = base[name]
            val section: Section = when {
                r == null -> Section(localStamps[name] ?: now, l)
                lHash == SectionCodec.hash(r.data) -> r
                name == Sections.HISTORY -> Section(now, unionHistory(l, r.data))
                else -> {
                    val localChanged = b == null || lHash != b
                    val remoteChanged = b == null || SectionCodec.hash(r.data) != b
                    when {
                        !localChanged -> r
                        !remoteChanged -> Section(localStamps[name] ?: now, l)
                        b == null && isEmpty(l) -> r
                        b == null && isEmpty(r.data) -> Section(localStamps[name] ?: now, l)
                        // This TV's own defaults always look newer than what you set up elsewhere, so time isn't asked here.
                        b == null && name == Sections.KEYS && !hasKeys(r.data) -> Section(localStamps[name] ?: now, l)
                        b == null -> union(name, l, r.data)?.let { Section(now, it) } ?: r
                        else -> newer(l, localStamps[name], r)
                    }
                }
            }
            val resultHash = SectionCodec.hash(section.data)
            if (resultHash != lHash) apply[name] = section.data
            if (r == null || resultHash != SectionCodec.hash(r.data)) changedRemote = true
            out[name] = section
            newBase[name] = resultHash
        }
        // Parts saved by a newer version of the app are kept as they are.
        remote?.sections?.forEach { (name, section) -> if (name !in out) out[name] = section }

        val upload = if (changedRemote) Profile(savedAt = now, sections = out) else null
        return MergeResult(apply, upload, newBase)
    }

    private fun hasKeys(element: JsonElement) = !SectionCodec.require(SyncedKeys.serializer(), element).tmdb.isNullOrBlank()

    private fun newer(local: JsonElement, localStamp: Long?, remote: Section): Section =
        if ((localStamp ?: 0L) > remote.modifiedAt) Section(localStamp!!, local) else remote

    private fun isEmpty(element: JsonElement): Boolean = when (element) {
        is kotlinx.serialization.json.JsonArray -> element.isEmpty()
        is kotlinx.serialization.json.JsonObject -> element.isEmpty()
        else -> false
    }

    /** Combines two lists on a first sync. Null for parts that aren't lists. Throws when either can't be read. */
    internal fun union(name: String, a: JsonElement, b: JsonElement): JsonElement? = when (name) {
        Sections.SOURCES -> {
            val all = SectionCodec.requireList(SyncedSource.serializer(), b) + SectionCodec.requireList(SyncedSource.serializer(), a)
            // The same playlist added on two TVs before they synced counts once.
            SectionCodec.sources(all.distinctBy { it.syncId }.distinctBy { sourceIdentity(it.type, it.secrets) })
        }
        Sections.FAVOURITES -> SectionCodec.favourites(
            (SectionCodec.requireList(SyncedFavourite.serializer(), b) + SectionCodec.requireList(SyncedFavourite.serializer(), a))
                .distinctBy { it.source to it.channelKey },
        )
        Sections.HIDDEN -> SectionCodec.hidden(
            (SectionCodec.requireList(SyncedHidden.serializer(), b) + SectionCodec.requireList(SyncedHidden.serializer(), a))
                .distinctBy { it.source to it.mergedKey },
        )
        Sections.GROUPS -> SectionCodec.groups(
            (SectionCodec.requireList(SyncedGroup.serializer(), b) + SectionCodec.requireList(SyncedGroup.serializer(), a))
                .groupBy { it.source to it.name.lowercase() }
                .map { (_, same) -> same.first().copy(members = same.flatMap { it.members }.distinctBy { it.channelKey }) },
        )
        Sections.REMINDERS -> SectionCodec.reminders(
            (SectionCodec.requireList(SyncedReminder.serializer(), b) + SectionCodec.requireList(SyncedReminder.serializer(), a))
                .distinctBy { Triple(it.source, it.channelKey, it.start) },
        )
        else -> null
    }

    internal fun unionHistory(a: JsonElement, b: JsonElement): JsonElement {
        val x = SectionCodec.require(SyncedHistory.serializer(), a)
        val y = SectionCodec.require(SyncedHistory.serializer(), b)
        val watch = (x.watch + y.watch).distinctBy { Triple(it.source, it.channelKey, it.startedAt) }
            .sortedByDescending { it.startedAt }.take(MAX_WATCH)
        val progress = (x.progress + y.progress).groupBy { Triple(it.source, it.kind, it.itemId) }
            .map { (_, same) -> same.maxBy { it.updatedAt } }
            .sortedByDescending { it.updatedAt }.take(MAX_PROGRESS)
        return SectionCodec.history(SyncedHistory(watch, progress))
    }

    const val MAX_WATCH = 2000
    const val MAX_PROGRESS = 500
}
