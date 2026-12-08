package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import eu.darken.sdmse.appcleaner.core.automation.specs.CacheStats
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

/**
 * Walk, route, replay and press against a simulated One UI 9.5 storage page: the header, a pill whose buttons
 * take DPAD focus but report none, and the app bar's up button above the header. Focus moves as in the CASE-499
 * debug log. The pill's buttons act on the page: "Clear data" opens its confirmation dialog, "Clear cache" empties
 * the cache.
 */
class OneUIPillWalkTest : BaseTest() {

    private enum class Phase { WALK, REPLAY }

    /** The [nth] [key] sent in [phase]. */
    private data class KeyEvent(val phase: Phase, val key: DpadKey, val nth: Int)

    private fun walk(key: DpadKey, nth: Int = 1) = KeyEvent(Phase.WALK, key, nth)
    private fun replay(key: DpadKey, nth: Int = 1) = KeyEvent(Phase.REPLAY, key, nth)

    /** Where DOWN takes focus that is already in the pill. Not observed on a device yet. */
    private enum class DownInPill { STAYS, TO_HEADER }

    private class StoragePage(
        cacheEnabled: Boolean = true,
        /** What the Cache row shows, which can lag behind whether "Clear cache" takes focus. */
        var cacheRow: Long? = CACHE,
        var statsCache: Long = CACHE,
        var data: Long = DATA,
        private val downInPill: DownInPill = DownInPill.STAYS,
        /** A focusable button in the list between the header and the pill, like a permission row. */
        private val listButton: Boolean = false,
        /** The buttons report input focus, as a bar that isn't hidden from the service would. */
        private val reportsFocus: Boolean = false,
    ) {
        private val buttons = listOfNotNull(CLEAR_DATA, CLEAR_CACHE.takeIf { cacheEnabled })

        private sealed interface Pos {
            data object Header : Pos
            data object Up : Pos
            data object ListButton : Pos
            data class Button(val index: Int) : Pos
        }

        /** Dispatched, but focus doesn't move. */
        var swallowed = emptySet<KeyEvent>()

        /** Reported as not dispatched; focus doesn't move. */
        var undispatched = emptySet<KeyEvent>()

        /** How many readings after the key still show the focus from before it. */
        var staleReads = emptyMap<KeyEvent, Int>()

        /** For how long after the key every reading, polls included, still shows the focus from before it. */
        var staleMs = emptyMap<KeyEvent, Long>()
        private var staleUntil = -1L

        /** After the key, readings alternate between the focus from before and after it until the next key. */
        var flapping = emptySet<KeyEvent>()

        private var pos: Pos = Pos.Header
        private val counts = mutableMapOf<Pair<Phase, DpadKey>, Int>()
        private var stalePos: Pos = Pos.Header
        private var staleLeft = 0
        private var flap = false
        private var flapStale = false

        var centers = 0
        var backs = 0
        var explorations = 0

        /** Virtual time, advanced by the walk's pauses. */
        var clockMs = 0L
        var dialogShown = false
        var pressed: String? = null
        val replays = mutableListOf<RouteReplay>()
        val steps = mutableListOf<Pair<String, WalkStep>>()

        private val focusedButton: String? get() = (pos as? Pos.Button)?.let { buttons[it.index] }
        var replaying = false
        private val phase: Phase get() = if (replaying) Phase.REPLAY else Phase.WALK

        private fun move(key: DpadKey) {
            val current = pos
            pos = when (key) {
                DpadKey.DOWN -> when {
                    current == Pos.Header && listButton -> Pos.ListButton
                    current == Pos.Header || current == Pos.ListButton -> Pos.Button(0)
                    current is Pos.Button && downInPill == DownInPill.TO_HEADER -> Pos.Header
                    else -> current
                }

                DpadKey.RIGHT -> if (current is Pos.Button && current.index < buttons.lastIndex) {
                    Pos.Button(current.index + 1)
                } else {
                    current
                }

                DpadKey.LEFT -> when {
                    current is Pos.Button && current.index > 0 -> Pos.Button(current.index - 1)
                    current is Pos.Button -> Pos.Up
                    else -> current
                }
            }
        }

        private fun landing(p: Pos) = when (p) {
            Pos.Header -> Landing.ANCHOR
            Pos.Up -> Landing.ABOVE_ANCHOR
            Pos.ListButton -> Landing.LIST_ROW
            is Pos.Button -> when {
                !reportsFocus -> Landing.UNREPORTED
                p.index == 0 -> Landing.IN_BAR_LEFT
                else -> Landing.IN_BAR_RIGHT
            }
        }

        /** What the next read would return, without counting as one. */
        private fun peekLanding() = when {
            flap -> landing(if (flapStale) stalePos else pos)
            staleLeft > 0 || clockMs < staleUntil -> landing(stalePos)
            else -> landing(pos)
        }

        val walkOps = WalkOps(
            bootstrap = {
                pos = Pos.Header
                staleLeft = 0
                flap = false
                true
            },
            send = { key ->
                val nth = (counts[phase to key] ?: 0) + 1
                counts[phase to key] = nth
                val event = KeyEvent(phase, key, nth)
                if (event in undispatched) {
                    false
                } else {
                    val before = pos
                    if (event !in swallowed) move(key)
                    stalePos = before
                    staleLeft = staleReads[event] ?: 0
                    staleUntil = staleMs[event]?.let { clockMs + it } ?: -1L
                    flap = event in flapping
                    flapStale = true
                    true
                }
            },
            read = {
                when {
                    flap -> landing(if (flapStale) stalePos else pos).also { flapStale = !flapStale }
                    staleLeft > 0 -> {
                        staleLeft--
                        landing(stalePos)
                    }

                    clockMs < staleUntil -> landing(stalePos)

                    else -> landing(pos)
                }
            },
            peek = { peekLanding() },
            pause = { clockMs += it },
            clockMs = { clockMs },
            onStep = { label, step -> steps.add(label to step) },
        )

        fun pressOps(route: PillRoute) = PressOps(
            readLanding = { landing(pos) },
            replayRoute = {
                replaying = true
                replayRoute(walkOps, route).also { replays.add(it) }.ok
            },
            pageIntact = { !dialogShown },
            frontWindow = { if (dialogShown) FrontWindow.REPLACED else FrontWindow.STORAGE_PAGE },
            readRows = { StorageRows(cache = cacheRow, data = data) },
            readCacheStats = { CacheStats.of(statsCache) },
            timeLeftMs = { null },
            center = {
                centers++
                pressed = focusedButton
                when (focusedButton) {
                    // One UI 9.5 asks first (CASE-562 screenshot): the dialog replaces the page, nothing is deleted.
                    CLEAR_DATA -> dialogShown = true

                    CLEAR_CACHE -> {
                        statsCache = 0
                        cacheRow = 0
                    }
                }
                true
            },
            back = {
                backs++
                dialogShown = false
                true
            },
        )
    }

