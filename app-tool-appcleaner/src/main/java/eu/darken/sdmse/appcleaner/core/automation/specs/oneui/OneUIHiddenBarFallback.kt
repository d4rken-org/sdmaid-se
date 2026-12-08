package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import dagger.Reusable
import eu.darken.sdmse.appcleaner.core.automation.specs.CacheStatsReader
import eu.darken.sdmse.appcleaner.core.automation.specs.aosp.findRowSummaryText
import eu.darken.sdmse.appcleaner.core.automation.specs.aosp.findRowTitle
import eu.darken.sdmse.appcleaner.core.scanner.InaccessibleCacheProvider
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.crawl
import eu.darken.sdmse.automation.core.common.stepper.StepContext
import eu.darken.sdmse.automation.core.common.toNodeInfo
import eu.darken.sdmse.automation.core.debug.AcsSimulation
import eu.darken.sdmse.automation.core.errors.StepAbortException
import eu.darken.sdmse.automation.core.specs.isSystemLayoutRtl
import eu.darken.sdmse.common.debug.Bugs
import eu.darken.sdmse.common.debug.logging.Logging.Priority.INFO
import eu.darken.sdmse.common.debug.logging.Logging.Priority.WARN
import eu.darken.sdmse.common.debug.logging.asLog
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.device.RomType
import eu.darken.sdmse.common.device.RomTypeProvider
import eu.darken.sdmse.common.hasApiLevel
import eu.darken.sdmse.common.pkgs.features.Installed
import eu.darken.sdmse.common.ui.SizeParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import javax.inject.Inject
import kotlin.math.ceil
import kotlin.time.TimeSource

/**
 * One UI 9.5 (Android 17) draws the storage page's bottom bar but exposes none of its buttons (SDMSE-25). When no
 * "Clear cache" label is found and that empty bar is shown, walks DPAD focus from the app header to the bar's
 * right-hand button and presses it if the walk proves a two-button bar, once per app and clean, until a press isn't
 * a verified clear.
 */
