package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import eu.darken.sdmse.appcleaner.core.automation.ClearCacheVerifications
import eu.darken.sdmse.appcleaner.core.automation.specs.BaseAppCleanerSpecTest
import eu.darken.sdmse.appcleaner.core.scanner.InaccessibleCache
import eu.darken.sdmse.appcleaner.core.scanner.InaccessibleCacheProvider
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.crawl
import eu.darken.sdmse.automation.core.common.tree.ShellTree
import eu.darken.sdmse.automation.core.errors.StepAbortException
import eu.darken.sdmse.common.device.RomType
import eu.darken.sdmse.common.device.RomTypeProvider
import eu.darken.sdmse.common.pkgs.features.InstallId
import eu.darken.sdmse.common.pkgs.features.Installed
import eu.darken.sdmse.common.pkgs.toPkgId
import eu.darken.sdmse.common.screen.ScreenOps
import eu.darken.sdmse.common.screen.ipc.NodeFingerprint
import eu.darken.sdmse.common.screen.ipc.NodeSnapshot
import eu.darken.sdmse.common.screen.ipc.ScreenOpsCodes
import eu.darken.sdmse.common.screen.ipc.ScreenSnapshotResult
import eu.darken.sdmse.common.user.UserHandle2
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import testhelpers.TestACSNodeInfo

class OneUISpecsTest : BaseAppCleanerSpecTest<OneUISpecs, OneUILabels>() {

    override val romType = RomType.ONEUI

    // No cache stats by default.
    private val cacheProvider: InaccessibleCacheProvider = mockk<InaccessibleCacheProvider>().apply {
        coEvery { determineCache(any()) } returns null
    }

    private val hiddenBarState = OneUIHiddenBarState()
    private val verifications = ClearCacheVerifications()

    private fun Installed.isVerified(): Boolean = verifications.verifiedAmong(listOf(installId)).isNotEmpty()

    // The walk's own eligibility check: a call shows that the walk was consulted.
    private val walkRomTypeProvider = mockk<RomTypeProvider>().apply { coEvery { getRomType() } returns RomType.AUTO }

    override fun createLabels(): OneUILabels = mockk()

    override fun createSpec() = OneUISpecs(
        ipcFunnel = ipcFunnel,
        deviceDetective = deviceDetective,
        oneUILabels = labels,
        storageEntryFinder = storageEntryFinder,
        romTypeProvider = romTypeProvider,
        stepper = stepper,
        inaccessibleCacheProvider = cacheProvider,
        hiddenBarFallback = OneUIHiddenBarFallback(
            state = hiddenBarState,
            romTypeProvider = walkRomTypeProvider,
            inaccessibleCacheProvider = cacheProvider,
        ),
        verifications = verifications,
    )

    override fun mockLabelDefaults() {
        every { labels.getStorageEntryDynamic(any()) } returns emptySet()
        every { labels.getStorageEntryLabels(any()) } returns setOf("Storage")
        every { labels.getClearCacheDynamic(any()) } returns emptySet()
        every { labels.getClearCacheLabels(any()) } returns setOf("Clear cache")
        every { labels.getMobileDataAntiDynamic(any()) } returns emptySet()
        every { labels.getMobileDataAntiLabels(any()) } returns emptySet()
        every { labels.getCacheRowLabels(any()) } returns setOf("Cache")
        every { labels.getDataRowLabels(any()) } returns setOf("Data")
    }

    // ============================================================
    // OneUI-specific tests
    // ============================================================

