package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import eu.darken.sdmse.common.debug.logging.Logging.Priority.INFO
import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.log
import kotlinx.coroutines.CancellationException

internal class WalkOps(
    /** Input focus to the header anchor, confirmed. */
    val bootstrap: suspend () -> Boolean,
    val send: suspend (DpadKey) -> Boolean,
    /** Where input focus sits now; a reading a step decides on. */
    val read: suspend () -> Landing,
    /** Where input focus sits now, for the polls that time a key; logs nothing. */
    val peek: suspend () -> Landing,
    val pause: suspend (ms: Long) -> Unit,
    val clockMs: () -> Long,
    val onStep: (label: String, step: WalkStep) -> Unit = { _, _ -> },
)

internal data class PillWalk(val down: List<WalkStep>, val horizontal: List<WalkStep>)

/**
 * One key, then the readings it lands on. No further key goes out meanwhile.
 *
 * A key that isn't [readFocus]ed only paces input for [RIGHT_PACE_MS]; the next reading sees where it went. DOWN
 * reads every [DOWN_WAIT_MS] until two readings in a row agree, at most [MAX_STEP_READS]. Any other key reads twice,
 * [sideWaitMs] apart, and is unsettled unless both agree. An unsettled step lands on its last reading. Polls in
 * between record when focus first moved away from where it sat before the key ([WalkStep.movedAfterMs]).
 *
 * ```
 * DOWN: ANCHOR, UNREPORTED, UNREPORTED -> UNREPORTED, settled (CASE-526: focus took over 200 ms to move)
 * DOWN: ANCHOR, ANCHOR                 -> ANCHOR, settled
 * DOWN: ANCHOR, UNREPORTED, ANCHOR, …  -> unsettled
 * LEFT: ABOVE_ANCHOR, ABOVE_ANCHOR     -> ABOVE_ANCHOR, settled
 * LEFT: UNREPORTED, ABOVE_ANCHOR       -> unsettled
 * ```
 */
private suspend fun WalkOps.step(
    key: DpadKey,
    label: String,
    readFocus: Boolean = key != DpadKey.RIGHT,
    sideWaitMs: Long = SIDE_WAIT_MS,
): WalkStep {
    if (!readFocus) {
        val sent = send(key)
        pause(RIGHT_PACE_MS)
        return WalkStep(key = key, dispatched = sent, landing = null, reads = 0).also { onStep(label, it) }
    }

    val from = peekOrNull()
    val start = clockMs()
    val sent = send(key)
    var movedAfterMs: Long? = null
    fun observe(now: Landing?) {
        if (movedAfterMs == null && from != null && now != null && now != from) movedAfterMs = clockMs() - start
    }

    suspend fun readAfter(waitMs: Long): Landing {
        val end = clockMs() + waitMs
        while (clockMs() < end) {
            pause(POLL_MS)
            if (movedAfterMs == null) observe(peekOrNull())
        }
        return read().also { observe(it) }
    }

    val wait = if (key == DpadKey.DOWN) DOWN_WAIT_MS else sideWaitMs
    val maxReads = if (key == DpadKey.DOWN) MAX_STEP_READS else 2
    var previous = readAfter(wait)
    var reads = 1
    var settled = false
    while (reads < maxReads) {
        val current = readAfter(wait)
        reads++
        if (current == previous) {
            settled = true
            break
        }
        previous = current
    }
    return WalkStep(key, sent, previous, settled, reads, from = from, movedAfterMs = movedAfterMs)
        .also { onStep(label, it) }
}

