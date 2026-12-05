package eu.darken.sdmse.automation.core.common.tree

import eu.darken.sdmse.automation.core.AutomationHost
import eu.darken.sdmse.automation.core.common.stepper.StepContext
import eu.darken.sdmse.automation.core.common.stepper.findNodeByLabel
import eu.darken.sdmse.automation.core.common.stepper.withShellFallbackHit
import eu.darken.sdmse.automation.core.specs.AutomationExplorer
import eu.darken.sdmse.common.progress.Progress
import eu.darken.sdmse.common.screen.ScreenOps
import io.kotest.assertions.withClue
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import testhelpers.TestACSNodeInfo

class ShellTreeRedTest : BaseTest() {

    @Test
    fun `a disabled shell tree costs the budget nothing`() = runTest {
        val mockHost = mockk<AutomationHost>().apply {
            coEvery { windowRoot() } returns TestACSNodeInfo(packageName = SETTINGS)
                .addChildren(TestACSNodeInfo(text = "Storage", packageName = SETTINGS))
        }
        val screenOps = mockk<ScreenOps>().apply { coEvery { openSession() } returns null }
        val shellTree = ShellTree(mockHost, screenOps)

        shellTree.root().shouldBeNull()
        shellTree.isDisabled shouldBe true

        val hostContext = object : AutomationExplorer.Context {
            override val host: AutomationHost = mockHost
            override val trees: Trees = Trees(acs = AcsTree(mockHost), shell = shellTree)
            override val progress: Flow<Progress.Data?> = emptyFlow()
            override fun updateProgress(update: (Progress.Data?) -> Progress.Data?) {}
        }
        val context = StepContext(hostContext = hostContext, tag = "test", stepAttempts = 1)
        val budget = ShellMissBudget()

        repeat(2) {
            context.withShellFallbackHit(budget) { tree -> findNodeByLabel(listOf("Clear cache"), tree) }.shouldBeNull()
        }

        withClue("lookups against the already disabled shell tree were counted as shell misses: $budget") {
            budget.failures shouldBe 0
        }
        budget.canTry() shouldBe true
        coVerify(exactly = 1) { screenOps.openSession() }
    }

    companion object {
        private const val SETTINGS = "com.android.settings"
    }
}
