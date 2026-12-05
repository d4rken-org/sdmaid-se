package eu.darken.sdmse.automation.core.common.tree

import eu.darken.sdmse.automation.core.AutomationHost
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.waitForWindowRoot

interface NodeTree {
    /**
     * A null root means this tree has no snapshot to offer right now; finders treat it as a miss.
     */
    suspend fun root(): ACSNodeInfo?

    /** False once this tree can't offer a snapshot anymore, so lookups can skip it. */
    val isAvailable: Boolean get() = true
}

/**
 * The accessibility service's window root. Waits until a root exists, so [root] never returns null.
 */
class AcsTree(private val host: AutomationHost) : NodeTree {
    override suspend fun root(): ACSNodeInfo = host.waitForWindowRoot()

    override fun toString(): String = "AcsTree"
}

data class Trees(
    val acs: NodeTree,
    val shell: NodeTree?,
)

/**
 * A lookup result plus whether it came from [Trees.shell] instead of [Trees.acs].
 */
data class TreeHit<T : Any>(
    val value: T,
    val fromShell: Boolean,
)
