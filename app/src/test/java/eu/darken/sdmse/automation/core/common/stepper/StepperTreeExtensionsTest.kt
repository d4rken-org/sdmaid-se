package eu.darken.sdmse.automation.core.common.stepper

import eu.darken.sdmse.automation.core.AutomationHost
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.textMatches
import eu.darken.sdmse.automation.core.common.tree.AcsTree
import eu.darken.sdmse.automation.core.common.tree.NodeTree
import eu.darken.sdmse.automation.core.common.tree.ShellMissBudget
import eu.darken.sdmse.automation.core.common.tree.Trees
import eu.darken.sdmse.automation.core.specs.AutomationExplorer
import eu.darken.sdmse.common.debug.Bugs
import eu.darken.sdmse.common.debug.logging.Logging
import eu.darken.sdmse.common.progress.Progress
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import testhelpers.TestACSNodeInfo
import java.util.concurrent.CopyOnWriteArrayList

class StepperTreeExtensionsTest : BaseTest() {

    private class FakeTree(
        private val root: ACSNodeInfo?,
        private val onRoot: () -> Unit = {},
        override val isAvailable: Boolean = true,
    ) : NodeTree {
        var calls = 0
            private set

        override suspend fun root(): ACSNodeInfo? {
            calls++
            onRoot()
            return root
        }
    }

    private fun mockHost(acsRoot: ACSNodeInfo): AutomationHost = mockk<AutomationHost>().apply {
        coEvery { windowRoot() } returns acsRoot
    }

    private fun stepContext(
        automationHost: AutomationHost,
        shell: NodeTree? = null,
        overrideTrees: Boolean = true,
    ): StepContext {
        val hostContext = if (overrideTrees) {
            object : AutomationExplorer.Context {
                override val host: AutomationHost = automationHost
                override val trees: Trees = Trees(acs = AcsTree(automationHost), shell = shell)
                override val progress: Flow<Progress.Data?> = emptyFlow()
                override fun updateProgress(update: (Progress.Data?) -> Progress.Data?) {}
            }
        } else {
            object : AutomationExplorer.Context {
                override val host: AutomationHost = automationHost
                override val progress: Flow<Progress.Data?> = emptyFlow()
                override fun updateProgress(update: (Progress.Data?) -> Progress.Data?) {}
            }
        }
        return StepContext(hostContext = hostContext, tag = "test", stepAttempts = 1)
    }

    private fun rootWith(vararg children: TestACSNodeInfo) = TestACSNodeInfo().addChildren(*children)

    // Finders

    @Test
    fun `findNode reads the explicit tree instead of the window root`() = runTest {
        val acsNode = TestACSNodeInfo(text = "Clear cache")
        val shellNode = TestACSNodeInfo(text = "Clear cache")
        val host = mockHost(rootWith(acsNode))
        val shell = FakeTree(rootWith(shellNode))

        val result = stepContext(host).findNode(tree = shell) { it.textMatches("Clear cache") }

        result shouldBeSameInstanceAs shellNode
        shell.calls shouldBe 1
        coVerify(exactly = 0) { host.windowRoot() }
    }

    @Test
    fun `findNode reads the window root by default`() = runTest {
        val acsNode = TestACSNodeInfo(text = "Clear cache")
        val host = mockHost(rootWith(acsNode))

        val result = stepContext(host).findNode { it.textMatches("Clear cache") }

        result shouldBeSameInstanceAs acsNode
        coVerify { host.windowRoot() }
    }

    @Test
    fun `findNodeByLabel reads the explicit tree`() = runTest {
        val acsNode = TestACSNodeInfo(text = "Clear cache")
        val shellNode = TestACSNodeInfo(text = "Clear cache")
        val host = mockHost(rootWith(acsNode))

        val result = stepContext(host).findNodeByLabel(listOf("Clear cache"), tree = FakeTree(rootWith(shellNode)))

        result shouldBeSameInstanceAs shellNode
        coVerify(exactly = 0) { host.windowRoot() }
    }

    @Test
    fun `findNodeByContentDesc reads the explicit tree`() = runTest {
        val acsNode = TestACSNodeInfo(contentDescription = "Clear cache")
        val shellNode = TestACSNodeInfo(contentDescription = "Clear cache")
        val host = mockHost(rootWith(acsNode))

        val result = stepContext(host).findNodeByContentDesc(
            listOf("Clear cache"),
            tree = FakeTree(rootWith(shellNode)),
        )

        result shouldBeSameInstanceAs shellNode
        coVerify(exactly = 0) { host.windowRoot() }
    }

