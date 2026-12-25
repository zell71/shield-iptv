package io.github.zell71.shieldiptv.ui.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.zell71.shieldiptv.data.guide.GuideProgramme
import io.github.zell71.shieldiptv.domain.MergedChannel

/** What a guide row is made from. The rows are built again only when one of these changes. */
data class GuideRowInputs(
    val channels: List<MergedChannel>,
    val programmes: List<GuideProgramme>,
    val favouriteKeys: Set<String>,
    /** Start times you've set reminders for, by channel. */
    val reminders: Map<String, Set<Long>>,
    val playingKey: String?,
)

fun guideRows(inputs: GuideRowInputs): List<GuideRowModel> {
    val byGuideId = inputs.programmes.groupBy { it.channelId }
    return inputs.channels.map { c ->
        GuideRowModel(
            channel = c,
            programmes = byGuideId[c.guideId].orEmpty(),
            favourite = c.key in inputs.favouriteKeys,
            playing = inputs.playingKey == c.key,
            reminderStarts = inputs.reminders[c.key].orEmpty(),
        )
    }
}

/** Moving through the guide builds nothing here: it changes what has focus, not the rows. */
@Composable
fun rememberGuideRows(inputs: GuideRowInputs, build: (GuideRowInputs) -> List<GuideRowModel> = ::guideRows): List<GuideRowModel> =
    remember(inputs.channels, inputs.programmes, inputs.favouriteKeys, inputs.reminders, inputs.playingKey) { build(inputs) }