/** A poll that fails records nothing; only decision reads may end a step. */
private suspend fun WalkOps.peekOrNull(): Landing? = try {
    peek()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

/**
 * From the header anchor, DOWN until focus reaches the bar or leaves the list, then RIGHT, RIGHT, LEFT, LEFT
 * from there. Expects input focus on the anchor.
 */
internal suspend fun walkPill(ops: WalkOps, maxDown: Int = MAX_DOWN): PillWalk {
    val down = mutableListOf<WalkStep>()
    for (i in 1..maxDown) {
        val step = ops.step(DpadKey.DOWN, "down $i")
        down.add(step)
        val stop = !step.dispatched ||
            step.landing in BAR_LANDINGS ||
            step.landing in setOf(Landing.FOREIGN, Landing.ELSEWHERE, Landing.ABOVE_ANCHOR) ||
            (step.landing == Landing.ANCHOR && down.getOrNull(down.size - 2)?.landing == Landing.ANCHOR)
        if (stop) break
    }

    val horizontal = mutableListOf<WalkStep>()
    val entry = down.lastOrNull()?.landing
    if (entry in BAR_LANDINGS) {
        for ((i, key) in PILL_FINGERPRINT.map { it.first }.withIndex()) {
            // A bar that reports focus shows where RIGHT went; inside a hidden pill there's nothing to read.
            val readFocus = key != DpadKey.RIGHT || entry != Landing.UNREPORTED
            val step = ops.step(key, "horizontal ${i + 1}", readFocus, EXPLORE_SIDE_WAIT_MS)
            horizontal.add(step)
            if (step.landing == Landing.FOREIGN) break
        }
    }
    return PillWalk(down, horizontal)
}

/** The keys a replay actually sent, and why it stopped short, null if it reached the route's end. */
internal data class RouteReplay(val sent: List<DpadKey>, val failure: String?) {
    val ok: Boolean get() = failure == null
}

/**
 * Focus back to the anchor, then the [route].
 *
 * An adaptive route sends one DOWN at a time and stops once focus settles on [Landing.UNREPORTED]; focus
 * settled on the anchor or a list row ([PILL_APPROACH]) allows another DOWN, up to [PillRoute.downs]. Each tail
 * key that is read, every key but RIGHT and always the last one, must then land on [PillRoute.expected]. Any other
 * landing, readings that never agree, or an undispatched key end the replay without a further key. A fixed route
 * sends its keys without reading focus.
 *
 * ```
 * downs=2: DOWN ANCHOR, DOWN UNREPORTED, RIGHT, RIGHT -> ok
 * downs=2: DOWN UNREPORTED, RIGHT, RIGHT              -> ok, one DOWN sent
 * downs=1: DOWN ANCHOR                                -> failure, no bar entry
 * downs=2: DOWN unsettled                             -> failure, no second DOWN
 * ```
 */
internal suspend fun replayRoute(ops: WalkOps, route: PillRoute): RouteReplay {
    val sent = mutableListOf<DpadKey>()
    fun failed(reason: String) = RouteReplay(sent.toList(), reason)

    if (!ops.bootstrap()) return failed("anchor focus not confirmed")

    if (!route.adaptive) {
        for (key in route.keys) {
            val dispatched = ops.send(key)
            sent.add(key)
            ops.pause(FIXED_KEY_WAIT_MS)
            if (!dispatched) return failed("$key not dispatched")
        }
        return RouteReplay(sent.toList(), null)
    }

    var entered = false
    for (i in 1..route.downs) {
        val step = ops.step(DpadKey.DOWN, "replay down $i")
        sent.add(DpadKey.DOWN)
        when {
            !step.dispatched -> return failed("DOWN $i not dispatched")
            !step.settled -> return failed("DOWN $i readings never agreed")
            step.landing == Landing.UNREPORTED -> {
                entered = true
                break
            }

            step.landing !in PILL_APPROACH -> return failed("DOWN $i landed on ${step.landing}")
        }
    }
    if (!entered) return failed("focus not in the bar after ${route.downs} DOWN")

    for ((i, key) in route.tail.withIndex()) {
        val last = i == route.tail.lastIndex
        val step = ops.step(key, "replay tail ${i + 1}", readFocus = key != DpadKey.RIGHT || last)
        sent.add(key)
        when {
            !step.dispatched -> return failed("$key not dispatched")
            !step.settled -> return failed("$key readings never agreed")
            step.landing != null && step.landing != route.expected -> return failed("$key landed on ${step.landing}")
        }
    }
    return RouteReplay(sent.toList(), null)
}

/** Storage pages that share a route: apps with a manage-space activity get "Manage space" as the left button. */
internal data class RouteLayout(val manageSpace: Boolean)

/**
 * Presses with the route an earlier app of the same [layout] taught, else explores this app first. A cached route
 * whose replay doesn't land ([PressOutcome.ROUTE_FAILED], no key pressed) leads to one exploration of this app.
 * A standard route found by exploring replaces the cached one; a route past list rows
 * ([PillRoute.viaListRows]) is used for this app only and leaves the cache as it is. No route ends the app as
 * [PressOutcome.NO_ROUTE], and a cached route that failed is then dropped. So is a cached route whose press went out
 * but didn't verify, or was interrupted.
 */
internal suspend fun pressWithRouteCache(
    tag: String,
    layout: RouteLayout,
    state: OneUIHiddenBarState,
    explore: suspend () -> PillRoute?,
    press: suspend (PillRoute) -> PressOutcome,
): PressOutcome {
    suspend fun pressAs(route: PillRoute, stored: PillRoute?): PressOutcome {
        val outcome = try {
            press(route)
        } catch (e: Throwable) {
            stored?.let { state.dropRoute(layout, it) }
            throw e
        }
        if (stored != null && outcome in DOUBTFUL_OUTCOMES) {
            log(tag, WARN) { "OneUI probe: press outcome=$outcome, forgetting $stored for $layout" }
            state.dropRoute(layout, stored)
        }
        return outcome
    }

    val cached = state.cachedRoute(layout)
    if (cached != null) {
        val checked = cached.withButtonCheck()
        log(tag, INFO) { "OneUI probe: reusing cached $cached as $checked for $layout, no exploration" }
        val outcome = pressAs(checked, cached)
        if (outcome != PressOutcome.ROUTE_FAILED) return outcome
        log(tag, WARN) { "OneUI probe: cached route failed for $layout, exploring this app" }
    }
    val route = explore()
    if (route == null) {
        if (cached != null) state.dropRoute(layout, cached)
        log(tag, WARN) { "OneUI probe: no route for this app, ending it without a press" }
        return PressOutcome.NO_ROUTE
    }
    if (route.viaListRows) {
        log(tag, INFO) { "OneUI probe: $route passes list rows, used for this app only" }
        return press(route)
    }
    state.storeRoute(layout, route)
    return pressAs(route, route)
}

/** CENTER went out and the clear isn't verified. */
private val DOUBTFUL_OUTCOMES = setOf(
    PressOutcome.UNVERIFIED,
    PressOutcome.WRONG_BUTTON,
    PressOutcome.NO_EFFECT,
)

/**
 * A cached route skips the walk that proved the bar has two buttons, so its replay proves it on the way: from the
 * left button, RIGHT moves to the right one, LEFT must stay in the bar, then RIGHT twice ends on the right button.
 * On a one-button bar that LEFT leaves the bar for the up button and the replay fails. Ending on two RIGHTs keeps
 * one swallowed RIGHT harmless. Routes whose bar reports focus are returned as they are.
 *
 * ```
 * two buttons: [Clear data] -RIGHT-> [Clear cache] -LEFT-> [Clear data] -RIGHT-> -RIGHT-> [Clear cache]
 * one button:  [Clear data] -RIGHT-> [Clear data]  -LEFT-> up button (ABOVE_ANCHOR), replay fails
 * ```
 */
internal fun PillRoute.withButtonCheck(): PillRoute =
    if (adaptive && expected == Landing.UNREPORTED) copy(tail = BUTTON_CHECK_TAIL) else this

private val BUTTON_CHECK_TAIL = listOf(DpadKey.RIGHT, DpadKey.LEFT, DpadKey.RIGHT, DpadKey.RIGHT)

private const val MAX_DOWN = 8
private const val MAX_STEP_READS = 5

// Empirical, from Android 17 Pixels and a motorola, not a One UI guarantee: the commit message has the numbers.
internal const val DOWN_WAIT_MS = 200L
internal const val SIDE_WAIT_MS = 110L

// The walk's LEFTs decide a route later apps of the layout normally reuse, and walks are rare: they keep the old margin.
internal const val EXPLORE_SIDE_WAIT_MS = 200L
internal const val RIGHT_PACE_MS = 80L
internal const val POLL_MS = 10L
private const val FIXED_KEY_WAIT_MS = 200L
