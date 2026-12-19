package eu.darken.sdmse.common.upgrade

import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.asLog
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

private val TAG = logTag("Upgrade", "Repo", "Extensions")

internal val FIRST_ANSWER_TIMEOUT = 2.seconds

/**
 * The Pro check for every runtime gate. [UpgradeRepo.Info.isPro] already carries the whole rule,
 * grace for an install with recent Pro history included, so this only bounds the wait for a repo
 * that hasn't answered at all: no answer, like a failed read, is free.
 */
suspend fun UpgradeRepo.hasProAccess(): Boolean = try {
    withTimeoutOrNull(FIRST_ANSWER_TIMEOUT) { upgradeInfo.first() }?.isPro ?: false
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    log(TAG, WARN) { "hasProAccess() failed, denying: ${e.asLog()}" }
    false
}
