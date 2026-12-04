package eu.darken.sdmse.automation.core.common.tree

import android.graphics.Rect
import eu.darken.sdmse.automation.core.AutomationHost
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.stepper.StepContext
import eu.darken.sdmse.automation.core.common.stepper.findNodeByLabel
import eu.darken.sdmse.automation.core.common.stepper.withShellFallbackHit
import eu.darken.sdmse.automation.core.specs.AutomationExplorer
import eu.darken.sdmse.common.progress.Progress
import eu.darken.sdmse.common.screen.ScreenOps
import eu.darken.sdmse.common.screen.ipc.NodeFingerprint
import eu.darken.sdmse.common.screen.ipc.NodeSnapshot
import eu.darken.sdmse.common.screen.ipc.ScreenOpsCodes
import eu.darken.sdmse.common.screen.ipc.ScreenSnapshotResult
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import testhelpers.TestACSNodeInfo

class ShellTreeTest : BaseTest() {

    private lateinit var host: AutomationHost
    private lateinit var screenOps: ScreenOps
    private lateinit var session: ScreenOps.Session

    @BeforeEach
    fun setup() {
        host = mockk<AutomationHost>().apply {
            coEvery { windowRoot() } returns TestACSNodeInfo(packageName = SETTINGS)
        }
        session = mockk<ScreenOps.Session>().apply {
            every { close() } just Runs
        }
        screenOps = mockk<ScreenOps>().apply {
            coEvery { openSession() } returns session
        }
    }

