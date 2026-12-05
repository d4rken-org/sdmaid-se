package eu.darken.sdmse.common.screen.ipc

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * @param status one of the `SNAPSHOT_*` values in [ScreenOpsCodes]
 * @param root only set for [ScreenOpsCodes.SNAPSHOT_OK]
 */
@Parcelize
data class ScreenSnapshotResult(
    val status: Int,
    val root: NodeSnapshot? = null,
    val truncated: Boolean = false,
    val nodeCount: Int = 0,
    val elapsedMs: Long = 0L,
) : Parcelable
