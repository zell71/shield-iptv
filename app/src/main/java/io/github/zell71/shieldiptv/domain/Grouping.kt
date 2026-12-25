package io.github.zell71.shieldiptv.domain

import androidx.compose.runtime.Immutable

/** One provider category, already parsed. */
data class CategoryInfo(
    val id: String,
    val countryCode: String,
    val baseName: String,
    val qualities: List<String>,
    val sortOrder: Int,
)

/** Provider categories that differ only by quality (HD, RAW, HEVC...) shown as one. */
data class MergedCategory(
    val key: String,
    val countryCode: String,
    val name: String,
    val categoryIds: List<String>,
    val qualities: List<String>,
    val hidden: Boolean,
    val sortOrder: Int,
)

/** All categories that start with the same country code, such as UK. */
data class CountryGroup(
    val code: String,
    val pinned: Boolean,
    val categories: List<MergedCategory>,
)

object CategoryGrouping {
    fun mergedKey(countryCode: String, baseName: String) = "$countryCode|${baseName.lowercase()}"

    fun group(
        categories: List<CategoryInfo>,
        pinned: List<String>,
        hiddenKeys: Set<String>,
        showHidden: Boolean,
    ): List<CountryGroup> {
        val merged = categories
            .groupBy { mergedKey(it.countryCode, it.baseName) }
            .map { (key, items) ->
                val first = items.minBy { it.sortOrder }
                MergedCategory(
                    key = key,
                    countryCode = first.countryCode,
                    name = first.baseName,
                    categoryIds = items.sortedBy { it.sortOrder }.map { it.id },
                    qualities = items.flatMap { it.qualities }.distinct(),
                    hidden = key in hiddenKeys,
                    sortOrder = first.sortOrder,
                )
            }
            .filter { showHidden || !it.hidden }

        val pinnedUpper = pinned.map { it.uppercase() }
        return merged
            .groupBy { it.countryCode }
            .map { (code, items) ->
                CountryGroup(code, code in pinnedUpper, items.sortedBy { it.sortOrder })
            }
            .sortedWith(
                compareBy<CountryGroup>(
                    { if (it.pinned) pinnedUpper.indexOf(it.code) else Int.MAX_VALUE },
                    { if (it.code == NameParser.OTHER) 1 else 0 },
                    { it.code },
                )
            )
    }
}

/**
 * How a channel is told apart from others: its country and its tidied name, such as "UK|bbc one". Every
 * quality of a channel shares one key, and two countries' channels with the same name don't.
 * Favourites, groups, reminders and watch history are all kept by this key.
 */
object ChannelKeys {
    fun of(countryCode: String, baseName: String) = "$countryCode|${baseName.lowercase()}"

    fun countryOf(key: String): String = key.substringBefore('|')

    /** A channel's own country, or its category's when its name doesn't start with one. */
    fun country(ofChannel: String, ofCategory: String?): String =
        if (ofChannel != NameParser.OTHER) ofChannel else ofCategory ?: NameParser.OTHER
}

/** One channel row from the provider, already parsed. */
data class ChannelInfo(
    val streamId: String,
    val name: String,
    val baseName: String,
    val qualities: List<String>,
    val logoUrl: String?,
    val epgChannelId: String?,
    val sortOrder: Int,
    val directUrl: String?,
    val guideId: String? = null,
    val archiveDays: Int = 0,
    val catchupMode: String? = null,
    val catchupSource: String? = null,
    val countryCode: String = NameParser.parse(name).countryCode,
) {
    val key: String get() = ChannelKeys.of(countryCode, baseName)
}

/** One quality version of a channel. */
data class ChannelVariant(
    val streamId: String,
    val label: String,
    val qualities: List<String>,
    val directUrl: String?,
    val archiveDays: Int = 0,
    val catchupMode: String? = null,
    val catchupSource: String? = null,
)

/** One version of a channel as the player's version list shows it. */
data class ChannelVersion(
    val variant: ChannelVariant,
    val channelName: String,
    val categoryName: String?,
)

/** Channels that differ only by quality, shown as one with a quality picker. */
@Immutable
data class MergedChannel(
    val key: String,
    val name: String,
    val countryCode: String,
    val logoUrl: String?,
    val epgChannelId: String?,
    val variants: List<ChannelVariant>,
    val guideId: String? = null,
) {
    /** The most days of past shows any version of this channel keeps. */
    val archiveDays: Int get() = variants.maxOfOrNull { it.archiveDays } ?: 0
}

object ChannelMerging {
    val defaultQualityOrder = listOf("FHD", "HD", "RAW", "HEVC", "UHD", "4K", "SD")

    fun merge(channels: List<ChannelInfo>): List<MergedChannel> =
        channels
            .sortedBy { it.sortOrder }
            .groupBy { it.key }
            .map { (key, items) ->
                val first = items.first()
                MergedChannel(
                    key = key,
                    name = first.baseName,
                    countryCode = first.countryCode,
                    logoUrl = items.firstNotNullOfOrNull { it.logoUrl },
                    epgChannelId = items.firstNotNullOfOrNull { it.epgChannelId },
                    guideId = items.firstNotNullOfOrNull { it.guideId },
                    variants = items.mapIndexed { index, it ->
                        ChannelVariant(
                            streamId = it.streamId,
                            label = it.qualities.joinToString(" ").ifEmpty { "Version ${index + 1}" },
                            qualities = it.qualities,
                            directUrl = it.directUrl,
                            archiveDays = it.archiveDays,
                            catchupMode = it.catchupMode,
                            catchupSource = it.catchupSource,
                        )
                    },
                )
            }

    /** Every version once, keeping the one that's playing even when the full list leaves it out. */
    fun combineVersions(quick: List<ChannelVersion>, all: List<ChannelVersion>, playing: String?): List<ChannelVersion> =
        if (all.any { it.variant.streamId == playing }) all.distinctBy { it.variant.streamId }
        else (quick.filter { it.variant.streamId == playing } + all).distinctBy { it.variant.streamId }

    /** Picks the variant that best matches the preferred quality order. */
    fun pickVariant(channel: MergedChannel, preferred: List<String>): Int {
        for (quality in preferred) {
            val index = channel.variants.indexOfFirst { quality in it.qualities }
            if (index >= 0) return index
        }
        val plain = channel.variants.indexOfFirst { it.qualities.isEmpty() }
        return if (plain >= 0) plain else 0
    }
}