    /** Null if the walk shows no route. */
    private suspend fun StoragePage.clean(
        state: OneUIHiddenBarState = OneUIHiddenBarState(),
        key: String = "pkg.a",
        layout: RouteLayout = RouteLayout(manageSpace = false),
        polls: Int = 4,
    ): PressOutcome? = pressWithRouteCache(
        tag = "test",
        layout = layout,
        state = state,
        explore = {
            explorations++
            replaying = false
            walkOps.bootstrap()
            pickRoute(walkPill(walkOps))
        },
        press = { route ->
            pressHiddenClearCache(
                tag = "test",
                key = key,
                expected = route.expected,
                state = state,
                dryRun = false,
                ops = pressOps(route),
                polls = polls,
                pollDelayMs = 10,
            )
        },
    )

    private suspend fun assertNextAppRefused(state: OneUIHiddenBarState) {
        val next = StoragePage()
        next.clean(state, key = "pkg.b") shouldBe PressOutcome.SKIPPED
        next.centers shouldBe 0
    }

    @Test
    fun `later apps reuse the learned route without exploring, and prove two buttons on the way`() = runTest {
        val state = OneUIHiddenBarState()
        val first = StoragePage()
        first.clean(state, key = "pkg.a") shouldBe PressOutcome.CLEARED
        first.explorations shouldBe 1

        val second = StoragePage()
        second.clean(state, key = "pkg.b") shouldBe PressOutcome.CLEARED
        second.explorations shouldBe 0
        second.pressed shouldBe CLEAR_CACHE
        second.replays.single().sent shouldBe
            listOf(DpadKey.DOWN, DpadKey.RIGHT, DpadKey.LEFT, DpadKey.RIGHT, DpadKey.RIGHT)
    }

