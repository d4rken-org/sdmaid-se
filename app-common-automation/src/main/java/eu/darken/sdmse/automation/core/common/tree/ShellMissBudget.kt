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

    fun canTry(): Boolean = failures < maxFailures && chargedMs < maxTotalMs

    fun recordFailure() {
        failures++
    }

    fun charge(elapsedMs: Long) {
        chargedMs += elapsedMs
    }

    override fun toString(): String =
        "ShellMissBudget(failures=$failures/$maxFailures, charged=${chargedMs}ms/${maxTotalMs}ms)"
}
