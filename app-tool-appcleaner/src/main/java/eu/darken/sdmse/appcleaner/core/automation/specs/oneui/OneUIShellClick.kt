package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import eu.darken.sdmse.appcleaner.core.automation.specs.BASELINE_READ_TIMEOUT_MS
import eu.darken.sdmse.appcleaner.core.automation.specs.CacheStats
import eu.darken.sdmse.appcleaner.core.automation.specs.CacheStatsReader
import eu.darken.sdmse.appcleaner.core.automation.specs.awaitCacheDrop
import eu.darken.sdmse.appcleaner.core.automation.specs.clickClearCache
import eu.darken.sdmse.appcleaner.core.automation.specs.isClearedFrom
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.stepper.StepContext
import eu.darken.sdmse.automation.core.common.stepper.findClickableParent
import eu.darken.sdmse.automation.core.common.tree.ShellMissBudget
import eu.darken.sdmse.common.debug.Bugs
import eu.darken.sdmse.common.debug.logging.Logging.Priority.INFO
import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.pkgs.features.Installed
import kotlin.time.TimeSource

/**
 * Clicks a Clear cache [candidate] from the shell tree and counts the click only once the cache bytes dropped.
 */
internal suspend fun StepContext.clickClearCacheViaShell(
    candidate: ACSNodeInfo,
    pkg: Installed,
    cacheStats: CacheStatsReader,
    budget: ShellMissBudget,
): Boolean {
    if (!budget.canTry()) {
        log(tag, INFO) { "Shell: budget exhausted after lookup, skipping shell click, budget=$budget" }
        return false
    }
    log(tag, INFO) { "Shell: Clear cache candidate $candidate" }
    val baseline = cacheStats.read(BASELINE_READ_TIMEOUT_MS)
    if (baseline !is CacheStats.Positive) {
        budget.recordFailure()
        log(tag, INFO) { "Shell: no positive baseline ($baseline), skipping shell click, budget=$budget" }
        return false
    }
    log(tag, INFO) { "Shell: baseline=${baseline.bytes}" }

    val start = TimeSource.Monotonic.markNow()
    try {
        val target = if (candidate.isClickable) candidate else findClickableParent(node = candidate)
        if (target == null) {
            budget.recordFailure()
            log(tag, WARN) { "Shell: no clickable target for $candidate, budget=$budget" }
            return false
        }
        if (Bugs.isDryRun) return clickClearCache(isDryRun = true, pkg = pkg, node = target)

        val clicked = clickClearCache(isDryRun = false, pkg = pkg, node = target)
        log(tag, INFO) { "Shell: click result=$clicked on $target" }
        if (!clicked) {
            budget.recordFailure()
            log(tag, WARN) { "Shell: click not delivered, budget=$budget" }
            return false
        }

        val cleared = awaitCacheDrop(
            source = "shell",
            reader = cacheStats,
            baseline = baseline,
            isDrop = { it.isClearedFrom(baseline) },
        )
        if (cleared) {
            log(tag, INFO) { "Shell click verified, cache cleared from ${baseline.bytes}" }
            return true
        }
        budget.exhaust()
        log(tag, WARN) { "Shell click not verified, no cache drop, budget=$budget" }
        return false
    } finally {
        budget.charge(start.elapsedNow().inWholeMilliseconds)
    }
}
