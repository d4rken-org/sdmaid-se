package eu.darken.sdmse.common.upgrade

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import java.time.Instant

class UpgradeRepoExtensionsTest : BaseTest() {

    private class FakeInfo(
        override val isPro: Boolean,
        override val isSettled: Boolean,
        override val error: Throwable? = null,
    ) : UpgradeRepo.Info {
        override val type: UpgradeRepo.Type = UpgradeRepo.Type.FOSS
        override val upgradedAt: Instant? = null
    }

    private class FakeRepo(override val upgradeInfo: Flow<UpgradeRepo.Info>) : UpgradeRepo {
        var refreshCalls = 0
        override val storeSite: String = ""
        override val upgradeSite: String = ""
        override val betaSite: String = ""
        override suspend fun refresh() {
            refreshCalls++
        }
    }

    private fun repo(pro: Boolean, settled: Boolean, error: Throwable? = null) =
        FakeRepo(MutableStateFlow(FakeInfo(pro, settled, error)))

    @Test
    fun `a Pro user has access`() = runTest {
        repo(pro = true, settled = true).hasProAccess() shouldBe true
    }

    @Test
    fun `a free user is denied right away without a refresh`() = runTest {
        val repo = repo(pro = false, settled = true)

        repo.hasProAccess() shouldBe false

        currentTime shouldBe 0
        repo.refreshCalls shouldBe 0
    }

    @Test
    fun `an unsettled or failed state that the repo reports as not Pro is denied`() = runTest {
        repo(pro = false, settled = false).hasProAccess() shouldBe false
        repo(pro = false, settled = true, error = IllegalStateException("billing")).hasProAccess() shouldBe false
        currentTime shouldBe 0
    }

    @Test
    fun `a repo that never answers is denied after a short wait`() = runTest {
        FakeRepo(MutableSharedFlow()).hasProAccess() shouldBe false
        currentTime shouldBe FIRST_ANSWER_TIMEOUT.inWholeMilliseconds
    }

    @Test
    fun `a throwing upgrade flow is denied`() = runTest {
        FakeRepo(flow { throw IllegalStateException("boom") }).hasProAccess() shouldBe false
    }

    @Test
    fun `cancellation is not swallowed into access`() = runTest {
        shouldThrow<CancellationException> {
            FakeRepo(flow { throw CancellationException("cancelled") }).hasProAccess()
        }
    }
}
