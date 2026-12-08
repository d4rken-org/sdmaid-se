package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import eu.darken.sdmse.appcleaner.core.automation.specs.CacheStats
import eu.darken.sdmse.automation.core.errors.StepAbortException
import eu.darken.sdmse.common.debug.logging.Logging.Priority.ERROR
import eu.darken.sdmse.common.debug.logging.Logging.Priority.INFO
import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal enum class PressOutcome {
    /**
     * A substantial cache drop (see [cacheDropped]) was observed and the storage page was in front at every check of
     * the validation window: all its polls, or [CONFIRM_POLLS] in a row that confirmed the clear.
     */
    CLEARED,
    ALREADY_EMPTY,
    DRY_RUN,

    /** No key was pressed. */
    SKIPPED,

    /** No key was pressed: the route's replay didn't reach the expected landing. */
    ROUTE_FAILED,

    /** No key was pressed: exploring found no route. The app ends at once instead of waiting for the timeouts. */
    NO_ROUTE,

    /**
     * The press replaced the storage page: "Clear data" opens its confirmation dialog (CASE-562 screenshot, One UI
     * 9.5), "Manage space" the app's own screen. BACK cancels it.
     */
    WRONG_BUTTON,
    NO_EFFECT,

    /**
     * The cache dropped, but the validation window was cut short, its final read contradicted an early stop, or no
     * read after the press showed the Data row. Also: the window in front stayed unreadable.
     */
    UNVERIFIED,
}

/** What is in front after the press. */
internal enum class FrontWindow {
    STORAGE_PAGE,

    /** A readable window that isn't the storage page, e.g. the "Clear data" dialog. */
    REPLACED,
    UNAVAILABLE,
}

private fun CacheStats.droppedFrom(baseline: CacheStats.Positive): Boolean = when (this) {
    CacheStats.Unavailable -> false
    CacheStats.Zero -> true
    is CacheStats.Positive -> cacheDropped(baseline.bytes, bytes)
}

private fun CacheStats.decreasedFrom(baseline: CacheStats.Positive): Boolean = when (this) {
    CacheStats.Unavailable -> false
    CacheStats.Zero -> true
    is CacheStats.Positive -> bytes < baseline.bytes
}

internal fun PressOutcome.toStepResult(installId: String): Boolean = when (this) {
    PressOutcome.CLEARED -> true
    PressOutcome.ALREADY_EMPTY -> throw StepAbortException(
        "Cache is already empty for $installId",
        treatAsSuccess = true,
    )

    else -> throw StepAbortException("OneUI hidden bar press $this for $installId", replayable = false)
}

/** The Cache and Data row sizes, read from one window snapshot, and what that snapshot showed. */
internal data class StorageRows(
    val cache: Long?,
    val data: Long?,
    val front: FrontWindow = FrontWindow.STORAGE_PAGE,
)

internal class PressOps(
    /** Where input focus sits now. */
    val readLanding: suspend () -> Landing,
    /** Focus to the anchor, then the route. False if the replay stopped short. */
    val replayRoute: suspend () -> Boolean,
    /** Before the press: the storage page with its empty bar. */
    val pageIntact: suspend () -> Boolean,
    /** After the press: the storage page, whether or not the bar now exposes its buttons, or what replaced it. */
    val frontWindow: suspend () -> FrontWindow,
    val readRows: suspend () -> StorageRows,
    val readCacheStats: suspend () -> CacheStats,
    /** Time left in the step attempt, null if unbounded. */
    val timeLeftMs: () -> Long?,
    val center: suspend () -> Boolean,
    val back: suspend () -> Boolean,
    /** What the window in front shows, for the log. */
    val describeWindow: suspend () -> String = { "" },
)

/**
 * One DPAD_CENTER on the bar position [expected] that a walk picked, for the app [key].
 *
 * The press is claimed in [state] before the key goes out. Any outcome but [PressOutcome.CLEARED], an exception or
 * a cancellation included, then closes the latch for every app of the clean; [PressOutcome.WRONG_BUTTON] closes it
 * for the process.
 *
 * A wrong press shows as the storage page being replaced. The Data row doesn't tell the buttons apart: clearing
 * the cache can shrink it too (CASE-557, TVING: 40.39 MB to 16.06 MB with the Cache row at 0 B). The validation
 * window ends early once [confirmPolls] polls in a row show the Cache row at 0 B and the same Data row value; a final
 * read that doesn't repeat them leaves the clear unverified.
 */
