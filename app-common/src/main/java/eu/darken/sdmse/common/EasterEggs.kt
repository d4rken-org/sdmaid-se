package eu.darken.sdmse.common

import android.content.Context
import androidx.annotation.StringRes
import eu.darken.sdmse.common.ca.CaString
import eu.darken.sdmse.common.occasion.OccasionSource
import eu.darken.sdmse.common.occasion.Occasions.Period
import kotlin.random.Random

/** During an occasion, half the draws come from its own lines. */
@StringRes
fun easterEggProgressMsg(occasion: Period, random: Random): Int {
    val seasonal = seasonalEggs(occasion)
    if (seasonal.isNotEmpty() && random.nextBoolean()) return seasonal.random(random)
    return generalEggs.random(random)
}

/** A loading-line placeholder. Each [get] draws a new line for the current occasion. */
object LoadingEggText : CaString {
    override fun get(context: Context): String =
        context.getString(easterEggProgressMsg(OccasionSource.state.value, Random))

    override fun toString(): String = "LoadingEggText"
}

internal val generalEggs = listOf(
    R.string.general_progress_loading_egg_0,
    R.string.general_progress_loading_egg_1,
    R.string.general_progress_loading_egg_2,
    R.string.general_progress_loading_egg_3,
    R.string.general_progress_loading_egg_4,
    R.string.general_progress_loading_egg_5,
    R.string.general_progress_loading_egg_6,
    R.string.general_progress_loading_egg_7,
    R.string.general_progress_loading_egg_8,
    R.string.general_progress_loading_egg_9,
    R.string.general_progress_loading_egg_10,
    R.string.general_progress_loading_egg_11,
    R.string.general_progress_loading_egg_12,
    R.string.general_progress_loading_egg_13,
)

internal fun seasonalEggs(occasion: Period): List<Int> = when (occasion) {
    Period.HALLOWEEN -> listOf(
        R.string.general_progress_loading_egg_halloween_0,
        R.string.general_progress_loading_egg_halloween_1,
        R.string.general_progress_loading_egg_halloween_2,
        R.string.general_progress_loading_egg_halloween_3,
    )

    Period.ST_PATRICKS -> listOf(
        R.string.general_progress_loading_egg_stpatricks_0,
        R.string.general_progress_loading_egg_stpatricks_1,
        R.string.general_progress_loading_egg_stpatricks_2,
    )

    Period.APRIL_FOOLS -> listOf(
        R.string.general_progress_loading_egg_aprilfools_0,
        R.string.general_progress_loading_egg_aprilfools_1,
    )

    Period.OKTOBERFEST -> listOf(
        R.string.general_progress_loading_egg_oktoberfest_0,
    )

    Period.XMAS -> listOf(
        R.string.general_progress_loading_egg_xmas_0,
        R.string.general_progress_loading_egg_xmas_1,
        R.string.general_progress_loading_egg_xmas_2,
        R.string.general_progress_loading_egg_xmas_3,
    )

    Period.NEW_YEAR -> listOf(
        R.string.general_progress_loading_egg_newyear_0,
        R.string.general_progress_loading_egg_newyear_1,
        R.string.general_progress_loading_egg_newyear_2,
        R.string.general_progress_loading_egg_newyear_3,
    )

    Period.NONE -> emptyList()
}