    @Test
    fun `a cached route on a one-button bar with a Cache size fails before CENTER and presses nothing`() = runTest {
        val state = OneUIHiddenBarState()
        StoragePage().clean(state, key = "pkg.a") shouldBe PressOutcome.CLEARED

        // Clear cache doesn't take focus although the Cache row shows a size: the LEFT of the check leaves the bar.
        val oneButton = StoragePage(cacheEnabled = false, cacheRow = CACHE)
        oneButton.clean(state, key = "pkg.b") shouldBe PressOutcome.NO_ROUTE
        oneButton.centers shouldBe 0
        oneButton.data shouldBe DATA
        oneButton.explorations shouldBe 1
        state.isLatchOpen() shouldBe true
        state.cachedRoute(RouteLayout(manageSpace = false)) shouldBe null
    }

    @Test
    fun `a list-row page explores itself and leaves the cached standard route in place`() = runTest {
        val state = OneUIHiddenBarState()
        StoragePage().clean(state, key = "pkg.a") shouldBe PressOutcome.CLEARED
        val standard = state.cachedRoute(RouteLayout(manageSpace = false))

        // CASE-529's Google app: the cached single DOWN ends on the list button, the replay fails before CENTER.
        val withList = StoragePage(listButton = true)
        withList.clean(state, key = "pkg.b") shouldBe PressOutcome.CLEARED
        withList.explorations shouldBe 1
        withList.centers shouldBe 1
        withList.replays.map { it.ok } shouldBe listOf(false, true)
        withList.replays.last().sent shouldBe listOf(DpadKey.DOWN, DpadKey.DOWN, DpadKey.RIGHT, DpadKey.RIGHT)
        state.cachedRoute(RouteLayout(manageSpace = false)) shouldBe standard

        val plain = StoragePage()
        plain.clean(state, key = "pkg.c") shouldBe PressOutcome.CLEARED
        plain.explorations shouldBe 0
        plain.replays.single().sent shouldBe
            listOf(DpadKey.DOWN, DpadKey.RIGHT, DpadKey.LEFT, DpadKey.RIGHT, DpadKey.RIGHT)
    }

    @Test
    fun `a list-row route learned first isn't cached, the next standard app explores`() = runTest {
        val state = OneUIHiddenBarState()
        StoragePage(listButton = true).clean(state, key = "pkg.a") shouldBe PressOutcome.CLEARED
        state.cachedRoute(RouteLayout(manageSpace = false)) shouldBe null

        val plain = StoragePage()
        plain.clean(state, key = "pkg.b") shouldBe PressOutcome.CLEARED
        plain.explorations shouldBe 1
        state.cachedRoute(RouteLayout(manageSpace = false))?.downs shouldBe 1
    }

    @Test
    fun `a cached route that fails for this app is replaced by the standard route exploring finds`() = runTest {
        val state = OneUIHiddenBarState()
        StoragePage().clean(state, key = "pkg.a") shouldBe PressOutcome.CLEARED

        // The replay's only DOWN is eaten, so the cached route doesn't land; exploring works.
        val eaten = StoragePage().apply { swallowed = setOf(replay(DpadKey.DOWN)) }
        eaten.clean(state, key = "pkg.b") shouldBe PressOutcome.CLEARED
        eaten.explorations shouldBe 1
        state.cachedRoute(RouteLayout(manageSpace = false))?.viaListRows shouldBe false
    }

    @Test
    fun `routes are cached per layout`() = runTest {
        val state = OneUIHiddenBarState()
        StoragePage().clean(state, key = "pkg.a") shouldBe PressOutcome.CLEARED

        val manageSpace = StoragePage()
        manageSpace.clean(state, key = "pkg.b", layout = RouteLayout(manageSpace = true)) shouldBe PressOutcome.CLEARED
        manageSpace.explorations shouldBe 1
    }

    @Test
    fun `a cached route never presses at cache 0`() = runTest {
        val state = OneUIHiddenBarState()
        StoragePage().clean(state, key = "pkg.a") shouldBe PressOutcome.CLEARED

        val empty = StoragePage(cacheEnabled = false, cacheRow = 0L)
        empty.clean(state, key = "pkg.b") shouldBe PressOutcome.SKIPPED
        empty.centers shouldBe 0
        empty.explorations shouldBe 0
    }

