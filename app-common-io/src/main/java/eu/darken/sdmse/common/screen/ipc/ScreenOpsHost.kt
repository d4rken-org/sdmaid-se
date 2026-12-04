package eu.darken.sdmse.common.screen.ipc

import android.os.SystemClock
import eu.darken.sdmse.common.debug.logging.Logging.Priority.ERROR
import eu.darken.sdmse.common.debug.logging.Logging.Priority.INFO
import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.asLog
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import eu.darken.sdmse.common.ipc.IpcHostModule
import javax.inject.Inject

/**
 * Runs on the Binder thread that receives the call and blocks it for the whole UiAutomation lifecycle.
 * Calls are serialized because only one UiAutomation can be registered system-wide.
 * No error crosses the Binder, everything maps to a [ScreenOpsCodes] value.
 */
class ScreenOpsHost @Inject constructor() : ScreenOpsConnection.Stub(), IpcHostModule {

    override fun snapshotActiveWindow(expectedPackage: String): ScreenSnapshotResult {
        val start = SystemClock.elapsedRealtime()
        val result = try {
            synchronized(LOCK) {
                ShellUiAutomation.use { uiAutomation ->
                    val root = uiAutomation.rootInActiveWindow?.let { AccessibilitySourceNode(it) }
                    when {
                        root == null -> {
                            log(TAG, INFO) { "snapshotActiveWindow($expectedPackage): No active window root" }
                            ScreenSnapshotResult(status = ScreenOpsCodes.SNAPSHOT_NO_MATCH)
                        }

                        root.packageName != expectedPackage -> {
                            log(TAG, INFO) { "snapshotActiveWindow($expectedPackage): ${root.packageName} is on top" }
                            ScreenSnapshotResult(status = ScreenOpsCodes.SNAPSHOT_NO_MATCH)
                        }

                        else -> {
                            val build = ScreenTree.buildSnapshot(root)
                            ScreenSnapshotResult(
                                status = ScreenOpsCodes.SNAPSHOT_OK,
                                root = build.root,
                                truncated = build.truncated,
                                nodeCount = build.nodeCount,
                            )
                        }
                    }
                }
            }
        } catch (e: ShellUiAutomation.UnavailableException) {
            log(TAG, WARN) { "snapshotActiveWindow($expectedPackage): UiAutomation unavailable: ${e.asLog()}" }
            ScreenSnapshotResult(status = ScreenOpsCodes.SNAPSHOT_UNAVAILABLE)
        } catch (e: Throwable) {
            log(TAG, ERROR) { "snapshotActiveWindow($expectedPackage) failed: ${e.asLog()}" }
            ScreenSnapshotResult(status = ScreenOpsCodes.SNAPSHOT_UNAVAILABLE)
        }
        val elapsed = SystemClock.elapsedRealtime() - start
        log(TAG, INFO) {
            "snapshotActiveWindow($expectedPackage): status=${result.status}, nodes=${result.nodeCount}, " +
                "truncated=${result.truncated}, took ${elapsed}ms"
        }
        return result.copy(elapsedMs = elapsed)
    }

    override fun performAction(path: IntArray, action: Int, expect: NodeFingerprint): Int {
        val start = SystemClock.elapsedRealtime()
        val pathString = path.joinToString(prefix = "[", postfix = "]")
        val result = try {
            synchronized(LOCK) {
                ShellUiAutomation.use { uiAutomation ->
                    val root = uiAutomation.rootInActiveWindow?.let { AccessibilitySourceNode(it) }
                    val node = root?.let { ScreenTree.resolvePath(it, path) } as? AccessibilitySourceNode
                    when {
                        node == null -> {
                            log(TAG, WARN) { "performAction($pathString, $action): No node at path" }
                            ScreenOpsCodes.ACTION_STALE
                        }

                        !expect.matches(node) -> {
                            log(TAG, WARN) {
                                "performAction($pathString, $action): Fingerprint mismatch, " +
                                    "expected $expect, found ${NodeFingerprint.from(node)}"
                            }
                            ScreenOpsCodes.ACTION_STALE
                        }

                        node.info.performAction(action) -> ScreenOpsCodes.ACTION_OK
                        else -> ScreenOpsCodes.ACTION_FAILED
                    }
                }
            }
        } catch (e: ShellUiAutomation.UnavailableException) {
            log(TAG, WARN) { "performAction($pathString, $action): UiAutomation unavailable: ${e.asLog()}" }
            ScreenOpsCodes.ACTION_UNAVAILABLE
        } catch (e: Throwable) {
            log(TAG, ERROR) { "performAction($pathString, $action) failed: ${e.asLog()}" }
            ScreenOpsCodes.ACTION_FAILED
        }
        log(TAG, INFO) {
            "performAction($pathString, $action): result=$result, took ${SystemClock.elapsedRealtime() - start}ms"
        }
        return result
    }

    companion object {
        private val LOCK = Any()
        private val TAG = logTag("ScreenOps", "Service", "Host")
    }
}
