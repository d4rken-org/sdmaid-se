package eu.darken.sdmse.common.screen.ipc

object ScreenTree {

    data class Build(
        val root: NodeSnapshot,
        val nodeCount: Int,
        val truncated: Boolean,
    )

    /**
     * Depth-first copy of [root]. Once [maxNodes] nodes are copied, every further node is left out and
     * [Build.truncated] is set. Copied nodes keep their original child index.
     */
    fun buildSnapshot(root: ScreenSourceNode, maxNodes: Int = DEFAULT_MAX_NODES): Build {
        require(maxNodes >= 1) { "maxNodes must be at least 1, was $maxNodes" }
        var count = 0
        var truncated = false

        fun visit(node: ScreenSourceNode, index: Int): NodeSnapshot {
            count++
            val children = mutableListOf<NodeSnapshot>()
            for (i in 0 until node.childCount) {
                if (truncated) break
                val child = node.getChild(i) ?: continue
                if (count >= maxNodes) {
                    truncated = true
                    break
                }
                children.add(visit(child, i))
            }
            return node.toSnapshot(index, children)
        }

        val snapshot = visit(root, 0)
        return Build(root = snapshot, nodeCount = count, truncated = truncated)
    }

    /** Walks [path] by original child index. An empty path is [root]. */
    fun resolvePath(root: ScreenSourceNode, path: IntArray): ScreenSourceNode? {
        var current = root
        for (index in path) {
            if (index < 0 || index >= current.childCount) return null
            current = current.getChild(index) ?: return null
        }
        return current
    }

    private fun ScreenSourceNode.toSnapshot(index: Int, children: List<NodeSnapshot>) = NodeSnapshot(
        index = index,
        text = text,
        contentDescription = contentDescription,
        className = className,
        packageName = packageName,
        viewIdResourceName = viewIdResourceName,
        isClickable = isClickable,
        isEnabled = isEnabled,
        isCheckable = isCheckable,
        isScrollable = isScrollable,
        isFocused = isFocused,
        isAccessibilityFocused = isAccessibilityFocused,
        left = left,
        top = top,
        right = right,
        bottom = bottom,
        children = children,
    )

    const val DEFAULT_MAX_NODES = 500
}
