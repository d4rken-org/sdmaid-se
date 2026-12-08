package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import javax.inject.Inject
import javax.inject.Singleton

/**
 * What the hidden-bar walk remembers. One walk and at most one press per app and clean; [startClean] begins a new
 * clean. The first press that isn't a verified clear stops presses for the rest of the clean, or for the rest of the
 * process when it replaced the storage page (a wrong button). Learned routes outlive a clean: a replay proves the
 * bar again and a failed one explores anew.
 */
@Singleton
class OneUIHiddenBarState @Inject constructor() {

    private val walked = mutableSetOf<String>()
    private val pressed = mutableSetOf<String>()
    private val verifiedShellClicks = mutableSetOf<String>()
    private var cleanLatchOpen = true
    private var processLatchOpen = true

    private val routes = mutableMapOf<RouteLayout, PillRoute>()

    @Synchronized
    fun startClean() {
        walked.clear()
        pressed.clear()
        verifiedShellClicks.clear()
        cleanLatchOpen = true
    }

    @Synchronized
    fun claimWalk(key: String): Boolean = walked.add(key)

    @Synchronized
    fun hasWalked(key: String): Boolean = key in walked

    @Synchronized
    internal fun cachedRoute(layout: RouteLayout): PillRoute? = routes[layout]

    @Synchronized
    internal fun storeRoute(layout: RouteLayout, route: PillRoute) {
        routes[layout] = route
    }

    /** Drops [route] for [layout] unless another app stored a newer one meanwhile. */
    @Synchronized
    internal fun dropRoute(layout: RouteLayout, route: PillRoute) {
        if (routes[layout] == route) routes.remove(layout)
    }

    /** True the first time a shell click was verified for [key] in this clean. */
    @Synchronized
    fun markShellVerified(key: String): Boolean = verifiedShellClicks.add(key)

    @Synchronized
    fun shellVerified(key: String): Boolean = key in verifiedShellClicks

    @Synchronized
    fun canPress(key: String): Boolean = isLatchOpen() && key !in pressed

    @Synchronized
    fun claimPress(key: String): Boolean {
        if (!canPress(key)) return false
        pressed.add(key)
        return true
    }

    /** No more presses in this clean, or in this process if [forProcess]. */
    @Synchronized
    fun closeLatch(forProcess: Boolean = false) {
        cleanLatchOpen = false
        if (forProcess) processLatchOpen = false
    }

    @Synchronized
    fun isLatchOpen(): Boolean = cleanLatchOpen && processLatchOpen
}
