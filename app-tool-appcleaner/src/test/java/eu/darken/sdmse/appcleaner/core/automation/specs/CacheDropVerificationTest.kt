package eu.darken.sdmse.appcleaner.core.automation.specs

import eu.darken.sdmse.automation.core.common.stepper.StepContext
import eu.darken.sdmse.automation.core.specs.AutomationExplorer
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class CacheDropVerificationTest : BaseTest() {

    private val context = StepContext(
        hostContext = mockk<AutomationExplorer.Context>(relaxed = true),
        tag = "test",
        stepAttempts = 0,
    )

    private class CountingReader(scope: CoroutineScope, answers: (Int) -> Long?) {
        var reads = 0
            private set
        val reader = CacheStatsReader(scope, "test") { answers(++reads) }
    }

    @Test
    fun `a cache read below the baseline is a drop`() = runTest {
        val counting = CountingReader(this) { read -> if (read >= 3) 10_000L else 50_000L }

        val dropped = context.awaitCacheDrop("test", counting.reader, CacheStats.Positive(50_000L))

        dropped shouldBe true
        counting.reads shouldBe 3
    }

    @Test
    fun `an empty cache is a drop`() = runTest {
        val counting = CountingReader(this) { 0L }

        context.awaitCacheDrop("test", counting.reader, CacheStats.Positive(50_000L)) shouldBe true
        counting.reads shouldBe 1
    }

    @Test
    fun `a cache that stays at the baseline is no drop after all polls`() = runTest {
        val counting = CountingReader(this) { 50_000L }

        val dropped = context.awaitCacheDrop("test", counting.reader, CacheStats.Positive(50_000L), polls = 4)

        dropped shouldBe false
        counting.reads shouldBe 4
    }

    @Test
    fun `unavailable cache stats are no drop`() = runTest {
        val counting = CountingReader(this) { null }

        context.awaitCacheDrop("test", counting.reader, CacheStats.Positive(50_000L), polls = 3) shouldBe false
        counting.reads shouldBe 3
    }

    @Test
    fun `a rejected page ends the wait before the cache read counts`() = runTest {
        val counting = CountingReader(this) { 0L }
        val checked = mutableListOf<Int>()

        val dropped = context.awaitCacheDrop(
            source = "test",
            reader = counting.reader,
            baseline = CacheStats.Positive(50_000L),
            pageCheck = { poll -> checked += poll; false },
        )

        dropped shouldBe false
        checked shouldBe listOf(1)
        counting.reads shouldBe 1
    }

    @Test
    fun `an extra drop signal counts as a drop`() = runTest {
        val counting = CountingReader(this) { 50_000L }

        val dropped = context.awaitCacheDrop(
            source = "test",
            reader = counting.reader,
            baseline = CacheStats.Positive(50_000L),
            extraDrop = { poll -> poll == 2 },
        )

        dropped shouldBe true
        counting.reads shouldBe 2
    }
}
