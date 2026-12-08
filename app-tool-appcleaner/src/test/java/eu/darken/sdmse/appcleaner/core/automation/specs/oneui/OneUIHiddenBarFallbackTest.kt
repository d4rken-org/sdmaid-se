package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.util.DisplayMetrics
import eu.darken.sdmse.automation.core.AutomationHost
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.ACSNodeInfo.ScreenBounds
import eu.darken.sdmse.automation.core.common.stepper.StepContext
import eu.darken.sdmse.automation.core.errors.StepAbortException
import eu.darken.sdmse.automation.core.specs.AutomationExplorer
import eu.darken.sdmse.automation.core.specs.isSystemLayoutRtl
import eu.darken.sdmse.common.BuildWrap
import eu.darken.sdmse.common.device.RomType
import eu.darken.sdmse.common.device.RomTypeProvider
import eu.darken.sdmse.common.pkgs.features.InstallId
import eu.darken.sdmse.common.pkgs.features.Installed
import eu.darken.sdmse.common.pkgs.toPkgId
import eu.darken.sdmse.common.user.UserHandle2
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class OneUIHiddenBarFallbackTest : BaseTest() {

    private class Node(
        override val viewIdResourceName: String? = null,
        private val bounds: ScreenBounds = ScreenBounds(0, 0, 0, 0),
        private val children: List<Node> = emptyList(),
    ) : ACSNodeInfo {
        override val text: CharSequence? = null
        override val contentDescription: CharSequence? = null
        override val className: CharSequence? = null
        override val packageName: CharSequence = "com.android.settings"
        override val isClickable = false
        override val isEnabled = true
        override val isCheckable = false
        override val isScrollable = false
        override val isFocused = false
        override val isAccessibilityFocused = false
        override val childCount: Int get() = children.size
        override val parent: ACSNodeInfo? = null
        override fun getChild(index: Int): ACSNodeInfo? = children.getOrNull(index)
        override fun performAction(action: Int) = false
        override fun refresh() = false
        override fun getBoundsInScreen(outBounds: Rect) = Unit
        override fun getScreenBounds() = bounds
        override fun findFocus(focusType: Int): ACSNodeInfo? = null
    }

    /** One UI 9.5's storage page: the header anchor and the drawn but empty bottom bar. */
    private fun storagePage(withAnchor: Boolean = true) = Node(
        bounds = ScreenBounds(0, 0, 1080, 2400),
        children = listOfNotNull(
            Node(ONEUI_ENTITY_HEADER_ID, ScreenBounds(28, 292, 1052, 459)).takeIf { withAnchor },
            Node(FLOATING_BOTTOM_CONTAINER_ID, ScreenBounds(0, 2178, 1080, 2340)),
        ),
    )

    private val romTypeProvider = mockk<RomTypeProvider>().apply { coEvery { getRomType() } returns RomType.AUTO }
    private val state = OneUIHiddenBarState()
    private val fallback = OneUIHiddenBarFallback(
        state = state,
        romTypeProvider = romTypeProvider,
        inaccessibleCacheProvider = mockk(relaxed = true),
    )
    private val pkg = mockk<Installed>().apply {
        every { installId } returns InstallId("test.pkg".toPkgId(), UserHandle2(0))
        every { applicationInfo } returns null
    }
    private val service = mockk<AccessibilityService>(relaxed = true).apply {
        every { resources.displayMetrics } returns mockk<DisplayMetrics>(relaxed = true).also { it.density = 3f }
    }
    private val host = mockk<AutomationHost>(relaxed = true).apply {
        coEvery { windowRoot() } returns null
        every { service } returns this@OneUIHiddenBarFallbackTest.service
    }
    private val hostContext = mockk<AutomationExplorer.Context>(relaxed = true).also {
        every { it.host } returns host
    }
    private val ctx = StepContext(hostContext = hostContext, tag = "test", stepAttempts = 0)

    // A new session per plan run, like OneUISpecs creates one.
    private fun session() = fallback.Session(pkg, setOf("Clear cache"), setOf("Cache"), setOf("Data"))

    /** Enough label misses for the bar check to confirm the empty bar twice. */
    private suspend fun OneUIHiddenBarFallback.Session.missLabels(): Boolean {
        repeat(11) { if (onNoLabel(ctx)) return true }
        return false
    }

    private var sdkMocked = false

    private fun onAndroid17() {
        if (sdkMocked) return
        mockkObject(BuildWrap.VERSION)
        sdkMocked = true
        every { BuildWrap.VERSION.SDK_INT } returns 37
    }

    @AfterEach
    fun teardown() {
        if (sdkMocked) unmockkObject(BuildWrap.VERSION)
    }

    @Test
    fun `after a verified shell click the pill walk stays out, in later plan runs too`() = runTest {
        session().onShellVerified(ctx)
        session().onNoLabel(ctx) shouldBe false
        coVerify(exactly = 0) { romTypeProvider.getRomType() }
    }

    @Test
    fun `a verified shell click is forgotten by the next clean`() = runTest {
        session().onShellVerified(ctx)
        state.startClean()
        state.shellVerified(pkg.installId.toString()) shouldBe false
        session().onNoLabel(ctx) shouldBe false
        coVerify(exactly = 1) { romTypeProvider.getRomType() }
    }

    @Test
    fun `a walk that isn't eligible can't act, an unchecked one still can`() = runTest {
        val session = session()
        session.cannotAct() shouldBe false
        // Not eligible in a JVM test: not API 37.
        session.onNoLabel(ctx) shouldBe false
        session.cannotAct() shouldBe true
    }

    @Test
    fun `without a verified shell click a missing label goes on to the pill walk's checks`() = runTest {
        session().onNoLabel(ctx) shouldBe false
        coVerify(exactly = 1) { romTypeProvider.getRomType() }
    }

    @Test
    fun `eligibility needs Android 17 and an undetected ROM, not a recording debug log`() = runTest {
        onAndroid17()
        val session = session()
        session.onNoLabel(ctx) shouldBe false
        session.cannotAct() shouldBe false

        coEvery { romTypeProvider.getRomType() } returns RomType.ONEUI
        val forced = session()
        forced.onNoLabel(ctx) shouldBe false
        forced.cannotAct() shouldBe true
    }

    @Test
    fun `an app already tried in this clean ends once the empty bar shows, without a key`() = runTest {
        onAndroid17()
        coEvery { host.windowRoot() } returns storagePage()
        state.claimWalk(pkg.installId.toString())

        val replay = session()
        val e = shouldThrow<StepAbortException> { replay.missLabels() }
        e.replayable shouldBe false
        e.message shouldContain "already tried"
        replay.cannotAct() shouldBe true
        verify(exactly = 0) { service.performGlobalAction(any()) }
    }

    @Test
    fun `a second clean in the same process tries the app again`() = runTest {
        onAndroid17()
        // No header anchor: the second clean's attempt claims the app, then ends it for that reason.
        coEvery { host.windowRoot() } returns storagePage(withAnchor = false)
        val key = pkg.installId.toString()
        state.claimWalk(key)

        state.startClean()
        state.hasWalked(key) shouldBe false
        val e = shouldThrow<StepAbortException> { session().missLabels() }
        e.replayable shouldBe false
        e.message shouldContain ONEUI_ENTITY_HEADER_ID
        state.hasWalked(key) shouldBe true
    }

    @Test
    fun `a walk cut short by the attempt timeout ends the app on the retried attempt`() = runTest {
        onAndroid17()
        val page = storagePage()
        var reads = 0
        // Two bar checks, then the walk's own window read is cancelled like a timed-out attempt.
        coEvery { host.windowRoot() } answers {
            if (++reads == 3) throw CancellationException("attempt timeout")
            page
        }
        val session = session()
        shouldThrow<CancellationException> { session.missLabels() }

        val e = shouldThrow<StepAbortException> { session.onNoLabel(ctx) }
        e.message shouldContain "interrupted"
    }

    @Test
    fun `with presses off the app ends without a key`() = runTest {
        onAndroid17()
        coEvery { host.windowRoot() } returns storagePage()
        state.closeLatch(forProcess = true)

        val e = shouldThrow<StepAbortException> { session().missLabels() }
        e.message shouldContain "presses are off"
        state.hasWalked(pkg.installId.toString()) shouldBe false
        verify(exactly = 0) { service.performGlobalAction(any()) }
    }

    @Test
    fun `a right-to-left layout ends the app without a key`() = runTest {
        onAndroid17()
        coEvery { host.windowRoot() } returns storagePage()
        mockkStatic(AutomationExplorer.Context::isSystemLayoutRtl)
        try {
            every { any<AutomationExplorer.Context>().isSystemLayoutRtl() } returns true
            val session = session()
            val e = shouldThrow<StepAbortException> { session.missLabels() }
            e.replayable shouldBe false
            e.message shouldContain "right-to-left"
            session.cannotAct() shouldBe true
            verify(exactly = 0) { service.performGlobalAction(any()) }
        } finally {
            unmockkStatic(AutomationExplorer.Context::isSystemLayoutRtl)
        }
    }
}