internal suspend fun pressHiddenClearCache(
    tag: String,
    key: String,
    expected: Landing,
    state: OneUIHiddenBarState,
    dryRun: Boolean,
    ops: PressOps,
    polls: Int = VALIDATION_POLLS,
    pollDelayMs: Long = VALIDATION_POLL_DELAY_MS,
    confirmPolls: Int = CONFIRM_POLLS,
): PressOutcome {
    if (!state.canPress(key)) {
        log(tag, WARN) { "OneUI probe: press skipped, latch closed or already pressed for $key" }
        return PressOutcome.SKIPPED
    }

    val cacheBaseline = ops.readCacheStats()
    log(tag, INFO) { "OneUI probe: press baseline cacheStats=$cacheBaseline" }
    when (cacheBaseline) {
        CacheStats.Zero -> return PressOutcome.ALREADY_EMPTY
        CacheStats.Unavailable -> {
            log(tag, WARN) { "OneUI probe: press skipped, no cache baseline to verify against" }
            return PressOutcome.SKIPPED
        }

        is CacheStats.Positive -> Unit
    }
    val baselineRows = ops.readRows()
    if (baselineRows.front != FrontWindow.STORAGE_PAGE) {
        log(tag, WARN) { "OneUI probe: press skipped, the storage page isn't in front (${baselineRows.front})" }
        return PressOutcome.SKIPPED
    }
    val dataBaseline = baselineRows.data
    if (dataBaseline == null) {
        log(tag, WARN) { "OneUI probe: press skipped, the Data row is unreadable" }
        return PressOutcome.SKIPPED
    }
    val cacheRowBaseline = baselineRows.cache
    if (cacheRowBaseline == null || cacheRowBaseline <= 0L) {
        // "Clear cache" is disabled at 0, which leaves "Clear data" as the only button focus can reach.
        log(tag, WARN) { "OneUI probe: press skipped, Cache row baseline=$cacheRowBaseline" }
        return PressOutcome.SKIPPED
    }
    log(tag, INFO) { "OneUI probe: press baseline dataRow=$dataBaseline, cacheRow=$cacheRowBaseline" }

    if (!ops.replayRoute()) {
        log(tag, WARN) { "OneUI probe: press skipped, route replay failed" }
        return PressOutcome.ROUTE_FAILED
    }
    val landing = ops.readLanding()
    if (landing != expected) {
        log(tag, WARN) { "OneUI probe: press skipped, replay landed on $landing instead of $expected" }
        return PressOutcome.ROUTE_FAILED
    }
    if (!ops.pageIntact()) {
        log(tag, WARN) { "OneUI probe: press skipped, storage page changed during the replay" }
        return PressOutcome.SKIPPED
    }
    val rowsBeforePress = ops.readRows()
    if (
        rowsBeforePress.front != FrontWindow.STORAGE_PAGE ||
        rowsBeforePress.data != dataBaseline ||
        rowsBeforePress.cache != cacheRowBaseline
    ) {
        log(tag, WARN) {
            "OneUI probe: press skipped, rows moved from cache=$cacheRowBaseline data=$dataBaseline to $rowsBeforePress"
        }
        return PressOutcome.SKIPPED
    }
    val leftBeforePress = ops.timeLeftMs()
    if (leftBeforePress != null && leftBeforePress < MIN_PRESS_WINDOW_MS) {
        log(tag, WARN) { "OneUI probe: press skipped, ${leftBeforePress}ms left can't fit the validation" }
        return PressOutcome.SKIPPED
    }
    if (dryRun) {
        log(tag, INFO) { "OneUI probe: dry run, would press DPAD_CENTER on $landing" }
        return PressOutcome.DRY_RUN
    }
    if (!state.claimPress(key)) {
        log(tag, WARN) { "OneUI probe: press skipped, claim refused for $key" }
        return PressOutcome.SKIPPED
    }

    var outcome: PressOutcome? = null
    try {
        outcome = centerAndValidate(
            tag, state, landing, cacheBaseline, cacheRowBaseline, dataBaseline, ops, polls, pollDelayMs, confirmPolls,
        )
        return outcome
    } finally {
        if (outcome != PressOutcome.CLEARED) {
            val wrongButton = outcome == PressOutcome.WRONG_BUTTON
            state.closeLatch(forProcess = wrongButton)
            log(tag, WARN) {
                val scope = if (wrongButton) "process" else "clean"
                "OneUI probe: press outcome=${outcome ?: "interrupted"}, no further presses in this $scope"
            }
        }
    }
}

