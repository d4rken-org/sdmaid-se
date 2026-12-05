package eu.darken.sdmse.appcleaner.core.automation.specs

import eu.darken.sdmse.automation.core.common.stepper.StepContext
import eu.darken.sdmse.common.debug.logging.Logging.Priority.INFO
import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.log
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

internal const val BASELINE_READ_TIMEOUT_MS = 2_000L

// StorageStats lag a clear: two reads 500ms apart can both still show the old size. The long
// window is for the clicks most likely to hit "Clear cache".
internal const val STATS_POLL_DELAY_MS = 250L
internal const val STATS_POLL_READ_TIMEOUT_MS = 250L
internal const val STATS_LONG_POLLS = 16

/**
 * Polls [reader] up to [polls] times, true once a read passes [isDrop] (by default: below [baseline])
 * or [extraDrop] reports a drop.
 * [pageCheck] runs first on every poll and ends the wait with false when it rejects the window.
 */
internal suspend fun StepContext.awaitCacheDrop(
    source: String,
    reader: CacheStatsReader,
    baseline: CacheStats.Positive,
    polls: Int = STATS_LONG_POLLS,
    pageCheck: (suspend (poll: Int) -> Boolean)? = null,
    extraDrop: (suspend (poll: Int) -> Boolean)? = null,
    isDrop: (CacheStats) -> Boolean = { it.isBelow(baseline) },
): Boolean {
    val windowMs = polls * STATS_POLL_DELAY_MS + STATS_POLL_READ_TIMEOUT_MS
    val dropped = withTimeoutOrNull(windowMs) {
        for (poll in 1..polls) {
            delay(STATS_POLL_DELAY_MS)
            val now = reader.read(STATS_POLL_READ_TIMEOUT_MS)
            log(tag, INFO) { "CacheStats[$source]: baseline=${baseline.bytes}, now=$now (poll $poll/$polls)" }
            if (pageCheck != null && !pageCheck(poll)) return@withTimeoutOrNull false
            if (isDrop(now)) return@withTimeoutOrNull true
            if (extraDrop != null && extraDrop(poll)) return@withTimeoutOrNull true
        }
        false
    }
    if (dropped == null) log(tag, WARN) { "CacheStats[$source]: no drop within ${windowMs}ms" }
    return dropped == true
}
