package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.ACSNodeInfo.ScreenBounds
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

/** Bounds and ids from the One UI 9.5 beta storage page in the GitHub #2920 debug log (S26+, 1080x2340). */
class OneUIBottomBarTest : BaseTest() {

    private fun node(
        bounds: ScreenBounds,
        viewId: String? = null,
        pkg: String = "com.android.settings",
        kids: List<ACSNodeInfo?> = emptyList(),
        childCount: Int = kids.size,
    ): ACSNodeInfo = mockk<ACSNodeInfo>(relaxed = true).also { n ->
        every { n.viewIdResourceName } returns viewId
        every { n.packageName } returns pkg
        every { n.getScreenBounds() } returns bounds
        every { n.childCount } returns childCount
        every { n.getChild(any()) } answers { kids.getOrNull(firstArg()) }
        every { n.parent } returns null
    }

    private val window = ScreenBounds(0, 0, 1080, 2340)
    private val barBounds = ScreenBounds(0, 2178, 1080, 2340)
    private val anchorBounds = ScreenBounds(24, 265, 1056, 399)

    private fun bar(leaf: ACSNodeInfo? = node(ScreenBounds(0, 2187, 1080, 2321)), bounds: ScreenBounds = barBounds) =
        node(
            bounds,
            viewId = FLOATING_BOTTOM_CONTAINER_ID,
            kids = listOf(node(ScreenBounds(0, 2187, 1080, 2321), kids = listOf(leaf), childCount = 1)),
        )

    private fun root(vararg kids: ACSNodeInfo) = node(window, kids = kids.toList())

    @Test
    fun `empty bar from the 9_5 beta is found`() {
        root(bar()).findEmptyBottomBar(minHeightPx = 132) shouldBe barBounds
    }

    @Test
    fun `bar with a button inside is not empty`() {
        val label = node(ScreenBounds(600, 2200, 1000, 2300)).also { every { it.text } returns "Clear cache" }
        val button = node(ScreenBounds(540, 2187, 1080, 2321), kids = listOf(label))
        root(bar(leaf = button)).findEmptyBottomBar(minHeightPx = 132) shouldBe null

        val clickable = node(ScreenBounds(540, 2187, 1080, 2321)).also { every { it.isClickable } returns true }
        root(bar(leaf = clickable)).findEmptyBottomBar(minHeightPx = 132) shouldBe null
    }

    @Test
    fun `bar with two buttons is not empty`() {
        val row = node(
            ScreenBounds(0, 2187, 1080, 2321),
            kids = listOf(node(ScreenBounds(0, 2187, 540, 2321)), node(ScreenBounds(540, 2187, 1080, 2321))),
        )
        root(bar(leaf = row)).findEmptyBottomBar(minHeightPx = 132) shouldBe null
    }

    @Test
    fun `a child that can't be read does not count as empty`() {
        val chain = node(
            barBounds,
            viewId = FLOATING_BOTTOM_CONTAINER_ID,
            kids = listOf(null),
            childCount = 1,
        )
        root(chain).findEmptyBottomBar(minHeightPx = 132) shouldBe null
    }

    @Test
    fun `bar lower than the minimum height is ignored`() {
        root(bar(bounds = ScreenBounds(0, 2300, 1080, 2340))).findEmptyBottomBar(minHeightPx = 132) shouldBe null
    }

    @Test
    fun `bar reaching outside the window is ignored`() {
        root(bar(bounds = ScreenBounds(0, 2178, 1200, 2340))).findEmptyBottomBar(minHeightPx = 132) shouldBe null
    }

    @Test
    fun `page without the container has no bar`() {
        root(node(anchorBounds)).findEmptyBottomBar(minHeightPx = 132) shouldBe null
    }

