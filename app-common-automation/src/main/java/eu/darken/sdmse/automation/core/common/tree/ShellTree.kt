package eu.darken.sdmse.automation.core.common.tree

import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import eu.darken.sdmse.automation.core.AutomationHost
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.common.debug.logging.Logging.Priority.INFO
import eu.darken.sdmse.common.debug.logging.Logging.Priority.VERBOSE
import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.asLog
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import eu.darken.sdmse.common.screen.ScreenOps
import eu.darken.sdmse.common.screen.ipc.ScreenOpsCodes
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.cancellation.CancellationException

/**
 * Snapshots of the active window taken by the ADB helper's UiAutomation, see [ScreenOps].
 * Disables itself for the rest of its life once the shell path turns out to be unusable.
 * [root] only throws [CancellationException].
 */
class ShellTree @AssistedInject constructor(
    @Assisted private val host: AutomationHost,
    private val screenOps: ScreenOps,
) : NodeTree, AutoCloseable {

    private var session: ScreenOps.Session? = null
    private val disabledReason = AtomicReference<String?>(null)
    private val closed = AtomicBoolean(false)

    val isDisabled: Boolean get() = disabledReason.get() != null || closed.get()

    override val isAvailable: Boolean get() = !isDisabled

    override suspend fun root(): ACSNodeInfo? {
        if (isDisabled) return null
        return try {
            loadRoot()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log(TAG, WARN) { "root(): Unexpected error: ${e.asLog()}" }
            disable("Unexpected error: $e")
            null
        }
    }

    private suspend fun loadRoot(): ACSNodeInfo? {
        val expectedPkg = host.windowRoot()?.packageName?.toString()
        if (expectedPkg == null) {
            log(TAG, VERBOSE) { "root(): No accessibility root, no expected package" }
            return null
        }

        val active = session ?: openSession() ?: return null

        val result = active.snapshotActiveWindow(expectedPkg)
        log(TAG) {
            "root(): status=${result.status}, nodes=${result.nodeCount}, truncated=${result.truncated}, " +
                    "${result.elapsedMs}ms, expected=$expectedPkg"
        }

        return when (result.status) {
            ScreenOpsCodes.SNAPSHOT_OK -> {
                val rootSnapshot = result.root
                if (rootSnapshot == null) {
                    log(TAG, WARN) { "root(): SNAPSHOT_OK without a root" }
                    return null
                }
                ShellSnapshotNode(
                    tree = this,
                    rootSnapshot = rootSnapshot,
                    snapshot = rootSnapshot,
                    parent = null,
                    path = IntArray(0),
                )
            }

            ScreenOpsCodes.SNAPSHOT_NO_MATCH -> null

            ScreenOpsCodes.SNAPSHOT_UNAVAILABLE -> {
                disable("Shell snapshot unavailable")
                null
            }

            else -> {
                disable("Unknown snapshot status ${result.status}")
                null
            }
        }
    }

    private suspend fun openSession(): ScreenOps.Session? {
        val opened = screenOps.openSession()
        if (opened == null) {
            disable("ADB is not usable")
            return null
        }
        if (closed.get()) {
            opened.close()
            return null
        }
        log(TAG) { "openSession(): Session opened" }
        session = opened
        return opened
    }

    internal fun activeSession(): ScreenOps.Session? = if (isDisabled) null else session

    fun disable(reason: String) {
        if (disabledReason.compareAndSet(null, reason)) {
            log(TAG, INFO) { "disable(): Shell tree disabled: $reason" }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        val current = session ?: return
        session = null
        try {
            current.close()
            log(TAG) { "close(): Session closed" }
        } catch (e: Exception) {
            log(TAG, WARN) { "close(): Failed to close session: ${e.asLog()}" }
        }
    }

    override fun toString(): String = "ShellTree(disabled=${disabledReason.get()}, closed=${closed.get()})"

    @AssistedFactory
    interface Factory {
        fun create(host: AutomationHost): ShellTree
    }

    companion object {
        private val TAG = logTag("Automation", "ShellTree")
    }
}
