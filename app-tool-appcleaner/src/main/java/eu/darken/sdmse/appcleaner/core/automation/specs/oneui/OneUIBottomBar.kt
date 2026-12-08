package eu.darken.sdmse.appcleaner.core.automation.specs.oneui

import eu.darken.sdmse.automation.core.common.ACSNodeInfo
import eu.darken.sdmse.automation.core.common.crawl

internal const val FLOATING_BOTTOM_CONTAINER_ID = "com.android.settings:id/floating_bottom_container"
internal const val ONEUI_ENTITY_HEADER_ID = "com.android.settings:id/entity_header_content"

private const val MAX_BAR_DEPTH = 6

/**
 * The storage page's floating button bar when it is drawn but exposes no buttons to us. Called on the
 * window root; fails closed.
 *
 * ```
 * floating_bottom_container [0,2178 - 1080,2340] childCount=1
 *   FrameLayout             [0,2187 - 1080,2321] childCount=1
 *     FrameLayout           [0,2187 - 1080,2321] childCount=0
 * ```
 * One UI 9.5 beta, S26+ (GitHub #2920): returns the container's bounds for `minHeightPx = 132`.
 */
internal fun ACSNodeInfo.findEmptyBottomBar(minHeightPx: Int): ACSNodeInfo.ScreenBounds? {
    if (minHeightPx <= 0) return null
    val window = getScreenBounds()
    val bar = crawl().map { it.node }.firstOrNull { it.viewIdResourceName == FLOATING_BOTTOM_CONTAINER_ID }
        ?: return null
    val bounds = bar.getScreenBounds()
    if (bounds.right <= bounds.left || bounds.bottom - bounds.top < minHeightPx) return null
    if (!window.encloses(bounds)) return null

    var current = bar
    repeat(MAX_BAR_DEPTH) {
        if (current.isClickable || !current.text.isNullOrEmpty() || !current.contentDescription.isNullOrEmpty()) {
            return null
        }
        when (current.childCount) {
            0 -> return bounds
            1 -> current = current.getChild(0) ?: return null
            else -> return null
        }
    }
    return null
}

internal fun ACSNodeInfo.ScreenBounds.encloses(other: ACSNodeInfo.ScreenBounds): Boolean =
    other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom

/** Where input focus sits after a DPAD key, relative to the header anchor and the empty bar. */
internal enum class Landing {
    /** No input focus reported. On a page whose bar exposes nothing, the likeliest place is inside the bar. */
    UNREPORTED,
    ANCHOR,
    LIST_ROW,
    IN_BAR_LEFT,
    IN_BAR_RIGHT,
    /** A Settings node entirely above the header anchor, e.g. the app bar's up button. */
    ABOVE_ANCHOR,

    /** A Settings node outside the list and the bar that isn't above the anchor, or has no usable bounds. */
    ELSEWHERE,
    FOREIGN,
}

/** [rootPkg] is the package of the window root [focused] was read from; a root outside Settings is [Landing.FOREIGN]. */
internal fun classifyLanding(
    focused: ACSNodeInfo?,
    rootPkg: String?,
    settingsPkg: String,
    anchor: ACSNodeInfo.ScreenBounds,
    bar: ACSNodeInfo.ScreenBounds,
): Landing {
    if (rootPkg != settingsPkg) return Landing.FOREIGN
    if (focused == null) return Landing.UNREPORTED
    if (focused.packageName?.toString() != settingsPkg) return Landing.FOREIGN
    if (focused.viewIdResourceName == ONEUI_ENTITY_HEADER_ID) return Landing.ANCHOR
    val b = focused.getScreenBounds()
    if (b.right <= b.left || b.bottom <= b.top) return Landing.ELSEWHERE
    if (bar.encloses(b)) {
        val center = (b.left + b.right) / 2
        return if (center > (bar.left + bar.right) / 2) Landing.IN_BAR_RIGHT else Landing.IN_BAR_LEFT
    }
    if (anchor.right <= anchor.left || anchor.bottom <= anchor.top) return Landing.ELSEWHERE
    if (b.top >= anchor.bottom && b.bottom <= bar.top) return Landing.LIST_ROW
    if (b.bottom <= anchor.top) return Landing.ABOVE_ANCHOR
    return Landing.ELSEWHERE
}

internal enum class DpadKey { DOWN, RIGHT, LEFT }

/** A [landing] of null means focus wasn't read after the key. */
internal data class WalkStep(
    val key: DpadKey,
    val dispatched: Boolean,
    val landing: Landing?,
    val settled: Boolean = true,
    val reads: Int = 2,
    /** Where focus sat right before the key. */
    val from: Landing? = null,
    /** When a poll first saw focus elsewhere than [from], null if none did. */
    val movedAfterMs: Long? = null,
)

