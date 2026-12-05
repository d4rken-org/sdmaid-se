package eu.darken.sdmse.common.screen

import eu.darken.sdmse.common.adb.AdbManager
import eu.darken.sdmse.common.adb.canUseAdbNow
import eu.darken.sdmse.common.adb.service.AdbServiceClient
import eu.darken.sdmse.common.debug.logging.Logging.Priority.VERBOSE
import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.asLog
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import eu.darken.sdmse.common.screen.ipc.NodeFingerprint
import eu.darken.sdmse.common.screen.ipc.ScreenOpsClient
import eu.darken.sdmse.common.screen.ipc.ScreenOpsCodes
import eu.darken.sdmse.common.screen.ipc.ScreenSnapshotResult
import eu.darken.sdmse.common.sharedresource.Resource
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/**
 * Reads and acts on the active window through a UiAutomation in the ADB helper process.
 * Sees nodes that are hidden from our accessibility service, e.g. views marked `accessibilityDataSensitive`.
 */
@Singleton
class ScreenOps @Inject constructor(
    private val adbManager: AdbManager,
) {

    /** @return null if ADB is not usable right now. */
    suspend fun openSession(): Session? {
        val resource = try {
            if (!adbManager.canUseAdbNow()) {
                log(TAG, VERBOSE) { "openSession(): ADB is not available" }
                return null
            }
            adbManager.serviceClient.get()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log(TAG, WARN) { "openSession(): Failed to acquire ADB service: ${e.asLog()}" }
            return null
        }
        return Session(resource)
    }

    /**
     * Holds a lease on the ADB service. The calls block and never throw: failures map to the `UNAVAILABLE` codes.
     */
    class Session internal constructor(
        private val resource: Resource<AdbServiceClient.Connection>,
    ) : AutoCloseable {

        private val closed = AtomicBoolean(false)

        private fun client(): ScreenOpsClient = resource.item.clientModules
            .filterIsInstance<ScreenOpsClient>()
            .single()

        fun snapshotActiveWindow(expectedPackage: String): ScreenSnapshotResult = try {
            check(!closed.get()) { "Session is closed" }
            client().snapshotActiveWindow(expectedPackage)
        } catch (e: Exception) {
            log(TAG, WARN) { "snapshotActiveWindow($expectedPackage) failed: ${e.asLog()}" }
            ScreenSnapshotResult(status = ScreenOpsCodes.SNAPSHOT_UNAVAILABLE)
        }

        fun performAction(path: IntArray, action: Int, expect: NodeFingerprint): Int = try {
            check(!closed.get()) { "Session is closed" }
            client().performAction(path, action, expect)
        } catch (e: Exception) {
            log(TAG, WARN) { "performAction(${path.toList()}, $action) failed: ${e.asLog()}" }
            ScreenOpsCodes.ACTION_UNAVAILABLE
        }

        override fun close() {
            if (closed.compareAndSet(false, true)) resource.close()
        }
    }

    companion object {
        private val TAG = logTag("ScreenOps")
    }
}