    @Test
    fun `a swallowed RIGHT in a cached replay still ends on Clear cache`() = runTest {
        val state = OneUIHiddenBarState()
        StoragePage().clean(state, key = "pkg.a") shouldBe PressOutcome.CLEARED

        // Replay RIGHTs 2 and 3 are the closing double RIGHT after the check's LEFT.
        listOf(2, 3).forEach { nth ->
            val page = StoragePage().apply { swallowed = setOf(replay(DpadKey.RIGHT, nth)) }
            page.clean(state, key = "pkg.$nth") shouldBe PressOutcome.CLEARED
            page.pressed shouldBe CLEAR_CACHE
        }
    }

    @Test
    fun `a Clear data press opens its dialog, BACK cancels it, the data stays and it counts as a wrong button`() = runTest {
        val state = OneUIHiddenBarState()
        val page = StoragePage().apply {
            swallowed = setOf(replay(DpadKey.RIGHT, 1), replay(DpadKey.RIGHT, 2))
        }
        page.clean(state) shouldBe PressOutcome.WRONG_BUTTON
        page.pressed shouldBe CLEAR_DATA
        page.backs shouldBe 1
        page.data shouldBe DATA
        state.isLatchOpen() shouldBe false
    }

    @Test
    fun `a list button above the pill costs one more DOWN and still clears`() = runTest {
        // CASE-529, Google app: DOWN went to a permission button row first, then into the pill.
        val page = StoragePage(listButton = true)
        page.clean() shouldBe PressOutcome.CLEARED
        page.pressed shouldBe CLEAR_CACHE
        page.replays.single().sent shouldBe listOf(DpadKey.DOWN, DpadKey.DOWN, DpadKey.RIGHT, DpadKey.RIGHT)
    }

    @Test
    fun `a run clears app after app until one press goes wrong`() = runTest {
        val state = OneUIHiddenBarState()
        StoragePage().clean(state, key = "pkg.a") shouldBe PressOutcome.CLEARED
        StoragePage(listButton = true).clean(state, key = "pkg.b") shouldBe PressOutcome.CLEARED

        // A cached replay: swallowing the closing double RIGHT leaves focus on Clear data after the check's LEFT.
        val wrong = StoragePage().apply { swallowed = setOf(replay(DpadKey.RIGHT, 2), replay(DpadKey.RIGHT, 3)) }
        wrong.clean(state, key = "pkg.c") shouldBe PressOutcome.WRONG_BUTTON

        val after = StoragePage()
        after.clean(state, key = "pkg.d") shouldBe PressOutcome.SKIPPED
        after.centers shouldBe 0
    }

    @Test
    fun `both buttons enabled clears the cache and keeps the data`() = runTest {
        val page = StoragePage()
        page.clean() shouldBe PressOutcome.CLEARED
        page.pressed shouldBe CLEAR_CACHE
        page.centers shouldBe 1
        page.data shouldBe DATA
        page.replays.single().sent shouldBe listOf(DpadKey.DOWN, DpadKey.RIGHT, DpadKey.RIGHT)
    }

    @Test
    fun `Clear cache disabled gives no route`() = runTest {
        val page = StoragePage(cacheEnabled = false, cacheRow = 0L)
        page.clean() shouldBe PressOutcome.NO_ROUTE
        page.centers shouldBe 0
    }

    @Test
    fun `a swallowed RIGHT in the replay still clears`() = runTest {
        val page = StoragePage().apply { swallowed = setOf(replay(DpadKey.RIGHT)) }
        page.clean() shouldBe PressOutcome.CLEARED
        page.pressed shouldBe CLEAR_CACHE
    }

    @Test
    fun `a swallowed first RIGHT in the walk still clears`() = runTest {
        // The walk's trace then looks like the normal one, so only the double RIGHT keeps the press on target.
        val page = StoragePage().apply { swallowed = setOf(walk(DpadKey.RIGHT)) }
        page.clean() shouldBe PressOutcome.CLEARED
        page.pressed shouldBe CLEAR_CACHE
    }

