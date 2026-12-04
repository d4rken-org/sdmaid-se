package eu.darken.sdmse.common.screen.ipc

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class ScreenTreeTest : BaseTest() {

    private data class FakeNode(
        override val text: String? = null,
        override val contentDescription: String? = null,
        override val className: String? = "android.widget.FrameLayout",
        override val packageName: String? = "com.android.settings",
        override val viewIdResourceName: String? = null,
        override val isClickable: Boolean = false,
        override val isEnabled: Boolean = true,
        override val isCheckable: Boolean = false,
        override val isScrollable: Boolean = false,
        override val isFocused: Boolean = false,
        override val isAccessibilityFocused: Boolean = false,
        override val left: Int = 0,
        override val top: Int = 0,
        override val right: Int = 100,
        override val bottom: Int = 100,
        val children: List<FakeNode?> = emptyList(),
    ) : ScreenSourceNode {
        override val childCount: Int get() = children.size
        override fun getChild(index: Int): ScreenSourceNode? = children[index]
    }

    @Test
    fun `snapshot copies all fields`() {
        val node = FakeNode(
            text = "Clear cache",
            contentDescription = "desc",
            className = "android.widget.Button",
            packageName = "com.android.settings",
            viewIdResourceName = "com.android.settings:id/button2",
            isClickable = true,
            isEnabled = false,
            isCheckable = true,
            isScrollable = true,
            isFocused = true,
            isAccessibilityFocused = true,
            left = 1,
            top = 2,
            right = 3,
            bottom = 4,
        )

        val build = ScreenTree.buildSnapshot(node)

        build.root shouldBe NodeSnapshot(
            index = 0,
            text = "Clear cache",
            contentDescription = "desc",
            className = "android.widget.Button",
            packageName = "com.android.settings",
            viewIdResourceName = "com.android.settings:id/button2",
            isClickable = true,
            isEnabled = false,
            isCheckable = true,
            isScrollable = true,
            isFocused = true,
            isAccessibilityFocused = true,
            left = 1,
            top = 2,
            right = 3,
            bottom = 4,
            children = emptyList(),
        )
        build.nodeCount shouldBe 1
        build.truncated shouldBe false
    }

    @Test
    fun `snapshot keeps original indices when a middle child is null`() {
        val root = FakeNode(
            children = listOf(
                FakeNode(text = "a"),
                null,
                FakeNode(text = "c", children = listOf(null, FakeNode(text = "c1"))),
            ),
        )

        val build = ScreenTree.buildSnapshot(root)

        build.root.children.map { it.index to it.text } shouldBe listOf(0 to "a", 2 to "c")
        build.root.children[1].children.single().let {
            it.index shouldBe 1
            it.text shouldBe "c1"
        }
        build.nodeCount shouldBe 4
        build.truncated shouldBe false
    }

    @Test
    fun `snapshot stops at the node cap and reports truncation`() {
        val root = FakeNode(
            text = "root",
            children = listOf(
                FakeNode(text = "a", children = listOf(FakeNode(text = "a0"), FakeNode(text = "a1"))),
                FakeNode(text = "b"),
            ),
        )

        val build = ScreenTree.buildSnapshot(root, maxNodes = 3)

        build.nodeCount shouldBe 3
        build.truncated shouldBe true
        build.root.children.single().let { a ->
            a.text shouldBe "a"
            a.index shouldBe 0
            a.children.map { it.index to it.text } shouldBe listOf(0 to "a0")
        }
    }

    @Test
    fun `snapshot exactly at the cap is not truncated`() {
        val root = FakeNode(children = listOf(FakeNode(), FakeNode()))

        val build = ScreenTree.buildSnapshot(root, maxNodes = 3)

        build.nodeCount shouldBe 3
        build.truncated shouldBe false
    }

    @Test
    fun `snapshot requires a positive cap`() {
        shouldThrow<IllegalArgumentException> { ScreenTree.buildSnapshot(FakeNode(), maxNodes = 0) }
    }

    @Test
    fun `resolvePath walks by original index`() {
        val target = FakeNode(text = "target")
        val root = FakeNode(
            children = listOf(
                FakeNode(text = "a"),
                null,
                FakeNode(children = listOf(null, target)),
            ),
        )

        ScreenTree.resolvePath(root, intArrayOf(2, 1)) shouldBeSameInstanceAs target
        ScreenTree.resolvePath(root, intArrayOf()) shouldBeSameInstanceAs root
    }

    @Test
    fun `resolvePath returns null for a missing step`() {
        val root = FakeNode(children = listOf(FakeNode(), null))

        ScreenTree.resolvePath(root, intArrayOf(1)) shouldBe null
        ScreenTree.resolvePath(root, intArrayOf(2)) shouldBe null
        ScreenTree.resolvePath(root, intArrayOf(-1)) shouldBe null
        ScreenTree.resolvePath(root, intArrayOf(0, 0)) shouldBe null
    }

    @Test
    fun `fingerprint from a snapshot matches the source node`() {
        val node = FakeNode(
            text = "Clear cache",
            contentDescription = "desc",
            className = "android.widget.Button",
            viewIdResourceName = "com.android.settings:id/button2",
            left = 1,
            top = 2,
            right = 3,
            bottom = 4,
        )
        val snapshot = ScreenTree.buildSnapshot(node).root

        val fingerprint = NodeFingerprint.from(snapshot)

        fingerprint shouldBe NodeFingerprint(
            packageName = "com.android.settings",
            viewIdResourceName = "com.android.settings:id/button2",
            className = "android.widget.Button",
            left = 1,
            top = 2,
            right = 3,
            bottom = 4,
            text = "Clear cache",
            contentDescription = "desc",
        )
        fingerprint.matches(node) shouldBe true
    }

    @Test
    fun `fingerprint matches when nullable fields are null on both sides`() {
        val node = FakeNode(
            text = null,
            contentDescription = null,
            className = null,
            packageName = null,
            viewIdResourceName = null,
        )

        NodeFingerprint.from(ScreenTree.buildSnapshot(node).root).matches(node) shouldBe true
    }

    @Test
    fun `fingerprint ignores fields outside the fingerprint`() {
        val node = FakeNode(text = "x")
        val fingerprint = NodeFingerprint.from(node)

        fingerprint.matches(node.copy(isClickable = true, isFocused = true, children = listOf(FakeNode()))) shouldBe true
    }

    @Test
    fun `fingerprint mismatch per field`() {
        val node = FakeNode(
            text = "Clear cache",
            contentDescription = "desc",
            className = "android.widget.Button",
            viewIdResourceName = "com.android.settings:id/button2",
            left = 1,
            top = 2,
            right = 3,
            bottom = 4,
        )
        val fingerprint = NodeFingerprint.from(node)

        listOf(
            node.copy(packageName = "com.other"),
            node.copy(viewIdResourceName = "com.android.settings:id/button1"),
            node.copy(className = "android.widget.TextView"),
            node.copy(left = 0),
            node.copy(top = 0),
            node.copy(right = 0),
            node.copy(bottom = 0),
            node.copy(text = "Clear storage"),
            node.copy(text = null),
            node.copy(contentDescription = "other"),
        ).forEach { changed ->
            fingerprint.matches(changed) shouldBe false
        }
    }
}
