package eu.darken.sdmse.common.screen.ipc

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class NodeFingerprint(
    val packageName: String?,
    val viewIdResourceName: String?,
    val className: String?,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val text: String?,
    val contentDescription: String?,
) : Parcelable {

    fun matches(node: ScreenSourceNode): Boolean = this == from(node)

    companion object {
        fun from(snapshot: NodeSnapshot): NodeFingerprint = NodeFingerprint(
            packageName = snapshot.packageName,
            viewIdResourceName = snapshot.viewIdResourceName,
            className = snapshot.className,
            left = snapshot.left,
            top = snapshot.top,
            right = snapshot.right,
            bottom = snapshot.bottom,
            text = snapshot.text,
            contentDescription = snapshot.contentDescription,
        )

        fun from(node: ScreenSourceNode): NodeFingerprint = NodeFingerprint(
            packageName = node.packageName,
            viewIdResourceName = node.viewIdResourceName,
            className = node.className,
            left = node.left,
            top = node.top,
            right = node.right,
            bottom = node.bottom,
            text = node.text,
            contentDescription = node.contentDescription,
        )
    }
}