    @Test
    fun `clear cache finds button by label priority not tree order - Polish localization - GitHub 2046`() = runTest {
        // This test verifies the fix for GitHub issue #2046
        // In Polish: "Pamięć cache" = cache memory (label/header that appears first in tree)
        //           "Wyczyść pamięć podręczną" = clear cache (button that should be found)
        // Bug: tree-order search found "Pamięć cache" label before the actual button
        // Fix: label-priority search finds "Wyczyść pamięć podręczną" first because it's first in label list

        val acsLog = """
            ACS-DEBUG: 0: text='null', class=android.widget.FrameLayout, clickable=false, checkable=false enabled=true, id=null pkg=com.android.settings, identity=root, bounds=Rect(0, 0 - 1080, 2400)
            ACS-DEBUG: -1: text='null', class=android.widget.LinearLayout, clickable=false, checkable=false enabled=true, id=null pkg=com.android.settings, identity=layout1, bounds=Rect(0, 0 - 1080, 400)
            ACS-DEBUG: --2: text='Pamięć cache', class=android.widget.TextView, clickable=false, checkable=false enabled=true, id=android:id/title pkg=com.android.settings, identity=cache_label, bounds=Rect(50, 100 - 500, 150)
            ACS-DEBUG: --2: text='128 MB', class=android.widget.TextView, clickable=false, checkable=false enabled=true, id=android:id/summary pkg=com.android.settings, identity=cache_size, bounds=Rect(50, 150 - 500, 200)
            ACS-DEBUG: -1: text='null', class=android.widget.LinearLayout, clickable=false, checkable=false enabled=true, id=null pkg=com.android.settings, identity=layout2, bounds=Rect(0, 400 - 1080, 600)
            ACS-DEBUG: --2: text='Wyczyść pamięć podręczną', class=android.widget.Button, clickable=true, checkable=false enabled=true, id=com.android.settings:id/button pkg=com.android.settings, identity=clear_btn, bounds=Rect(50, 450 - 500, 550)
        """.trimIndent()

        testRoot = buildTestTree(acsLog)

        // Labels in priority order: clear cache button label first, then cache label
        every { labels.getClearCacheDynamic(any()) } returns emptySet()
        every { labels.getClearCacheLabels(any()) } returns setOf(
            "Wyczyść pamięć podręczną",  // Clear cache - should be found first (priority)
            "Pamięć cache",               // Cache memory - should NOT be found (lower priority)
        )

        val result = captureAndRunClearCacheAction()

        result shouldBe true
        // Verify the correct button was clicked, not the cache label
        val clearCacheButton = testRoot.crawl().first { it.node.text == "Wyczyść pamięć podręczną" }.node as TestACSNodeInfo
        clearCacheButton.performedActions shouldBe listOf(ACSNodeInfo.ACTION_CLICK)
    }

    @Test
    fun `clear cache handles nested button text in OneUI 8_5+ style`() = runTest {
        // On newer One UI versions, the text "Wyczyść pamięć podręczną" is nested inside a non-clickable
        // TextView, and the clickable parent needs to be found

        val acsLog = """
            ACS-DEBUG: 0: text='null', class=android.widget.FrameLayout, clickable=false, checkable=false enabled=true, id=null pkg=com.android.settings, identity=root, bounds=Rect(0, 0 - 1080, 2400)
            ACS-DEBUG: -1: text='null', class=android.widget.LinearLayout, clickable=true, checkable=false enabled=true, id=com.android.settings:id/button_container pkg=com.android.settings, identity=btn_container, bounds=Rect(0, 400 - 1080, 600)
            ACS-DEBUG: --2: text='Wyczyść pamięć podręczną', class=android.widget.TextView, clickable=false, checkable=false enabled=true, id=null pkg=com.android.settings, identity=btn_text, bounds=Rect(50, 450 - 500, 550)
        """.trimIndent()

        testRoot = buildTestTree(acsLog)

        every { labels.getClearCacheDynamic(any()) } returns emptySet()
        every { labels.getClearCacheLabels(any()) } returns setOf("Wyczyść pamięć podręczną")

        val result = captureAndRunClearCacheAction()

        result shouldBe true
        // The clickable parent container should have been clicked, not the text itself
        val buttonContainer = testRoot.crawl().first { it.node.viewIdResourceName == "com.android.settings:id/button_container" }.node as TestACSNodeInfo
        buttonContainer.performedActions shouldBe listOf(ACSNodeInfo.ACTION_CLICK)
    }

    // ============================================================
    // Shell tree: a Clear cache button the service doesn't get
    // ============================================================

    private data class ShellAction(val path: List<Int>, val action: Int, val fingerprint: NodeFingerprint)

    private fun snap(
        index: Int,
        text: String? = null,
        className: String,
        viewId: String? = null,
        isClickable: Boolean = false,
        top: Int,
        bottom: Int,
        children: List<NodeSnapshot> = emptyList(),
    ) = NodeSnapshot(
        index = index,
        text = text,
        contentDescription = null,
        className = className,
        packageName = SETTINGS,
        viewIdResourceName = viewId,
        isClickable = isClickable,
        isEnabled = true,
        isCheckable = false,
        isScrollable = false,
        isFocused = false,
        isAccessibilityFocused = false,
        left = 0,
        top = top,
        right = 1080,
        bottom = bottom,
        children = children,
    )

