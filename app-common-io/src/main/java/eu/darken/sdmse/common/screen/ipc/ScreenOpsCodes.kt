package eu.darken.sdmse.common.screen.ipc

/**
 * Wire values for [ScreenSnapshotResult.status] and the result of [ScreenOpsConnection.performAction].
 * Errors are reported through these codes, exceptions are not expected to cross the Binder.
 */
object ScreenOpsCodes {
    const val SNAPSHOT_OK = 0

    /** There was no active window root, or another package was on top. */
    const val SNAPSHOT_NO_MATCH = 1

    /** The shell UiAutomation could not be used, e.g. because another one is already registered. */
    const val SNAPSHOT_UNAVAILABLE = 2

    const val ACTION_OK = 0

    /** The node at the path is gone or no longer matches the fingerprint. No action was performed. */
    const val ACTION_STALE = 1

    /** The shell UiAutomation could not be used. No action was performed. */
    const val ACTION_UNAVAILABLE = 2

    /** The node rejected the action, or an unexpected error occurred after the UiAutomation connected. */
    const val ACTION_FAILED = 3
}
