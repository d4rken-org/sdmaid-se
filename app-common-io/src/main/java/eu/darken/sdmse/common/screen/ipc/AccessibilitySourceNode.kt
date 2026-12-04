package eu.darken.sdmse.common.screen.ipc

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

class AccessibilitySourceNode(val info: AccessibilityNodeInfo) : ScreenSourceNode {

    private val bounds: Rect by lazy { Rect().also { info.getBoundsInScreen(it) } }

    override val text: String? get() = info.text?.toString()
    override val contentDescription: String? get() = info.contentDescription?.toString()
    override val className: String? get() = info.className?.toString()
    override val packageName: String? get() = info.packageName?.toString()
    override val viewIdResourceName: String? get() = info.viewIdResourceName
    override val isClickable: Boolean get() = info.isClickable
    override val isEnabled: Boolean get() = info.isEnabled
    override val isCheckable: Boolean get() = info.isCheckable
    override val isScrollable: Boolean get() = info.isScrollable
    override val isFocused: Boolean get() = info.isFocused
    override val isAccessibilityFocused: Boolean get() = info.isAccessibilityFocused
    override val left: Int get() = bounds.left
    override val top: Int get() = bounds.top
    override val right: Int get() = bounds.right
    override val bottom: Int get() = bounds.bottom
    override val childCount: Int get() = info.childCount

    override fun getChild(index: Int): AccessibilitySourceNode? =
        info.getChild(index)?.let { AccessibilitySourceNode(it) }
}