    @Test
    fun `both replay RIGHTs swallowed press Clear data once and stop every further press`() = runTest {
        val state = OneUIHiddenBarState()
        val page = StoragePage().apply { swallowed = setOf(replay(DpadKey.RIGHT, 1), replay(DpadKey.RIGHT, 2)) }
        page.clean(state) shouldBe PressOutcome.WRONG_BUTTON
        page.pressed shouldBe CLEAR_DATA
        page.centers shouldBe 1
        assertNextAppRefused(state)
    }

    @Test
    fun `one-button pill with a swallowed LEFT and a Cache row showing a size presses Clear data once`() = runTest {
        // The swallowed LEFT makes the one-button walk match the two-button fingerprint.
        val state = OneUIHiddenBarState()
        val page = StoragePage(cacheEnabled = false, cacheRow = CACHE).apply { swallowed = setOf(walk(DpadKey.LEFT)) }
        page.clean(state) shouldBe PressOutcome.WRONG_BUTTON
        page.pressed shouldBe CLEAR_DATA
        page.centers shouldBe 1
        assertNextAppRefused(state)
    }

    @Test
    fun `one-button pill with a swallowed LEFT and an empty Cache row sends no CENTER`() = runTest {
        val state = OneUIHiddenBarState()
        val page = StoragePage(cacheEnabled = false, cacheRow = 0L, statsCache = CACHE).apply {
            swallowed = setOf(walk(DpadKey.LEFT))
        }
        page.clean(state) shouldBe PressOutcome.SKIPPED
        page.centers shouldBe 0
        state.isLatchOpen() shouldBe true
    }

    @Test
    fun `a stale first DOWN in the walk allows a second DOWN the replay doesn't need`() = runTest {
        val page = StoragePage().apply { staleReads = mapOf(walk(DpadKey.DOWN) to 2) }
        page.clean() shouldBe PressOutcome.CLEARED
        page.replays.single().sent shouldBe listOf(DpadKey.DOWN, DpadKey.RIGHT, DpadKey.RIGHT)
    }

    @Test
    fun `an eaten first DOWN in the replay uses the second DOWN the walk allowed`() = runTest {
        val page = StoragePage().apply {
            staleReads = mapOf(walk(DpadKey.DOWN) to 2)
            swallowed = setOf(replay(DpadKey.DOWN))
        }
        page.clean() shouldBe PressOutcome.CLEARED
        page.replays.single().sent shouldBe listOf(DpadKey.DOWN, DpadKey.DOWN, DpadKey.RIGHT, DpadKey.RIGHT)
    }

    @Test
    fun `an eaten first DOWN with no second DOWN allowed sends no CENTER`() = runTest {
        val state = OneUIHiddenBarState()
        val page = StoragePage().apply { swallowed = setOf(replay(DpadKey.DOWN)) }
        page.clean(state) shouldBe PressOutcome.ROUTE_FAILED
        page.replays.single().sent shouldBe listOf(DpadKey.DOWN)
        page.centers shouldBe 0
        state.isLatchOpen() shouldBe true
    }

    @Test
    fun `a second DOWN sent inside the pill either stays or fails closed`() = runTest {
        // The walk's first DOWN is eaten, so the route allows two. In the replay, the first DOWN enters the pill
        // but both readings still show the header, so the second DOWN goes to a pill button.
        val expected = mapOf(
            DownInPill.STAYS to PressOutcome.CLEARED,
            DownInPill.TO_HEADER to PressOutcome.ROUTE_FAILED,
        )
        expected.forEach { (mode, outcome) ->
            val page = StoragePage(downInPill = mode).apply {
                swallowed = setOf(walk(DpadKey.DOWN))
                staleReads = mapOf(replay(DpadKey.DOWN) to 2)
            }
            page.clean() shouldBe outcome
            page.centers shouldBe if (outcome == PressOutcome.CLEARED) 1 else 0
        }
    }

    @Test
    fun `focus slow to move after DOWN settles on a later reading, in the walk and the replay`() = runTest {
        // CASE-526: 200 ms after DOWN focus still read as the header, 200 ms later inside the bar.
        val page = StoragePage().apply {
            staleReads = mapOf(walk(DpadKey.DOWN) to 1, replay(DpadKey.DOWN) to 1)
        }
        page.clean() shouldBe PressOutcome.CLEARED
        page.pressed shouldBe CLEAR_CACHE
        page.steps.first { it.first == "down 1" }.second.apply {
            landing shouldBe Landing.UNREPORTED
            settled shouldBe true
            reads shouldBe 3
        }
        page.replays.single().sent shouldBe listOf(DpadKey.DOWN, DpadKey.RIGHT, DpadKey.RIGHT)
    }

