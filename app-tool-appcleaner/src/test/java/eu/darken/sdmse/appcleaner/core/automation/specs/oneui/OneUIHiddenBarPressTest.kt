package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import eu.darken.sdmse.appcleaner.core.automation.specs.CacheStats
import eu.darken.sdmse.automation.core.errors.StepAbortException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import testhelpers.BaseTest

class OneUIHiddenBarPressTest : BaseTest() {

    private class Fake {
        var landing = Landing.UNREPORTED
        var replayOk = true
        var intact: MutableList<Boolean> = mutableListOf(true)
        var shown: MutableList<Boolean> = mutableListOf(true)

        /** Takes precedence over [shown] when set. */
        var fronts: MutableList<FrontWindow>? = null

        // Reads in order: baseline, the re-read right before CENTER, then one per poll and the final read.
        var rows: MutableList<StorageRows> = mutableListOf(StorageRows(cache = CACHE, data = DATA))
        var stats: MutableList<CacheStats> = mutableListOf(CacheStats.Positive(CACHE))
        var timeLeft: Long? = null
        var centerAction: suspend () -> Boolean = { true }
        var backAction: suspend () -> Boolean = { true }
        var window = ""
        var describe: suspend () -> String = { window }
        var statsReads = 0
        var onStatsRead: (Int) -> Unit = {}
        var windowReads = 0
        var centers = 0
        var backs = 0
        var rowReads = 0

        private fun <T> MutableList<T>.next(): T = if (size > 1) removeAt(0) else first()

        val ops = PressOps(
            readLanding = { landing },
            replayRoute = { replayOk },
            pageIntact = { intact.next() },
            frontWindow = {
                fronts?.next() ?: if (shown.next()) FrontWindow.STORAGE_PAGE else FrontWindow.REPLACED
            },
            readRows = {
                rowReads++
                rows.next()
            },
            readCacheStats = {
                statsReads++
                onStatsRead(statsReads)
                stats.next()
            },
            timeLeftMs = { timeLeft },
            center = { centers++; centerAction() },
            back = { backs++; backAction() },
            describeWindow = { windowReads++; describe() },
        )
    }

    private suspend fun press(
        fake: Fake,
        state: OneUIHiddenBarState = OneUIHiddenBarState(),
        key: String = "pkg.a",
        dryRun: Boolean = false,
    ) = pressHiddenClearCache(
        tag = "test",
        key = key,
        expected = Landing.UNREPORTED,
        state = state,
        dryRun = dryRun,
        ops = fake.ops,
        polls = 4,
        pollDelayMs = 10,
    )

    private fun OneUIHiddenBarState.untouched(key: String = "pkg.a") = canPress(key) && isLatchOpen()

    private fun cleared() = StorageRows(cache = 0L, data = DATA)