/**
 * [downs] DOWNs from the anchor, then [tail], reach the right-hand bar button, where focus then reads as [expected].
 * An [adaptive] route treats [downs] as a maximum: the replay stops sending DOWN once focus is in the bar.
 */
internal data class PillRoute(
    val downs: Int,
    val tail: List<DpadKey>,
    val expected: Landing,
    val adaptive: Boolean,
    /** Focus passed focusable list rows on its way to the bar, a layout of this app's page only. */
    val viaListRows: Boolean = false,
) {
    val keys: List<DpadKey> get() = List(downs) { DpadKey.DOWN } + tail
}

/**
 * The sideways walk of a two-button bar whose buttons don't report focus, entered on its left button: RIGHT
 * moves to the right button, RIGHT can't go further, LEFT goes back, LEFT leaves the bar for the app bar.
 * A bar with one focusable button leaves on the first LEFT already.
 */
internal val PILL_FINGERPRINT = listOf(
    DpadKey.RIGHT to Landing.UNREPORTED,
    DpadKey.RIGHT to Landing.UNREPORTED,
    DpadKey.LEFT to Landing.UNREPORTED,
    DpadKey.LEFT to Landing.ABOVE_ANCHOR,
)

/**
 * The keys that reach the right-hand bar button, read from a [walk], or null when the walk doesn't show one.
 * Every step the route rests on must be dispatched and settled.
 *
 * Focus that goes unreported in the bar may only pass the anchor and focusable list rows on its way there, and
 * the sideways walk must match [PILL_FINGERPRINT] exactly; a RIGHT that wasn't read matches its entry, the LEFTs
 * after it read where the RIGHTs went. Focus must also still be in the bar right before the second LEFT. The route
 * then sends RIGHT twice: one swallowed RIGHT still ends on the right button, since RIGHT can't move past it.
 *
 * ```
 * down:       ANCHOR, UNREPORTED
 * horizontal: RIGHT UNREPORTED, RIGHT UNREPORTED, LEFT UNREPORTED, LEFT ABOVE_ANCHOR
 * ```
 * Route: at most two DOWNs, then RIGHT, RIGHT, expecting UNREPORTED. CASE-529's Google app page had a
 * permission button row first: `down: LIST_ROW, UNREPORTED`.
 */
internal fun pickRoute(walk: PillWalk): PillRoute? {
    val down = walk.down
    val entry = down.indexOfFirst { it.landing in BAR_LANDINGS }
    if (entry < 0) return null
    if (down.take(entry + 1).any { !it.dispatched || !it.settled }) return null

    val downs = entry + 1
    return when (down[entry].landing) {
        Landing.UNREPORTED -> {
            if (down.take(entry).any { it.landing !in PILL_APPROACH }) return null
            val matches = walk.horizontal.size == PILL_FINGERPRINT.size &&
                walk.horizontal.zip(PILL_FINGERPRINT).all { (step, expected) ->
                    val landed = step.landing == expected.second || (step.landing == null && step.key == DpadKey.RIGHT)
                    step.dispatched && step.settled && step.key == expected.first && landed
                }
            if (matches && walk.horizontal[3].from == Landing.UNREPORTED) {
                PillRoute(
                    downs = downs,
                    tail = listOf(DpadKey.RIGHT, DpadKey.RIGHT),
                    expected = Landing.UNREPORTED,
                    adaptive = true,
                    viaListRows = down.take(entry).any { it.landing == Landing.LIST_ROW },
                )
            } else {
                null
            }
        }

        Landing.IN_BAR_RIGHT -> PillRoute(downs, emptyList(), Landing.IN_BAR_RIGHT, adaptive = false)
            .takeIf { down.take(entry).all { it.landing == Landing.LIST_ROW } }

        Landing.IN_BAR_LEFT -> walk.horizontal.firstOrNull()
            ?.takeIf { down.take(entry).all { it.landing == Landing.LIST_ROW } }
            ?.takeIf { it.key == DpadKey.RIGHT && it.dispatched && it.settled && it.landing == Landing.IN_BAR_RIGHT }
            ?.let { PillRoute(downs, listOf(DpadKey.RIGHT), Landing.IN_BAR_RIGHT, adaptive = false) }

        else -> null
    }
}

internal val BAR_LANDINGS = setOf(Landing.UNREPORTED, Landing.IN_BAR_LEFT, Landing.IN_BAR_RIGHT)

/** Where focus may rest on its way from the anchor into a bar that doesn't report focus. */
internal val PILL_APPROACH = setOf(Landing.ANCHOR, Landing.LIST_ROW)
