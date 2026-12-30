package eu.darken.sdmse.common

import androidx.annotation.StringRes
import eu.darken.sdmse.common.occasion.Occasions.Period
import kotlin.random.Random

/** During an occasion, slogans come only from its own pool. */
@StringRes
fun pickSlogan(occasion: Period, random: Random): Int =
    seasonalSlogans(occasion).ifEmpty { generalSlogans }.random(random)

internal val generalSlogans = listOf(
    R.string.slogan_message_0,
    R.string.slogan_message_1,
    R.string.slogan_message_2,
    R.string.slogan_message_3,
    R.string.slogan_message_4,
    R.string.slogan_message_5,
    R.string.slogan_message_6,
    R.string.slogan_message_7,
    R.string.slogan_message_8,
)

internal fun seasonalSlogans(occasion: Period): List<Int> = when (occasion) {
    Period.HALLOWEEN -> listOf(R.string.slogan_halloween_message_0, R.string.slogan_halloween_message_1)
    Period.ST_PATRICKS -> listOf(R.string.slogan_stpatricks_message_0, R.string.slogan_stpatricks_message_1)
    Period.APRIL_FOOLS -> listOf(R.string.slogan_aprilfools_message_0, R.string.slogan_aprilfools_message_1)
    Period.OKTOBERFEST -> listOf(R.string.slogan_oktoberfest_message_0, R.string.slogan_oktoberfest_message_1)
    Period.XMAS -> listOf(R.string.slogan_xmas_message_0, R.string.slogan_xmas_message_1)
    Period.NEW_YEAR -> listOf(R.string.slogan_newyear_message_0)
    Period.NONE -> emptyList()
}
