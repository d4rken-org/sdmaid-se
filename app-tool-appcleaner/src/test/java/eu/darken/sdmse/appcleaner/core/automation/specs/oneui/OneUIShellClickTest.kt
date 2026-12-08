package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import eu.darken.sdmse.appcleaner.core.automation.specs.CacheStatsReader
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.stepper.StepContext
import eu.darken.sdmse.automation.core.common.tree.ShellMissBudget
import eu.darken.sdmse.common.pkgs.features.Installed
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class OneUIShellClickTest : BaseTest() {

    private val pkg = mockk<Installed>(relaxed = true)
    private val ctx = StepContext(hostContext = mockk(relaxed = true), tag = "test", stepAttempts = 0)

    private class Page(var cacheRow: Long?) {
        var clicked = false
        val button = mockk<ACSNodeInfo>(relaxed = true).apply {
            every { isClickable } returns true
            every { isEnabled } returns true
            every { performAction(any()) } answers {
                if (firstArg<Int>() == ACSNodeInfo.ACTION_CLICK) clicked = true
                true
            }
        }
    }

    private suspend fun TestScope.click(
        page: Page,
        rowAfterClick: Long?,
        budget: ShellMissBudget = ShellMissBudget(),
    ): Boolean {
        // CASE-554: StorageStats kept 2220032 bytes through all 16 polls.
        val stats = CacheStatsReader(backgroundScope, "test") { 2_220_032L }
        return with(ctx) {
            clickClearCacheViaShell(
                candidate = page.button,
                pkg = pkg,
                cacheStats = stats,
                budget = budget,
                readCacheRow = { if (page.clicked) rowAfterClick else page.cacheRow },
            )
        }
    }

    @Test
    fun `the Cache row dropping to 0 B verifies the click while StorageStats lag`() = runTest {
        val budget = ShellMissBudget()
        click(Page(cacheRow = 2_220_000L), rowAfterClick = 0L, budget = budget) shouldBe true
        budget.exhausted shouldBe false
    }

    @Test
    fun `a minor Cache row drop doesn't verify`() = runTest {
        val budget = ShellMissBudget()
        click(Page(cacheRow = 2_220_000L), rowAfterClick = 2_000_000L, budget = budget) shouldBe false
        budget.exhausted shouldBe true
    }

    @Test
    fun `without a readable Cache row only StorageStats verify`() = runTest {
        click(Page(cacheRow = null), rowAfterClick = 0L) shouldBe false
        click(Page(cacheRow = 0L), rowAfterClick = 0L) shouldBe false
    }

    @Test
    fun `a cache drop counts only at half the baseline or below`() {
        cacheDropped(baseline = 6_000_000, now = 2_999_999) shouldBe true
        cacheDropped(baseline = 6_000_000, now = 3_000_000) shouldBe false
        cacheDropped(baseline = 6_000_000, now = 0) shouldBe true
        cacheDropped(baseline = 7, now = 3) shouldBe true
        cacheDropped(baseline = 7, now = 4) shouldBe false
        cacheDropped(baseline = 1, now = 0) shouldBe true
        cacheDropped(baseline = 0, now = 0) shouldBe false
        cacheDropped(baseline = 6_000_000, now = -1) shouldBe false
    }
}