    @Test
    fun `findNodeByLabel and findNodeByContentDesc read the window root by default`() = runTest {
        val labelNode = TestACSNodeInfo(text = "Clear cache")
        val descNode = TestACSNodeInfo(contentDescription = "Clear cache")
        val host = mockHost(rootWith(labelNode, descNode))
        val context = stepContext(host)

        context.findNodeByLabel(listOf("Clear cache")) shouldBeSameInstanceAs labelNode
        context.findNodeByContentDesc(listOf("Clear cache")) shouldBeSameInstanceAs descNode
    }

    @Test
    fun `default tree uses the host even when the context is a relaxed mock`() = runTest {
        val acsNode = TestACSNodeInfo(text = "Clear cache")
        val automationHost = mockHost(rootWith(acsNode))
        val hostContext = mockk<AutomationExplorer.Context>(relaxed = true)
        every { hostContext.host } returns automationHost
        val context = StepContext(hostContext = hostContext, tag = "test", stepAttempts = 1)

        context.findNodeByLabel(listOf("Clear cache")) shouldBeSameInstanceAs acsNode
        context.findNode { it.textMatches("Clear cache") } shouldBeSameInstanceAs acsNode
    }

    @Test
    fun `finders miss when the tree has no root`() = runTest {
        val host = mockHost(rootWith(TestACSNodeInfo(text = "Clear cache", contentDescription = "Clear cache")))
        val context = stepContext(host)
        val empty = FakeTree(null)

        context.findNode(tree = empty) { true } shouldBe null
        context.findNodeByLabel(listOf("Clear cache"), tree = empty) shouldBe null
        context.findNodeByContentDesc(listOf("Clear cache"), tree = empty) shouldBe null
        coVerify(exactly = 0) { host.windowRoot() }
    }

    @Test
    fun `default trees on a context have the acs tree and no shell tree`() = runTest {
        val acsNode = TestACSNodeInfo(text = "Clear cache")
        val root = rootWith(acsNode)
        val context = stepContext(mockHost(root), overrideTrees = false)

        context.trees.shell shouldBe null
        context.trees.acs.root() shouldBeSameInstanceAs root
        context.findNodeByLabel(listOf("Clear cache"), tree = context.trees.acs) shouldBeSameInstanceAs acsNode
    }

    // withShellFallback

    @Test
    fun `acs hit is returned without touching the shell tree`() = runTest {
        val acsNode = TestACSNodeInfo(text = "Clear cache")
        val shell = FakeTree(rootWith(TestACSNodeInfo(text = "Clear cache")))
        val budget = ShellMissBudget()
        val context = stepContext(mockHost(rootWith(acsNode)), shell = shell)

        val hit = context.withShellFallbackHit(budget) { tree -> findNodeByLabel(listOf("Clear cache"), tree) }

        hit.shouldNotBeNull()
        hit.value shouldBeSameInstanceAs acsNode
        hit.fromShell shouldBe false
        shell.calls shouldBe 0
        budget.failures shouldBe 0
        budget.chargedMs shouldBe 0
    }

    @Test
    fun `acs miss falls back to the shell tree`() = runTest {
        val shellNode = TestACSNodeInfo(text = "Clear cache")
        val shell = FakeTree(rootWith(shellNode))
        val context = stepContext(mockHost(rootWith(TestACSNodeInfo(text = "Storage"))), shell = shell)

        val hit = context.withShellFallbackHit { tree -> findNodeByLabel(listOf("Clear cache"), tree) }

        hit.shouldNotBeNull()
        hit.value shouldBeSameInstanceAs shellNode
        hit.fromShell shouldBe true
        shell.calls shouldBe 1

        val plain = context.withShellFallback { tree -> findNodeByLabel(listOf("Clear cache"), tree) }
        plain shouldBeSameInstanceAs shellNode
    }

    @Test
    fun `acs miss without a shell tree returns null`() = runTest {
        val budget = ShellMissBudget()
        val context = stepContext(mockHost(rootWith(TestACSNodeInfo(text = "Storage"))), shell = null)

        context.withShellFallback(budget) { tree -> findNodeByLabel(listOf("Clear cache"), tree) } shouldBe null
        budget.failures shouldBe 0
    }

