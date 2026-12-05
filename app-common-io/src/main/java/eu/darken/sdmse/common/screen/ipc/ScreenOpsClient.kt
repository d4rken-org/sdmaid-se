package eu.darken.sdmse.common.screen.ipc

import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import eu.darken.sdmse.common.debug.logging.Logging.Priority.ERROR
import eu.darken.sdmse.common.debug.logging.asLog
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import eu.darken.sdmse.common.ipc.IpcClientModule

class ScreenOpsClient @AssistedInject constructor(
    @Assisted private val connection: ScreenOpsConnection,
) : IpcClientModule {

    fun snapshotActiveWindow(expectedPackage: String): ScreenSnapshotResult = try {
        connection.snapshotActiveWindow(expectedPackage)
    } catch (e: Exception) {
        throw e.refineException().also {
            log(TAG, ERROR) { "snapshotActiveWindow($expectedPackage) failed: ${it.asLog()}" }
        }
    }

    fun performAction(path: IntArray, action: Int, expect: NodeFingerprint): Int = try {
        connection.performAction(path, action, expect)
    } catch (e: Exception) {
        throw e.refineException().also {
            log(TAG, ERROR) { "performAction(${path.toList()}, $action, $expect) failed: ${it.asLog()}" }
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(connection: ScreenOpsConnection): ScreenOpsClient
    }

    companion object {
        val TAG = logTag("ScreenOps", "Service", "Client")
    }
}