    @Test
    fun `a cached replay reads DOWN until it agrees, paces RIGHT unread and reads LEFT and the last key twice`() = runTest {
        val state = OneUIHiddenBarState()
        StoragePage().clean(state, key = "pkg.a") shouldBe PressOutcome.CLEARED

        val page = StoragePage()
        page.clean(state, key = "pkg.b") shouldBe PressOutcome.CLEARED
        page.steps.map { (label, step) -> Triple(label, step.key, step.reads) } shouldBe listOf(
            Triple("replay down 1", DpadKey.DOWN, 2),
            Triple("replay tail 1", DpadKey.RIGHT, 0),
            Triple("replay tail 2", DpadKey.LEFT, 2),
            Triple("replay tail 3", DpadKey.RIGHT, 0),
            Triple("replay tail 4", DpadKey.RIGHT, 2),
        )
        page.steps.single { it.first == "replay tail 1" }.second.landing shouldBe null
        // Simulated pauses, not device latency.
        page.clockMs shouldBe 2 * DOWN_WAIT_MS + RIGHT_PACE_MS + 2 * SIDE_WAIT_MS + RIGHT_PACE_MS + 2 * SIDE_WAIT_MS
    }

    @Test
    fun `a stale first LEFT on a one-button bar disagrees with the next reading and gives no route`() = runTest {
        // Clear data is the only button although the Cache row shows a size; the first LEFT really left the bar.
        val page = StoragePage(cacheEnabled = false, cacheRow = CACHE).apply {
            staleReads = mapOf(walk(DpadKey.LEFT) to 1)
        }
        page.clean() shouldBe PressOutcome.NO_ROUTE
        page.centers shouldBe 0
        page.data shouldBe DATA
        page.steps.first { it.first == "horizontal 3" }.second.settled shouldBe false
    }

    @Test
    fun `a first LEFT read stale twice is caught by where focus sits before the second LEFT`() = runTest {
        val page = StoragePage(cacheEnabled = false, cacheRow = CACHE).apply {
            staleReads = mapOf(walk(DpadKey.LEFT) to 2)
        }
        page.clean() shouldBe PressOutcome.NO_ROUTE
        page.centers shouldBe 0
        page.steps.first { it.first == "horizontal 3" }.second.apply {
            landing shouldBe Landing.UNREPORTED
            settled shouldBe true
        }
        page.steps.first { it.first == "horizontal 4" }.second.from shouldBe Landing.ABOVE_ANCHOR
    }

    @Test
    fun `a first walk LEFT that takes 300 ms to show on a one-button bar still gives no route`() = runTest {
        // Two replay-length readings and the peek before the second LEFT would all be stale; the walk's are not.
        val page = StoragePage(cacheEnabled = false, cacheRow = CACHE).apply {
            staleMs = mapOf(walk(DpadKey.LEFT) to 300L)
        }
        page.clean() shouldBe PressOutcome.NO_ROUTE
        page.centers shouldBe 0
        page.data shouldBe DATA
    }

    @Test
    fun `a stale LEFT in a cached replay on a one-button bar ends the replay at that LEFT`() = runTest {
        val state = OneUIHiddenBarState()
        StoragePage().clean(state, key = "pkg.a") shouldBe PressOutcome.CLEARED

        val page = StoragePage(cacheEnabled = false, cacheRow = CACHE).apply {
            staleReads = mapOf(replay(DpadKey.LEFT) to 1)
        }
        page.clean(state, key = "pkg.b") shouldBe PressOutcome.NO_ROUTE
        page.replays.first().sent shouldBe listOf(DpadKey.DOWN, DpadKey.RIGHT, DpadKey.LEFT)
        page.centers shouldBe 0
        page.data shouldBe DATA
    }

    @Test
    fun `a bar that reports focus gets its RIGHT read and its fixed route`() = runTest {
        val page = StoragePage(reportsFocus = true)
        page.clean() shouldBe PressOutcome.CLEARED
        page.steps.first { it.first == "horizontal 1" }.second.landing shouldBe Landing.IN_BAR_RIGHT
        page.replays.single().sent shouldBe listOf(DpadKey.DOWN, DpadKey.RIGHT)
        page.pressed shouldBe CLEAR_CACHE
    }

