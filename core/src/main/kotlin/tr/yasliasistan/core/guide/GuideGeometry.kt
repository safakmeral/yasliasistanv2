package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ScrollDirection
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.screen.WindowKind

/** Pure screen geometry of the "Ben yapayım" guide (U-5). */
object GuideGeometry {

    /**
     * U-5 (device finding, Galaxy A15): the Settings main list has a floating search box at the
     * bottom and pages have a pinned title bar at the top; a row can be listed as visible while its
     * middle lies under one of them. Returns how to scroll so it comes out (DOWN = the content comes
     * from below, the finger goes up), or null when nothing covers the middle of [target].
     * A cover is another clickable element over the target's middle that is neither inside the
     * target nor around it (a row's own switch, the list around the row): of the same window, or of
     * a system window above the apps (the navigation bar: a row at the very bottom lies under it).
     */
    fun hiddenUnder(target: Bounds, windowId: Int, screen: ScreenSnapshot, screenHeight: Int, bottomBar: Int = 0): ScrollDirection? {
        if (nearBottomBar(target, windowId, screen, screenHeight, bottomBar)) return ScrollDirection.DOWN
        val x = target.centerX
        val y = target.centerY
        val above = screen.windows.filter { it.id != windowId && it.kind != WindowKind.APPLICATION }.mapTo(HashSet()) { it.id }
        // In one window later elements are drawn over earlier ones: a "Kaydet" button floating over the page is not
        // hidden by the field that scrolls beneath it. (A title bar on top may come first and still cover its list.)
        val order = screen.elements.indexOfFirst { it.bounds == target && it.windowId == windowId }
        val lower = y > screenHeight / 2
        val covered = screen.elements.withIndex().any { (i, o) ->
            o.clickable && !(lower && o.windowId == windowId && i < order) && (o.windowId == windowId || o.windowId in above) && o.bounds != target &&
                inside(o.bounds, x, y) && !contains(o.bounds, target) && !contains(target, o.bounds)
        }
        if (!covered) return null
        return if (lower) ScrollDirection.DOWN else ScrollDirection.UP
    }

    /**
     * User report: a mark right above the phone's navigation buttons leads the finger onto them. A row
     * that close is moved up first, but only when its list really has more below; a button that is
     * fixed there (a tab bar) is shown where it is.
     */
    private fun nearBottomBar(target: Bounds, windowId: Int, screen: ScreenSnapshot, screenHeight: Int, bottomBar: Int): Boolean {
        if (bottomBar <= 0 || target.bottom <= screenHeight - bottomBar - screenHeight * CLEARANCE_PERCENT / 100) return false
        return screen.elements.any { it.moreBelow && it.windowId == windowId && it.bounds != target && it.bounds.height > screenHeight / 4 && contains(it.bounds, target) }
    }

    private const val CLEARANCE_PERCENT = 5

    private fun inside(b: Bounds, x: Int, y: Int) = x >= b.left && x < b.right && y >= b.top && y < b.bottom

    private fun contains(outer: Bounds, inner: Bounds) =
        inner.left >= outer.left && inner.top >= outer.top && inner.right <= outer.right && inner.bottom <= outer.bottom
}
