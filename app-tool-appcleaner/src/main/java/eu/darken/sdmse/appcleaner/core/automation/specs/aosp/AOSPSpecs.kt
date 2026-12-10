package eu.darken.sdmse.appcleaner.core.automation.specs.aosp

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Intent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import dagger.Binds
import dagger.Module
import dagger.Reusable
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import eu.darken.sdmse.appcleaner.R
import eu.darken.sdmse.appcleaner.core.automation.ClearCacheVerifications
import eu.darken.sdmse.appcleaner.core.automation.errors.LockedAppCacheException
import eu.darken.sdmse.appcleaner.core.automation.specs.AppCleanerSpecGenerator
import eu.darken.sdmse.appcleaner.core.automation.specs.BASELINE_READ_TIMEOUT_MS
import eu.darken.sdmse.appcleaner.core.automation.specs.CacheStats
import eu.darken.sdmse.appcleaner.core.automation.specs.CacheStatsReader
import eu.darken.sdmse.appcleaner.core.automation.specs.STATS_LONG_POLLS
import eu.darken.sdmse.appcleaner.core.automation.specs.STATS_POLL_DELAY_MS
import eu.darken.sdmse.appcleaner.core.automation.specs.STATS_POLL_READ_TIMEOUT_MS
import eu.darken.sdmse.appcleaner.core.automation.specs.StorageEntryFinder
import eu.darken.sdmse.appcleaner.core.automation.specs.awaitCacheDrop
import eu.darken.sdmse.appcleaner.core.automation.specs.clickClearCache
import eu.darken.sdmse.appcleaner.core.automation.specs.isBelow
import eu.darken.sdmse.appcleaner.core.scanner.InaccessibleCacheProvider
import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.children
import eu.darken.sdmse.automation.core.common.contentDescMatches
import eu.darken.sdmse.automation.core.common.crawl
import eu.darken.sdmse.automation.core.common.isClickyButton
import eu.darken.sdmse.automation.core.common.isTextView
import eu.darken.sdmse.automation.core.common.stepper.AutomationStep
import eu.darken.sdmse.automation.core.common.stepper.StepContext
import eu.darken.sdmse.automation.core.common.stepper.Stepper
import eu.darken.sdmse.automation.core.common.stepper.findClickableParent
import eu.darken.sdmse.automation.core.common.stepper.findClickableSibling
import eu.darken.sdmse.automation.core.common.stepper.findFocusedNode
import eu.darken.sdmse.automation.core.common.stepper.findNodeByContentDesc
import eu.darken.sdmse.automation.core.common.stepper.findNodeByLabel
import eu.darken.sdmse.automation.core.common.stepper.waitForLayoutStability
import eu.darken.sdmse.automation.core.common.stepper.withShellFallbackHit
import eu.darken.sdmse.automation.core.common.textMatches
import eu.darken.sdmse.automation.core.common.tree.NodeTree
import eu.darken.sdmse.automation.core.common.tree.ShellMissBudget
import eu.darken.sdmse.automation.core.debug.AcsSimulation
import eu.darken.sdmse.automation.core.errors.StepAbortException
import eu.darken.sdmse.automation.core.input.InputInjector
import eu.darken.sdmse.automation.core.specs.AutomationExplorer
import eu.darken.sdmse.automation.core.specs.AutomationSpec
import eu.darken.sdmse.automation.core.specs.defaultFindAndClick
import eu.darken.sdmse.automation.core.specs.defaultNodeRecovery
import eu.darken.sdmse.automation.core.specs.isSystemLayoutRtl
import eu.darken.sdmse.automation.core.specs.windowCheckDefaultSettings
import eu.darken.sdmse.automation.core.specs.windowLauncherDefaultSettings
import eu.darken.sdmse.common.BuildWrap
import eu.darken.sdmse.common.ca.toCaString
import eu.darken.sdmse.common.debug.Bugs
import eu.darken.sdmse.common.debug.logging.Logging.Priority.*
import eu.darken.sdmse.common.debug.logging.asLog
import eu.darken.sdmse.common.debug.logging.log
import eu.darken.sdmse.common.debug.logging.logTag
import eu.darken.sdmse.common.debug.toVisualStrings
import eu.darken.sdmse.common.device.DeviceDetective
import eu.darken.sdmse.common.device.RomType
import eu.darken.sdmse.common.funnel.IPCFunnel
import eu.darken.sdmse.common.hasApiLevel
import eu.darken.sdmse.common.pkgs.features.InstallId
import eu.darken.sdmse.common.pkgs.features.Installed
import eu.darken.sdmse.common.pkgs.isSystemApp
import eu.darken.sdmse.common.pkgs.toPkgId
import eu.darken.sdmse.common.progress.withProgress
import eu.darken.sdmse.common.ui.SizeParser
import eu.darken.sdmse.common.device.RomTypeProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.math.ceil
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

