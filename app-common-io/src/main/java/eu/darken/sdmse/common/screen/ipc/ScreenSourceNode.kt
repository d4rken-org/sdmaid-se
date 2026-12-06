package eu.darken.sdmse.common.screen.ipc

/**
 * A live node that [ScreenTree] can read. Kept free of framework types so the tree logic runs on the JVM.
 * Counterpart: [AccessibilitySourceNode].
 */
interface ScreenSourceNode {
    val text: String?
    val contentDescription: String?
    val className: String?
    val packageName: String?
    val viewIdResourceName: String?
    val isClickable: Boolean
    val isEnabled: Boolean
    val isCheckable: Boolean
    val isScrollable: Boolean
    val isFocused: Boolean
    val isAccessibilityFocused: Boolean
    val left: Int
    val top: Int
    val right: Int
    val bottom: Int
    val childCount: Int

    fun getChild(index: Int): ScreenSourceNode?
}