    private fun snap(
        index: Int = 0,
        text: String? = null,
        contentDescription: String? = null,
        className: String? = null,
        packageName: String? = SETTINGS,
        viewId: String? = null,
        isClickable: Boolean = false,
        isEnabled: Boolean = true,
        isCheckable: Boolean = false,
        isScrollable: Boolean = false,
        isFocused: Boolean = false,
        isAccessibilityFocused: Boolean = false,
        left: Int = 0,
        top: Int = 0,
        right: Int = 100,
        bottom: Int = 50,
        children: List<NodeSnapshot> = emptyList(),
    ) = NodeSnapshot(
        index = index,
        text = text,
        contentDescription = contentDescription,
        className = className,
        packageName = packageName,
        viewIdResourceName = viewId,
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

    private fun ok(root: NodeSnapshot) = ScreenSnapshotResult(
        status = ScreenOpsCodes.SNAPSHOT_OK,
        root = root,
        nodeCount = 1,
    )

    private fun tree() = ShellTree(host, screenOps)

    private suspend fun ShellTree.shellRoot(): ShellSnapshotNode = root().shouldBeInstanceOf<ShellSnapshotNode>()

    // ShellSnapshotNode

    @Test
    fun `node properties come from the snapshot`() = runTest {
        val rootSnap = snap(
            text = "Clear cache",
            contentDescription = "desc",
            className = "android.widget.Button",
            viewId = "com.android.settings:id/button2",
            isClickable = true,
            isEnabled = false,
            isCheckable = true,
            isScrollable = true,
            isFocused = true,
            isAccessibilityFocused = true,
            left = 10,
            top = 20,
            right = 30,
            bottom = 40,
            children = listOf(snap(), snap(index = 1)),
        )
        every { session.snapshotActiveWindow(SETTINGS) } returns ok(rootSnap)

        val node = tree().shellRoot()

        node.text shouldBe "Clear cache"
        node.contentDescription shouldBe "desc"
        node.className shouldBe "android.widget.Button"
        node.packageName shouldBe SETTINGS
        node.viewIdResourceName shouldBe "com.android.settings:id/button2"
        node.isClickable shouldBe true
        node.isEnabled shouldBe false
        node.isCheckable shouldBe true
        node.isScrollable shouldBe true
        node.isFocused shouldBe true
        node.isAccessibilityFocused shouldBe true
        node.childCount shouldBe 2
        node.getScreenBounds() shouldBe ACSNodeInfo.ScreenBounds(10, 20, 30, 40)
        val rect = mockk<Rect>(relaxed = true)
        node.getBoundsInScreen(rect)
        verify { rect.set(10, 20, 30, 40) }
        node.refresh() shouldBe false
        node.findFocus(ACSNodeInfo.FOCUS_INPUT).shouldBeNull()
        node.findFocus(ACSNodeInfo.FOCUS_ACCESSIBILITY).shouldBeNull()
        node.toString().startsWith("shell:") shouldBe true
    }

    @Test
    fun `children keep their order and paths use the original child indices`() = runTest {
        val grandChild = snap(index = 1, text = "grand")
        val rootSnap = snap(
            children = listOf(
                snap(index = 0, text = "first"),
                snap(index = 2, text = "third", children = listOf(grandChild)),
            ),
        )
        every { session.snapshotActiveWindow(SETTINGS) } returns ok(rootSnap)

        val root = tree().shellRoot()
        val first = root.getChild(0).shouldBeInstanceOf<ShellSnapshotNode>()
        val third = root.getChild(1).shouldBeInstanceOf<ShellSnapshotNode>()
        val grand = third.getChild(0).shouldBeInstanceOf<ShellSnapshotNode>()

        root.pathIndices shouldBe emptyList()
        first.text shouldBe "first"
        first.pathIndices shouldBe listOf(0)
        third.text shouldBe "third"
        third.pathIndices shouldBe listOf(2)
        grand.pathIndices shouldBe listOf(2, 1)

        root.parent.shouldBeNull()
        first.parent shouldBeSameInstanceAs root
        third.parent shouldBeSameInstanceAs root
        grand.parent shouldBeSameInstanceAs third

        root.getChild(1) shouldBeSameInstanceAs third
        root.getChild(2).shouldBeNull()
        root.getChild(-1).shouldBeNull()
    }

    @Test
    fun `performAction sends the node path, the action and the snapshot fingerprint`() = runTest {
        val buttonSnap = snap(index = 2, text = "Clear cache", isClickable = true, left = 5, top = 6, right = 7, bottom = 8)
        val rootSnap = snap(children = listOf(snap(index = 0), buttonSnap))
        every { session.snapshotActiveWindow(SETTINGS) } returns ok(rootSnap)
        val pathSlot = slot<IntArray>()
        val fingerprintSlot = slot<NodeFingerprint>()
        every {
            session.performAction(capture(pathSlot), ACSNodeInfo.ACTION_CLICK, capture(fingerprintSlot))
        } returns ScreenOpsCodes.ACTION_OK

        val button = tree().shellRoot().getChild(1)!!

        button.performAction(ACSNodeInfo.ACTION_CLICK) shouldBe true
        pathSlot.captured.toList() shouldBe listOf(2)
        fingerprintSlot.captured shouldBe NodeFingerprint.from(buttonSnap)
    }

    @Test
    fun `performAction returns false on stale or failed actions and stays enabled`() = runTest {
        every { session.snapshotActiveWindow(SETTINGS) } returns ok(snap())
        every { session.performAction(any(), any(), any()) } returnsMany listOf(
            ScreenOpsCodes.ACTION_STALE,
            ScreenOpsCodes.ACTION_FAILED,
        )
        val tree = tree()
        val node = tree.shellRoot()

        node.performAction(ACSNodeInfo.ACTION_CLICK) shouldBe false
        node.performAction(ACSNodeInfo.ACTION_CLICK) shouldBe false

        tree.isDisabled shouldBe false
        tree.root().shouldNotBeNull()
        verify(exactly = 2) { session.snapshotActiveWindow(SETTINGS) }
    }

    @Test
    fun `performAction unavailable disables the tree`() = runTest {
        every { session.snapshotActiveWindow(SETTINGS) } returns ok(snap())
        every { session.performAction(any(), any(), any()) } returns ScreenOpsCodes.ACTION_UNAVAILABLE
        val tree = tree()
        val node = tree.shellRoot()

        node.performAction(ACSNodeInfo.ACTION_CLICK) shouldBe false

        tree.isDisabled shouldBe true
        tree.root().shouldBeNull()
        node.performAction(ACSNodeInfo.ACTION_CLICK) shouldBe false
        verify(exactly = 1) { session.snapshotActiveWindow(any()) }
        verify(exactly = 1) { session.performAction(any(), any(), any()) }
    }

    @Test
    fun `performAction after close returns false without IPC`() = runTest {
        every { session.snapshotActiveWindow(SETTINGS) } returns ok(snap())
        val tree = tree()
        val node = tree.shellRoot()

        tree.close()

        node.performAction(ACSNodeInfo.ACTION_CLICK) shouldBe false
        verify(exactly = 0) { session.performAction(any(), any(), any()) }
    }

    @Test
    fun `nodes are equal when they come from the same snapshot and path`() = runTest {
        val rootSnap = snap(children = listOf(snap(index = 0), snap(index = 2)))
        val copiedSnap = rootSnap.copy()
        every { session.snapshotActiveWindow(SETTINGS) } returnsMany listOf(ok(rootSnap), ok(rootSnap), ok(copiedSnap))
        val tree = tree()

        val rootA = tree.shellRoot()
        val rootB = tree.shellRoot()
        val rootCopy = tree.shellRoot()

        (rootA === rootB) shouldBe false
        rootA shouldBe rootB
        rootA.hashCode() shouldBe rootB.hashCode()
        rootA.getChild(1) shouldBe rootB.getChild(1)
        rootA.getChild(1).hashCode() shouldBe rootB.getChild(1).hashCode()
        rootA.getChild(0) shouldNotBe rootA.getChild(1)
        rootA shouldNotBe rootA.getChild(0)
        rootA shouldNotBe rootCopy
        rootA.getChild(1) shouldNotBe rootCopy.getChild(1)
    }

    // ShellTree

    @Test
    fun `no session disables the tree`() = runTest {
        coEvery { screenOps.openSession() } returns null
        val tree = tree()

        tree.root().shouldBeNull()
        tree.root().shouldBeNull()
        tree.root().shouldBeNull()

        tree.isDisabled shouldBe true
        coVerify(exactly = 1) { screenOps.openSession() }
    }

    @Test
    fun `no accessibility root is a miss without IPC`() = runTest {
        coEvery { host.windowRoot() } returns null
        val tree = tree()

        tree.root().shouldBeNull()

        tree.isDisabled shouldBe false
        coVerify(exactly = 0) { screenOps.openSession() }
        verify(exactly = 0) { session.snapshotActiveWindow(any()) }
    }

    @Test
    fun `expected package comes from the accessibility root`() = runTest {
        coEvery { host.windowRoot() } returns TestACSNodeInfo(packageName = "com.example.other")
        every { session.snapshotActiveWindow(any()) } returns ok(snap(packageName = "com.example.other"))

        tree().root().shouldNotBeNull()

        verify(exactly = 1) { session.snapshotActiveWindow("com.example.other") }
    }

    @Test
    fun `session is opened once and reused`() = runTest {
        every { session.snapshotActiveWindow(SETTINGS) } returns ok(snap())
        val tree = tree()

        tree.root().shouldNotBeNull()
        tree.root().shouldNotBeNull()

        coVerify(exactly = 1) { screenOps.openSession() }
        verify(exactly = 2) { session.snapshotActiveWindow(SETTINGS) }
    }

    @Test
    fun `no match is a miss and the tree stays enabled`() = runTest {
        every { session.snapshotActiveWindow(SETTINGS) } returns ScreenSnapshotResult(ScreenOpsCodes.SNAPSHOT_NO_MATCH)
        val tree = tree()

        tree.root().shouldBeNull()
        tree.root().shouldBeNull()

        tree.isDisabled shouldBe false
        verify(exactly = 2) { session.snapshotActiveWindow(SETTINGS) }
    }

    @Test
    fun `unavailable disables the tree for later packages too`() = runTest {
        every { session.snapshotActiveWindow(any()) } returns ScreenSnapshotResult(ScreenOpsCodes.SNAPSHOT_UNAVAILABLE)
        val tree = tree()

        tree.root().shouldBeNull()
        coEvery { host.windowRoot() } returns TestACSNodeInfo(packageName = "com.example.other")
        tree.root().shouldBeNull()

        tree.isDisabled shouldBe true
        verify(exactly = 1) { session.snapshotActiveWindow(any()) }
    }

    @Test
    fun `openSession throwing disables the tree`() = runTest {
        coEvery { screenOps.openSession() } throws IllegalStateException("boom")
        val tree = tree()

        tree.root().shouldBeNull()
        tree.root().shouldBeNull()

        tree.isDisabled shouldBe true
        coVerify(exactly = 1) { screenOps.openSession() }
    }

    @Test
    fun `snapshot throwing disables the tree`() = runTest {
        every { session.snapshotActiveWindow(any()) } throws IllegalStateException("boom")
        val tree = tree()

        tree.root().shouldBeNull()
        tree.root().shouldBeNull()

        tree.isDisabled shouldBe true
        verify(exactly = 1) { session.snapshotActiveWindow(any()) }
    }

    @Test
    fun `cancellation propagates`() = runTest {
        coEvery { screenOps.openSession() } throws CancellationException("cancelled")
        val tree = tree()

        shouldThrow<CancellationException> { tree.root() }

        tree.isDisabled shouldBe false
    }

    @Test
    fun `close closes the session once`() = runTest {
        every { session.snapshotActiveWindow(SETTINGS) } returns ok(snap())
        val tree = tree()
        tree.root().shouldNotBeNull()

        tree.close()
        tree.close()

        verify(exactly = 1) { session.close() }
        tree.root().shouldBeNull()
        verify(exactly = 1) { session.snapshotActiveWindow(any()) }
    }

    @Test
    fun `close without a session is safe and ends the tree`() = runTest {
        val tree = tree()

        tree.close()
        tree.close()

        tree.root().shouldBeNull()
        coVerify(exactly = 0) { screenOps.openSession() }
        verify(exactly = 0) { session.close() }
    }

    // Integration with withShellFallback

    @Test
    fun `withShellFallback finds a node that only the shell tree has`() = runTest {
        coEvery { host.windowRoot() } returns TestACSNodeInfo(packageName = SETTINGS)
            .addChildren(TestACSNodeInfo(text = "Storage", packageName = SETTINGS))
        val rootSnap = snap(
            children = listOf(
                snap(index = 0, text = "Storage"),
                snap(index = 3, text = "Clear cache", isClickable = true),
            ),
        )
        every { session.snapshotActiveWindow(SETTINGS) } returns ok(rootSnap)
        val shellTree = tree()
        val hostContext = object : AutomationExplorer.Context {
            override val host: AutomationHost = this@ShellTreeTest.host
            override val trees: Trees = Trees(acs = AcsTree(this@ShellTreeTest.host), shell = shellTree)
            override val progress: Flow<Progress.Data?> = emptyFlow()
            override fun updateProgress(update: (Progress.Data?) -> Progress.Data?) {}
        }
        val context = StepContext(hostContext = hostContext, tag = "test", stepAttempts = 1)

        val hit = context.withShellFallbackHit { tree -> findNodeByLabel(listOf("Clear cache"), tree) }

        hit.shouldNotBeNull()
        hit.fromShell shouldBe true
        val node = hit.value.shouldBeInstanceOf<ShellSnapshotNode>()
        node.text shouldBe "Clear cache"
        node.pathIndices shouldBe listOf(3)
        verify(exactly = 1) { session.snapshotActiveWindow(SETTINGS) }
    }

    companion object {
        private const val SETTINGS = "com.android.settings"
    }
}