@Reusable
class OneUIHiddenBarFallback @Inject constructor(
    private val state: OneUIHiddenBarState,
    private val romTypeProvider: RomTypeProvider,
    private val inaccessibleCacheProvider: InaccessibleCacheProvider,
) {

    inner class Session(
        private val pkg: Installed,
        private val clearCacheLabels: Collection<String>,
        private val cacheRowLabels: Collection<String>,
        private val dataRowLabels: Collection<String>,
    ) {
        private var eligible: Boolean? = null
        private var done = false
        private var walkStarted = false
        private var handedBack = false
        private var calls = 0
        private var streak = 0
        private var lastBar: ACSNodeInfo.ScreenBounds? = null
        private var cacheStats: CacheStatsReader? = null

        /** A shell click cleared this app's cache: the pill walk stays out, plan replays included. */
        fun onShellVerified(ctx: StepContext) {
            if (state.markShellVerified(pkg.installId.toString())) {
                log(ctx.tag, INFO) { "OneUI probe: shell click verified for ${pkg.installId}, no pill walk" }
            }
        }

        /** The walk can't do anything more for this app: not eligible, or its one walk already ran. */
        fun cannotAct(): Boolean = eligible == false || done

        /**
         * True once the cache was cleared. Once the empty bar is confirmed, any other decision ends the app with a
         * [StepAbortException] that isn't replayed: a press outcome, or a walk that can't act on this page.
         */
        suspend fun onNoLabel(ctx: StepContext): Boolean = with(ctx) {
            if (done) {
                // A step attempt that timed out during the walk retries this session.
                if (walkStarted && !handedBack) endApp("its walk was interrupted")
                return false
            }
            val key = pkg.installId.toString()
            if (state.shellVerified(key)) return false
            val isEligible = eligible ?: checkEligible().also { eligible = it }
            if (!isEligible) return false

            if (calls++ % CHECK_INTERVAL != 0) return false
            val root = host.windowRoot()
            val bar = root?.findEmptyBottomBar(minBarHeightPx())
            streak = if (bar != null && bar == lastBar) streak + 1 else if (bar != null) 1 else 0
            lastBar = bar
            log(tag) { "OneUI probe: empty bar=$bar, streak=$streak" }
            if (bar == null || streak < BAR_CONFIRMATIONS) return false

            // A plan replay of an app this clean already tried.
            if (state.hasWalked(key)) endApp("already tried in this clean")
            if (!state.isLatchOpen()) endApp("presses are off after an earlier press that wasn't a verified clear")

            val leftMs = attemptDeadline?.let { -it.elapsedNow().inWholeMilliseconds }
            if (leftMs != null && leftMs < RUN_BUDGET_MS) {
                log(tag, INFO) { "OneUI probe: ${leftMs}ms left in this attempt, waiting for the next one" }
                return false
            }
            done = true
            if (!state.claimWalk(key)) endApp("already tried in this clean")
            walkStarted = true
            walkAndPress(bar)
        }

        /** The page shows the empty bar and the walk can't clear it: end the app instead of waiting for timeouts. */
        private fun StepContext.endApp(reason: String): Nothing {
            done = true
            log(tag, WARN) { "OneUI probe: no walk for ${pkg.installId}, $reason" }
            throw StepAbortException("Hidden-bar walk for ${pkg.installId}: $reason", replayable = false)
        }

        private suspend fun StepContext.checkEligible(): Boolean {
            val romType = romTypeProvider.getRomType()
            val ok = hasApiLevel(37) && romType == RomType.AUTO
            log(tag, INFO) { "OneUI probe: eligible=$ok (api37=${hasApiLevel(37)}, romType=$romType)" }
            return ok
        }

        private fun StepContext.minBarHeightPx(): Int {
            val density = host.service.resources.displayMetrics.density
            return if (density > 0f) ceil(MIN_BAR_HEIGHT_DP * density).toInt() else 0
        }

        private suspend fun StepContext.walkAndPress(bar: ACSNodeInfo.ScreenBounds): Boolean {
            val root = host.windowRoot() ?: endApp("the window is gone")
            log(tag, INFO) { "OneUI probe: start for ${pkg.installId}, bar=$bar, root=${root.getScreenBounds()}" }
            log(tag, INFO) { "OneUI probe: manageSpaceActivity=${pkg.applicationInfo?.manageSpaceActivityName}" }

            if (lookupLabelled(root)) {
                handedBack = true
                return false
            }

            val anchor = root.crawl().map { it.node }.firstOrNull { it.viewIdResourceName == ONEUI_ENTITY_HEADER_ID }
            if (anchor == null) endApp("no $ONEUI_ENTITY_HEADER_ID to start from")
            val anchorBounds = anchor.getScreenBounds()

            // Untested on a mirrored bar; counterpart: PILL_FINGERPRINT
            if (isSystemLayoutRtl()) endApp("right-to-left layout")

            val walkOps = walkOps(anchorBounds, bar)

            suspend fun explore(): PillRoute? {
                if (!walkOps.bootstrap()) {
                    log(tag, WARN) { "OneUI probe: input focus never reached the anchor, no walk" }
                    return null
                }
                val walk = walkPill(walkOps)
                val route = pickRoute(walk)
                log(tag, INFO) {
                    val down = walk.down.map { "${it.landing}/${it.dispatched}/${it.settled}" }
                    val horizontal = walk.horizontal.map { "${it.key}:${it.landing}/${it.dispatched}/${it.settled}" }
                    "OneUI probe: summary down=$down, horizontal=$horizontal, route=$route"
                }
                return route
            }

            val layout = RouteLayout(manageSpace = pkg.applicationInfo?.manageSpaceActivityName != null)
            val outcome = pressWithRouteCache(
                tag = tag,
                layout = layout,
                state = state,
                explore = { explore() },
                press = { route ->
                    try {
                        press(route, walkOps, anchorBounds, bar)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        log(tag, WARN) { "OneUI probe: press failed for ${pkg.installId}: ${e.asLog()}" }
                        throw StepAbortException(
                            "OneUI hidden bar press failed for ${pkg.installId}: $e",
                            replayable = false,
                        )
                    }
                },
            )
            log(tag, INFO) { "OneUI probe: press outcome=$outcome for ${pkg.installId}" }
            return outcome.toStepResult(pkg.installId.toString())
        }

        private fun StepContext.lookupLabelled(root: ACSNodeInfo): Boolean {
            var labelled = false
            clearCacheLabels.forEach { label ->
                val hits = root.findByText(label)
                log(tag, INFO) { "OneUI probe: findByText('$label') -> ${hits.size} $hits" }
                if (hits.any { it.packageName?.toString() == SETTINGS_PKG }) labelled = true
            }
            val bar = root.crawl().map { it.node }.firstOrNull { it.viewIdResourceName == FLOATING_BOTTOM_CONTAINER_ID }
            var current = bar
            while (current != null && current.childCount == 1) current = current.getChild(0)
            val leaf = current
            if (leaf != null) {
                val refreshed = leaf.refresh()
                val kids = leaf.childCount
                log(tag, INFO) { "OneUI probe: bar leaf refresh=$refreshed, childCount=$kids" }
                if (kids > 0) labelled = true
            }
            if (labelled) log(tag, WARN) { "OneUI probe: the framework exposes a bar control, no blind walk" }
            return labelled
        }

        private suspend fun StepContext.bootstrap(reason: String): Boolean {
            val anchor = host.windowRoot()?.crawl()?.map { it.node }
                ?.firstOrNull { it.viewIdResourceName == ONEUI_ENTITY_HEADER_ID }
                ?: return false
            val input = anchor.performAction(ACSNodeInfo.ACTION_FOCUS)
            val a11y = anchor.performAction(ACSNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
            delay(BOOTSTRAP_MIN_WAIT_MS)
            for (poll in 0..BOOTSTRAP_POLLS) {
                val focused = host.windowRoot()?.findFocus(ACSNodeInfo.FOCUS_INPUT)
                if (focused?.viewIdResourceName == ONEUI_ENTITY_HEADER_ID) {
                    log(tag, INFO) { "OneUI probe: bootstrap ($reason) inputFocus=$input, a11yFocus=$a11y, confirmed after poll $poll" }
                    return true
                }
                delay(BOOTSTRAP_POLL_DELAY_MS)
            }
            log(tag, WARN) { "OneUI probe: bootstrap ($reason) inputFocus=$input, a11yFocus=$a11y, not confirmed" }
            return false
        }

        @SuppressLint("InlinedApi")
        private fun StepContext.dispatch(key: DpadKey): Boolean = host.service.performGlobalAction(
            when (key) {
                DpadKey.DOWN -> AccessibilityService.GLOBAL_ACTION_DPAD_DOWN
                DpadKey.RIGHT -> AccessibilityService.GLOBAL_ACTION_DPAD_RIGHT
                DpadKey.LEFT -> AccessibilityService.GLOBAL_ACTION_DPAD_LEFT
            }
        )

        private suspend fun StepContext.readLanding(
            anchor: ACSNodeInfo.ScreenBounds,
            bar: ACSNodeInfo.ScreenBounds,
        ): Pair<Landing, ACSNodeInfo?> {
            val root = host.windowRoot()
            val input = root?.findFocus(ACSNodeInfo.FOCUS_INPUT)
            return classifyLanding(input, root?.packageName?.toString(), SETTINGS_PKG, anchor, bar) to input
        }

        private fun StepContext.walkOps(anchor: ACSNodeInfo.ScreenBounds, bar: ACSNodeInfo.ScreenBounds): WalkOps {
            val clock = TimeSource.Monotonic.markNow()
            return WalkOps(
                bootstrap = { bootstrap("walk") },
                send = { key -> dispatch(key) },
                read = {
                    val (landing, input) = readLanding(anchor, bar)
                    val root = host.windowRoot()
                    val a11y = root?.findFocus(ACSNodeInfo.FOCUS_ACCESSIBILITY)
                    log(tag) { "OneUI probe: read -> $landing, rootPkg=${root?.packageName}, input=$input, a11y=$a11y" }
                    landing
                },
                peek = {
                    // A quiet counterpart of host.windowRoot(), for polls every 10 ms.
                    val root = host.service.rootInActiveWindow?.toNodeInfo()?.let { AcsSimulation.windowRoot(it) }
                    val input = root?.findFocus(ACSNodeInfo.FOCUS_INPUT)
                    classifyLanding(input, root?.packageName?.toString(), SETTINGS_PKG, anchor, bar)
                },
                pause = { delay(it) },
                clockMs = { clock.elapsedNow().inWholeMilliseconds },
                onStep = { label, step ->
                    log(tag, INFO) {
                        val moved = if (step.reads > 0) ", from ${step.from}, moved after ${step.movedAfterMs}ms" else ""
                        "OneUI probe: $label ${step.key} dispatched=${step.dispatched} -> ${step.landing}, settled=${step.settled} after ${step.reads} reads$moved"
                    }
                },
            )
        }

        private suspend fun StepContext.press(
            route: PillRoute,
            walkOps: WalkOps,
            anchor: ACSNodeInfo.ScreenBounds,
            bar: ACSNodeInfo.ScreenBounds,
        ): PressOutcome {
            val sizeParser = runCatching { SizeParser(host.service) }.getOrNull()
            val reader = cacheStats ?: CacheStatsReader(host.scope, tag) {
                AcsSimulation.cacheStats(pkg.id.name, inaccessibleCacheProvider.determineCache(pkg)?.totalSize)
            }.also { cacheStats = it }

            fun readRow(root: ACSNodeInfo, labels: Collection<String>, name: String): Long? {
                val title = root.findRowTitle(labels) ?: return null
                val raw = title.findRowSummaryText() ?: return null
                return sizeParser?.let { parser -> runCatching { parser.parse(raw) }.getOrNull() }
                    .also { log(tag, INFO) { "OneUI probe: $name row '$raw' -> $it" } }
            }

            suspend fun settingsRoot(): ACSNodeInfo? =
                host.windowRoot()?.takeIf { it.packageName?.toString() == SETTINGS_PKG }

            fun ACSNodeInfo.hasNode(id: String): Boolean = crawl().map { it.node }.any { it.viewIdResourceName == id }

            fun ACSNodeInfo.front(): FrontWindow {
                val storagePage = packageName?.toString() == SETTINGS_PKG &&
                    hasNode(ONEUI_ENTITY_HEADER_ID) && hasNode(FLOATING_BOTTOM_CONTAINER_ID)
                return if (storagePage) FrontWindow.STORAGE_PAGE else FrontWindow.REPLACED
            }

            val ops = PressOps(
                readLanding = { readLanding(anchor, bar).first },
                replayRoute = {
                    val replay = replayRoute(walkOps, route)
                    log(tag, INFO) {
                        "OneUI probe: replay planned=${route.keys} (adaptive=${route.adaptive}), sent=${replay.sent}, failure=${replay.failure}"
                    }
                    replay.ok
                },
                pageIntact = {
                    val root = settingsRoot()
                    root != null && root.findEmptyBottomBar(minBarHeightPx()) != null &&
                        root.hasNode(ONEUI_ENTITY_HEADER_ID)
                },
                frontWindow = { host.windowRoot()?.front() ?: FrontWindow.UNAVAILABLE },
                readRows = {
                    val root = host.windowRoot()
                    val front = root?.front() ?: FrontWindow.UNAVAILABLE
                    // Other windows' rows aren't read, nor logged.
                    if (root == null || front != FrontWindow.STORAGE_PAGE) {
                        StorageRows(cache = null, data = null, front = front)
                    } else {
                        StorageRows(
                            cache = readRow(root, cacheRowLabels, "Cache"),
                            data = readRow(root, dataRowLabels, "Data"),
                            front = front,
                        )
                    }
                },
                readCacheStats = { reader.read(STATS_READ_TIMEOUT_MS) },
                timeLeftMs = { attemptDeadline?.let { -it.elapsedNow().inWholeMilliseconds } },
                describeWindow = {
                    val root = host.windowRoot()
                    val pkgName = root?.packageName?.toString()
                    // Texts only from Settings: the target app's own screen can show the user's content.
                    if (root == null || pkgName != SETTINGS_PKG) {
                        "$pkgName${if (pkgName == pkg.id.name) " (the target app)" else ""}"
                    } else {
                        val texts = root.crawl().map { it.node }
                            .mapNotNull { (it.text ?: it.contentDescription)?.toString()?.take(WINDOW_TEXT_LENGTH) }
                            .filter { it.isNotBlank() }
                            .take(WINDOW_TEXTS)
                            .toList()
                        "$pkgName, texts=$texts"
                    }
                },
                center = { dispatchCenter() },
                back = {
                    // The target's own window is its manage-space screen, opened by a press on "Manage space".
                    val root = host.windowRoot()
                    val rootPkg = root?.packageName?.toString()
                    when {
                        rootPkg != SETTINGS_PKG && rootPkg != pkg.id.name -> {
                            log(tag, WARN) { "OneUI probe: window in front is $rootPkg, no BACK sent" }
                            false
                        }

                        root?.front() == FrontWindow.STORAGE_PAGE -> {
                            log(tag, WARN) { "OneUI probe: the storage page is in front, no BACK sent" }
                            false
                        }

                        else -> host.service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                    }
                },
            )
            return pressHiddenClearCache(
                tag = tag,
                key = pkg.installId.toString(),
                expected = route.expected,
                state = state,
                dryRun = Bugs.isDryRun,
                ops = ops,
            )
        }

        @SuppressLint("InlinedApi")
        private fun StepContext.dispatchCenter(): Boolean =
            host.service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DPAD_CENTER)
    }

    companion object {
        private const val SETTINGS_PKG = "com.android.settings"
        private const val CHECK_INTERVAL = 5
        private const val BAR_CONFIRMATIONS = 2
        private const val MIN_BAR_HEIGHT_DP = 48
        private const val BOOTSTRAP_MIN_WAIT_MS = 100L
        private const val BOOTSTRAP_POLLS = 10
        private const val BOOTSTRAP_POLL_DELAY_MS = 50L
        private const val STATS_READ_TIMEOUT_MS = 250L
        private const val WINDOW_TEXTS = 12
        private const val WINDOW_TEXT_LENGTH = 40

        // Walk and replay (~5s) plus MIN_PRESS_WINDOW_MS.
        private const val RUN_BUDGET_MS = 13_000L
    }
}