    @Test
    fun `landings are classified against anchor and bar`() {
        fun classify(n: ACSNodeInfo?) =
            classifyLanding(n, "com.android.settings", "com.android.settings", anchorBounds, barBounds)

        classify(null) shouldBe Landing.UNREPORTED
        classify(node(anchorBounds, viewId = ONEUI_ENTITY_HEADER_ID)) shouldBe Landing.ANCHOR
        classify(node(ScreenBounds(24, 538, 1056, 663))) shouldBe Landing.LIST_ROW
        classify(node(ScreenBounds(30, 2190, 530, 2320))) shouldBe Landing.IN_BAR_LEFT
        classify(node(ScreenBounds(550, 2190, 1050, 2320))) shouldBe Landing.IN_BAR_RIGHT
        classify(node(ScreenBounds(0, 121, 144, 265))) shouldBe Landing.ABOVE_ANCHOR
        classify(node(ScreenBounds(0, 2100, 1080, 2250))) shouldBe Landing.ELSEWHERE
        classify(node(ScreenBounds(0, 0, 0, 0))) shouldBe Landing.ELSEWHERE
        classify(node(ScreenBounds(24, 538, 1056, 663), pkg = "com.android.systemui")) shouldBe Landing.FOREIGN
    }

    @Test
    fun `a root outside Settings is foreign, focus or not`() {
        classifyLanding(null, "com.sec.android.app.launcher", "com.android.settings", anchorBounds, barBounds) shouldBe
            Landing.FOREIGN
        classifyLanding(null, null, "com.android.settings", anchorBounds, barBounds) shouldBe Landing.FOREIGN
    }

    @Test
    fun `nothing is above an anchor without usable bounds`() {
        classifyLanding(
            node(ScreenBounds(0, 121, 144, 265)),
            "com.android.settings",
            "com.android.settings",
            ScreenBounds(0, 0, 0, 0),
            barBounds,
        ) shouldBe Landing.ELSEWHERE
    }

    private fun step(key: DpadKey, landing: Landing, dispatched: Boolean = true, settled: Boolean = true) =
        WalkStep(key, dispatched, landing, settled)

    private fun down(landing: Landing, dispatched: Boolean = true, settled: Boolean = true) =
        step(DpadKey.DOWN, landing, dispatched, settled)

    // The S26 Ultra trace from CASE-499: both buttons enabled.
    private val twoButtons = listOf(
        step(DpadKey.RIGHT, Landing.UNREPORTED),
        step(DpadKey.RIGHT, Landing.UNREPORTED),
        step(DpadKey.LEFT, Landing.UNREPORTED),
        step(DpadKey.LEFT, Landing.ABOVE_ANCHOR).copy(from = Landing.UNREPORTED),
    )

    // System UI's page in the same log: one focusable button, the first LEFT already leaves the bar.
    private val oneButton = listOf(
        step(DpadKey.RIGHT, Landing.UNREPORTED),
        step(DpadKey.RIGHT, Landing.UNREPORTED),
        step(DpadKey.LEFT, Landing.ABOVE_ANCHOR),
        step(DpadKey.LEFT, Landing.ABOVE_ANCHOR),
    )

    private val toRightButton = PillRoute(1, listOf(DpadKey.RIGHT, DpadKey.RIGHT), Landing.UNREPORTED, adaptive = true)

    @Test
    fun `two-button fingerprint straight from the anchor gives one DOWN, RIGHT, RIGHT`() {
        pickRoute(PillWalk(listOf(down(Landing.UNREPORTED)), twoButtons)) shouldBe toRightButton
    }

    @Test
    fun `stale anchor readings before the bar allow a second DOWN`() {
        pickRoute(PillWalk(listOf(down(Landing.ANCHOR), down(Landing.UNREPORTED)), twoButtons)) shouldBe
            PillRoute(2, listOf(DpadKey.RIGHT, DpadKey.RIGHT), Landing.UNREPORTED, adaptive = true)
    }

    @Test
    fun `one focusable button gives no route`() {
        pickRoute(PillWalk(listOf(down(Landing.UNREPORTED)), oneButton)) shouldBe null
    }

    @Test
    fun `any deviation from the fingerprint gives no route`() {
        val entry = listOf(down(Landing.UNREPORTED))
        pickRoute(PillWalk(entry, twoButtons.dropLast(1))) shouldBe null
        pickRoute(PillWalk(entry, twoButtons + step(DpadKey.LEFT, Landing.ABOVE_ANCHOR))) shouldBe null
        pickRoute(PillWalk(entry, emptyList())) shouldBe null
        twoButtons.indices.forEach { i ->
            val notSent = twoButtons.toMutableList().also { it[i] = it[i].copy(dispatched = false) }
            pickRoute(PillWalk(entry, notSent)) shouldBe null
            val unsettled = twoButtons.toMutableList().also { it[i] = it[i].copy(settled = false) }
            pickRoute(PillWalk(entry, unsettled)) shouldBe null
        }
        val exitElsewhere = twoButtons.toMutableList().also { it[3] = it[3].copy(landing = Landing.ELSEWHERE) }
        pickRoute(PillWalk(entry, exitElsewhere)) shouldBe null
        val wrongKey = twoButtons.toMutableList().also { it[0] = it[0].copy(key = DpadKey.LEFT) }
        pickRoute(PillWalk(entry, wrongKey)) shouldBe null
    }