    // One UI 8.5+ style: the label sits in a TextView inside a clickable container.
    private val buttonContainer = snap(
        index = 1,
        className = "android.widget.LinearLayout",
        viewId = "com.android.settings:id/button_container",
        isClickable = true,
        top = 400,
        bottom = 600,
        children = listOf(
            snap(index = 0, text = "Clear cache", className = "android.widget.TextView", top = 450, bottom = 550),
        ),
    )
    private val shellPage = snap(
        index = 0,
        className = "android.widget.FrameLayout",
        top = 0,
        bottom = 2400,
        children = listOf(
            snap(index = 0, text = "Storage", className = "android.widget.TextView", viewId = "android:id/title", top = 100, bottom = 150),
            buttonContainer,
        ),
    )
    private val buttonClick = ShellAction(listOf(1), ACSNodeInfo.ACTION_CLICK, NodeFingerprint.from(buttonContainer))

    private val acsPageWithoutButton = """
        ACS-DEBUG: 0: text='null', class=android.widget.FrameLayout, clickable=false, checkable=false enabled=true, id=null pkg=com.android.settings, identity=root, bounds=Rect(0, 0 - 1080, 2400)
        ACS-DEBUG: -1: text='Storage', class=android.widget.TextView, clickable=false, checkable=false enabled=true, id=android:id/title pkg=com.android.settings, identity=title, bounds=Rect(0, 100 - 1080, 150)
    """.trimIndent()

    private fun cacheOf(bytes: Long) = InaccessibleCache(
        identifier = InstallId("test.pkg".toPkgId(), UserHandle2(0)),
        isSystemApp = false,
        itemCount = 2,
        totalSize = bytes,
        publicSize = null,
        theoreticalPaths = emptySet(),
    )

    private class ShellRecorder(val session: ScreenOps.Session, val actions: List<ShellAction>)

    private fun installShellTree(onAction: () -> Int): ShellRecorder {
        val actions = mutableListOf<ShellAction>()
        val session = mockk<ScreenOps.Session>().apply {
            every { snapshotActiveWindow(SETTINGS) } returns ScreenSnapshotResult(
                status = ScreenOpsCodes.SNAPSHOT_OK,
                root = shellPage,
                nodeCount = 4,
            )
            every { performAction(any(), any(), any()) } answers {
                actions += ShellAction(firstArg<IntArray>().toList(), secondArg(), thirdArg())
                onAction()
            }
            every { close() } just Runs
        }
        val screenOps = mockk<ScreenOps>().apply { coEvery { openSession() } returns session }
        shellTree = ShellTree(testHost, screenOps)
        return ShellRecorder(session, actions)
    }

    @Test
    fun `a shell click on a hidden Clear cache button counts once the cache drops`() = runTest {
        setupTestScope(this)
        var cleared = false
        coEvery { cacheProvider.determineCache(any()) } answers { cacheOf(if (cleared) 0L else 50_000L) }
        testRoot = buildTestTree(acsPageWithoutButton)
        val shell = installShellTree {
            cleared = true
            ScreenOpsCodes.ACTION_OK
        }

        val pkg = createTestPkg()
        val result = captureAndRunClearCacheAction(pkg = pkg)

        result shouldBe true
        shell.actions shouldBe listOf(buttonClick)
        pkg.isVerified() shouldBe true
    }

    @Test
    fun `a delivered shell click without a cache drop fails and ends the shell tries`() = runTest {
        setupTestScope(this)
        coEvery { cacheProvider.determineCache(any()) } returns cacheOf(50_000L)
        testRoot = buildTestTree(acsPageWithoutButton)
        val shell = installShellTree { ScreenOpsCodes.ACTION_OK }
        val pkg = createTestPkg()

        val result = captureAndRunClearCacheAction(pkg = pkg, maxAttempts = 10)

        result shouldBe false
        shell.actions shouldBe listOf(buttonClick)
        verify(exactly = 1) { shell.session.snapshotActiveWindow(any()) }
        pkg.isVerified() shouldBe false
    }

    @Test
    fun `an unverified shell click falls through to the hidden-bar walk`() = runTest {
        setupTestScope(this)
        coEvery { cacheProvider.determineCache(any()) } returns cacheOf(50_000L)
        testRoot = buildTestTree(acsPageWithoutButton)
        installShellTree { ScreenOpsCodes.ACTION_OK }
        val pkg = createTestPkg()

        captureAndRunClearCacheAction(pkg = pkg, maxAttempts = 10) shouldBe false
        coVerify(atLeast = 1) { walkRomTypeProvider.getRomType() }
        // The walk was consulted, but no press of it verified a clear.
        pkg.isVerified() shouldBe false
    }

