package eu.darken.sdmse.automation.core.common.tree

import android.graphics.Rect
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.asLog
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import eu.darken.sdmse.common.screen.ipc.NodeFingerprint
import eu.darken.sdmse.common.screen.ipc.NodeSnapshot
import eu.darken.sdmse.common.screen.ipc.ScreenOpsCodes

/**
 * A node of a [ShellTree] snapshot. Reads come from the snapshot, actions go to the live node at [path].
 *
 * @param path original child indices ([NodeSnapshot.index]) from the snapshot root, empty for the root itself
 */
class ShellSnapshotNode internal constructor(
    private val tree: ShellTree,
    private val rootSnapshot: NodeSnapshot,
    private val snapshot: NodeSnapshot,
    override val parent: ShellSnapshotNode?,
    private val path: IntArray,
) : ACSNodeInfo {

    override val text: CharSequence? get() = snapshot.text
    override val contentDescription: CharSequence? get() = snapshot.contentDescription
    override val className: CharSequence? get() = snapshot.className
    override val packageName: CharSequence? get() = snapshot.packageName
    override val viewIdResourceName: String? get() = snapshot.viewIdResourceName

    override val isClickable: Boolean get() = snapshot.isClickable
    override val isEnabled: Boolean get() = snapshot.isEnabled
    override val isCheckable: Boolean get() = snapshot.isCheckable
    override val isScrollable: Boolean get() = snapshot.isScrollable
    override val isFocused: Boolean get() = snapshot.isFocused
    override val isAccessibilityFocused: Boolean get() = snapshot.isAccessibilityFocused
    override val childCount: Int get() = snapshot.children.size

    private val childCache = arrayOfNulls<ShellSnapshotNode>(snapshot.children.size)

    val pathIndices: List<Int> get() = path.toList()

    override fun getChild(index: Int): ACSNodeInfo? {
        if (index !in childCache.indices) return null
        return childCache[index] ?: run {
            val child = snapshot.children[index]
            ShellSnapshotNode(
                tree = tree,
                rootSnapshot = rootSnapshot,
                snapshot = child,
                parent = this,
                path = path + child.index,
            ).also { childCache[index] = it }
        }
    }

    override fun performAction(action: Int): Boolean {
        val session = tree.activeSession()
        if (session == null) {
            log(TAG, WARN) { "performAction($action): Shell tree unavailable for $this" }
            return false
        }
        val code = try {
            session.performAction(path, action, NodeFingerprint.from(snapshot))
        } catch (e: Exception) {
            log(TAG, WARN) { "performAction($action): Failed for $this: ${e.asLog()}" }
            ScreenOpsCodes.ACTION_UNAVAILABLE
        }
        return when (code) {
            ScreenOpsCodes.ACTION_OK -> {
                log(TAG) { "performAction($action): OK on $this" }
                true
            }

            ScreenOpsCodes.ACTION_UNAVAILABLE -> {
                log(TAG, WARN) { "performAction($action): UNAVAILABLE on $this" }
                tree.disable("Shell action unavailable")
                false
            }

            ScreenOpsCodes.ACTION_STALE -> {
                log(TAG, WARN) { "performAction($action): STALE on $this" }
                false
            }

            else -> {
                log(TAG, WARN) { "performAction($action): FAILED ($code) on $this" }
                false
            }
        }
    }

    override fun refresh(): Boolean = false

    override fun getBoundsInScreen(outBounds: Rect) {
        outBounds.set(snapshot.left, snapshot.top, snapshot.right, snapshot.bottom)
    }

    override fun getScreenBounds(): ACSNodeInfo.ScreenBounds =
        ACSNodeInfo.ScreenBounds(snapshot.left, snapshot.top, snapshot.right, snapshot.bottom)

    override fun findFocus(focusType: Int): ACSNodeInfo? = null

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ShellSnapshotNode) return false
        return rootSnapshot === other.rootSnapshot && path.contentEquals(other.path)
    }

    override fun hashCode(): Int = 31 * System.identityHashCode(rootSnapshot) + path.contentHashCode()

    override fun toString(): String {
        val bounds = "[${snapshot.left},${snapshot.top}][${snapshot.right},${snapshot.bottom}]"
        return "shell:text='$text', contentDesc='$contentDescription', class=$className, clickable=$isClickable, checkable=$isCheckable enabled=$isEnabled, focused=$isFocused, id=$viewIdResourceName pkg=$packageName, path=${path.contentToString()}, bounds=$bounds"
    }

    companion object {
        private val TAG = logTag("Automation", "ShellTree", "Node")
    }
}