    @Test
    fun `an unavailable shell tree is never queried and leaves the budget untouched`() = runTest {
        val budget = ShellMissBudget()
        val shell = FakeTree(rootWith(TestACSNodeInfo(text = "Clear cache")), isAvailable = false)
        val context = stepContext(mockHost(rootWith(TestACSNodeInfo(text = "Storage"))), shell = shell)

        context.withShellFallback(budget) { tree -> findNodeByLabel(listOf("Clear cache"), tree) } shouldBe null

        shell.calls shouldBe 0
        budget.failures shouldBe 0
        budget.chargedMs shouldBe 0L
        budget.canTry() shouldBe true
    }

    @Test
    fun `shell miss records a failure`() = runTest {
        val budget = ShellMissBudget()
        val shell = FakeTree(rootWith(TestACSNodeInfo(text = "Storage")))
        val context = stepContext(mockHost(rootWith(TestACSNodeInfo(text = "Storage"))), shell = shell)

        context.withShellFallback(budget) { tree -> findNodeByLabel(listOf("Clear cache"), tree) } shouldBe null

        shell.calls shouldBe 1
        budget.failures shouldBe 1
    }

    @Test
    fun `shell tree without a root counts as a miss`() = runTest {
        val budget = ShellMissBudget()
        val shell = FakeTree(null)
        val context = stepContext(mockHost(rootWith(TestACSNodeInfo(text = "Storage"))), shell = shell)

        context.withShellFallback(budget) { tree -> findNodeByLabel(listOf("Clear cache"), tree) } shouldBe null

        budget.failures shouldBe 1
    }

    @Test
    fun `budget exhausted by failures stops shell lookups`() = runTest {
        val budget = ShellMissBudget()
        val shell = FakeTree(rootWith(TestACSNodeInfo(text = "Storage")))
        val context = stepContext(mockHost(rootWith(TestACSNodeInfo(text = "Storage"))), shell = shell)

        repeat(5) {
            context.withShellFallback(budget) { tree -> findNodeByLabel(listOf("Clear cache"), tree) } shouldBe null
        }

        shell.calls shouldBe 3
        budget.failures shouldBe 3
        budget.canTry() shouldBe false
    }

    @Test
    fun `budget exhausted by charged time stops shell lookups`() = runTest {
        val budget = ShellMissBudget().apply { charge(2500) }
        val shell = FakeTree(rootWith(TestACSNodeInfo(text = "Clear cache")))
        val context = stepContext(mockHost(rootWith(TestACSNodeInfo(text = "Storage"))), shell = shell)

        context.withShellFallback(budget) { tree -> findNodeByLabel(listOf("Clear cache"), tree) } shouldBe null

        shell.calls shouldBe 0
    }

    @Test
    fun `shell lookup time is charged to the budget, hits included`() = runTest {
        val budget = ShellMissBudget(maxTotalMs = 20)
        val shellNode = TestACSNodeInfo(text = "Clear cache")
        val shell = FakeTree(rootWith(shellNode), onRoot = { Thread.sleep(30) })
        val context = stepContext(mockHost(rootWith(TestACSNodeInfo(text = "Storage"))), shell = shell)

        val hit = context.withShellFallback(budget) { tree -> findNodeByLabel(listOf("Clear cache"), tree) }
        hit shouldBeSameInstanceAs shellNode
        budget.failures shouldBe 0
        (budget.chargedMs >= 30) shouldBe true

        context.withShellFallback(budget) { tree -> findNodeByLabel(listOf("Clear cache"), tree) } shouldBe null
        shell.calls shouldBe 1
    }

    @Test
    fun `shell root is read once per block even when the block reads it twice`() = runTest {
        val descNode = TestACSNodeInfo(contentDescription = "Clear cache")
        val shell = FakeTree(rootWith(descNode))
        val context = stepContext(mockHost(rootWith(TestACSNodeInfo(text = "Storage"))), shell = shell)

        val result = context.withShellFallback { tree ->
            findNodeByLabel(listOf("Clear cache"), tree) ?: findNodeByContentDesc(listOf("Clear cache"), tree)
        }

        result shouldBeSameInstanceAs descNode
        shell.calls shouldBe 1

        context.withShellFallback { tree ->
            findNodeByLabel(listOf("Clear cache"), tree) ?: findNodeByContentDesc(listOf("Clear cache"), tree)
        }
        shell.calls shouldBe 2
    }

