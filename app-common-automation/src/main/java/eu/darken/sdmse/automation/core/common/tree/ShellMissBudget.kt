package eu.darken.sdmse.automation.core.common.tree

/**
 * Caps how much a run spends on shell tree lookups that keep missing.
 * Not thread-safe, meant to be used from a single coroutine.
 */
class ShellMissBudget(
    val maxFailures: Int = 3,
    val maxTotalMs: Long = 2500,
) {
    var failures: Int = 0
        private set
    var chargedMs: Long = 0
        private set
    var exhausted: Boolean = false
        private set

    fun canTry(): Boolean = !exhausted && failures < maxFailures && chargedMs < maxTotalMs

    fun recordFailure() {
        failures++
    }

    fun charge(elapsedMs: Long) {
        chargedMs += elapsedMs
    }

    /** No further tries for the rest of this budget's life, whatever is left of it. */
    fun exhaust() {
        exhausted = true
    }

    override fun toString(): String =
        "ShellMissBudget(failures=$failures/$maxFailures, charged=${chargedMs}ms/${maxTotalMs}ms, exhausted=$exhausted)"
}
