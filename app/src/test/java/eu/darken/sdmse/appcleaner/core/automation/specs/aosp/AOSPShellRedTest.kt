package eu.darken.sdmse.appcleaner.core.automation.specs.aosp

import android.content.res.Configuration
import android.content.res.Resources
import android.view.View
import eu.darken.sdmse.appcleaner.core.automation.specs.BaseAppCleanerSpecTest
import eu.darken.sdmse.appcleaner.core.automation.specs.SettingsStorageDumps
import eu.darken.sdmse.appcleaner.core.automation.specs.SettingsStorageDumps.findById
import eu.darken.sdmse.appcleaner.core.automation.specs.SettingsStorageDumps.pathTo
import eu.darken.sdmse.appcleaner.core.scanner.InaccessibleCache
import eu.darken.sdmse.appcleaner.core.scanner.InaccessibleCacheProvider
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.tree.ShellTree
import eu.darken.sdmse.automation.core.input.InputInjector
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
import io.mockk.coVerify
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
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class AOSPShellRedTest : BaseAppCleanerSpecTest<AOSPSpecs, AOSPLabels>() {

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

    private fun installShellStoragePage(
        dump: String,
        snapshotDelayMs: Long = 0,
        onAction: () -> Int,
    ): ShellPage {
        val snapshot = SettingsStorageDumps.shellSnapshot(dump)
        val actions = mutableListOf<ShellAction>()
        val session = mockk<ScreenOps.Session>().apply {
            every { snapshotActiveWindow(SettingsStorageDumps.SETTINGS_PKG) } answers {
                // ShellMissBudget measures wall-clock time, so this has to be a real sleep.
                if (snapshotDelayMs > 0) Thread.sleep(snapshotDelayMs)
                ScreenSnapshotResult(status = ScreenOpsCodes.SNAPSHOT_OK, root = snapshot, nodeCount = 1)
            }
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

    // Android 17 on a manufacturer without DPAD fallback: no band check can qualify without a display density.
    private fun setupWithoutDpad(scope: TestScope) {
        setupTestScope(scope)
        mockkStatic(::hasApiLevel)
        every { hasApiLevel(any()) } answers { firstArg<Int>() <= 37 }
        coEvery { inputInjector.canInject() } returns false
        every { testHost.service.performGlobalAction(any()) } returns true
    }

    // F1

    @Test
    fun `no shell click once the lookup itself used up the time budget`() = runTest {
        setupWithoutDpad(this)
        stubUnknownSizes()
        var cleared = false
        coEvery { cacheProvider.determineCache(any()) } answers { cacheOf(if (cleared) 0L else 50_000L) }
        val page = installShellStoragePage(SettingsStorageDumps.PIXEL_8, snapshotDelayMs = 2_600) {
            cleared = true
            ScreenOpsCodes.ACTION_OK
        }

        val result = captureAndRunClearCacheAction(maxAttempts = 5)

        withClue("shell click sent although the 2600ms lookup exceeded the 2500ms budget") {
            page.actions shouldBe emptyList()
        }
        verify(exactly = 0) { page.session.performAction(any(), any(), any()) }
        withClue("baseline read although the budget was already exhausted") {
            coVerify(exactly = 0) { cacheProvider.determineCache(any()) }
        }
        result shouldBe false
        verify(exactly = 1) { page.session.snapshotActiveWindow(any()) }
    }

    // F2

    private suspend fun TestScope.assertShellClickOnButton2(dump: String) {
        setupWithoutDpad(this)
        stubUnknownSizes()
        var cleared = false
        coEvery { cacheProvider.determineCache(any()) } answers { cacheOf(if (cleared) 0L else 50_000L) }
        val page = installShellStoragePage(dump) {
            cleared = true
            ScreenOpsCodes.ACTION_OK
        }

        val result = captureAndRunClearCacheAction()

        page.actions shouldBe listOf(page.clickOn(BUTTON2_ID))
        result shouldBe true
    }

    @Test
    fun `the shell click goes to the Clear cache button, not its row - Pixel 8`() = runTest {
        assertShellClickOnButton2(SettingsStorageDumps.PIXEL_8)
    }

    @Test
    fun `the shell click goes to the Clear cache button, not its row - Motorola edge 70`() = runTest {
        assertShellClickOnButton2(SettingsStorageDumps.MOTOROLA_EDGE_70)
    }

    // F3

    @Test
    fun `natural cache drift after a shell click does not verify it`() = runTest {
        setupWithoutDpad(this)
        stubUnknownSizes()
        var reads = 0
        coEvery { cacheProvider.determineCache(any()) } answers {
            reads++
            // QA: baseline 55246848, then 54845440 (-0.7 %) with the cache not cleared.
            cacheOf(if (reads == 1) 55_246_848L else 54_845_440L)
        }
        val page = installShellStoragePage(SettingsStorageDumps.PIXEL_8) { ScreenOpsCodes.ACTION_OK }

        val result = captureAndRunClearCacheAction(maxAttempts = 10)

        withClue("a -0.7% drift was accepted as a verified shell clear") {
            result shouldBe false
        }
        page.actions.size shouldBe 1
        verify(exactly = 1) { page.session.snapshotActiveWindow(any()) }
    }

    companion object {
        private const val BUTTON2_ID = "com.android.settings:id/button2"
    }
}
