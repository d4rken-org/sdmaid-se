package eu.darken.sdmse.appcleaner.core.automation

import eu.darken.sdmse.appcleaner.core.automation.specs.oneui.OneUIHiddenBarState
import eu.darken.sdmse.common.pkgs.Pkg
import eu.darken.sdmse.common.pkgs.features.InstallId
import eu.darken.sdmse.common.user.UserHandle2
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import testhelpers.BaseTest
import javax.inject.Provider

class ClearCacheModuleTest : BaseTest() {

    private val state = OneUIHiddenBarState()
    private val verifications = ClearCacheVerifications()

    private fun module(scope: CoroutineScope) = ClearCacheModule(
        automationHost = mockk(relaxed = true),
        moduleScope = scope,
        ipcFunnel = mockk(relaxed = true),
        pkgRepo = mockk(relaxed = true),
        automationExplorerFactory = mockk(relaxed = true),
        specGenerators = Provider { emptySet() },
        userManager2 = mockk(relaxed = true),
        labelDebugger = mockk(relaxed = true),
        deviceDetective = mockk(relaxed = true),
        romTypeProvider = mockk(relaxed = true),
        automationReturnHelper = mockk(relaxed = true),
        rootManager = mockk(relaxed = true),
        adbManager = mockk(relaxed = true),
        shellTreeFactory = mockk(relaxed = true),
        oneUIHiddenBarState = state,
        verifications = verifications,
    )

    private fun task() = ClearCacheTask(
        targets = emptyList(),
        returnToApp = false,
        isWholeToolClean = false,
        onSuccess = {},
        onError = { _, _ -> },
    )

    @Test
    fun `every clean starts with a fresh hidden-bar state`() = runTest {
        val module = module(this)
        state.claimWalk("pkg.a") shouldBe true
        state.markShellVerified("pkg.b") shouldBe true

        module.process(task())
        state.hasWalked("pkg.a") shouldBe false
        state.shellVerified("pkg.b") shouldBe false

        // A second clean of the same process.
        state.claimWalk("pkg.a") shouldBe true
        module.process(task())
        state.hasWalked("pkg.a") shouldBe false
    }

    @Test
    fun `every clean starts without the verified clears of the last one`() = runTest {
        val module = module(this)
        val id = InstallId(Pkg.Id("pkg.a"), UserHandle2(handleId = 0))
        verifications.markVerified(id)

        val result = module.process(task()) as ClearCacheTask.Result

        result.verified shouldBe emptySet()
        verifications.verifiedAmong(listOf(id)) shouldBe emptySet()
    }
}