    @Test
    fun `an undispatched walk RIGHT gives no route`() = runTest {
        val page = StoragePage().apply { undispatched = setOf(walk(DpadKey.RIGHT)) }
        page.clean() shouldBe PressOutcome.NO_ROUTE
        page.centers shouldBe 0
    }

    private fun scriptedOps(reads: List<Landing>, peek: suspend () -> Landing, steps: MutableList<WalkStep>): WalkOps {
        val queue = reads.toMutableList()
        var now = 0L
        return WalkOps(
            bootstrap = { true },
            send = { true },
            read = { if (queue.size > 1) queue.removeAt(0) else queue.first() },
            peek = peek,
            pause = { now += it },
            clockMs = { now },
            onStep = { _, step -> steps.add(step) },
        )
    }

    @Test
    fun `replay LEFT readings that disagree end the replay even when the last one is the expected landing`() = runTest {
        val steps = mutableListOf<WalkStep>()
        // DOWN: UNREPORTED twice; check LEFT: ABOVE_ANCHOR, then UNREPORTED.
        val reads = listOf(Landing.UNREPORTED, Landing.UNREPORTED, Landing.ABOVE_ANCHOR, Landing.UNREPORTED)
        val ops = scriptedOps(reads, peek = { Landing.UNREPORTED }, steps = steps)
        val route = PillRoute(1, listOf(DpadKey.RIGHT, DpadKey.LEFT, DpadKey.RIGHT, DpadKey.RIGHT), Landing.UNREPORTED, true)
        replayRoute(ops, route).apply {
            sent shouldBe listOf(DpadKey.DOWN, DpadKey.RIGHT, DpadKey.LEFT)
            ok shouldBe false
        }
    }

    @Test
    fun `failed polls record no movement, a cancelled poll cancels the step`() = runTest {
        val steps = mutableListOf<WalkStep>()
        val failing = scriptedOps(listOf(Landing.UNREPORTED), peek = { throw IllegalStateException("gone") }, steps = steps)
        val route = PillRoute(1, listOf(DpadKey.RIGHT, DpadKey.RIGHT), Landing.UNREPORTED, adaptive = true)
        replayRoute(failing, route).ok shouldBe true
        steps.filter { it.reads > 0 }.forEach {
            it.from shouldBe null
            it.movedAfterMs shouldBe null
        }

        val cancelled = scriptedOps(listOf(Landing.UNREPORTED), peek = { throw CancellationException("stop") }, steps = steps)
        shouldThrow<CancellationException> { replayRoute(cancelled, route) }
    }

    @Test
    fun `the walk paces its RIGHTs and the LEFTs read where they went`() = runTest {
        val page = StoragePage()
        page.clean() shouldBe PressOutcome.CLEARED
        page.steps.filter { it.first.startsWith("horizontal") }.map { (_, step) -> step.key to step.landing } shouldBe
            listOf(
                DpadKey.RIGHT to null,
                DpadKey.RIGHT to null,
                DpadKey.LEFT to Landing.UNREPORTED,
                DpadKey.LEFT to Landing.ABOVE_ANCHOR,
            )
    }

    @Test
    fun `a one-button bar fails the walk on its first LEFT although the RIGHTs went unread`() = runTest {
        val page = StoragePage(cacheEnabled = false, cacheRow = CACHE)
        page.clean() shouldBe PressOutcome.NO_ROUTE
        page.centers shouldBe 0
    }

    @Test
    fun `polls record when focus first moved after a key`() = runTest {
        val page = StoragePage()
        page.clean() shouldBe PressOutcome.CLEARED
        page.steps.first { it.first == "down 1" }.second.apply {
            from shouldBe Landing.ANCHOR
            movedAfterMs shouldBe POLL_MS
        }
        page.steps.first { it.first == "horizontal 4" }.second.apply {
            from shouldBe Landing.UNREPORTED
            movedAfterMs shouldBe POLL_MS
        }
        // Inside the bar every reading is UNREPORTED, nothing to time.
        page.steps.first { it.first == "horizontal 3" }.second.movedAfterMs shouldBe null

        // CASE-526: the first reading after DOWN still shows the header, the first poll after it the bar.
        val slow = StoragePage().apply { staleReads = mapOf(walk(DpadKey.DOWN) to 1) }
        slow.clean() shouldBe PressOutcome.CLEARED
        slow.steps.first { it.first == "down 1" }.second.movedAfterMs shouldBe DOWN_WAIT_MS + POLL_MS
    }

