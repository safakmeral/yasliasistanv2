package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import kotlin.math.abs

/**
 * The first picture in a gallery's grid. The app needs no photo permission this way, and no gallery is known by name:
 * a grid is a row of equally large, nearly square things to tap. Galleries put the newest one first.
 */
object NewestPhoto : StepPlanner {
    private const val IN_A_ROW = 3

    override fun plan(screen: ScreenSnapshot): ScreenAction? = first(screen)?.let { ScreenAction.Tap(ElementRef.of(it)) }

    fun first(screen: ScreenSnapshot): ScreenElement? {
        val wide = screen.elements.maxOfOrNull { it.bounds.right } ?: return null
        val tiles = screen.elements.filter { e ->
            val w = e.bounds.right - e.bounds.left
            val h = e.bounds.bottom - e.bounds.top
            e.clickable && !e.secret && w >= wide / 8 && w <= wide / 2 && abs(w - h) <= w / 8
        }
        return tiles.sortedWith(compareBy({ it.bounds.top }, { it.bounds.left })).firstOrNull { t ->
            val size = t.bounds.right - t.bounds.left
            tiles.count { abs(it.bounds.top - t.bounds.top) <= 4 && abs(it.bounds.right - it.bounds.left - size) <= 4 } >= IN_A_ROW
        }
    }
}
