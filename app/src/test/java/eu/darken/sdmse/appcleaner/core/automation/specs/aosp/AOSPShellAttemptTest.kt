package eu.darken.sdmse.appcleaner.core.automation.specs.aosp

import android.accessibilityservice.AccessibilityService
import android.content.res.Configuration
import android.content.res.Resources
import android.view.View
import eu.darken.sdmse.appcleaner.core.automation.ClearCacheVerifications
import eu.darken.sdmse.appcleaner.core.automation.specs.BaseAppCleanerSpecTest
import eu.darken.sdmse.appcleaner.core.automation.specs.SettingsStorageDumps
import eu.darken.sdmse.appcleaner.core.automation.specs.SettingsStorageDumps.findById
import eu.darken.sdmse.appcleaner.core.automation.specs.SettingsStorageDumps.pathTo
import eu.darken.sdmse.appcleaner.core.scanner.InaccessibleCache
import eu.darken.sdmse.appcleaner.core.scanner.InaccessibleCacheProvider
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.stepper.AutomationStep
import eu.darken.sdmse.automation.core.common.stepper.StepContext
import eu.darken.sdmse.automation.core.common.tree.ShellTree
import eu.darken.sdmse.automation.core.errors.PlanAbortException
import eu.darken.sdmse.automation.core.errors.StepAbortException
import eu.darken.sdmse.automation.core.input.InputInjector
import eu.darken.sdmse.automation.core.specs.AutomationSpec
import eu.darken.sdmse.common.BuildWrap
import eu.darken.sdmse.common.device.RomType
import eu.darken.sdmse.common.hasApiLevel
import eu.darken.sdmse.common.pkgs.features.InstallId
import eu.darken.sdmse.common.pkgs.toPkgId
import eu.darken.sdmse.common.screen.ScreenOps
import eu.darken.sdmse.common.screen.ipc.NodeFingerprint
import eu.darken.sdmse.common.screen.ipc.NodeSnapshot
import eu.darken.sdmse.common.screen.ipc.ScreenOpsCodes
import eu.darken.sdmse.common.screen.ipc.ScreenSnapshotResult
import eu.darken.sdmse.common.ui.SizeParser
import eu.darken.sdmse.common.user.UserHandle2
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkConstructor
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkConstructor
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class AOSPShellAttemptTest : BaseAppCleanerSpecTest<AOSPSpecs, AOSPLabels>() {

    override val romType = RomType.AOSP

    private val inputInjector: InputInjector = mockk<InputInjector>().apply {
        coEvery { canInject() } returns false
    }

    private val cacheProvider: InaccessibleCacheProvider = mockk<InaccessibleCacheProvider>().apply {
        coEvery { determineCache(any()) } returns null
    }

    override fun createLabels(): AOSPLabels = mockk()

    override fun createSpec() = AOSPSpecs(
        ipcFunnel = ipcFunnel,
        deviceDetective = deviceDetective,
        aospLabels = labels,
        storageEntryFinder = storageEntryFinder,
        romTypeProvider = romTypeProvider,
        stepper = stepper,
        inputInjector = inputInjector,
        inaccessibleCacheProvider = cacheProvider,
        verifications = ClearCacheVerifications(),
    )

    override fun mockLabelDefaults() {
        every { labels.getStorageEntryDynamic(any()) } returns emptySet()
        every { labels.getStorageEntryStatic(any()) } returns setOf("Storage")
        every { labels.getComputingSizeDynamic(any()) } returns emptySet()
        every { labels.getClearCacheDynamic(any()) } returns emptySet()
        every { labels.getClearCacheStatic(any()) } returns setOf("Clear cache")
        every { labels.getCacheSizeLabelDynamic(any()) } returns emptySet()
        every { labels.getCacheSizeLabelStatic(any()) } returns setOf("Cache")
    }

    @BeforeEach
    fun aospSetup() {
        mockkObject(BuildWrap)
        every { BuildWrap.MANUFACTOR } returns "TestOEM"
        every { BuildWrap.PRODUCT } returns "test_product"
        mockkStatic(Resources::class)
        every { Resources.getSystem() } returns mockk<Resources> {
            every { configuration } returns mockk<Configuration> {
                every { layoutDirection } returns View.LAYOUT_DIRECTION_LTR
            }
        }
    }

    @AfterEach
    fun cleanup() {
        unmockkStatic(::hasApiLevel)
        unmockkObject(BuildWrap)
        unmockkConstructor(SizeParser::class)
        unmockkStatic(Resources::class)
    }

    private data class ShellAction(val path: List<Int>, val action: Int, val fingerprint: NodeFingerprint)

    private class ShellPage(
        val snapshot: NodeSnapshot,
        val session: ScreenOps.Session,
        val actions: List<ShellAction>,
    ) {
        fun clickOn(viewId: String) = ShellAction(
            path = snapshot.pathTo(viewId)!!,
            action = ACSNodeInfo.ACTION_CLICK,
            fingerprint = NodeFingerprint.from(snapshot.findById(viewId)!!),
        )
    }

    // The service gets [dump] without its DATA_SENSITIVE row, the shell tree gets all of it after [misses] snapshots
    // that match nothing.
    private fun installShellStoragePage(dump: String, misses: Int = 0, onAction: () -> Int): ShellPage {
        val snapshot = SettingsStorageDumps.shellSnapshot(dump)
        val actions = mutableListOf<ShellAction>()
        val miss = ScreenSnapshotResult(status = ScreenOpsCodes.SNAPSHOT_NO_MATCH, root = null, nodeCount = 0)
        val hit = ScreenSnapshotResult(status = ScreenOpsCodes.SNAPSHOT_OK, root = snapshot, nodeCount = 1)
        val session = mockk<ScreenOps.Session>().apply {
            every { snapshotActiveWindow(SettingsStorageDumps.SETTINGS_PKG) } returnsMany List(misses) { miss } + hit
            every { performAction(any(), any(), any()) } answers {
                actions += ShellAction(firstArg<IntArray>().toList(), secondArg(), thirdArg())
                onAction()
            }
            every { close() } just Runs
        }
        val screenOps = mockk<ScreenOps>().apply { coEvery { openSession() } returns session }
        shellTree = ShellTree(testHost, screenOps)
        testRoot = SettingsStorageDumps.acsTree(dump)
        return ShellPage(snapshot, session, actions)
    }

    private fun stubUnknownSizes() {
        mockkConstructor(SizeParser::class)
        every { anyConstructed<SizeParser>().parse(any()) } returns null
    }

    private fun cacheOf(bytes: Long) = InaccessibleCache(
        identifier = InstallId("test.pkg".toPkgId(), UserHandle2(0)),
        isSystemApp = false,
        itemCount = 2,
        totalSize = bytes,
        publicSize = null,
        theoreticalPaths = emptySet(),
    )

    // Pixel on Android 16: DPAD fallback through the manufacturer allowlist.
    private fun setupAllowlistedDpad(scope: TestScope) {
        setupTestScope(scope)
        mockkStatic(::hasApiLevel)
        every { hasApiLevel(any()) } answers { firstArg<Int>() <= 36 }
        every { BuildWrap.MANUFACTOR } returns "Google"
        every { BuildWrap.PRODUCT } returns "lynx_beta"
        coEvery { inputInjector.canInject() } returns false
    }

    // Records every global action; DPAD_CENTER runs [onCenter].
    private fun recordGlobalActions(onCenter: () -> Unit): List<Int> {
        val actions = mutableListOf<Int>()
        every { testHost.service.performGlobalAction(any()) } answers {
            val action = firstArg<Int>()
            actions += action
            if (action == AccessibilityService.GLOBAL_ACTION_DPAD_CENTER) onCenter()
            true
        }
        return actions
    }

    // The Clear cache step's nodeAction, to be run one pass at a time like the Stepper does.
    private suspend fun captureClearCacheNodeAction(): suspend StepContext.() -> Boolean {
        var captured: (suspend StepContext.() -> Boolean)? = null
        coEvery { stepper.process(any(), any()) } coAnswers {
            val step = secondArg<AutomationStep>()
            if (step.descriptionInternal.contains("cache", ignoreCase = true)) captured = step.nodeAction
            Unit
        }
        val plan = (createSpec().getClearCache(createTestPkg()) as AutomationSpec.Explorer).createPlan()
        plan.invoke(testContext)
        return captured!!
    }

    private fun stepContext(stepAttempts: Int) = StepContext(
        hostContext = testContext,
        tag = "test",
        stepAttempts = stepAttempts,
    )

    private sealed interface Pass {
        data class Returned(val value: Boolean) : Pass
        data class Threw(val error: Throwable) : Pass
    }

    private suspend fun (suspend StepContext.() -> Boolean).pass(context: StepContext): Pass = try {
        Pass.Returned(this.invoke(context))
    } catch (e: Throwable) {
        Pass.Threw(e)
    }

    // The Stepper retries any other Exception in a fresh attempt; aborts end the step or plan instead.
    private fun Pass.endsStepAttempt(): Boolean {
        val error = (this as? Pass.Threw)?.error ?: return false
        return error is Exception &&
            error !is CancellationException &&
            error !is StepAbortException &&
            error !is PlanAbortException
    }

    // Passes of a fresh step attempt until one returns true, at most [maxPasses].
    private suspend fun (suspend StepContext.() -> Boolean).runAttempt(stepAttempts: Int, maxPasses: Int = 10): Boolean {
        val context = stepContext(stepAttempts)
        repeat(maxPasses) { if (this@runAttempt.invoke(context)) return true }
        return false
    }

    // F5

    @Test
    fun `an unverified shell click ends the step attempt and DPAD runs in the next one`() = runTest {
        setupAllowlistedDpad(this)
        stubUnknownSizes()
        var centerSent = false
        coEvery { cacheProvider.determineCache(any()) } answers { cacheOf(if (centerSent) 0L else 50_000L) }
        val globalActions = recordGlobalActions { centerSent = true }
        val page = installShellStoragePage(SettingsStorageDumps.PIXEL_8) { ScreenOpsCodes.ACTION_OK }
        val nodeAction = captureClearCacheNodeAction()

        val shellPass = nodeAction.pass(stepContext(stepAttempts = 0))

        page.actions shouldBe listOf(page.clickOn(BUTTON2_ID))
        withClue("the pass with the delivered but unverified shell click ended with $shellPass instead of an exception the Stepper retries in a fresh attempt") {
            shellPass.endsStepAttempt() shouldBe true
        }
        withClue("global actions sent in the shell click's pass") {
            globalActions shouldBe emptyList()
        }

        val result = nodeAction.runAttempt(stepAttempts = 1)

        result shouldBe true
        withClue("the next attempt went back to the shell tree although its budget is used up") {
            verify(exactly = 1) { page.session.snapshotActiveWindow(any()) }
            page.actions.size shouldBe 1
        }
        globalActions.count { it == AccessibilityService.GLOBAL_ACTION_DPAD_CENTER } shouldBe 1
    }

    @Test
    fun `an unverified shell click on the DPAD pass sends no DPAD key in that pass`() = runTest {
        setupAllowlistedDpad(this)
        stubUnknownSizes()
        var centerSent = false
        coEvery { cacheProvider.determineCache(any()) } answers { cacheOf(if (centerSent) 0L else 50_000L) }
        val globalActions = recordGlobalActions { centerSent = true }
        // The button only shows up in the shell tree on the third pass, the first one that may run DPAD.
        val page = installShellStoragePage(SettingsStorageDumps.PIXEL_8, misses = 2) { ScreenOpsCodes.ACTION_OK }
        val nodeAction = captureClearCacheNodeAction()
        val firstAttempt = stepContext(stepAttempts = 0)

        nodeAction.pass(firstAttempt) shouldBe Pass.Returned(false)
        nodeAction.pass(firstAttempt) shouldBe Pass.Returned(false)
        page.actions shouldBe emptyList()
        globalActions shouldBe emptyList()

        val shellPass = nodeAction.pass(firstAttempt)

        page.actions shouldBe listOf(page.clickOn(BUTTON2_ID))
        withClue("global actions sent in the same pass as the unverified shell click") {
            globalActions shouldBe emptyList()
        }
        withClue("the pass with the delivered but unverified shell click ended with $shellPass instead of an exception the Stepper retries in a fresh attempt") {
            shellPass.endsStepAttempt() shouldBe true
        }

        val result = nodeAction.runAttempt(stepAttempts = 1)

        result shouldBe true
        withClue("the next attempt went back to the shell tree although its budget is used up") {
            verify(exactly = 3) { page.session.snapshotActiveWindow(any()) }
            page.actions.size shouldBe 1
        }
        globalActions.count { it == AccessibilityService.GLOBAL_ACTION_DPAD_CENTER } shouldBe 1
    }

    companion object {
        private const val BUTTON2_ID = "com.android.settings:id/button2"
    }
}