private suspend fun centerAndValidate(
    tag: String,
    state: OneUIHiddenBarState,
    landing: Landing,
    cacheBaseline: CacheStats.Positive,
    cacheRowBaseline: Long,
    dataBaseline: Long,
    ops: PressOps,
    polls: Int,
    pollDelayMs: Long,
    confirmPolls: Int,
): PressOutcome {
    val sent = ops.center()
    log(tag, INFO) { "OneUI probe: DPAD_CENTER dispatched=$sent on $landing" }

    var sawDrop = false
    var sawData = false
    var loggedDataDrop = false
    var completedPolls = 0
    var confirmStreak = 0
    var confirmData: Long? = null
    var steady = false
    var confirmedEarly = false

    /** An unreadable window gets a few more reads before it counts as unreadable. */
    suspend fun readableFront(): FrontWindow {
        var front = ops.frontWindow()
        repeat(UNAVAILABLE_RECHECKS) {
            if (front != FrontWindow.UNAVAILABLE) return front
            delay(pollDelayMs)
            front = ops.frontWindow()
        }
        return front
    }

    /** A single non-storage read can be a root that is being replaced, so it takes a second one. */
    suspend fun checkPage(): FrontWindow {
        val front = ops.frontWindow()
        if (front == FrontWindow.STORAGE_PAGE) return front
        delay(pollDelayMs)
        return readableFront()
    }

    suspend fun cancelWrongPress(source: String): PressOutcome {
        // Before BACK: a cancelled BACK must not lose what the page change showed.
        state.closeLatch(forProcess = true)
        log(tag, WARN) {
            "OneUI probe: [$source] the press replaced the storage page, wrong button, no further presses in this process"
        }
        val window = try {
            ops.describeWindow()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "unreadable: $e"
        }
        log(tag, WARN) { "OneUI probe: [$source] window in front: $window" }
        repeat(MAX_BACKS) { attempt ->
            when (readableFront()) {
                FrontWindow.STORAGE_PAGE -> {
                    log(tag, WARN) { "OneUI probe: [$source] the storage page is back, no BACK" }
                    return PressOutcome.WRONG_BUTTON
                }

                FrontWindow.UNAVAILABLE -> {
                    log(tag, ERROR) { "OneUI probe: [$source] the window in front stays unreadable, no BACK" }
                    return PressOutcome.WRONG_BUTTON
                }

                FrontWindow.REPLACED -> Unit
            }
            val wentBack = ops.back()
            delay(pollDelayMs)
            log(tag, WARN) { "OneUI probe: [$source] BACK ${attempt + 1} result=$wentBack" }
        }
        val front = readableFront()
        if (front != FrontWindow.STORAGE_PAGE) {
            log(tag, ERROR) { "OneUI probe: [$source] $front in front after $MAX_BACKS BACKs, not the storage page" }
        }
        return PressOutcome.WRONG_BUTTON
    }

    fun unreadable(source: String): PressOutcome {
        log(tag, WARN) { "OneUI probe: [$source] the window in front stays unreadable, the clear stays unverified" }
        return PressOutcome.UNVERIFIED
    }

    /** One look after the press: StorageStats, then the page, then its rows. Non-null when the press is decided. */
    suspend fun observe(source: String, final: Boolean): PressOutcome? {
        val stats = ops.readCacheStats()
        when (checkPage()) {
            FrontWindow.REPLACED -> return cancelWrongPress(source)
            FrontWindow.UNAVAILABLE -> return unreadable(source)
            FrontWindow.STORAGE_PAGE -> Unit
        }
        var rows = ops.readRows()
        // Rows from a window that isn't the storage page don't count: look again, and re-read the page's own rows.
        if (rows.front != FrontWindow.STORAGE_PAGE) {
            when (checkPage()) {
                FrontWindow.REPLACED -> return cancelWrongPress(source)
                FrontWindow.UNAVAILABLE -> return unreadable(source)
                FrontWindow.STORAGE_PAGE -> Unit
            }
            rows = ops.readRows().takeIf { it.front == FrontWindow.STORAGE_PAGE } ?: StorageRows(null, null)
        }
        val data = rows.data
        val rowCache = rows.cache
        if (data != null) sawData = true
        val statsDropped = stats.droppedFrom(cacheBaseline)
        val rowDropped = rowCache != null && cacheDropped(cacheRowBaseline, rowCache)
        log(tag, INFO) {
            "OneUI probe: [$source] cacheStats=$stats (dropped=$statsDropped), cacheRow=$rowCache (dropped=$rowDropped), dataRow=$data"
        }
        // StorageStats can keep a residual floor while the Cache row shows 0 B (GitHub #2917), so it isn't required.
        val candidate = rowCache == 0L && data != null
        steady = candidate && data == confirmData
        confirmStreak = when {
            !candidate -> 0
            confirmStreak == 0 || steady -> confirmStreak + 1
            else -> 1
        }
        confirmData = if (candidate) data else null
        if (statsDropped || rowDropped) {
            sawDrop = true
        } else if (stats.decreasedFrom(cacheBaseline) || (rowCache != null && rowCache < cacheRowBaseline)) {
            log(tag, INFO) { "OneUI probe: [$source] minor drop only, not counted" }
        }
        // Not this press: "Clear data" asks first and would empty the cache too.
        if (!sawDrop && !loggedDataDrop && data != null && data < dataBaseline - dataBaseline / 10) {
            loggedDataDrop = true
            log(tag, WARN) { "OneUI probe: [$source] Data row $dataBaseline -> $data without a cache drop" }
        }
        if (!final) return null
        return when {
            !sawDrop -> PressOutcome.NO_EFFECT
            !sawData -> {
                log(tag, WARN) { "OneUI probe: no read after the press showed the Data row, the clear stays unverified" }
                PressOutcome.UNVERIFIED
            }

            completedPolls < polls && !confirmedEarly -> {
                log(tag, WARN) { "OneUI probe: only $completedPolls/$polls polls completed, the clear stays unverified" }
                PressOutcome.UNVERIFIED
            }

            confirmedEarly && !steady -> {
                log(tag, WARN) { "OneUI probe: the final read contradicts the early confirmation, the clear stays unverified" }
                PressOutcome.UNVERIFIED
            }

            else -> PressOutcome.CLEARED
        }
    }

    for (poll in 1..polls) {
        val left = ops.timeLeftMs()
        if (left != null && left < POST_PRESS_RESERVE_MS) {
            log(tag, WARN) { "OneUI probe: ${left}ms left, ending the polls early" }
            break
        }
        delay(pollDelayMs)
        observe("poll $poll/$polls", final = false)?.let { return it }
        completedPolls++
        if (confirmStreak >= confirmPolls) {
            log(tag, INFO) { "OneUI probe: $confirmStreak polls in a row confirm the clear, ending the window after poll $poll" }
            confirmedEarly = poll < polls
            break
        }
    }
    return checkNotNull(observe("final", final = true))
}

internal const val VALIDATION_POLLS = 16
internal const val VALIDATION_POLL_DELAY_MS = 250L
internal const val CONFIRM_POLLS = 3
internal const val MIN_PRESS_WINDOW_MS = 7_000L
internal const val POST_PRESS_RESERVE_MS = 2_000L
private const val UNAVAILABLE_RECHECKS = 3
private const val MAX_BACKS = 2