    @Test
    fun `a verified shell click never consults the hidden-bar walk`() = runTest {
        setupTestScope(this)
        var cleared = false
        coEvery { cacheProvider.determineCache(any()) } answers { cacheOf(if (cleared) 0L else 50_000L) }
        testRoot = buildTestTree(acsPageWithoutButton)
        installShellTree {
            cleared = true
            ScreenOpsCodes.ACTION_OK
        }

        captureAndRunClearCacheAction() shouldBe true
        coVerify(exactly = 0) { walkRomTypeProvider.getRomType() }
    }

    @Test
    fun `with the shell route spent and no walk possible the app ends at once`() = runTest {
        setupTestScope(this)
        coEvery { cacheProvider.determineCache(any()) } returns cacheOf(50_000L)
        testRoot = buildTestTree(acsPageWithoutButton)
        val shell = installShellTree { ScreenOpsCodes.ACTION_OK }

        // The walk isn't eligible in a JVM test (not API 37), so nothing is left after the shell click.
        val abort = shouldThrow<StepAbortException> {
            captureAndRunClearCacheAction(maxAttempts = 10, rethrowAbort = true)
        }
        abort.replayable shouldBe false
        shell.actions shouldBe listOf(buttonClick)
    }

    @Test
    fun `without ADB a missing button doesn't end the app early`() = runTest {
        setupTestScope(this)
        val screenOps = mockk<ScreenOps>().apply { coEvery { openSession() } returns null }
        shellTree = ShellTree(testHost, screenOps)
        testRoot = buildTestTree(acsPageWithoutButton)

        captureAndRunClearCacheAction(maxAttempts = 10, rethrowAbort = true) shouldBe false
    }

    @Test
    fun `stale shell clicks fail and stop after three failures`() = runTest {
        setupTestScope(this)
        coEvery { cacheProvider.determineCache(any()) } returns cacheOf(50_000L)
        testRoot = buildTestTree(acsPageWithoutButton)
        val shell = installShellTree { ScreenOpsCodes.ACTION_STALE }

        val result = captureAndRunClearCacheAction(maxAttempts = 10)

        result shouldBe false
        shell.actions shouldBe List(3) { buttonClick }
        verify(exactly = 3) { shell.session.snapshotActiveWindow(any()) }
    }

    @Test
    fun `no shell click on One UI without a positive cache baseline`() = runTest {
        setupTestScope(this)
        coEvery { cacheProvider.determineCache(any()) } returns cacheOf(0L)
        testRoot = buildTestTree(acsPageWithoutButton)
        val shell = installShellTree { ScreenOpsCodes.ACTION_OK }

        val result = captureAndRunClearCacheAction(maxAttempts = 10)

        result shouldBe false
        shell.actions shouldBe emptyList()
        verify(exactly = 3) { shell.session.snapshotActiveWindow(any()) }
    }

    @Test
    fun `a Clear cache button the service gets is clicked without the shell tree or a cache check`() = runTest {
        setupTestScope(this)
        val screenOps = mockk<ScreenOps>()
        shellTree = ShellTree(testHost, screenOps)
        testRoot = buildTestTree(
            """
            ACS-DEBUG: 0: text='null', class=android.widget.FrameLayout, clickable=false, checkable=false enabled=true, id=null pkg=com.android.settings, identity=root, bounds=Rect(0, 0 - 1080, 2400)
            ACS-DEBUG: -1: text='Clear cache', class=android.widget.Button, clickable=true, checkable=false enabled=true, id=com.android.settings:id/button pkg=com.android.settings, identity=clear_btn, bounds=Rect(50, 450 - 500, 550)
            """.trimIndent()
        )

        val pkg = createTestPkg()
        val result = captureAndRunClearCacheAction(pkg = pkg)

        result shouldBe true
        // Nothing checked the cache after this click.
        pkg.isVerified() shouldBe false
        val button = testRoot.crawl().first { it.node.text == "Clear cache" }.node as TestACSNodeInfo
        button.performedActions shouldBe listOf(ACSNodeInfo.ACTION_CLICK)
        coVerify(exactly = 0) { screenOps.openSession() }
        coVerify(exactly = 0) { cacheProvider.determineCache(any()) }
    }

    @Test
    fun `a shell tree without ADB leaves a missing Clear cache button as it is`() = runTest {
        setupTestScope(this)
        val screenOps = mockk<ScreenOps>().apply { coEvery { openSession() } returns null }
        shellTree = ShellTree(testHost, screenOps)
        testRoot = buildTestTree(acsPageWithoutButton)

        val result = captureAndRunClearCacheAction(maxAttempts = 10)

        result shouldBe false
        coVerify(exactly = 1) { screenOps.openSession() }
        coVerify(exactly = 0) { cacheProvider.determineCache(any()) }
    }

    companion object {
        private const val SETTINGS = "com.android.settings"
    }
}
