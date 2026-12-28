package tr.yasliasistan.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import tr.yasliasistan.app.overlay.TouchIndicator
import tr.yasliasistan.app.session.launchApp
import tr.yasliasistan.core.action.ActionPerformer
import tr.yasliasistan.core.action.Point
import tr.yasliasistan.app.overlay.OwnOverlayWindows
import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.action.ScrollGeometry
import tr.yasliasistan.core.action.ScrollLength
import tr.yasliasistan.core.action.Swipe
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ScreenElement

/**
 * Thin Android layer of the executor (PLAN G-20). Prefers the element's own accessibility action
 * (exact, unaffected by overlays); a gesture on the element's live, on-screen bounds is the
 * fallback (V-10: coordinates only as a backup, always derived from a checked element).
 * Typing uses ACTION_SET_TEXT only, never into a secret field (FG-78). Worker thread only.
 * G-21: every tap shows a dot and every scroll an arrow at the same place ([indicator], FG-21),
 * whichever way the action is then done.
 */
internal class AndroidActionPerformer(
    private val service: AccessibilityService,
    private val indicator: TouchIndicator = TouchIndicator.NONE,
    private val finder: NodeFinder = NodeFinder(service),
    private val gestures: GestureRunner = GestureRunner(service),
) : ActionPerformer {

    override fun tap(target: ScreenElement): Boolean {
        val at = center(target)
        at?.let(indicator::showTap)
        return nodeAction(target, NodeNeed.CLICK, AccessibilityNodeInfo.ACTION_CLICK) || at?.let(gestures::tap) == true
    }

    override fun touch(target: ScreenElement): Boolean {
        val at = center(target) ?: return false
        indicator.showTap(at)
        return gestures.tap(at)
    }

    override fun longPress(target: ScreenElement): Boolean {
        val at = center(target)
        at?.let(indicator::showTap)
        return nodeAction(target, NodeNeed.LONG_CLICK, AccessibilityNodeInfo.ACTION_LONG_CLICK) ||
            at?.let { gestures.press(it, ViewConfiguration.getLongPressTimeout() + LONG_PRESS_EXTRA_MS) } == true
    }

    override fun scroll(target: ScreenElement, direction: ScrollDirection, length: ScrollLength): Boolean {
        val screen = screenBounds()
        // A search bar or a round button often floats over the end of the list (One UI Settings): the finger keeps above it.
        val area = ScrollGeometry.visible(target.bounds, screen).let {
            val low = (screen.bottom * LIST_END).toInt()
            if (direction.vertical && it.bottom > low && low - it.top > screen.height / 4) it.copy(bottom = low) else it
        }
        val swipe = if (area.isEmpty || target.secret) null else ScrollGeometry.swipe(area, direction, length, OwnOverlayWindows.touchableBoxes())
        swipe?.let(indicator::showSwipe)
        if (swipe != null && gestures.swipe(swipe)) return true
        // Fallback: one page by the list's own action (length cannot be chosen then).
        val forward = direction == ScrollDirection.DOWN || direction == ScrollDirection.RIGHT
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        return nodeAction(target, NodeNeed.SCROLL, action)
    }

    override fun type(target: ScreenElement, text: String): Boolean {
        if (target.secret || !target.editable) return false
        val node = finder.find(target.windowId, target.bounds, NodeNeed.EDIT) ?: return false
        return try {
            // Checked again on the live node: the field may have turned into a password field.
            !isSecret(node) && node.performAction(
                AccessibilityNodeInfo.ACTION_SET_TEXT,
                Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) },
            )
        } finally {
            recycleNode(node)
        }
    }

    /**
     * The keyboard's search / go key: Android 11+ has an accessibility action for it. On Android 10, and in
     * apps that ignore the action, the key itself is looked for on the keyboard and touched.
     */
    override fun enter(target: ScreenElement?): Boolean {
        if (target?.secret == true) return false
        val node = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            ?: target?.let { finder.find(it.windowId, it.bounds, NodeNeed.EDIT) }
        if (node != null) {
            try {
                if (isSecret(node)) return false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                    node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                ) {
                    return true
                }
            } finally {
                recycleNode(node)
            }
        }
        return finder.keyboardGoKey()?.let(gestures::tap) == true
    }

    override fun setSlider(target: ScreenElement, to: Float?, by: Float, touch: Boolean): Boolean {
        if (target.secret) return false
        center(target)?.let(indicator::showTap)
        val node = finder.find(target.windowId, target.bounds, NodeNeed.RANGE) ?: return movePlayBar(target, to, by)
        return try {
            val range = node.rangeInfo ?: return false
            val span = range.max - range.min
            if (span <= 0f) return false
            tr.yasliasistan.app.device.BeforeChange.lastBar = (range.current - range.min) / span
            var value = if (to != null) range.min + span * to else range.current + span * by
            // At least one notch: One UI's text size bar has only a few.
            if (to == null && kotlin.math.abs(value - range.current) < 1f && span >= 2f) value = range.current + if (by > 0) 1f else -1f
            if (span >= 2f) value = kotlin.math.round(value)
            value = value.coerceIn(range.min, range.max)
            if (value == range.current) return true // already at the end
            if (touch) {
                val bar = ScrollGeometry.visible(target.bounds, screenBounds())
                // The track starts a little inside the bar (about half a thumb on each side).
                val pad = minOf(bar.height / 2, bar.width / 10)
                fun at(v: Float) = Point(bar.left + pad + ((bar.width - 2 * pad) * (v - range.min) / span).toInt(), bar.centerY)
                if (bar.isEmpty) return false
                // Down: the wanted place is touched. Up: dragged from the thumb, because a floating button
                // may lie over the far end of the bar and would take a touch there.
                return if (value < range.current) gestures.tap(at(value)) else gestures.swipe(Swipe(at(range.current), at(value)))
            }
            node.performAction(
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id,
                Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value) },
            )
        } finally {
            recycleNode(node)
        }
    }

    /**
     * A bar that tells its place only in words (a video's): dragged from where it is, or moved by one of its own
     * notches (no [to]). Not touched at the wanted place: YouTube does not listen to that, and its full screen
     * button is right there.
     */
    private fun movePlayBar(target: ScreenElement, to: Float?, by: Float): Boolean {
        if (to == null) {
            val way = if (by > 0) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            return nodeAction(target, NodeNeed.CLICK, way)
        }
        val at = tr.yasliasistan.core.guide.PlayBar.read(target.label) ?: return false
        val bar = ScrollGeometry.visible(target.bounds, screenBounds())
        if (bar.isEmpty) return false
        fun point(share: Float) = Point((bar.left + bar.width * share).toInt().coerceIn(bar.left + 2, bar.right - 2), bar.centerY)
        return gestures.swipe(Swipe(point(at.now.toFloat() / at.all), point(to)))
    }

    /** A swipe between launcher pages, without an arrow on the screen. */
    fun swipe(swipe: Swipe): Boolean = gestures.swipe(swipe)

    fun tapQuietly(target: ScreenElement): Boolean =
        nodeAction(target, NodeNeed.CLICK, AccessibilityNodeInfo.ACTION_CLICK) || center(target)?.let(gestures::tap) == true

    override fun back(): Boolean = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)

    override fun home(): Boolean = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)

    override fun openApp(app: InstalledApp): Boolean = service.launchApp(app, fresh = true)

    override fun cancel() = gestures.cancel()

    override fun reset() = gestures.reset()

    private fun nodeAction(target: ScreenElement, need: NodeNeed, action: Int): Boolean {
        if (target.secret) return false
        val node = finder.find(target.windowId, target.bounds, need) ?: return false
        return try {
            !isSecret(node) && node.performAction(action)
        } finally {
            recycleNode(node)
        }
    }

    /** Center of the element's on-screen part, clear of our own buttons; null if there is no such place. */
    private fun center(target: ScreenElement): Point? {
        if (target.secret) return null
        val visible = ScrollGeometry.visible(target.bounds, screenBounds())
        return ScrollGeometry.touchPoint(visible, OwnOverlayWindows.touchableBoxes() + floatingBoxes(target.windowId))
    }

    /** A small floating player of any app lies over the page and would take the touch. */
    private fun floatingBoxes(ownWindow: Int): List<Bounds> = service.windows.filter { it.isInPictureInPictureMode && it.id != ownWindow }.map { w ->
        val r = android.graphics.Rect().also(w::getBoundsInScreen)
        Bounds(r.left, r.top, r.right, r.bottom)
    }

    private fun screenBounds(): Bounds {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val r = wm.maximumWindowMetrics.bounds
            return Bounds(r.left, r.top, r.right, r.bottom)
        }
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        return Bounds(0, 0, metrics.widthPixels, metrics.heightPixels)
    }

    private companion object {
        /** Beyond the system's (user-adjustable) long-press delay, so the press surely counts. */
        const val LONG_PRESS_EXTRA_MS = 300L

        /** Share of the screen height below which no scroll begins. */
        const val LIST_END = 0.92f
    }
}