@Reusable
class AOSPSpecs @Inject constructor(
    private val ipcFunnel: IPCFunnel,
    private val deviceDetective: DeviceDetective,
    private val aospLabels: AOSPLabels,
    private val storageEntryFinder: StorageEntryFinder,
    private val romTypeProvider: RomTypeProvider,
    private val stepper: Stepper,
    private val inputInjector: InputInjector,
    private val inaccessibleCacheProvider: InaccessibleCacheProvider,
    private val verifications: ClearCacheVerifications,
) : AppCleanerSpecGenerator {

    override val tag: String = TAG

    override suspend fun isResponsible(pkg: Installed): Boolean {
        val romType = romTypeProvider.getRomType()
        if (romType == RomType.AOSP) return true
        if (romType != RomType.AUTO) return false

        return deviceDetective.getROMType() == RomType.AOSP
    }

    override suspend fun getClearCache(pkg: Installed): AutomationSpec {
        // Outlives plan replays.
        val shellBudget = ShellMissBudget()
        return object : AutomationSpec.Explorer {
            override val tag: String = TAG
            override suspend fun createPlan(): suspend AutomationExplorer.Context.() -> Unit = {
                mainPlan(pkg, shellBudget)
            }
        }
    }

    private suspend fun StepContext.findClearCacheCandidate(
        labels: Collection<String>,
        tree: NodeTree,
    ): ACSNodeInfo? {
        findNodeByLabel(labels, tree)?.let {
            log(tag) { "Found candidate by text: $it" }
            return it
        }

        if (hasApiLevel(36)) {
            findNodeByContentDesc(labels, tree) { it.isClickable }?.let {
                log(tag, INFO) { "Found candidate by content-desc: $it" }
                return it
            }
        }

        return null
    }

    private suspend fun StepContext.resolveClickTarget(candidate: ACSNodeInfo): ACSNodeInfo? {
        if (candidate.isClickyButton()) {
            log(tag) { "Target is clicky button: $candidate" }
            return candidate
        }

        // If candidate is clickable and not a TextView, use it directly
        // This handles content-desc matches where the node IS the target (e.g., action2 LinearLayout)
        if (candidate.isClickable && !candidate.isTextView()) {
            log(tag) { "Target is clickable non-TextView: $candidate" }
            return candidate
        }

        // For TextViews or non-clickable nodes, look for clickable parent/sibling
        findClickableParent(node = candidate)?.let {
            log(tag) { "Target is clickable parent: $it" }
            return it
        }

        findClickableSibling(node = candidate)?.let {
            log(tag) { "Target is clickable sibling: $it" }
            return it
        }

        return null
    }

    // Android 17 (Pixel 8): the text2 label's clickable parent action2 takes a click without clearing anything,
    // its button2 child (content-desc "Clear cache") does clear the cache.
    private suspend fun StepContext.preferLabeledButton(
        candidate: ACSNodeInfo,
        labels: Collection<String>,
    ): ACSNodeInfo? {
        if (candidate.isClickable && labels.any { candidate.contentDescMatches(it) }) return candidate
        val parent = findClickableParent(node = candidate) ?: return null
        return parent.children().firstOrNull { child ->
            child.isClickable && labels.any { child.contentDescMatches(it) }
        }
    }

    /**
     * Reads the cache size Settings itself shows on the app's storage page.
     *
     * Returns null when the row can't be located or its value can't be parsed, which includes the
     * "still calculating" state, so callers must treat null as "don't know" and never as "not zero".
     * Reads [root] when given, the current window otherwise.
     */
    private suspend fun StepContext.readCacheRowSize(
        cacheSizeLabels: Collection<String>,
        sizeParser: SizeParser?,
        root: ACSNodeInfo? = null,
    ): Long? {
        if (sizeParser == null) {
            log(tag, WARN) { "readCacheRowSize(): SizeParser unavailable" }
            return null
        }
        val title = if (root != null) {
            root.findRowTitle(cacheSizeLabels)
        } else {
            findNodeByLabel(cacheSizeLabels) { it.viewIdResourceName == ROW_TITLE_ID }
        }
        if (title == null) {
            log(tag, VERBOSE) { "readCacheRowSize(): no cache row title" }
            return null
        }
        val raw = title.findRowSummaryText()
        if (raw == null) {
            log(tag, VERBOSE) { "readCacheRowSize(): cache row has no summary" }
            return null
        }
        return runCatching { sizeParser.parse(raw) }.getOrNull()
            .also { log(tag, INFO) { "readCacheRowSize(): '$raw' -> $it" } }
    }

    private suspend fun StepContext.validateClickEffect(
        source: String,
        timeoutMs: Long = 3000,
    ): Boolean {
        if (Bugs.isDryRun) return true

        val qualifyingTypes = setOf(
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
        )
        val event = withTimeoutOrNull(timeoutMs) {
            host.events.first { it.eventType in qualifyingTypes && it.pkgId == SETTINGS_PKG }
        }

        val root = host.windowRoot()
        val rootPkg = root?.packageName

        val focus = findFocusedNode()
        log(tag, INFO) {
            "validateClickEffect[$source]: event=${event?.eventType}, rootPkg=$rootPkg, focused=${focus.inputFocused ?: focus.accessibilityFocused}"
        }

        if (event == null) {
            log(tag, WARN) { "validateClickEffect[$source]: no_event" }
            return false
        }
        if (rootPkg != SETTINGS_PKG.name) {
            log(tag, WARN) { "validateClickEffect[$source]: wrong_root_pkg=$rootPkg" }
            return false
        }

        log(tag, INFO) { "validateClickEffect[$source]: ok" }
        return true
    }

    // Snapshots capture storage size values from the Settings UI for delta comparison.
    // Unparseable rows are preserved as ParsedSize(null, raw) so that snapshot sizes remain
    // stable across pre/post comparisons. This matters when cache clears to a locale-specific
    // zero format that SizeParser can't handle (e.g., "0 o" in French).
    private fun StepContext.takeStorageSnapshot(sizeParser: SizeParser?, root: ACSNodeInfo?): StorageSnapshot {
        if (sizeParser == null) {
            log(tag, WARN) { "takeStorageSnapshot(): SizeParser unavailable" }
            return StorageSnapshot(emptyList())
        }
        val nodes = root?.crawl()?.map { it.node }
            ?.filter { it.viewIdResourceName == "android:id/summary" }
            ?: emptySequence()
        val values = nodes.mapNotNull { node ->
            val raw = node.text?.toString() ?: return@mapNotNull null
            val parsed = runCatching { sizeParser.parse(raw) }.getOrNull()
            if (parsed == null) {
                log(tag, WARN) { "takeStorageSnapshot(): failed to parse '$raw'" }
            }
            StorageSnapshot.ParsedSize(parsed, raw)
        }.toList()
        log(tag) { "takeStorageSnapshot(): ${values.size} values: $values" }
        return StorageSnapshot(values)
    }

    // Delta validation compares storage snapshots taken before and after a click to detect
    // whether cache was actually cleared. This is critical for DPAD fallback where we can't
    // directly observe button state. Values may become unparseable after clearing (e.g.,
    // "238 Mo" → "0 o" in French) — compareSnapshots treats this as a decrease.
    private suspend fun StepContext.validateWithDelta(
        source: String,
        preSnapshot: StorageSnapshot,
        sizeParser: SizeParser?,
        timeoutMs: Long = 3000,
        stats: StatsMode? = null,
        statsPolls: Int = STATS_SHORT_POLLS,
    ): Boolean {
        if (Bugs.isDryRun) return true

        if (stats != null) return validateWithStats(source, stats, preSnapshot, sizeParser, timeoutMs, statsPolls)

        val eventOk = validateClickEffect(source, timeoutMs)
        if (!eventOk) return false

        // The first Settings event can be the pressed button's own content change, before a dialog
        // window is attached, so the anchor has to hold on every poll, not just at the event.
        if (host.windowRoot()?.hasEntityHeader() != true) {
            log(tag, WARN) { "Delta[$source]: anchor gone after the event" }
            return false
        }

        // No parseable values → can't compare, degrade to event-only validation
        val eventOnly = preSnapshot.values.isEmpty()
        if (eventOnly) log(tag, INFO) { "Delta[$source]: no pre-snapshot values, only watching the anchor" }

        // Retry snapshot comparison: the Settings UI may take a few hundred ms to update
        // accessibility node values after the click (observed ~340ms on Android 17 beta).
        val maxAttempts = 3
        val retryDelayMs = 250L
        for (attempt in 1..maxAttempts) {
            delay(retryDelayMs)
            val root = host.windowRoot()
            if (root?.hasEntityHeader() != true) {
                log(tag, WARN) { "Delta[$source]: anchor gone (attempt=$attempt/$maxAttempts)" }
                return false
            }
            if (eventOnly) continue
            val postSnapshot = takeStorageSnapshot(sizeParser, root)
            when (compareSnapshots(preSnapshot, postSnapshot)) {
                DeltaResult.SUCCESS -> {
                    log(tag, INFO) { "Delta[$source]: values decreased (attempt=$attempt)" }
                    return true
                }
                DeltaResult.SKIP_SUCCESS -> {
                    log(tag, INFO) { "Delta[$source]: cache already zero (attempt=$attempt)" }
                    return true
                }
                DeltaResult.NO_CHANGE -> {
                    log(tag, WARN) { "Delta[$source]: no change (attempt=$attempt/$maxAttempts)" }
                }
                DeltaResult.INCONCLUSIVE -> {
                    log(tag, WARN) { "Delta[$source]: inconclusive (attempt=$attempt/$maxAttempts)" }
                }
            }
        }
        if (eventOnly) {
            log(tag, INFO) { "Delta[$source]: anchor held for ${maxAttempts * retryDelayMs}ms, trusting event" }
            return true
        }
        return false
    }

    private class StatsMode(
        val target: InstallId,
        val reader: CacheStatsReader,
        val baseline: CacheStats.Positive,
        val cacheRow: CacheRowBaseline?,
    )

    // Settings' Cache row, when the storage page showed one before the first key. [bytes] is its positive
    // size, or null if it never settled (e.g. still "Calculating…"): then only an empty row counts.
    // [belowFold]: only a peek (scrolling the page) shows it, so the presses' polls can't see it.
    private class CacheRowBaseline(
        val labels: Collection<String>,
        val sizeParser: SizeParser,
        val bytes: Long?,
        val belowFold: Boolean = false,
    ) {
        fun dropped(now: Long?): Boolean = now != null && (now == 0L || (bytes != null && now < bytes))
    }

    private suspend fun StepContext.cacheRowDropped(row: CacheRowBaseline, root: ACSNodeInfo): Boolean =
        row.dropped(readCacheRowSize(row.labels, row.sizeParser, root))

    // Decided by the target's cache bytes or by the Cache row, whichever drops first. The Cache row can be
    // missing from the accessibility tree (as on a Pixel 9 Pro with Android 17) and "User data" excludes
    // the cache, so a press that cleared it can leave every row unchanged. StorageStats in turn can keep
    // the old size for more than 10s while the Cache row already reads "0 Byte" (Pixel 7 and Pixel 10 Pro,
    // Android 17). Other rows never decide: a zero or unparseable row says nothing about the cache. The
    // event is waited for in parallel, for the log only.
    private suspend fun StepContext.validateWithStats(
        source: String,
        stats: StatsMode,
        preSnapshot: StorageSnapshot,
        sizeParser: SizeParser?,
        eventTimeoutMs: Long,
        polls: Int,
    ): Boolean = coroutineScope {
        val eventLog = launch { validateClickEffect(source, eventTimeoutMs) }
        try {
            var root: ACSNodeInfo? = null
            awaitCacheDrop(
                source = source,
                reader = stats.reader,
                baseline = stats.baseline,
                polls = polls,
                pageCheck = { poll ->
                    root = host.windowRoot()
                    val anchored = root?.hasEntityHeader() == true
                    if (!anchored) log(tag, WARN) { "CacheStats[$source]: anchor gone (poll $poll/$polls)" }
                    anchored
                },
                extraDrop = drop@{ poll ->
                    val page = root ?: return@drop false
                    val row = stats.cacheRow
                    if (row != null && cacheRowDropped(row, page)) {
                        log(tag, INFO) { "CacheRow[$source]: below ${row.bytes} (poll $poll/$polls)" }
                        return@drop true
                    }
                    if (preSnapshot.values.isNotEmpty()) {
                        val ui = compareSnapshots(preSnapshot, takeStorageSnapshot(sizeParser, page))
                        log(tag, INFO) { "Delta[$source]: $ui, not used in stats mode (poll $poll/$polls)" }
                    }
                    false
                },
            ).also { dropped -> if (dropped) markVerified(stats.target) }
        } finally {
            eventLog.cancel()
        }
    }

    // Only a press that a drop of the cache bytes or of the Cache row confirmed. Never in a dry run, which
    // reports presses as successes without sending them.
    private fun markVerified(id: InstallId) {
        if (!Bugs.isDryRun) verifications.markVerified(id)
    }

    private fun ACSNodeInfo.hasEntityHeader(): Boolean =
        crawl().map { it.node }.any { it.viewIdResourceName == ENTITY_HEADER_CONTENT_ID }

    /**
     * Clicks a [candidate] from the shell tree and counts the click only once the cache dropped.
     * Returns null when the caller should go on as if there was no candidate.
     * Throws [ShellClickUnverifiedException] when the click was delivered but the cache didn't drop.
     */
    private suspend fun StepContext.clickClearCacheViaShell(
        candidate: ACSNodeInfo,
        pkg: Installed,
        cacheStats: CacheStatsReader,
        labels: Collection<String>,
        cacheSizeLabels: Collection<String>,
        budget: ShellMissBudget,
    ): Boolean? {
        if (!budget.canTry()) {
            log(tag, INFO) { "Shell: budget exhausted after lookup, skipping shell click, budget=$budget" }
            return null
        }
        log(tag, INFO) { "Shell: Clear cache candidate $candidate" }
        val baseline = cacheStats.read(BASELINE_READ_TIMEOUT_MS)
        if (baseline !is CacheStats.Positive) {
            budget.recordFailure()
            log(tag, INFO) { "Shell: no positive baseline ($baseline), skipping shell click, budget=$budget" }
            return null
        }
        log(tag, INFO) { "Shell: baseline=${baseline.bytes}" }

        val start = TimeSource.Monotonic.markNow()
        try {
            val target = preferLabeledButton(candidate, labels) ?: resolveClickTarget(candidate)
            if (target == null) {
                budget.recordFailure()
                log(tag, WARN) { "Shell: no clickable target for $candidate, budget=$budget" }
                return null
            }
            log(tag, INFO) { "Shell: click target $target" }
            if (Bugs.isDryRun) return clickClearCache(isDryRun = true, pkg = pkg, node = target)

            val sizeParser = runCatching { SizeParser(host.service) }.getOrNull()
            val root = host.windowRoot()
            val cacheRow = if (sizeParser != null && root != null) {
                readCacheRowSize(cacheSizeLabels, sizeParser, root)
                    ?.takeIf { it > 0 }
                    ?.let { CacheRowBaseline(cacheSizeLabels, sizeParser, it) }
            } else {
                null
            }
            val preSnapshot = takeStorageSnapshot(sizeParser, root)

            val clicked = clickClearCache(isDryRun = false, pkg = pkg, node = target)
            log(tag, INFO) { "Shell: click result=$clicked on $target" }
            if (!clicked) {
                budget.recordFailure()
                log(tag, WARN) { "Shell: click not delivered, budget=$budget" }
                return null
            }

            val dropped = validateWithStats(
                source = SHELL_SOURCE,
                stats = StatsMode(pkg.installId, cacheStats, baseline, cacheRow),
                preSnapshot = preSnapshot,
                sizeParser = sizeParser,
                eventTimeoutMs = 3000,
                polls = STATS_LONG_POLLS,
            )
            if (dropped) {
                log(tag, INFO) { "Shell click verified, cache dropped below ${baseline.bytes}" }
                return true
            }
            budget.exhaust()
            log(tag, WARN) { "Shell click not verified, no cache drop, budget=$budget" }
            throw ShellClickUnverifiedException(
                "Shell click not verified for ${pkg.installId}, retrying the step without the shell tree",
            )
        } finally {
            budget.charge(start.elapsedNow().inWholeMilliseconds)
        }
    }

    // A DPAD_CENTER that didn't clear the cache may have opened something else, e.g. Settings'
    // "Delete app data?" dialog or the app's own manage-space screen. Never sends a DPAD key.
    private suspend fun StepContext.containStrayPress() {
        var polledRoot: ACSNodeInfo? = null
        for (poll in 0..CONTAINMENT_POLLS) {
            polledRoot = host.windowRoot()
            if (polledRoot != null || poll == CONTAINMENT_POLLS) break
            delay(CONTAINMENT_POLL_DELAY_MS)
        }
        val root = polledRoot
        if (root == null) {
            log(tag, INFO) { "Containment: no window root, state unknown, no BACK sent" }
            return
        }
        if (root.hasEntityHeader()) {
            log(tag, INFO) { "Containment: storage page still shown, nothing to contain" }
            return
        }

        val wentBack = host.service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        var anchorReturned = false
        for (poll in 1..CONTAINMENT_POLLS) {
            delay(CONTAINMENT_POLL_DELAY_MS)
            if (host.windowRoot()?.hasEntityHeader() == true) {
                anchorReturned = true
                break
            }
        }
        log(tag, INFO) {
            "Containment: GLOBAL_ACTION_BACK result=$wentBack from rootPkg=${root.packageName}, anchorReturned=$anchorReturned"
        }
    }

    // Equal anchor reads don't mean the window is at rest: during Settings' entry transition the anchor
    // read the same twice while the root still sat at Rect(217, 0 - 1177, 2142) on a 960px display.
    // A root reaching past the display's horizontal bounds is still moving. With the display bounds
    // unknown, every root counts as at rest.
    private fun StepContext.windowAtRestCheck(): suspend (ACSNodeInfo) -> Boolean {
        val display = readDisplayBounds()
        log(tag, INFO) { "DPAD rest check: display=$display" }
        if (display == null) return { true }
        return { root -> root.getScreenBounds().let { it.left >= display.left && it.right <= display.right } }
    }

    private fun StepContext.readDisplayBounds(): ACSNodeInfo.ScreenBounds? {
        if (!hasApiLevel(30)) return null
        return try {
            host.service.getSystemService(WindowManager::class.java)
                ?.maximumWindowMetrics
                ?.bounds
                ?.takeIf { it.right - it.left > 0 }
                ?.let { ACSNodeInfo.ScreenBounds(it.left, it.top, it.right, it.bottom) }
        } catch (e: Exception) {
            log(tag, WARN) { "DPAD rest check: display bounds unavailable: $e" }
            null
        }
    }

    /**
     * Returns null when [preClickCheck] rejected the screen after layout stabilization, before any
     * key was sent.
     *
     * The key sequence runs under [deadlineMs], cut down to what is left of the step attempt minus
     * [POST_RUN_RESERVE_MS], and running into it counts as exhausted. If the sequence ends without
     * success after a DPAD_CENTER, [containStrayPress] runs afterwards, outside the deadline,
     * followed by one more read of [cacheStats] and of the Cache row when the run had a cache baseline:
     * both can lag a clear past the last poll.
     */
    private suspend fun StepContext.tryClickViaFocusNavigation(
        labels: Collection<String>,
        target: Installed,
        cacheStats: CacheStatsReader,
        canInjectInput: Boolean,
        threeButtonRow: Boolean,
        systemLayoutRtl: Boolean,
        settingsHasManageStorageText: Boolean,
        cacheSizeLabels: Collection<String>,
        preClickCheck: (suspend () -> Boolean)? = null,
        deadlineMs: Long = DPAD_RUN_DEADLINE_MS,
    ): Boolean? {
        log(tag, INFO) { "Trying DPAD navigation (anchor-based, inputInjection=$canInjectInput)" }

        if (!canInjectInput && !hasApiLevel(33)) {
            log(tag, WARN) { "DPAD global actions require API 33+" }
            return false
        }

        val budgetMs = attemptDeadline
            ?.let { minOf(deadlineMs, -it.elapsedNow().inWholeMilliseconds - POST_RUN_RESERVE_MS) }
            ?: deadlineMs
        if (budgetMs <= 0) {
            log(tag, WARN) { "DPAD skipped, the step attempt has no time left for a run (budget=${budgetMs}ms)" }
            return false
        }
        val runEnd = attemptDeadline?.let { it - (-it.elapsedNow().inWholeMilliseconds - budgetMs).milliseconds }

        var centerSent = false
        var finished = false
        var stats: StatsMode? = null
        val peek = StoragePeek()
        val result = try {
            withTimeoutOrNull(budgetMs) {
                runFocusNavigation(
                    labels = labels,
                    target = target,
                    cacheStats = cacheStats,
                    canInjectInput = canInjectInput,
                    threeButtonRow = threeButtonRow,
                    systemLayoutRtl = systemLayoutRtl,
                    settingsHasManageStorageText = settingsHasManageStorageText,
                    cacheSizeLabels = cacheSizeLabels,
                    preClickCheck = preClickCheck,
                    peek = peek,
                    runEnd = runEnd,
                    onStatsMode = { stats = it },
                    onCenter = { centerSent = true },
                ).also { finished = true }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (centerSent && !peek.away) containStrayPress()
            throw e
        }

        if (!finished) log(tag, WARN) { "DPAD run hit its ${budgetMs}ms deadline, counting it as exhausted" }
        // Only a peek after a press looks for a drop, and a drop it saw is what verified that press.
        if (peek.sawDrop) markVerified(target.installId)
        // The deadline can cut a peek after it saw the drop, while it was still scrolling back.
        if (result != true && peek.sawDrop && (peek.away || host.windowRoot()?.hasEntityHeader() == true)) {
            log(tag, INFO) { "CacheRow: a peek saw the drop before the run ended" }
            return true
        }
        val runStats = stats
        if (result != true && centerSent) {
            // A page a peek left scrolled away has no header for containment to recognize. A window the press
            // opened while the peek was away has no storage list and still gets contained.
            val covered = host.windowRoot()?.showsStorageList() == false
            if (peek.away && !covered) {
                log(tag, WARN) { "Containment skipped, a peek didn't scroll back to the header" }
            } else {
                containStrayPress()
            }
            if (runStats != null) {
                val now = cacheStats.read(FINAL_RECHECK_READ_TIMEOUT_MS)
                val dropped = now.isBelow(runStats.baseline)
                log(tag, INFO) {
                    "CacheStats[final-check]: baseline=${runStats.baseline.bytes}, now=$now, dropped=$dropped"
                }
                val root = host.windowRoot()
                val onStoragePage = root != null && root.hasEntityHeader()
                val row = runStats.cacheRow
                val rowDropped = row != null && root != null && cacheRowDropped(row, root)
                if (row != null) log(tag, INFO) { "CacheRow[final-check]: baseline=${row.bytes}, dropped=$rowDropped" }
                if (dropped || rowDropped) {
                    if (onStoragePage) {
                        markVerified(target.installId)
                        return true
                    }
                    log(tag, WARN) { "Final check: dropped but the storage page is not shown" }
                }
            }
        }
        return if (finished) result else false
    }

    @SuppressLint("InlinedApi")
    private suspend fun StepContext.runFocusNavigation(
        labels: Collection<String>,
        target: Installed,
        cacheStats: CacheStatsReader,
        canInjectInput: Boolean,
        threeButtonRow: Boolean,
        systemLayoutRtl: Boolean,
        settingsHasManageStorageText: Boolean,
        cacheSizeLabels: Collection<String>,
        preClickCheck: (suspend () -> Boolean)?,
        peek: StoragePeek,
        runEnd: ComparableTimeMark?,
        onStatsMode: (StatsMode) -> Unit,
        onCenter: () -> Unit,
    ): Boolean? {
        val dpadDown: suspend () -> Boolean = if (canInjectInput) {
            { inputInjector.inject(InputInjector.Event.DpadDown); true }
        } else {
            { host.service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DPAD_DOWN) }
        }
        val dpadRight: suspend () -> Boolean = if (canInjectInput) {
            { inputInjector.inject(InputInjector.Event.DpadRight); true }
        } else {
            { host.service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DPAD_RIGHT) }
        }
        val dpadLeft: suspend () -> Boolean = if (canInjectInput) {
            { inputInjector.inject(InputInjector.Event.DpadLeft); true }
        } else {
            { host.service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DPAD_LEFT) }
        }
        // Reported before sending: a press that fails or never returns may still have reached the window.
        val dpadCenter: suspend () -> Boolean = if (canInjectInput) {
            { onCenter(); inputInjector.inject(InputInjector.Event.DpadCenter); true }
        } else {
            { onCenter(); host.service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DPAD_CENTER) }
        }

        val maxCycles = 4
        val stepsPerCycle = 2
        val stepDelayMs = 120L
        val stallThreshold = 2
        val anchorId = ENTITY_HEADER_CONTENT_ID
        var anchorHits = 0
        var totalRightSteps = 0
        var hadBootstrapInputFocus = false
        var lastBootstrapInputConfirmed = false
        val isWindowAtRest = windowAtRestCheck()
        val awaitWindowAtRest: suspend () -> Boolean = {
            waitForLayoutStability(
                anchorId = anchorId,
                maxChecks = LAYOUT_REST_CHECKS,
                delayMs = LAYOUT_REST_DELAY_MS,
                isWindowAtRest = isWindowAtRest,
            ) != null
        }

        val (atRest, cacheBaseline) = coroutineScope {
            val baselineRead = async { cacheStats.read(BASELINE_READ_TIMEOUT_MS) }
            val settled = awaitWindowAtRest()
            settled to baselineRead.await()
        }
        when (cacheBaseline) {
            CacheStats.Zero -> {
                log(tag, INFO) { "CacheStats[baseline]: cache is empty, nothing to clear" }
                throw StepAbortException("Cache is already empty for ${target.installId}", treatAsSuccess = true)
            }

            is CacheStats.Positive -> log(tag, INFO) {
                "CacheStats[baseline]: baseline=${cacheBaseline.bytes}, presses are verified by cache bytes"
            }

            CacheStats.Unavailable -> log(tag, INFO) {
                "CacheStats[baseline]: unavailable, presses are verified by the storage page"
            }
        }
        if (!atRest) {
            log(tag, WARN) { "DPAD aborted before any key, the storage page never came to rest" }
            return false
        }

        if (preClickCheck != null && !preClickCheck()) {
            log(tag, WARN) { "DPAD aborted before any key, pre-click check no longer passes" }
            return null
        }

        val sizeParser = runCatching { SizeParser(host.service) }.getOrNull()
        val preRoot = host.windowRoot()
        val preSnapshot = takeStorageSnapshot(sizeParser, preRoot)

        val hasCacheRow: (ACSNodeInfo) -> Boolean = { it.findRowTitle(cacheSizeLabels) != null }
        val readRow: suspend (ACSNodeInfo) -> Long? = { root -> readCacheRowSize(cacheSizeLabels, sizeParser, root) }
        var peeked = false

        val stats = (cacheBaseline as? CacheStats.Positive)?.let { baseline ->
            // A settled zero leaves the row out: an empty-looking row can't show a press clearing anything.
            fun rowBaseline(bytes: Long?, belowFold: Boolean) = when {
                sizeParser == null || bytes == 0L -> null
                else -> CacheRowBaseline(cacheSizeLabels, sizeParser, bytes, belowFold)
            }
            val cacheRow = when {
                sizeParser == null || preRoot == null -> null
                hasCacheRow(preRoot) -> rowBaseline(readSettledRow(readRow), belowFold = false)
                else -> when (val result = peekCacheRow(peek, hasCacheRow, readRow).also { peeked = true }) {
                    PeekResult.NotRestored -> {
                        log(tag, WARN) { "DPAD aborted before any key, the page didn't scroll back" }
                        return false
                    }

                    PeekResult.Unavailable -> null
                    is PeekResult.Read -> when {
                        !result.shown -> null
                        result.bytes == 0L -> {
                            log(tag, INFO) { "CacheRow[baseline]: 0 below the fold, nothing to clear" }
                            // Settings shows the cache empty, even if StorageStats still reports a residue.
                            markVerified(target.installId)
                            throw StepAbortException("Cache is already empty for ${target.installId}", treatAsSuccess = true)
                        }

                        else -> rowBaseline(result.bytes, belowFold = true)
                    }
                }
            }
            log(tag, INFO) {
                when {
                    cacheRow == null -> "CacheRow[baseline]: no Cache row with a size, only the cache bytes verify presses"
                    cacheRow.belowFold -> "CacheRow[baseline]: ${cacheRow.bytes} below the fold, a peek verifies presses"
                    else -> "CacheRow[baseline]: ${cacheRow.bytes}, verifies presses alongside the cache bytes"
                }
            }
            StatsMode(target.installId, cacheStats, baseline, cacheRow).also(onStatsMode)
        }
        if (peeked && preClickCheck != null && !preClickCheck()) {
            log(tag, WARN) { "DPAD aborted before any key, pre-click check no longer passes after the peek" }
            return null
        }

        // Null if the row is on screen or the header is already gone (left to the existing handling).
        suspend fun peekBelowFold(source: String): PeekResult? {
            val row = stats?.cacheRow?.takeIf { it.belowFold } ?: return null
            if (host.windowRoot()?.hasEntityHeader() != true) return null
            val result = peekCacheRow(peek, hasCacheRow, readRow, isDrop = row::dropped)
            log(tag, INFO) { "CacheRow[$source]: peek=$result, baseline=${row.bytes}, dropped=${peek.sawDrop}" }
            return result
        }

        // A press whose polls saw no drop, with the Cache row below the fold: true if a peek shows it
        // dropped, false if it doesn't (the press stays unverified, so no further key is sent), null as
        // for [peekBelowFold]. A drop counts even if the page didn't scroll back.
        suspend fun verifyBelowFold(source: String): Boolean? = peekBelowFold(source)?.let { peek.sawDrop }

        // The stats polls stop early enough for a peek at a Cache row below the fold to read it within the run.
        fun longStatsPolls(): Int {
            val leftMs = runEnd?.takeIf { stats?.cacheRow?.belowFold == true }
                ?.let { -it.elapsedNow().inWholeMilliseconds }
                ?: return STATS_LONG_POLLS
            val pollMs = leftMs - PEEK_READ_MS - STATS_POLL_READ_TIMEOUT_MS
            return (pollMs / STATS_POLL_DELAY_MS).toInt().coerceIn(0, STATS_LONG_POLLS)
        }

        // For the presses most likely to hit "Clear cache", as validateWithDelta followed by verifyBelowFold.
        // A Cache row below the fold gets a first peek after EARLY_PEEK_POLLS; only a miss on a page that
        // scrolled back gets the rest of the polls and a second peek.
        suspend fun validateLikelyPress(source: String, timeoutMs: Long): Boolean? {
            val polls = longStatsPolls()
            if (stats?.cacheRow?.belowFold != true || polls <= EARLY_PEEK_POLLS) {
                if (validateWithDelta(source, preSnapshot, sizeParser, timeoutMs, stats, polls)) return true
                return verifyBelowFold(source)
            }
            if (validateWithDelta(source, preSnapshot, sizeParser, timeoutMs, stats, EARLY_PEEK_POLLS)) return true
            val early = peekBelowFold("$source-early") ?: return null
            if (peek.sawDrop) return true
            if (early is PeekResult.NotRestored) return false
            val rest = longStatsPolls().coerceAtMost(STATS_LONG_POLLS - EARLY_PEEK_POLLS)
            if (validateWithDelta(source, preSnapshot, sizeParser, timeoutMs, stats, rest)) return true
            return verifyBelowFold(source)
        }

        // Motorola edge 70, Android 17 (#2843): input focus reaches the anchor ~150ms after
        // ACTION_FOCUS returns true. A DPAD key sent before that starts from the app bar's up button,
        // and DOWN then only reaches the anchor.
        suspend fun awaitAnchorInputFocus(reason: String, polls: Int): Boolean {
            var input: ACSNodeInfo? = null
            for (poll in 0..polls) {
                input = host.windowRoot()?.findFocus(ACSNodeInfo.FOCUS_INPUT)
                if (input?.packageName?.toString() == SETTINGS_PKG.name && input.viewIdResourceName == anchorId) {
                    log(tag, INFO) {
                        "DPAD bootstrap focus ($reason): input focus on anchor after ${BOOTSTRAP_FOCUS_MIN_WAIT_MS + poll * BOOTSTRAP_FOCUS_POLL_DELAY_MS}ms"
                    }
                    return true
                }
                if (poll < polls) delay(BOOTSTRAP_FOCUS_POLL_DELAY_MS)
            }
            log(tag, INFO) {
                "DPAD bootstrap focus ($reason): input focus not on anchor after ${BOOTSTRAP_FOCUS_MIN_WAIT_MS + polls * BOOTSTRAP_FOCUS_POLL_DELAY_MS}ms (input=$input)"
            }
            return false
        }

        suspend fun bootstrapAnchor(reason: String, focusPolls: Int = 0): Boolean {
            lastBootstrapInputConfirmed = false
            val anchorNode = host.windowRoot()?.crawl()?.map { it.node }
                ?.firstOrNull { it.viewIdResourceName == anchorId }
            if (anchorNode == null) {
                log(tag, WARN) { "DPAD bootstrap skipped ($reason), anchor not found: $anchorId" }
                return false
            }

            val bootstrapInputFocusResult = anchorNode.performAction(ACSNodeInfo.ACTION_FOCUS)
            val bootstrapA11yFocusResult = anchorNode.performAction(ACSNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
            val alreadyInputFocused = anchorNode.isFocused
            val alreadyA11yFocused = anchorNode.isAccessibilityFocused
            hadBootstrapInputFocus = hadBootstrapInputFocus || bootstrapInputFocusResult || alreadyInputFocused
            log(tag) {
                "DPAD bootstrap focus ($reason): inputFocus=$bootstrapInputFocusResult, a11yFocus=$bootstrapA11yFocusResult, alreadyInputFocused=$alreadyInputFocused, alreadyA11yFocused=$alreadyA11yFocused, node=$anchorNode"
            }
            delay(BOOTSTRAP_FOCUS_MIN_WAIT_MS)
            if (focusPolls > 0) lastBootstrapInputConfirmed = awaitAnchorInputFocus(reason, focusPolls)
            return bootstrapInputFocusResult || bootstrapA11yFocusResult || alreadyInputFocused || alreadyA11yFocused
        }

        // Best-effort reading of where focus sits after a movement. Treat it as a hint, not proof:
        // the framework often does not report focus after a DPAD action, so this can show the
        // pre-movement node even when the movement worked. Observed on a Pixel 8 that clears the
        // cache successfully - DPAD_DOWN returns true and focus still reads as the anchor. Only a
        // reading that differs from the anchor says anything; an unchanged one is inconclusive.
        suspend fun logFocus(step: String) {
            val focus = findFocusedNode()
            log(tag) {
                "DPAD focus after $step: input=${focus.inputFocused}, a11y=${focus.accessibilityFocused}"
            }
        }

        // Vetoes a blind DPAD_CENTER only on a reading that places focus outside the button row.
        // Missing focus or focus on the anchor is inconclusive (see above) and keeps the press.
        suspend fun focusVetoesCenter(source: String): Boolean {
            val root = host.windowRoot()
            val anchor = root?.crawl()?.map { it.node }?.firstOrNull { it.viewIdResourceName == anchorId }
            val input = root?.findFocus(ACSNodeInfo.FOCUS_INPUT)
            val a11y = root?.findFocus(ACSNodeInfo.FOCUS_ACCESSIBILITY)
            val focused = input ?: a11y
            val veto = when {
                root == null || anchor == null -> true
                focused == null -> false
                else -> focused.isOutsideButtonRow(anchor)
            }
            log(tag, INFO) {
                "DPAD focus guard ($source): root=${root != null}, anchor=$anchor, input=$input, a11y=$a11y, veto=$veto"
            }
            return veto
        }

        run {
            val fastBootstrapped = bootstrapAnchor("quick-try", focusPolls = BOOTSTRAP_FOCUS_POLLS)
            val quickTryInputConfirmed = lastBootstrapInputConfirmed
            if (fastBootstrapped) {
                var centerSent = false
                val steppedDown = dpadDown()
                log(tag, INFO) { "DPAD_DOWN result=$steppedDown (source=quick-try)" }
                logFocus("quick-try DOWN")
                delay(stepDelayMs)
                val moved = dpadRight()
                log(tag, INFO) { "DPAD_RIGHT result=$moved (source=quick-try)" }
                if (!moved) {
                    log(tag, WARN) { "DPAD_RIGHT failed (source=quick-try)" }
                    logFocus("quick-try failed RIGHT")
                }
                val probeRightmost = quickTryInputConfirmed && steppedDown && moved && !threeButtonRow &&
                    !systemLayoutRtl && stats?.cacheRow?.bytes != null
                var pastRow = false
                if (probeRightmost) {
                    // Motorola Edge 70 Pro, 1272x2772@450 (#2911): DOWN from the header lands on "Clear cache",
                    // RIGHT reaches the app bar's Search.
                    var lastInput: ACSNodeInfo? = null
                    pastRow = awaitPastRowLanding(
                        readPastRow = {
                            val root = host.windowRoot()
                            val anchor = root?.crawl()?.map { it.node }?.firstOrNull { it.viewIdResourceName == anchorId }
                            val input = root?.findFocus(ACSNodeInfo.FOCUS_INPUT).also { lastInput = it }
                            anchor != null && input?.landedPastRow(anchor) == true
                        },
                        polls = RIGHT_PROBE_POLLS,
                        pollDelayMs = RIGHT_PROBE_POLL_DELAY_MS,
                    )
                    log(tag, INFO) { "DPAD RIGHT probe (quick-try): pastRow=$pastRow, input=$lastInput" }
                } else if (moved) {
                    delay(stepDelayMs)
                }
                val positioned = if (moved && threeButtonRow) {
                    // GrapheneOS three-button row, RIGHT is "Manage storage": https://github.com/d4rken-org/sdmaid-se/issues/2842
                    val movedLeft = dpadLeft()
                    log(tag, INFO) { "DPAD_LEFT result=$movedLeft (source=quick-try)" }
                    if (movedLeft) {
                        delay(stepDelayMs)
                    } else {
                        log(tag, WARN) { "DPAD_LEFT failed (source=quick-try)" }
                        logFocus("quick-try failed LEFT")
                    }
                    movedLeft
                } else {
                    moved
                }
                if (pastRow) {
                    val ops = RightmostLandingOps(
                        bootstrapAnchorFocused = {
                            bootstrapAnchor(RIGHTMOST_LANDING_SOURCE, focusPolls = BOOTSTRAP_FOCUS_POLLS) &&
                                lastBootstrapInputConfirmed
                        },
                        dpadDown = dpadDown,
                        focusVetoesCenter = { focusVetoesCenter(RIGHTMOST_LANDING_SOURCE) },
                        dpadCenter = { if (Bugs.isDryRun) true else dpadCenter().also { centerSent = it } },
                    )
                    if (pressFromRightmostLanding(tag, ops, stepDelayMs)) {
                        validateLikelyPress(RIGHTMOST_LANDING_SOURCE, timeoutMs = 800)?.let { return it }
                    }
                } else if (positioned) {
                    if (focusVetoesCenter("quick-try")) {
                        log(tag, WARN) { "DPAD_CENTER skipped, focus outside the button row (source=quick-try)" }
                    } else {
                        val clicked = if (Bugs.isDryRun) true else dpadCenter().also { centerSent = it }
                        log(tag, INFO) { "DPAD_CENTER result=$clicked (source=quick-try)" }
                        if (clicked) validateLikelyPress("quick-try", timeoutMs = 800)?.let { return it }
                    }
                }
                // Check if anchor is still present before falling through to cycle loop.
                // If anchor is gone, the click likely had an effect (UI changed) — don't double-click.
                val anchorStillPresent = host.windowRoot()?.crawl()?.map { it.node }
                    ?.any { it.viewIdResourceName == anchorId } == true
                if (!anchorStillPresent) {
                    // GrapheneOS adds "Manage storage" for apps with a manageSpaceActivity, and
                    // DOWN+RIGHT lands on it: https://github.com/d4rken-org/sdmaid-se/issues/2842
                    var windowPkg: String? = null
                    var detour = false
                    if (centerSent) {
                        for (poll in 1..10) {
                            windowPkg = host.windowRoot()?.packageName?.toString()
                            detour = isManageSpaceDetour(centerSent, windowPkg, target.id.name)
                            if (detour) break
                            delay(100)
                        }
                        log(tag, INFO) {
                            "Quick-try: detour=$detour, rootPkg=$windowPkg, target=${target.id.name} (source=$MANAGE_SPACE_DETOUR_SOURCE)"
                        }
                    }
                    // Stock Settings has no third button, but its left button is "Manage space" for apps
                    // with a manageSpaceActivity, so a retry there would press it again.
                    if (detour && !settingsHasManageStorageText) {
                        log(tag, WARN) {
                            "Quick-try: detour without manage_storage_text, not retrying (source=$MANAGE_SPACE_DETOUR_SOURCE)"
                        }
                        return false
                    }
                    if (detour) {
                        val ops = ManageSpaceDetourOps(
                            back = { host.service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) },
                            awaitAnchor = awaitWindowAtRest,
                            takeSnapshot = { takeStorageSnapshot(sizeParser, host.windowRoot()) },
                            bootstrapAnchor = { bootstrapAnchor(MANAGE_SPACE_DETOUR_SOURCE, focusPolls = BOOTSTRAP_FOCUS_POLLS) },
                            dpadDown = dpadDown,
                            dpadRight = dpadRight,
                            dpadLeft = dpadLeft,
                            focusVetoesCenter = { focusVetoesCenter(MANAGE_SPACE_DETOUR_SOURCE) },
                            dpadCenter = dpadCenter,
                            validate = { baseline ->
                                validateWithDelta(
                                    source = MANAGE_SPACE_DETOUR_SOURCE,
                                    preSnapshot = baseline,
                                    sizeParser = sizeParser,
                                    timeoutMs = 800,
                                    stats = stats,
                                ) || verifyBelowFold(MANAGE_SPACE_DETOUR_SOURCE) == true
                            },
                        )
                        return recoverFromManageSpaceDetour(tag, ops, preSnapshot, stepDelayMs)
                    }
                    log(tag, WARN) {
                        "Quick-try: validation failed but anchor gone, aborting to avoid double-click"
                    }
                    return false
                }
                log(tag, INFO) { "Quick-try failed, anchor still present, falling through to cycle loop" }
            }
        }

        for (cycle in 1..maxCycles) {
            val bootstrapped = bootstrapAnchor("cycle-$cycle")
            if (!bootstrapped) {
                delay(120)
                continue
            }

            var focusReady = false
            val maxFocusReadyChecks = 4
            for (i in 1..maxFocusReadyChecks) {
                val focus = findFocusedNode()
                val readyFocused = focus.inputFocused ?: focus.accessibilityFocused

                if (readyFocused?.viewIdResourceName == anchorId) {
                    focusReady = true
                    log(tag) { "Focus ready on anchor in cycle $cycle after $i checks: $readyFocused" }
                    break
                }

                if (readyFocused != null) {
                    log(tag) {
                        "Cycle $cycle focus on wrong node ($i/$maxFocusReadyChecks): $readyFocused, re-bootstrapping..."
                    }
                    bootstrapAnchor("cycle-$cycle-focus-wrong")
                } else if (i < maxFocusReadyChecks) {
                    delay(120)
                }
            }
            if (!focusReady) {
                log(tag, INFO) { "Focus not on anchor in cycle $cycle, attempting DPAD traversal anyway" }
            }

            val steppedDown = dpadDown()
            log(tag, INFO) { "DPAD_DOWN result=$steppedDown (cycle=$cycle)" }
            logFocus("cycle-$cycle DOWN")
            delay(stepDelayMs)

            var stalledSteps = 0
            var lastSignature: String? = null

            for (stepIdx in 1..stepsPerCycle) {
                val moved = dpadRight()
                if (!moved) {
                    log(tag, WARN) { "DPAD_RIGHT cycle=$cycle step=$stepIdx failed" }
                    logFocus("cycle-$cycle failed RIGHT")
                    return false
                }
                totalRightSteps++
                delay(stepDelayMs)

                val rootPkg = host.windowRoot()?.packageName
                val activeWindowPkg = runCatching {
                    host.service.windows.firstOrNull { it.isActive }?.root?.packageName
                }.getOrNull()
                val focus = findFocusedNode()
                val focused = focus.inputFocused ?: focus.accessibilityFocused

                log(tag) {
                    "DPAD cycle=$cycle step=$stepIdx globalStep=$totalRightSteps: rootPkg=$rootPkg, activeWindowPkg=$activeWindowPkg, focusedInput=${focus.inputFocused}, focusedAccessibility=${focus.accessibilityFocused}"
                }

                if (focused != null) {
                    val matchesLabel = labels.any { label ->
                        focused.textMatches(label) || focused.contentDescMatches(label)
                    }
                    if (matchesLabel) {
                        log(tag, INFO) { "Found Clear cache via focus: $focused" }
                        val clicked = if (Bugs.isDryRun) true else dpadCenter()
                        log(tag, INFO) { "DPAD_CENTER result=$clicked (source=label-match)" }
                        if (!clicked) return false
                        validateLikelyPress("label-match", timeoutMs = 3000)?.let { return it }
                        break // Delta validation failed, try next cycle
                    }

                    if (focused.viewIdResourceName == anchorId) {
                        anchorHits++
                        log(tag, INFO) { "entity_header_content hit #$anchorHits (cycle=$cycle step=$stepIdx)" }
                    }
                }

                val signature =
                    focused?.let { "${it.viewIdResourceName}|${it.className}|${it.text}|${it.contentDescription}" }
                stalledSteps = if (signature == null || signature == lastSignature) stalledSteps + 1 else 0
                lastSignature = signature

                if (stalledSteps >= stallThreshold) {
                    log(tag, INFO) {
                        "DPAD focus stalled in cycle $cycle after $stepIdx steps (stalledSteps=$stalledSteps), re-bootstrapping"
                    }
                    break
                }
            }
        }

        if (hadBootstrapInputFocus) {
            val maxBlindPositions = 4
            val startPosition = 2 // quick-try already covered position 1
            log(tag, INFO) {
                "Blind sweep: trying positions $startPosition..$maxBlindPositions (totalRightSteps=$totalRightSteps, anchorHits=$anchorHits)"
            }

            for (rightSteps in startPosition..maxBlindPositions) {
                if (!bootstrapAnchor("blind-sweep-$rightSteps", focusPolls = BOOTSTRAP_FOCUS_SHORT_POLLS)) {
                    log(tag, WARN) { "Blind sweep: anchor lost at position $rightSteps, aborting" }
                    return false
                }

                val steppedDown = dpadDown()
                log(tag, INFO) { "DPAD_DOWN result=$steppedDown (source=blind-sweep-$rightSteps)" }
                delay(stepDelayMs)
                repeat(rightSteps) { step ->
                    val moved = dpadRight()
                    if (!moved) log(tag, WARN) { "DPAD_RIGHT blind-sweep-$rightSteps step=${step + 1} failed" }
                    delay(stepDelayMs)
                }
                if (focusVetoesCenter("blind-sweep-$rightSteps")) {
                    log(tag, WARN) { "DPAD_CENTER skipped, focus outside the button row (source=blind-sweep-$rightSteps)" }
                    continue
                }

                val clicked = if (Bugs.isDryRun) true else dpadCenter()
                log(tag, INFO) { "DPAD_CENTER result=$clicked (source=blind-sweep-$rightSteps)" }
                if (!clicked) continue

                if (validateWithDelta("blind-sweep-$rightSteps", preSnapshot, sizeParser, timeoutMs = 800, stats = stats)) {
                    return true
                }
                verifyBelowFold("blind-sweep-$rightSteps")?.let { return it }

                val anchorStillPresent = host.windowRoot()?.crawl()?.map { it.node }
                    ?.any { it.viewIdResourceName == anchorId } == true
                if (!anchorStillPresent) {
                    log(tag, WARN) { "Blind sweep: anchor gone after position $rightSteps, aborting" }
                    return false
                }
            }
        }

        log(
            tag,
            WARN
        ) { "Could not find Clear cache after $totalRightSteps DPAD steps (no successful anchor bootstrap)" }
        return false
    }

    private val mainPlan: suspend AutomationExplorer.Context.(Installed, ShellMissBudget) -> Unit = plan@{ pkg, shellBudget ->
        log(TAG, INFO) { "Executing plan for ${pkg.installId} with context $this" }

        run {
            val storageEntryLabels =
                aospLabels.getStorageEntryDynamic(this) + aospLabels.getStorageEntryStatic(this)
            log(TAG) { "storageEntryLabels=${storageEntryLabels.toVisualStrings()}" }

            val computingLabels = aospLabels.getComputingSizeDynamic(this)
            log(TAG) { "computingLabels=${computingLabels.toVisualStrings()}" }

            val storageFinder = storageEntryFinder.storageFinderAOSP(storageEntryLabels, pkg)

            val step = AutomationStep(
                source = tag,
                descriptionInternal = "Storage entry",
                label = R.string.appcleaner_automation_progress_find_storage.toCaString(storageEntryLabels),
                windowLaunch = windowLauncherDefaultSettings(pkg),
                windowCheck = windowCheckDefaultSettings(SETTINGS_PKG, ipcFunnel, pkg),
                nodeRecovery = defaultNodeRecovery(pkg, extraBusyLabels = computingLabels),
                nodeAction = defaultFindAndClick(finder = storageFinder),
            )
            stepper.withProgress(this) { process(this@plan, step) }
        }

        run {
            val clearCacheButtonLabels =
                aospLabels.getClearCacheDynamic(this) + aospLabels.getClearCacheStatic(this)
            log(TAG) { "clearCacheButtonLabels=${clearCacheButtonLabels.toVisualStrings()}" }

            val cacheSizeLabels =
                aospLabels.getCacheSizeLabelDynamic(this) + aospLabels.getCacheSizeLabelStatic(this)
            log(TAG) { "cacheSizeLabels=${cacheSizeLabels.toVisualStrings()}" }

            val canInjectInput = inputInjector.canInject()
            log(TAG, INFO) { "InputInjector available? (canInjectInput=$canInjectInput)" }

            // On Android 16+, "Clear cache" and "Clear storage" buttons are marked as NAF
            // (Not Accessibility Focusable) on some devices, making them invisible to the
            // accessibility service. DPAD navigation works around this by using keyboard-style
            // navigation (DOWN, RIGHT, CENTER) from the entity_header_content anchor to blindly
            // click the invisible button. Two routes open it: on 36+ the manufacturers in
            // DPAD_FALLBACK_MANUFACTURERS, on 37+ any other device whose strip below the app header
            // is empty (hasEmptyButtonBand) on two size checks in a row and again right before the
            // first key.
            // https://github.com/d4rken-org/sdmaid-se/issues/2056
            val dpadManufacturer = supportsDpadFallback(BuildWrap.MANUFACTOR)
            val allowlistedDpad = hasApiLevel(36) && dpadManufacturer
            val bandCheckEligible = !allowlistedDpad && hasApiLevel(37)
            log(TAG, INFO) {
                "dpadManufacturer=$dpadManufacturer, allowlistedDpad=$allowlistedDpad, bandCheckEligible=$bandCheckEligible (MANUFACTURER=${BuildWrap.MANUFACTOR}, PRODUCT=${BuildWrap.PRODUCT})"
            }

            val settingsHasManageStorageText = try {
                @SuppressLint("DiscouragedApi")
                val id = host.service.packageManager.getResourcesForApplication(SETTINGS_PKG.name)
                    .getIdentifier("manage_storage_text", "string", SETTINGS_PKG.name)
                id != 0
            } catch (e: Exception) {
                log(TAG, WARN) { "Failed to look up manage_storage_text: ${e.asLog()}" }
                false
            }
            val manageSpaceActivityName = try {
                pkg.applicationInfo?.manageSpaceActivityName
            } catch (e: Exception) {
                log(TAG, WARN) { "Failed to read manageSpaceActivityName: ${e.asLog()}" }
                null
            }
            val manageSpaceActivityResolves = manageSpaceActivityName != null && try {
                val intent = Intent(Intent.ACTION_DEFAULT).setClassName(pkg.id.name, manageSpaceActivityName)
                host.service.packageManager.resolveActivity(intent, 0) != null
            } catch (e: Exception) {
                log(TAG, WARN) { "Failed to resolve $manageSpaceActivityName: ${e.asLog()}" }
                false
            }
            val threeButtonRow = predictsManageStorageButton(
                settingsHasManageStorageText,
                manageSpaceActivityName,
                manageSpaceActivityResolves,
            )
            log(TAG, INFO) {
                "threeButtonRow=$threeButtonRow (manageStorageText=$settingsHasManageStorageText, manageSpaceActivity=$manageSpaceActivityName, resolves=$manageSpaceActivityResolves)"
            }
            val systemLayoutRtl = isSystemLayoutRtl()
            log(TAG, INFO) { "systemLayoutRtl=$systemLayoutRtl" }

            val bandMinGapPx = if (bandCheckEligible) {
                val density = host.service.resources.displayMetrics.density
                if (density > 0f) {
                    ceil(BUTTON_BAND_MIN_GAP_DP * density).toInt()
                } else {
                    log(TAG, WARN) { "Unknown display density ($density), button band check can't qualify" }
                    0
                }
            } else {
                0
            }

            var nodeActionAttempts = 0
            var dpadExhausted = false
            var bandStreak = 0
            var bandConfirmed = false
            var sizeParser: SizeParser? = null
            var pendingVerdict = false
            val verdictConfirmer = VerdictConfirmer()
            // Outlives single DPAD runs and step attempts, so a read that never returned is never doubled.
            val cacheStats = CacheStatsReader(host.scope, TAG) {
                AcsSimulation.cacheStats(pkg.id.name, inaccessibleCacheProvider.determineCache(pkg)?.totalSize)
            }
            // Replaying the plan would press the same blind positions again.
            fun dpadExhaustedAbort(attempt: Int) = StepAbortException(
                "DPAD exhausted, clear-cache button not reachable (attempt=$attempt)",
                replayable = false,
            )
            val nodeAction: suspend StepContext.() -> Boolean = action@{
                val attempt = nodeActionAttempts++
                val hit = withShellFallbackHit(shellBudget) { tree ->
                    findClearCacheCandidate(clearCacheButtonLabels, tree)
                }
                val candidate = hit?.takeUnless { it.fromShell }?.value

                if (hit != null && hit.fromShell) {
                    clickClearCacheViaShell(hit.value, pkg, cacheStats, clearCacheButtonLabels, cacheSizeLabels, shellBudget)
                        ?.let { return@action it }
                }

                if (candidate != null) {
                    val target = resolveClickTarget(candidate)
                    if (target != null) {
                        log(tag) { "Clicking Clear cache target: $target" }
                        return@action clickClearCache(isDryRun = Bugs.isDryRun, pkg = pkg, node = target)
                    }
                    log(tag, WARN) { "Could not resolve clickable target from: $candidate" }
                }

                // No clickable "Clear cache" anywhere. Settings renders the cache size on this very
                // screen though, so read it instead of polling for a button that may not exist:
                // an already empty cache leaves the button greyed out, or - as on Hello UI /
                // Android 17 - collapsed to zero height with no text and no content-desc, in which
                // case findClearCacheCandidate can never match it and we would just run out the
                // step timeout. Unlike the DPAD fallback below this only reads the screen, never
                // blind-clicks, so it is safe on every ROM.
                // Both crawls are expensive and this loop runs ~10x/s, so don't do it every pass.
                // A terminal verdict needs two of these in a row, so it lands after ~1.2s.
                val sizeCheckDue = attempt >= CACHE_SIZE_CHECK_MIN_ATTEMPTS &&
                    (attempt - CACHE_SIZE_CHECK_MIN_ATTEMPTS) % CACHE_SIZE_CHECK_INTERVAL == 0

                // Crawls the window as well, so it shares the size check's cadence. Runs before the
                // verdict so that this pass's verdict and DPAD branch already see a confirmation.
                if (sizeCheckDue && bandCheckEligible && !bandConfirmed) {
                    val qualifies = bandMinGapPx > 0 &&
                        host.windowRoot()?.hasEmptyButtonBand(bandMinGapPx) == true
                    bandStreak = if (qualifies) bandStreak + 1 else 0
                    if (bandStreak >= BUTTON_BAND_CONFIRMATIONS) {
                        bandConfirmed = true
                        log(tag, INFO) { "Empty button band confirmed, DPAD fallback enabled (attempt=$attempt)" }
                    } else {
                        log(tag) { "Button band qualifies=$qualifies, streak=$bandStreak (attempt=$attempt)" }
                    }
                }
                val useDpadFallback = allowlistedDpad || bandConfirmed

                if (sizeCheckDue) {
                    if (sizeParser == null) sizeParser = runCatching { SizeParser(host.service) }.getOrNull()
                    val cacheSize = readCacheRowSize(cacheSizeLabels, sizeParser)
                    val verdict = noButtonVerdict(cacheSize, pkg.isSystemApp, useDpadFallback)
                    // A verdict that still needs its confirming pass must not be raced by a blind
                    // click: an already empty cache would otherwise be reported as a failure.
                    pendingVerdict = verdict != NoButtonVerdict.KEEP_TRYING
                    when (verdictConfirmer.confirm(verdict)) {
                        NoButtonVerdict.KEEP_TRYING -> {
                            log(tag, VERBOSE) { "$verdict, cacheSize=$cacheSize (attempt=$attempt)" }
                        }

                        NoButtonVerdict.ALREADY_EMPTY -> {
                            log(tag, INFO) { "Settings reports an empty cache, nothing left to clear" }
                            markVerified(pkg.installId)
                            throw StepAbortException(
                                "Cache is already empty for ${pkg.installId}",
                                treatAsSuccess = true,
                            )
                        }

                        NoButtonVerdict.NO_BUTTON -> {
                            log(tag, WARN) { "No clear cache button, but $cacheSize bytes of cache" }
                            throw LockedAppCacheException("No clear cache button: ${pkg.installId}")
                        }
                    }
                }

                // DPAD fallback: try text search a few times first for AOSP ROMs with accessible buttons,
                // then fall back to DPAD navigation. tryClickViaFocusNavigation calls waitForLayoutStability
                // internally, so we don't need many retries here to wait for the screen to load.
                val dpadMinAttempts = 2
                if (useDpadFallback && dpadExhausted) {
                    throw dpadExhaustedAbort(attempt)
                } else if (useDpadFallback && attempt >= dpadMinAttempts && !pendingVerdict) {
                    log(tag, INFO) { "DPAD fallback triggered (attempt=$attempt)" }
                    val preClickCheck: (suspend () -> Boolean)? = if (allowlistedDpad) {
                        null
                    } else {
                        suspend { host.windowRoot()?.hasEmptyButtonBand(bandMinGapPx) == true }
                    }
                    when (
                        tryClickViaFocusNavigation(
                            clearCacheButtonLabels,
                            pkg,
                            cacheStats,
                            canInjectInput,
                            threeButtonRow,
                            systemLayoutRtl,
                            settingsHasManageStorageText,
                            cacheSizeLabels,
                            preClickCheck,
                        )
                    ) {
                        true -> return@action true
                        false -> {
                            dpadExhausted = true
                            log(tag, WARN) { "DPAD fallback exhausted, won't retry" }
                            throw dpadExhaustedAbort(attempt)
                        }

                        null -> {
                            bandConfirmed = false
                            bandStreak = 0
                            log(tag, WARN) { "Button band changed before the first key, back to observing" }
                        }
                    }
                } else if (useDpadFallback) {
                    log(tag) { "Skipping DPAD fallback (attempt=$attempt, pendingVerdict=$pendingVerdict)" }
                }

                false
            }

            val step = AutomationStep(
                source = tag,
                descriptionInternal = "Clear cache button",
                label = R.string.appcleaner_automation_progress_find_clear_cache.toCaString(clearCacheButtonLabels),
                windowCheck = windowCheckDefaultSettings(SETTINGS_PKG, ipcFunnel, pkg),
                nodeAction = nodeAction,
            )
            stepper.withProgress(this) { process(this@plan, step) }
        }
    }

    @Module @InstallIn(SingletonComponent::class)
    abstract class DIM {
        @Binds @IntoSet abstract fun mod(mod: AOSPSpecs): AppCleanerSpecGenerator
    }

    companion object {
        val SETTINGS_PKG = "com.android.settings".toPkgId()

        // Give the button a couple of passes to show up before we start reading sizes, and then
        // only read about once per second: nodeAction is retried every 100ms and each check
        // crawls the whole window.
        private const val CACHE_SIZE_CHECK_MIN_ATTEMPTS = 2
        private const val CACHE_SIZE_CHECK_INTERVAL = 10

        // Taken on size check passes, so two in a row span about a second.
        private const val BUTTON_BAND_CONFIRMATIONS = 2
        private const val BUTTON_BAND_MIN_GAP_DP = 48

        // The DPAD run plus a cut-off peek's way back (PEEK_RESTORE_TIMEOUT_MS), containment (two polls of
        // up to 1s) and the final cache read has to fit into one step attempt. The reserve keeps room for
        // the latter three.
        private const val DPAD_RUN_DEADLINE_MS = 10_000L
        private const val POST_RUN_RESERVE_MS = 3_500L + PEEK_RESTORE_TIMEOUT_MS
        private const val CONTAINMENT_POLLS = 10
        private const val CONTAINMENT_POLL_DELAY_MS = 100L

        // How long after the focus actions input focus gets to reach the anchor: up to 600ms before the
        // first key and the detour retry, 250ms before a blind-sweep key. The cycle loop checks focus
        // on the anchor itself.
        private const val BOOTSTRAP_FOCUS_MIN_WAIT_MS = 100L
        private const val BOOTSTRAP_FOCUS_POLL_DELAY_MS = 50L
        private const val BOOTSTRAP_FOCUS_POLLS = 10
        private const val BOOTSTRAP_FOCUS_SHORT_POLLS = 3

        // Up to about 3s for Settings' entry transition to end.
        private const val LAYOUT_REST_CHECKS = 15
        private const val LAYOUT_REST_DELAY_MS = 200L

        private const val FINAL_RECHECK_READ_TIMEOUT_MS = 1_000L

        private const val STATS_SHORT_POLLS = 3
        private const val SHELL_SOURCE = "shell"
        private const val EARLY_PEEK_POLLS = 2

        private val TAG: String = logTag("AppCleaner", "Automation", "AOSP", "Specs")
    }

}