    @Test
    fun `walk readings that never agree give no route`() = runTest {
        val page = StoragePage().apply { flapping = setOf(walk(DpadKey.DOWN)) }
        page.clean() shouldBe PressOutcome.NO_ROUTE
        page.steps.first { it.first == "down 1" }.second.apply {
            settled shouldBe false
            reads shouldBe 5
        }
    }

    @Test
    fun `replay DOWN readings that never agree end the replay without another key`() = runTest {
        val page = StoragePage().apply { flapping = setOf(replay(DpadKey.DOWN)) }
        page.clean() shouldBe PressOutcome.ROUTE_FAILED
        page.replays.single().sent shouldBe listOf(DpadKey.DOWN)
        page.centers shouldBe 0
    }

    @Test
    fun `an undispatched replay key ends the replay without another key`() = runTest {
        val page = StoragePage().apply { undispatched = setOf(replay(DpadKey.RIGHT)) }
        page.clean() shouldBe PressOutcome.ROUTE_FAILED
        page.replays.single().sent shouldBe listOf(DpadKey.DOWN, DpadKey.RIGHT)
        page.centers shouldBe 0
    }

    @Test
    fun `a doubtful press forgets its route, a verified or refused one keeps it`() = runTest {
        val layout = RouteLayout(manageSpace = false)
        val route = PillRoute(1, listOf(DpadKey.RIGHT, DpadKey.RIGHT), Landing.UNREPORTED, adaptive = true)
        suspend fun outcomeKeeps(outcome: PressOutcome, cached: Boolean): Boolean {
            val state = OneUIHiddenBarState()
            if (cached) state.storeRoute(layout, route)
            pressWithRouteCache("test", layout, state, explore = { route }, press = { outcome }) shouldBe outcome
            return state.cachedRoute(layout) == route
        }
        listOf(true, false).forEach { cached ->
            listOf(PressOutcome.UNVERIFIED, PressOutcome.NO_EFFECT, PressOutcome.WRONG_BUTTON)
                .forEach { outcomeKeeps(it, cached) shouldBe false }
            listOf(PressOutcome.CLEARED, PressOutcome.SKIPPED, PressOutcome.ALREADY_EMPTY)
                .forEach { outcomeKeeps(it, cached) shouldBe true }
        }

        val state = OneUIHiddenBarState().apply { storeRoute(layout, route) }
        shouldThrow<IllegalStateException> {
            pressWithRouteCache("test", layout, state, explore = { route }, press = { throw IllegalStateException() })
        }
        state.cachedRoute(layout) shouldBe null
    }

    @Test
    fun `a fixed route sends its keys without reading focus`() = runTest {
        var reads = 0
        val pauses = mutableListOf<Long>()
        val sent = mutableListOf<DpadKey>()
        var dispatch = true
        val ops = WalkOps(
            bootstrap = { true },
            send = { key ->
                sent.add(key)
                dispatch
            },
            read = {
                reads++
                Landing.ANCHOR
            },
            peek = {
                reads++
                Landing.ANCHOR
            },
            pause = { pauses.add(it) },
            clockMs = { 0L },
        )
        val route = PillRoute(downs = 1, tail = listOf(DpadKey.RIGHT), expected = Landing.IN_BAR_RIGHT, adaptive = false)

        replayRoute(ops, route) shouldBe RouteReplay(listOf(DpadKey.DOWN, DpadKey.RIGHT), null)
        reads shouldBe 0
        pauses shouldBe listOf(200L, 200L)

        sent.clear()
        dispatch = false
        replayRoute(ops, route).apply {
            this.sent shouldBe listOf(DpadKey.DOWN)
            ok shouldBe false
        }
    }

    companion object {
        private const val CLEAR_DATA = "Clear data"
        private const val CLEAR_CACHE = "Clear cache"
        private const val CACHE = 6_000_000L
        private const val DATA = 114_000_000L
    }
}
