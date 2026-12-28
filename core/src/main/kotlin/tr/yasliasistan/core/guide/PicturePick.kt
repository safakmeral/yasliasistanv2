package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot

/** The [n]th (from 0) picture of a page of pictures, told by its size: a picture is a large tile, a button or a line of text is not. */
class PicturePick(private val n: Int) : StepPlanner {
    override fun plan(screen: ScreenSnapshot): ScreenAction? = pictures(screen).getOrNull(n)?.let { ScreenAction.Tap(ElementRef.of(it), touch = true) }

    fun pictures(screen: ScreenSnapshot): List<ScreenElement> {
        val own = screen.elements.filter { it.packageName != "com.android.systemui" }
        val width = own.maxOfOrNull { it.bounds.right } ?: return emptyList()
        val tiles = own.filter { e ->
            val w = e.bounds.right - e.bounds.left
            e.clickable && !e.editable && e.role != ElementRole.SLIDER && w in width / 5..width && e.bounds.height >= width / 5 && w <= e.bounds.height * 3
        }
        // Tiles of one row differ a little in height; a row is where their middles meet.
        return tiles.filterNot { t -> tiles.any { o -> o !== t && inside(o, t) } }.sortedBy { it.bounds.top }.let { sorted ->
            val rows = ArrayList<MutableList<ScreenElement>>()
            for (t in sorted) {
                val row = rows.lastOrNull()?.takeIf { t.bounds.top < it.first().bounds.top + it.first().bounds.height / 2 }
                if (row != null) row += t else rows += mutableListOf(t)
            }
            rows.flatMap { r -> r.sortedBy { it.bounds.left } }
        }
    }

    private fun inside(small: ScreenElement, big: ScreenElement) = small.bounds != big.bounds && small.bounds.left >= big.bounds.left && small.bounds.right <= big.bounds.right &&
        small.bounds.top >= big.bounds.top && small.bounds.top + small.bounds.height <= big.bounds.top + big.bounds.height
}