    @Test
    fun `Cache row drop with Data steady clears, and leaves the latch open for other apps`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), cleared())
        }
        press(fake, state) shouldBe PressOutcome.CLEARED
        fake.centers shouldBe 1
        state.canPress("pkg.a") shouldBe false
        state.canPress("pkg.b") shouldBe true
    }

    @Test
    fun `StorageStats drop alone clears`() = runTest {
        val fake = Fake().apply { stats = mutableListOf(CacheStats.Positive(CACHE), CacheStats.Zero) }
        press(fake) shouldBe PressOutcome.CLEARED
    }

    @Test
    fun `Data drift like the Opera screenshot still clears`() = runTest {
        // 28,72 MB -> 28,69 MB after a manual Clear cache.
        val fake = Fake().apply {
            rows = mutableListOf(
                StorageRows(3_810_000L, 28_720_000L),
                StorageRows(3_810_000L, 28_720_000L),
                StorageRows(0L, 28_690_000L),
            )
            stats = mutableListOf(CacheStats.Positive(3_810_000L))
        }
        press(fake) shouldBe PressOutcome.CLEARED
    }

    private suspend fun pressFullWindow(fake: Fake) = pressHiddenClearCache(
        tag = "test",
        key = "pkg.a",
        expected = Landing.UNREPORTED,
        state = OneUIHiddenBarState(),
        dryRun = false,
        ops = fake.ops,
        polls = VALIDATION_POLLS,
        pollDelayMs = 10,
    )

    @Test
    fun `three polls in a row confirming the clear end the window early`() = runTest {
        // CASE-550, YouTube: poll 1 already showed 1.07 GB to 221 KB, Cache row 0 B, Data row unchanged.
        val fake = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), cleared())
            stats = mutableListOf(CacheStats.Positive(CACHE), CacheStats.Positive(221_000L))
        }
        pressFullWindow(fake) shouldBe PressOutcome.CLEARED
        // Baseline, the re-read before CENTER, 3 polls, the final read.
        fake.rowReads shouldBe 6
    }

    @Test
    fun `a poll that doesn't confirm restarts the count`() = runTest {
        val fake = Fake().apply {
            rows = mutableListOf(
                StorageRows(CACHE, DATA),
                StorageRows(CACHE, DATA),
                cleared(),
                cleared(),
                StorageRows(0L, null),
                cleared(),
                cleared(),
                cleared(),
            )
            stats = mutableListOf(CacheStats.Positive(CACHE), CacheStats.Zero)
        }
        pressFullWindow(fake) shouldBe PressOutcome.CLEARED
        fake.rowReads shouldBe 2 + 6 + 1
    }

    @Test
    fun `without the Cache row at 0 the full window runs`() = runTest {
        val fake = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), StorageRows(1L, DATA))
            stats = mutableListOf(CacheStats.Positive(CACHE), CacheStats.Zero)
        }
        pressFullWindow(fake) shouldBe PressOutcome.CLEARED
        fake.rowReads shouldBe 2 + VALIDATION_POLLS + 1
    }

    @Test
    fun `the Cache row at 0 with a steady Data row ends the window early although StorageStats kept a floor`() = runTest {
        // GitHub #2917: StorageStats never dropped while the Cache row went to 0 B and Data stayed.
        val fake = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), cleared())
            stats = mutableListOf(CacheStats.Positive(CACHE), CacheStats.Positive(CACHE - 1_000L))
        }
        pressFullWindow(fake) shouldBe PressOutcome.CLEARED
        fake.rowReads shouldBe 2 + CONFIRM_POLLS + 1
    }

    @Test
    fun `a Data row that shrinks with the cache is a cache clear`() = runTest {
        // CASE-557, TVING: 260 ms after CENTER StorageStats was 0, the Cache row 0.95 MB -> 0 B, Data 40.39 -> 16.06 MB.
        val state = OneUIHiddenBarState()
        val fake = Fake().apply {
            rows = mutableListOf(
                StorageRows(950_000L, 40_390_000L),
                StorageRows(950_000L, 40_390_000L),
                StorageRows(0L, 16_060_000L),
            )
            stats = mutableListOf(CacheStats.Positive(950_000L), CacheStats.Zero)
        }
        pressHiddenClearCache(
            tag = "test",
            key = "net.cj.cjhv.gs.tving",
            expected = Landing.UNREPORTED,
            state = state,
            dryRun = false,
            ops = fake.ops,
            polls = VALIDATION_POLLS,
            pollDelayMs = 10,
        ) shouldBe PressOutcome.CLEARED
        fake.rowReads shouldBe 2 + CONFIRM_POLLS + 1
        state.isLatchOpen() shouldBe true
        fake.backs shouldBe 0
    }

    @Test
    fun `Data at 0 B with the cache cleared counts as a clear, the dialog is the wrong-press signal`() = runTest {
        // Owner decision for build 10: no Data-row backstop. One UI 9.5 asks before "Clear data" deletes anything.
        val fake = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), StorageRows(0L, 0L))
        }
        press(fake) shouldBe PressOutcome.CLEARED
        fake.backs shouldBe 0
    }

    @Test
    fun `a Data drop without a cache drop isn't a wrong button`() = runTest {
        val fake = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), StorageRows(CACHE, DATA / 2))
        }
        press(fake) shouldBe PressOutcome.NO_EFFECT
        fake.backs shouldBe 0
    }

    @Test
    fun `a Data row rounded anew after the clear still ends the window early`() = runTest {
        // CASE-557: 2.37 GB to 2.36 GB, 21.59 MB to 21.58 MB, 12.54 MB to 12.52 MB; Opera 28.72 MB to 28.69 MB.
        listOf(
            2_370_000_000L to 2_360_000_000L,
            21_590_000L to 21_580_000L,
            12_540_000L to 12_520_000L,
            28_720_000L to 28_690_000L,
        ).forEach { (before, after) ->
            val fake = Fake().apply {
                rows = mutableListOf(StorageRows(CACHE, before), StorageRows(CACHE, before), StorageRows(0L, after))
                stats = mutableListOf(CacheStats.Positive(CACHE), CacheStats.Zero)
            }
            pressFullWindow(fake) shouldBe PressOutcome.CLEARED
            fake.rowReads shouldBe 2 + CONFIRM_POLLS + 1
        }
    }

    @Test
    fun `a Data row that keeps changing never ends the window early`() = runTest {
        val fake = Fake().apply {
            rows = (mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA)) +
                (1..VALIDATION_POLLS + 1).map { StorageRows(0L, DATA - it * 10_000L) }).toMutableList()
            stats = mutableListOf(CacheStats.Positive(CACHE), CacheStats.Zero)
        }
        pressFullWindow(fake) shouldBe PressOutcome.CLEARED
        fake.rowReads shouldBe 2 + VALIDATION_POLLS + 1
    }

    @Test
    fun `a final read that contradicts the early confirmation leaves the clear unverified and closes the latch`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake().apply {
            rows = mutableListOf(
                StorageRows(CACHE, DATA),
                StorageRows(CACHE, DATA),
                cleared(),
                cleared(),
                cleared(),
                // Data moved by 5%: the steady value no longer holds.
                StorageRows(0L, DATA - DATA / 20),
            )
            stats = mutableListOf(CacheStats.Positive(CACHE), CacheStats.Zero)
        }
        pressHiddenClearCache(
            tag = "test",
            key = "pkg.a",
            expected = Landing.UNREPORTED,
            state = state,
            dryRun = false,
            ops = fake.ops,
            polls = VALIDATION_POLLS,
            pollDelayMs = 10,
        ) shouldBe PressOutcome.UNVERIFIED
        fake.rowReads shouldBe 2 + CONFIRM_POLLS + 1
        state.isLatchOpen() shouldBe false
    }

    @Test
    fun `a streak completed on the last poll is not an early stop`() = runTest {
        // Polls 1-13 move, the last three repeat; the final read then moves again by a byte.
        val polls = (1..VALIDATION_POLLS).map { if (it <= VALIDATION_POLLS - 3) DATA - it * 10_000L else DATA - 1L }
        val fake = Fake().apply {
            rows = (mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA)) +
                polls.map { StorageRows(0L, it) } + StorageRows(0L, DATA - 2L)).toMutableList()
            stats = mutableListOf(CacheStats.Positive(CACHE), CacheStats.Zero)
        }
        pressFullWindow(fake) shouldBe PressOutcome.CLEARED
        fake.rowReads shouldBe 2 + VALIDATION_POLLS + 1
    }

    @Test
    fun `dry run never sends CENTER and claims nothing`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake()
        press(fake, state, dryRun = true) shouldBe PressOutcome.DRY_RUN
        fake.centers shouldBe 0
        state.untouched() shouldBe true
    }

    @Test
    fun `replay landing elsewhere sends no CENTER and claims nothing`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake().apply { landing = Landing.LIST_ROW }
        press(fake, state) shouldBe PressOutcome.ROUTE_FAILED
        fake.centers shouldBe 0
        state.untouched() shouldBe true
    }

    @Test
    fun `failed replay or changed page sends no CENTER and claims nothing`() = runTest {
        val state = OneUIHiddenBarState()
        val failedReplay = Fake().apply { replayOk = false }
        press(failedReplay, state) shouldBe PressOutcome.ROUTE_FAILED
        failedReplay.centers shouldBe 0

        val changed = Fake().apply { intact = mutableListOf(false) }
        press(changed, state) shouldBe PressOutcome.SKIPPED
        changed.centers shouldBe 0
        changed.backs shouldBe 0
        state.untouched() shouldBe true
    }

    @Test
    fun `rows moving between the baseline and CENTER send no CENTER`() = runTest {
        val state = OneUIHiddenBarState()
        listOf(
            StorageRows(CACHE, DATA - 1),
            StorageRows(0L, DATA),
            StorageRows(null, DATA),
            StorageRows(CACHE - 1, DATA),
        ).forEach { beforePress ->
            val fake = Fake().apply { rows = mutableListOf(StorageRows(CACHE, DATA), beforePress) }
            press(fake, state) shouldBe PressOutcome.SKIPPED
            fake.centers shouldBe 0
        }
        state.untouched() shouldBe true
    }

    @Test
    fun `an empty or unreadable Cache row sends no CENTER`() = runTest {
        val state = OneUIHiddenBarState()
        listOf(StorageRows(0L, DATA), StorageRows(null, DATA)).forEach { baseline ->
            val fake = Fake().apply { rows = mutableListOf(baseline) }
            press(fake, state) shouldBe PressOutcome.SKIPPED
            fake.centers shouldBe 0
        }
        state.untouched() shouldBe true
    }

    @Test
    fun `cache baselines decide before any key`() = runTest {
        val state = OneUIHiddenBarState()
        val empty = Fake().apply { stats = mutableListOf(CacheStats.Zero) }
        press(empty, state) shouldBe PressOutcome.ALREADY_EMPTY
        empty.centers shouldBe 0

        val unknown = Fake().apply { stats = mutableListOf(CacheStats.Unavailable) }
        press(unknown, state) shouldBe PressOutcome.SKIPPED
        unknown.centers shouldBe 0
        state.untouched() shouldBe true
    }

    @Test
    fun `an unreadable Data row sends no CENTER`() = runTest {
        val state = OneUIHiddenBarState()
        val unreadable = Fake().apply { rows = mutableListOf(StorageRows(CACHE, null)) }
        press(unreadable, state) shouldBe PressOutcome.SKIPPED
        unreadable.centers shouldBe 0
        state.untouched() shouldBe true
    }

    @Test
    fun `a small Data row is pressed too`() = runTest {
        // CASE-562: 35 of 121 apps had a Data row below 1 MB.
        val fake = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, 200_000L), StorageRows(CACHE, 200_000L), StorageRows(0L, 200_000L))
        }
        press(fake) shouldBe PressOutcome.CLEARED
        fake.centers shouldBe 1
    }

    @Test
    fun `too little time left before CENTER sends no CENTER`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake().apply { timeLeft = MIN_PRESS_WINDOW_MS - 1 }
        press(fake, state) shouldBe PressOutcome.SKIPPED
        fake.centers shouldBe 0
        state.untouched() shouldBe true
    }

    @Test
    fun `running out of time after CENTER ends the polls and still reads once`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake()
        val ops = PressOps(
            readLanding = { Landing.UNREPORTED },
            replayRoute = { true },
            pageIntact = { true },
            frontWindow = { FrontWindow.STORAGE_PAGE },
            readRows = fake.ops.readRows,
            readCacheStats = { CacheStats.Positive(CACHE) },
            // Enough before CENTER, below the reserve right after it.
            timeLeftMs = { if (fake.centers == 0) MIN_PRESS_WINDOW_MS else POST_PRESS_RESERVE_MS - 1 },
            center = { fake.centers++; true },
            back = { fake.backs++; true },
        )
        pressHiddenClearCache("test", "pkg.a", Landing.UNREPORTED, state, false, ops, 4, 10) shouldBe
            PressOutcome.NO_EFFECT
        fake.centers shouldBe 1
        state.canPress("pkg.b") shouldBe false
    }

    @Test
    fun `a cache drop in a window cut short stays unverified`() = runTest {
        val fake = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), cleared())
        }
        val ops = PressOps(
            readLanding = fake.ops.readLanding,
            replayRoute = fake.ops.replayRoute,
            pageIntact = fake.ops.pageIntact,
            frontWindow = fake.ops.frontWindow,
            readRows = fake.ops.readRows,
            readCacheStats = fake.ops.readCacheStats,
            timeLeftMs = { if (fake.centers == 0) MIN_PRESS_WINDOW_MS else POST_PRESS_RESERVE_MS - 1 },
            center = fake.ops.center,
            back = fake.ops.back,
        )
        pressHiddenClearCache("test", "pkg.a", Landing.UNREPORTED, OneUIHiddenBarState(), false, ops, 4, 10) shouldBe
            PressOutcome.UNVERIFIED
    }

    /** Reads take [readDelayMs] of virtual time after CENTER; [leftAtCenter] counts down from CENTER on. */
    private fun TestScope.timedOps(fake: Fake, leftAtCenter: Long, readDelayMs: Long): PressOps {
        var centerAt: Long? = null
        return PressOps(
            readLanding = { Landing.UNREPORTED },
            replayRoute = { true },
            pageIntact = { true },
            frontWindow = { FrontWindow.STORAGE_PAGE },
            readRows = {
                if (centerAt != null) delay(readDelayMs)
                fake.ops.readRows()
            },
            readCacheStats = {
                if (centerAt != null) delay(readDelayMs)
                fake.ops.readCacheStats()
            },
            timeLeftMs = { centerAt?.let { leftAtCenter - (testScheduler.currentTime - it) } ?: leftAtCenter },
            center = {
                centerAt = testScheduler.currentTime
                fake.centers++
                true
            },
            back = { fake.backs++; true },
        )
    }

    private suspend fun pressTimed(ops: PressOps) =
        pressHiddenClearCache("test", "pkg.a", Landing.UNREPORTED, OneUIHiddenBarState(), false, ops)

    @Test
    fun `slow reads that fit the full window clear`() = runTest {
        // 16 polls at 250ms delay + two 250ms reads: the last poll starts 11.25s after CENTER, 2.75s left.
        // The Data row keeps moving, so no early stop.
        val fake = Fake().apply {
            rows = (listOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA)) +
                (1..VALIDATION_POLLS + 1).map { StorageRows(0L, DATA - it) }).toMutableList()
        }
        pressTimed(timedOps(fake, leftAtCenter = 14_000, readDelayMs = 250)) shouldBe PressOutcome.CLEARED
        fake.rowReads shouldBe 2 + VALIDATION_POLLS + 1
    }

    @Test
    fun `slow reads with only the minimum window left stay unverified`() = runTest {
        // 750ms per poll from 7s: poll 8 would start with 1.75s left, below the reserve, so 7 of 16 complete.
        // The Data row keeps moving, so no early stop.
        val fake = Fake().apply {
            rows = (listOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA)) +
                (1..VALIDATION_POLLS + 1).map { StorageRows(0L, DATA - it) }).toMutableList()
        }
        pressTimed(timedOps(fake, leftAtCenter = MIN_PRESS_WINDOW_MS, readDelayMs = 250)) shouldBe
            PressOutcome.UNVERIFIED
        fake.centers shouldBe 1
    }

    @Test
    fun `a minor cache drop is no effect`() = runTest {
        val half = CACHE / 2
        val fake = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), StorageRows(half, DATA))
            stats = mutableListOf(CacheStats.Positive(CACHE), CacheStats.Positive(half))
        }
        press(fake) shouldBe PressOutcome.NO_EFFECT
    }

    @Test
    fun `StorageStats unavailable after the press counts no drop`() = runTest {
        val fake = Fake().apply { stats = mutableListOf(CacheStats.Positive(CACHE), CacheStats.Unavailable) }
        press(fake) shouldBe PressOutcome.NO_EFFECT
    }

    @Test
    fun `no effect closes the latch for the next app`() = runTest {
        val state = OneUIHiddenBarState()
        press(Fake(), state) shouldBe PressOutcome.NO_EFFECT
        val next = Fake()
        press(next, state, key = "pkg.b") shouldBe PressOutcome.SKIPPED
        next.centers shouldBe 0
    }

    @Test
    fun `a press that isn't a verified clear stops presses for the clean, the next clean presses again`() = runTest {
        val state = OneUIHiddenBarState()
        press(Fake(), state) shouldBe PressOutcome.NO_EFFECT
        state.canPress("pkg.a") shouldBe false
        state.canPress("pkg.b") shouldBe false

        state.startClean()
        state.canPress("pkg.a") shouldBe true
        val again = Fake().apply { rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), cleared()) }
        press(again, state, key = "pkg.a") shouldBe PressOutcome.CLEARED
    }

    @Test
    fun `a wrong press stops presses for the process`() = runTest {
        val state = OneUIHiddenBarState()
        press(Fake().apply { shown = mutableListOf(false) }, state) shouldBe PressOutcome.WRONG_BUTTON
        state.startClean()
        state.isLatchOpen() shouldBe false
        val next = Fake()
        press(next, state, key = "pkg.b") shouldBe PressOutcome.SKIPPED
        next.centers shouldBe 0
    }

    @Test
    fun `the Clear data dialog after the press is cancelled with BACK and counts as a wrong button`() = runTest {
        // CASE-562: "Daten löschen" asks "Abbrechen / Löschen" before deleting anything.
        val state = OneUIHiddenBarState()
        val fake = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, DATA))
            // The storage page for poll 1; the dialog for poll 2's two reads and the check before BACK; then the page.
            shown = mutableListOf(true, false, false, false, true)
            window = "com.android.settings, texts=[Daten löschen?, Abbrechen, Löschen]"
        }
        press(fake, state) shouldBe PressOutcome.WRONG_BUTTON
        fake.centers shouldBe 1
        fake.backs shouldBe 1
        fake.windowReads shouldBe 1
        state.isLatchOpen() shouldBe false
    }

    @Test
    fun `a BACK cancelled after the page was gone still stops presses for the process`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake().apply {
            shown = mutableListOf(false)
            backAction = { throw CancellationException("stop") }
        }
        shouldThrow<CancellationException> { press(fake, state) }
        state.startClean()
        state.isLatchOpen() shouldBe false
    }

    @Test
    fun `an unverified or interrupted press stops presses for the clean only`() = runTest {
        // Confirmed early, then the final read moved.
        val unverified = Fake().apply {
            rows = mutableListOf(
                StorageRows(CACHE, DATA),
                StorageRows(CACHE, DATA),
                cleared(),
                cleared(),
                cleared(),
                StorageRows(0L, DATA - 1),
            )
        }
        val throwing = Fake().apply { centerAction = { throw IllegalStateException("gone") } }
        listOf(unverified, throwing).forEach { fake ->
            val state = OneUIHiddenBarState()
            runCatching { press(fake, state) }.getOrNull()?.let { it shouldBe PressOutcome.UNVERIFIED }
            state.isLatchOpen() shouldBe false
            state.startClean()
            state.isLatchOpen() shouldBe true
            state.canPress("pkg.a") shouldBe true
        }
    }

    @Test
    fun `a new clean forgets presses but keeps learned routes`() {
        val state = OneUIHiddenBarState()
        val layout = RouteLayout(manageSpace = false)
        val route = PillRoute(1, listOf(DpadKey.RIGHT, DpadKey.RIGHT), Landing.UNREPORTED, adaptive = true)
        state.storeRoute(layout, route)
        state.claimWalk("pkg.a") shouldBe true
        state.claimPress("pkg.a") shouldBe true
        state.markShellVerified("pkg.b") shouldBe true

        state.startClean()
        state.hasWalked("pkg.a") shouldBe false
        state.canPress("pkg.a") shouldBe true
        state.shellVerified("pkg.b") shouldBe false
        state.cachedRoute(layout) shouldBe route
    }

    @Test
    fun `verified clears keep pressing other apps, the same app never twice`() = runTest {
        val state = OneUIHiddenBarState()
        listOf("pkg.a", "pkg.b").forEach { key ->
            val fake = Fake().apply {
                rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), cleared())
            }
            press(fake, state, key = key) shouldBe PressOutcome.CLEARED
            fake.centers shouldBe 1
        }
        val again = Fake()
        press(again, state, key = "pkg.a") shouldBe PressOutcome.SKIPPED
        again.centers shouldBe 0
        state.isLatchOpen() shouldBe true
    }

    @Test
    fun `the first press that isn't a verified clear stops every later press`() = runTest {
        val state = OneUIHiddenBarState()
        val cleared = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), cleared())
        }
        press(cleared, state, key = "pkg.a") shouldBe PressOutcome.CLEARED
        press(Fake(), state, key = "pkg.b") shouldBe PressOutcome.NO_EFFECT
        state.isLatchOpen() shouldBe false

        val next = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), cleared())
        }
        press(next, state, key = "pkg.c") shouldBe PressOutcome.SKIPPED
        next.centers shouldBe 0
    }

    @Test
    fun `outcomes before CENTER leave the latch open`() = runTest {
        val state = OneUIHiddenBarState()
        press(Fake().apply { stats = mutableListOf(CacheStats.Zero) }, state) shouldBe PressOutcome.ALREADY_EMPTY
        press(Fake().apply { landing = Landing.LIST_ROW }, state, key = "pkg.b") shouldBe PressOutcome.ROUTE_FAILED
        press(Fake(), state, key = "pkg.c", dryRun = true) shouldBe PressOutcome.DRY_RUN
        state.isLatchOpen() shouldBe true
    }

    @Test
    fun `a CENTER that throws leaves the latch closed`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake().apply { centerAction = { throw IllegalStateException("binder died") } }
        shouldThrow<IllegalStateException> { press(fake, state) }
        state.canPress("pkg.b") shouldBe false
    }

    @Test
    fun `cancellation after CENTER leaves the latch closed`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake().apply { centerAction = { awaitCancellation() } }
        val job = launch { press(fake, state) }
        runCurrent()
        fake.centers shouldBe 1
        job.cancel(CancellationException("attempt timed out"))
        advanceTimeBy(1_000)
        state.canPress("pkg.b") shouldBe false
    }

    @Test
    fun `cancellation during the polls leaves the latch closed`() = runTest {
        val state = OneUIHiddenBarState()
        val job = launch { press(Fake(), state) }
        advanceTimeBy(15)
        job.cancel(CancellationException("attempt timed out"))
        advanceTimeBy(1_000)
        state.canPress("pkg.b") shouldBe false
    }

    @Test
    fun `a CENTER reported as not dispatched is still validated`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake().apply {
            centerAction = { false }
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), cleared())
        }
        press(fake, state) shouldBe PressOutcome.CLEARED
    }

    @Test
    fun `a cache drop with no readable Data row after the press stays unverified`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), StorageRows(0L, null))
        }
        press(fake, state) shouldBe PressOutcome.UNVERIFIED
        state.canPress("pkg.b") shouldBe false
    }

    @Test
    fun `the page replaced at the final read is cancelled too`() = runTest {
        // No cache drop, so the four polls run; the dialog shows up for the final read.
        val fake = Fake().apply {
            shown = (List(4) { true } + listOf(false, false, false, true)).toMutableList()
        }
        press(fake) shouldBe PressOutcome.WRONG_BUTTON
        fake.backs shouldBe 1
    }

    @Test
    fun `a dialog that opens during the final StorageStats read is cancelled`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake().apply {
            // Baseline, four polls, then the final read: the dialog takes over while StorageStats is read.
            onStatsRead = { reads ->
                if (reads == 6) {
                    fronts = mutableListOf(
                        FrontWindow.REPLACED,
                        FrontWindow.REPLACED,
                        FrontWindow.REPLACED,
                        FrontWindow.STORAGE_PAGE,
                    )
                }
            }
        }
        press(fake, state) shouldBe PressOutcome.WRONG_BUTTON
        fake.backs shouldBe 1
        state.startClean()
        state.isLatchOpen() shouldBe false
    }

    @Test
    fun `rows read from a replacement window at the final read trigger the page check`() = runTest {
        // A manage-space screen that shows a parseable size row, read for the final verdict.
        val fake = Fake().apply {
            rows = (listOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA)) + List(4) { StorageRows(CACHE, DATA) } +
                StorageRows(0L, DATA, front = FrontWindow.REPLACED)).toMutableList()
            // Four polls and the final check see the page, the re-check and the check before BACK the replacement.
            shown = (List(5) { true } + listOf(false, false, false, true)).toMutableList()
        }
        press(fake) shouldBe PressOutcome.WRONG_BUTTON
        fake.backs shouldBe 1
    }

    @Test
    fun `rows from a replacement don't count once the page is back`() = runTest {
        val fake = Fake().apply {
            rows = mutableListOf(
                StorageRows(CACHE, DATA),
                StorageRows(CACHE, DATA),
                StorageRows(0L, DATA, front = FrontWindow.REPLACED),
                StorageRows(CACHE, DATA),
            )
        }
        press(fake) shouldBe PressOutcome.NO_EFFECT
        fake.backs shouldBe 0
    }

    @Test
    fun `rows from another window before CENTER send no CENTER`() = runTest {
        val state = OneUIHiddenBarState()
        val baseline = Fake().apply { rows = mutableListOf(StorageRows(CACHE, DATA, front = FrontWindow.REPLACED)) }
        press(baseline, state) shouldBe PressOutcome.SKIPPED
        baseline.centers shouldBe 0
        val beforePress = Fake().apply {
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA, front = FrontWindow.REPLACED))
        }
        press(beforePress, state) shouldBe PressOutcome.SKIPPED
        beforePress.centers shouldBe 0
        state.untouched() shouldBe true
    }

    @Test
    fun `an unreadable read right before BACK is read again`() = runTest {
        val fake = Fake().apply {
            fronts = mutableListOf(
                FrontWindow.REPLACED,
                FrontWindow.REPLACED,
                FrontWindow.UNAVAILABLE,
                FrontWindow.REPLACED,
                FrontWindow.STORAGE_PAGE,
            )
        }
        press(fake) shouldBe PressOutcome.WRONG_BUTTON
        fake.backs shouldBe 1
    }

    @Test
    fun `a window that stays unreadable is unverified, without BACK, for this clean only`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake().apply { fronts = mutableListOf(FrontWindow.UNAVAILABLE) }
        press(fake, state) shouldBe PressOutcome.UNVERIFIED
        fake.backs shouldBe 0
        state.startClean()
        state.isLatchOpen() shouldBe true
    }

    @Test
    fun `an unreadable window that turns out to be the dialog is cancelled`() = runTest {
        val fake = Fake().apply {
            fronts = mutableListOf(
                FrontWindow.UNAVAILABLE,
                FrontWindow.UNAVAILABLE,
                FrontWindow.REPLACED,
                FrontWindow.REPLACED,
                FrontWindow.STORAGE_PAGE,
            )
        }
        press(fake) shouldBe PressOutcome.WRONG_BUTTON
        fake.backs shouldBe 1
    }

    @Test
    fun `no BACK once the storage page is back in front`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake().apply { shown = mutableListOf(false, false, true) }
        press(fake, state) shouldBe PressOutcome.WRONG_BUTTON
        fake.backs shouldBe 0
        state.isLatchOpen() shouldBe false
    }

    @Test
    fun `a second BACK when the first didn't close the dialog`() = runTest {
        val fake = Fake().apply { shown = mutableListOf(false, false, false, false, false, true) }
        press(fake) shouldBe PressOutcome.WRONG_BUTTON
        fake.backs shouldBe 2
    }

    @Test
    fun `a window description that fails doesn't stop the BACK`() = runTest {
        val fake = Fake().apply {
            shown = mutableListOf(false, false, false, true)
            describe = { throw IllegalStateException("stale node") }
        }
        press(fake) shouldBe PressOutcome.WRONG_BUTTON
        fake.backs shouldBe 1
    }

    @Test
    fun `storage page gone twice in a row sends one BACK`() = runTest {
        val state = OneUIHiddenBarState()
        val fake = Fake().apply { shown = mutableListOf(false, false, false, true) }
        press(fake, state) shouldBe PressOutcome.WRONG_BUTTON
        fake.centers shouldBe 1
        fake.backs shouldBe 1
        state.canPress("pkg.b") shouldBe false
    }

    @Test
    fun `one failed page read is not a page change`() = runTest {
        val fake = Fake().apply {
            shown = mutableListOf(false, true, true)
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), cleared())
        }
        press(fake) shouldBe PressOutcome.CLEARED
        fake.backs shouldBe 0
    }

    @Test
    fun `a bar that exposes its buttons after the press is still the storage page`() = runTest {
        val fake = Fake().apply {
            intact = mutableListOf(true, false)
            rows = mutableListOf(StorageRows(CACHE, DATA), StorageRows(CACHE, DATA), cleared())
        }
        press(fake) shouldBe PressOutcome.CLEARED
        fake.backs shouldBe 0
    }

    @Test
    fun `outcomes map onto step results`() {
        PressOutcome.CLEARED.toStepResult("pkg.a") shouldBe true
        shouldThrow<StepAbortException> { PressOutcome.ALREADY_EMPTY.toStepResult("pkg.a") }.treatAsSuccess shouldBe true
        listOf(
            PressOutcome.DRY_RUN,
            PressOutcome.SKIPPED,
            PressOutcome.ROUTE_FAILED,
            PressOutcome.NO_ROUTE,
            PressOutcome.WRONG_BUTTON,
            PressOutcome.NO_EFFECT,
            PressOutcome.UNVERIFIED,
        ).forEach { outcome ->
            val e = shouldThrow<StepAbortException> { outcome.toStepResult("pkg.a") }
            e.replayable shouldBe false
            e.treatAsSuccess shouldBe false
        }
    }

    companion object {
        private const val CACHE = 6_000_000L
        private const val DATA = 114_000_000L
    }
}
