package eu.darken.sdmse.common.occasion

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.temporal.TemporalAdjusters

object Occasions {

    /** Stable names for the debug occasion override. */
    enum class Period {
        HALLOWEEN,
        ST_PATRICKS,
        APRIL_FOOLS,
        OKTOBERFEST,
        XMAS,
        NEW_YEAR,
        NONE,
    }

    fun current(today: LocalDate): Period {
        val month = today.month
        val day = today.dayOfMonth
        return when {
            month == Month.OCTOBER && day >= 24 -> Period.HALLOWEEN
            month == Month.MARCH && day == 17 -> Period.ST_PATRICKS
            month == Month.APRIL && day == 1 -> Period.APRIL_FOOLS
            month == Month.SEPTEMBER && isOktoberfest(today) -> Period.OKTOBERFEST
            month == Month.DECEMBER && day in 21..27 -> Period.XMAS
            month == Month.DECEMBER && day >= 28 -> Period.NEW_YEAR
            month == Month.JANUARY && day == 1 -> Period.NEW_YEAR
            else -> Period.NONE
        }
    }

    // Saturday to Monday, two weeks after the first Saturday of September.
    private fun isOktoberfest(today: LocalDate): Boolean {
        val start = LocalDate.of(today.year, Month.SEPTEMBER, 1)
            .with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
            .plusWeeks(2)
        return today in start..start.plusDays(2)
    }

    /** `" halloween\n"` -> [Period.HALLOWEEN], `"NONE"` -> [Period.NONE], blank or unknown -> null. */
    fun parseOverride(raw: String?): Period? {
        val name = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return Period.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }

    fun resolve(pinned: Period?, override: Period?, today: LocalDate): Period = pinned ?: override ?: current(today)
}