    private inline fun collectLogs(block: () -> Unit): List<String> {
        val lines = CopyOnWriteArrayList<String>()
        val logger = object : Logging.Logger {
            override fun log(priority: Logging.Priority, tag: String, message: String, metaData: Map<String, Any>?) {
                lines.add(message)
            }
        }
        Logging.install(logger)
        try {
            block()
        } finally {
            Logging.remove(logger)
        }
        return lines
    }

    private inline fun withDebug(block: () -> Unit) {
        val previous = Bugs.isDebug
        Bugs.isDebug = true
        try {
            block()
        } finally {
            Bugs.isDebug = previous
        }
    }

    @Test
    fun `a shell miss while debugging dumps the snapshot it read, without reading another`() = runTest {
        val shell = FakeTree(rootWith(TestACSNodeInfo(text = "Speicher"), TestACSNodeInfo(text = "Daten löschen")))
        val context = stepContext(mockHost(rootWith(TestACSNodeInfo(text = "Storage"))), shell = shell)

        val logs = collectLogs {
            withDebug {
                context.withShellFallback { tree -> findNodeByLabel(listOf("Clear cache"), tree) } shouldBe null
            }
        }

        shell.calls shouldBe 1
        logs.any { it == "Shell miss, snapshot nodes:" } shouldBe true
        logs.any { it.startsWith("Shell ") && it.contains("text='Daten löschen'") } shouldBe true
    }

    @Test
    fun `a shell miss outside debugging logs no snapshot`() = runTest {
        val shell = FakeTree(rootWith(TestACSNodeInfo(text = "Daten löschen")))
        val context = stepContext(mockHost(rootWith(TestACSNodeInfo(text = "Storage"))), shell = shell)

        val logs = collectLogs {
            context.withShellFallback { tree -> findNodeByLabel(listOf("Clear cache"), tree) } shouldBe null
        }

        logs.none { it.startsWith("Shell miss") } shouldBe true
        logs.none { it.contains("text='Daten löschen'") } shouldBe true
    }

    @Test
    fun `a shell miss whose block never read the tree says so and reads nothing`() = runTest {
        val shell = FakeTree(rootWith(TestACSNodeInfo(text = "Clear cache")))
        val context = stepContext(mockHost(rootWith(TestACSNodeInfo(text = "Storage"))), shell = shell)

        val logs = collectLogs {
            withDebug {
                context.withShellFallback<ACSNodeInfo> { null } shouldBe null
            }
        }

        shell.calls shouldBe 0
        logs.any { it == "Shell miss, no snapshot was read" } shouldBe true
    }

    // ShellMissBudget

    @Test
    fun `budget allows tries until the failure limit`() {
        val budget = ShellMissBudget()
        budget.canTry() shouldBe true
        budget.recordFailure()
        budget.recordFailure()
        budget.canTry() shouldBe true
        budget.recordFailure()
        budget.canTry() shouldBe false
    }

    @Test
    fun `budget allows tries until the time limit`() {
        val budget = ShellMissBudget()
        budget.charge(2499)
        budget.canTry() shouldBe true
        budget.charge(1)
        budget.canTry() shouldBe false
    }

    @Test
    fun `budget honors custom limits`() {
        ShellMissBudget(maxFailures = 1, maxTotalMs = 10_000).apply {
            recordFailure()
            canTry() shouldBe false
        }
        ShellMissBudget(maxFailures = 10, maxTotalMs = 100).apply {
            charge(100)
            canTry() shouldBe false
        }
        ShellMissBudget(maxFailures = 0).canTry() shouldBe false
    }

    @Test
    fun `an exhausted budget allows no further tries`() {
        val budget = ShellMissBudget()
        budget.exhaust()

        budget.canTry() shouldBe false
        budget.failures shouldBe 0
        budget.chargedMs shouldBe 0
        budget.toString() shouldContain "exhausted=true"
    }

    @Test
    fun `an exhausted budget stops shell lookups`() = runTest {
        val budget = ShellMissBudget().apply { exhaust() }
        val shell = FakeTree(rootWith(TestACSNodeInfo(text = "Clear cache")))
        val context = stepContext(mockHost(rootWith(TestACSNodeInfo(text = "Storage"))), shell = shell)

        context.withShellFallback(budget) { tree -> findNodeByLabel(listOf("Clear cache"), tree) } shouldBe null

        shell.calls shouldBe 0
    }
}
