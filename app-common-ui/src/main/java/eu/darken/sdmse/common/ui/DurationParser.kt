package eu.darken.sdmse.common.ui

import android.content.Context
import eu.darken.sdmse.common.R
import eu.darken.sdmse.common.getQuantityString2
import java.time.Duration
import kotlin.math.roundToLong
import kotlin.reflect.KFunction1

class DurationParser(private val context: Context) {


    private val ageSplitRegex = Regex(
        """\s*(\d+(?:[.,]\d+)?)\s*([^\d\s]+)""",
        RegexOption.IGNORE_CASE
    )

    private val units: List<Pair<Int, KFunction1<Long, Duration?>>> = listOf(
        R.plurals.general_age_hours to Duration::ofHours,
        R.plurals.general_age_days to Duration::ofDays,
    )

    private val allLabels: List<Pair<Set<String>, KFunction1<Long, Duration?>>> by lazy {
        units.map { (res, toDuration) ->
            val labels = SAMPLE_QUANTITIES
                .map { context.getQuantityString2(res, it).filterNot { c -> c.isDigit() }.trim().lowercase() }
                .toSet()
            labels to toDuration
        }
    }

    fun parse(input: String): Duration? {
        val normalizedInput = input.trim()
        val match = ageSplitRegex.matchEntire(normalizedInput) ?: return null
        val (valueRaw, unitRaw) = match.destructured

        val value = valueRaw
            .replace(',', '.')
            .toDoubleOrNull()
            ?.roundToLong() ?: return null

        val unit = unitRaw.lowercase()

        // Exact form, then the typed number's own form, then any form: inputs accepted before keep their meaning
        val toDuration = allLabels.firstOrNull { (labels, _) -> unit in labels }?.second
            ?: units.firstOrNull { (res, _) ->
                context.getQuantityString2(res, value.toInt()).lowercase().contains(unit)
            }?.second
            ?: allLabels.firstOrNull { (labels, _) -> labels.any { it.contains(unit) } }?.second
            ?: return null

        return toDuration(value)
    }

    companion object {
        // fr/es/it/pt select the "many" form only for large round numbers such as 1,000,000
        private val SAMPLE_QUANTITIES = (0..199) + 1_000_000
    }
}
