package eu.darken.sdmse.common.screen.ipc

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * @param index this node's original child index in its parent (root = 0). Siblings that could not be read are
 * skipped without re-indexing, so a path of these indices always names the same live node.
 */
@Parcelize
data class NodeSnapshot(
    val index: Int,
    val text: String?,
    val contentDescription: String?,
    val className: String?,
    val packageName: String?,
    val viewIdResourceName: String?,
    val isClickable: Boolean,
    val isEnabled: Boolean,
    val isCheckable: Boolean,
    val isScrollable: Boolean,
    val isFocused: Boolean,
    val isAccessibilityFocused: Boolean,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val children: List<NodeSnapshot>,
) : Parcelable