    @Test
    fun `RIGHTs that weren't read match the fingerprint, an unread LEFT doesn't`() {
        val entry = listOf(down(Landing.UNREPORTED))
        val unreadRights = twoButtons.map { if (it.key == DpadKey.RIGHT) it.copy(landing = null, reads = 0) else it }
        pickRoute(PillWalk(entry, unreadRights)) shouldBe toRightButton
        val unreadLeft = twoButtons.toMutableList().also { it[2] = it[2].copy(landing = null, reads = 0) }
        pickRoute(PillWalk(entry, unreadLeft)) shouldBe null
        val oneButtonUnread = oneButton.map { if (it.key == DpadKey.RIGHT) it.copy(landing = null, reads = 0) else it }
        pickRoute(PillWalk(entry, oneButtonUnread)) shouldBe null
    }

    @Test
    fun `focus outside the bar or unknown right before the second LEFT gives no route`() {
        val entry = listOf(down(Landing.UNREPORTED))
        listOf(Landing.ABOVE_ANCHOR, null).forEach { from ->
            val walk = twoButtons.toMutableList().also { it[3] = it[3].copy(from = from) }
            pickRoute(PillWalk(entry, walk)) shouldBe null
        }
    }

    @Test
    fun `focusable list rows before the bar allow a DOWN each`() {
        // CASE-529, Google app: a permission button row between the header and the bar.
        pickRoute(PillWalk(listOf(down(Landing.LIST_ROW), down(Landing.UNREPORTED)), twoButtons)) shouldBe
            PillRoute(2, listOf(DpadKey.RIGHT, DpadKey.RIGHT), Landing.UNREPORTED, adaptive = true, viaListRows = true)
        pickRoute(
            PillWalk(listOf(down(Landing.ANCHOR), down(Landing.LIST_ROW), down(Landing.UNREPORTED)), twoButtons),
        ) shouldBe PillRoute(
            3,
            listOf(DpadKey.RIGHT, DpadKey.RIGHT),
            Landing.UNREPORTED,
            adaptive = true,
            viaListRows = true,
        )
    }

    @Test
    fun `anything but anchor or list row readings before the bar gives no route`() {
        pickRoute(PillWalk(listOf(down(Landing.ELSEWHERE)), twoButtons)) shouldBe null
        pickRoute(PillWalk(listOf(down(Landing.ABOVE_ANCHOR), down(Landing.UNREPORTED)), twoButtons)) shouldBe null
        pickRoute(PillWalk(listOf(down(Landing.ANCHOR), down(Landing.ANCHOR)), twoButtons)) shouldBe null
    }

    @Test
    fun `an unsent or unsettled DOWN gives no route`() {
        pickRoute(PillWalk(listOf(down(Landing.UNREPORTED, dispatched = false)), twoButtons)) shouldBe null
        pickRoute(PillWalk(listOf(down(Landing.UNREPORTED, settled = false)), twoButtons)) shouldBe null
        pickRoute(PillWalk(listOf(down(Landing.ANCHOR, settled = false), down(Landing.UNREPORTED)), twoButtons)) shouldBe
            null
    }

    @Test
    fun `reported focus in the bar keeps its own fixed routes`() {
        pickRoute(PillWalk(listOf(down(Landing.IN_BAR_RIGHT)), emptyList())) shouldBe
            PillRoute(1, emptyList(), Landing.IN_BAR_RIGHT, adaptive = false)
        pickRoute(PillWalk(listOf(down(Landing.IN_BAR_LEFT)), listOf(step(DpadKey.RIGHT, Landing.IN_BAR_RIGHT)))) shouldBe
            PillRoute(1, listOf(DpadKey.RIGHT), Landing.IN_BAR_RIGHT, adaptive = false)
        pickRoute(PillWalk(listOf(down(Landing.IN_BAR_LEFT)), listOf(step(DpadKey.RIGHT, Landing.UNREPORTED)))) shouldBe
            null
    }
}
