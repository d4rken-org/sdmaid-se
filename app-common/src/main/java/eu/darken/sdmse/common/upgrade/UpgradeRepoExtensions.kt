package eu.darken.sdmse.common.upgrade

import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.asLog
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val TAG = logTag("Upgrade", "Repo", "Extensions")

suspend fun UpgradeRepo.isPro(): Boolean = upgradeInfo.first().isPro

/**
 * Whether the entitlement lookup answered and found no Pro. Unknown, loading, unanswered and failed
 * lookups are not a confirmed "no": every Pro gate applies the free default only when this is true,
 * because a paying user losing a feature is worse than a free user rarely getting one.
 */
val UpgradeRepo.Info.isConfirmedFree: Boolean
    get() = !isPro && isSettled && error == null && (this as? UpgradeRepo.MaybeUnanswered)?.isAnswered != false

/** Pro as every gate sees it: anything but a confirmed "no" ([isConfirmedFree]). */
val UpgradeRepo.Info.hasProAccess: Boolean
    get() = !isConfirmedFree

/**
 * Pro check for backend safety-net gates (e.g. a tool's task-submit boundary).
 *
 * - Returns `true` at once when the user is Pro, or when billing settled without a confirmed answer
 *   (lookup failed or the store never answered).
 * - Otherwise nudges a billing [UpgradeRepo.refresh] and waits for a Pro state to appear. This
 *   rescues a genuine Pro user from the GPlay cold-start race, where [UpgradeRepo.upgradeInfo]
 *   reports non-Pro until the billing connection settles. [timeout] is the budget for the WHOLE
 *   reconciliation (refresh round-trip plus wait), so a Play call that hangs can't stretch the gate
 *   past it.
 * - Only denies when the state after that window is a confirmed "no" ([isConfirmedFree]); an
 *   unsettled state, an error and any exception all allow.
 *
 * The FOSS flavor reads from a synchronous cache, so the fast path resolves immediately there.
 */
suspend fun UpgradeRepo.isProSettled(timeout: Duration = 5.seconds): Boolean = try {
    val initial = upgradeInfo.first()
    if (initial.isPro || (initial.isSettled && !initial.isConfirmedFree)) {
        true
    } else {
        // One budget for the WHOLE reconciliation: refresh + wait. Waiting only for isPro (not
        // isSettled) is deliberate — replayed emissions are already settled, so a settled-predicate
        // would return the stale pre-refresh state instead of the refresh outcome.
        val proAppeared = withTimeoutOrNull(timeout) {
            refresh()
            upgradeInfo.first { it.isPro }
            true
        } == true
        // Full window elapsed after the refresh started — the pipeline has caught up by now.
        proAppeared || upgradeInfo.first().hasProAccess
    }
} catch (e: CancellationException) {
    // A cancelled caller must not continue down the Pro path via the fail-open below.
    throw e
} catch (e: Exception) {
    log(TAG, WARN) { "isProSettled() failed, failing open (allowing): ${e.asLog()}" }
    true
}

/**
 * Pro check for UI gates: tap handlers that route between a gated action and the upgrade screen.
 *
 * Resolves immediately once billing has settled: Pro and failed or unanswered lookups allow, a
 * confirmed "no" ([isConfirmedFree]) routes to the upgrade screen, so it stays snappy for free users
 * (unlike [isProSettled], whose non-Pro path always waits out its timeout). Only while billing is
 * still connecting (GPlay cold start or reconnect, where [UpgradeRepo.upgradeInfo] reports non-Pro
 * even for paying users) does it wait, up to [timeout], for the first settled Info, and it allows
 * when none arrives. Every decision reads one Info emission, so a settle signal can never pair with
 * stale ownership.
 */
suspend fun UpgradeRepo.isProForUi(timeout: Duration = 3.seconds): Boolean = try {
    val current = upgradeInfo.first()
    if (current.isPro || current.isSettled) {
        current.hasProAccess
    } else {
        val settled = withTimeoutOrNull(timeout) { upgradeInfo.first { it.isSettled } }
        settled?.hasProAccess ?: true
    }
} catch (e: CancellationException) {
    // A cancelled caller must not continue down the Pro path via the fail-open below.
    throw e
} catch (e: Exception) {
    log(TAG, WARN) { "isProForUi() failed, failing open (allowing): ${e.asLog()}" }
    true
}
