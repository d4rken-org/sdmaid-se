package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import eu.darken.sdmse.appcleaner.core.automation.ClearCacheVerifications
import eu.darken.sdmse.appcleaner.core.automation.specs.BaseAppCleanerSpecTest
import eu.darken.sdmse.appcleaner.core.scanner.InaccessibleCache
import eu.darken.sdmse.appcleaner.core.scanner.InaccessibleCacheProvider
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.tree.ShellTree
import eu.darken.sdmse.common.device.RomType
import eu.darken.sdmse.common.pkgs.features.InstallId
import eu.darken.sdmse.common.pkgs.toPkgId
import eu.darken.sdmse.common.screen.ScreenOps
import eu.darken.sdmse.common.screen.ipc.NodeFingerprint
import eu.darken.sdmse.common.screen.ipc.NodeSnapshot
import eu.darken.sdmse.common.screen.ipc.ScreenOpsCodes
import eu.darken.sdmse.common.screen.ipc.ScreenSnapshotResult
import eu.darken.sdmse.common.user.UserHandle2
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class OneUIShellResidualTest : BaseAppCleanerSpecTest<OneUISpecs, OneUILabels>() {

    override val romType = RomType.ONEUI

    private val cacheProvider: InaccessibleCacheProvider = mockk<InaccessibleCacheProvider>().apply {
        coEvery { determineCache(any()) } returns null
    }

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
            state = OneUIHiddenBarState(),
            romTypeProvider = romTypeProvider,
            inaccessibleCacheProvider = cacheProvider,
        ),
        verifications = ClearCacheVerifications(),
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

    // F6

    @Test
    fun `a cache drop to the post-clear residual verifies the One UI shell click`() = runTest {
        setupTestScope(this)
        var reads = 0
        coEvery { cacheProvider.determineCache(any()) } answers {
            reads++
            // Pixel 8, Chrome: baseline 55119872, then 54845440 on every read after a real clear.
            cacheOf(if (reads == 1) BASELINE else RESIDUAL)
        }
        testRoot = buildTestTree(acsPageWithoutButton)
        val shell = installShellTree { ScreenOpsCodes.ACTION_OK }

        val result = captureAndRunClearCacheAction(maxAttempts = 10)

        withClue("a real clear from $BASELINE to the $RESIDUAL residual was not accepted as a verified shell click") {
            result shouldBe true
        }
        shell.actions shouldBe listOf(buttonClick)
        verify(exactly = 1) { shell.session.snapshotActiveWindow(any()) }
    }

    companion object {
        private const val SETTINGS = "com.android.settings"
        private const val BASELINE = 55_119_872L
        private const val RESIDUAL = 54_845_440L
    }
}
