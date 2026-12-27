package tr.yasliasistan.core.action

import tr.yasliasistan.core.screen.Bounds
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A point on the screen in absolute pixels. */
data class Point(val x: Int, val y: Int)

/** A straight finger path from [start] to [end]. G-21 draws its arrow trail from the same values. */
data class Swipe(val start: Point, val end: Point)

/**
 * Gesture geometry derived from an element's live bounds (V-10: coordinates only as a fallback,
 * never from the model). Pure, so G-20 tests and G-21's trail share it.
 */
object ScrollGeometry {

    /** Keeps the finger away from the edges, where system back/notification gestures live. */
    private const val EDGE_MARGIN = 0.1f

    /** The bottom belongs to bars and round buttons lying over the list. */
    private const val BOTTOM_MARGIN = 0.18f

    /**
     * Finger path that scrolls [area] by [length] in [direction] (content moves into view from
     * that side, so DOWN means the finger moves up). Centered in [area]; never leaves it.
     */
    fun swipe(area: Bounds, direction: ScrollDirection, length: ScrollLength): Swipe = swipe(area, direction, length, area.centerX, area.centerY)

    /**
     * B5 (device finding): a long scroll started on the assistant's own "Dur" button and moved nothing.
     * The finger keeps clear of [avoid] (own touchable windows): the first free line of [LINES] is
     * taken; with none free the middle is used as before.
     */
    fun swipe(area: Bounds, direction: ScrollDirection, length: ScrollLength, avoid: List<Bounds>): Swipe {
        val lines = LINES.map { f ->
            if (direction.vertical) {
                swipe(area, direction, length, area.left + (area.width * f).roundToInt(), area.centerY)
            } else {
                swipe(area, direction, length, area.centerX, area.top + (area.height * f).roundToInt())
            }
        }
        return lines.firstOrNull { line -> avoid.none { crosses(line, it) } }
            ?: lines.mapNotNull { shortened(it, direction, avoid) }.maxByOrNull(::travelled)
            ?: swipe(area, direction, length)
    }

    /**
     * On a narrow screen "Dur" covers nearly the whole width, so no line is free: the longest free part
     * of [line] is used. null when what is left is too short to scroll anything.
     */
    private fun shortened(line: Swipe, direction: ScrollDirection, avoid: List<Bounds>): Swipe? {
        val vertical = direction.vertical
        val from = if (vertical) min(line.start.y, line.end.y) else min(line.start.x, line.end.x)
        val to = if (vertical) max(line.start.y, line.end.y) else max(line.start.x, line.end.x)
        val taken = avoid.filter { crosses(line, it) }
            .map { if (vertical) it.top to it.bottom else it.left to it.right }.sortedBy { it.first }
        var at = from
        var best = 0 to 0
        for ((a, b) in taken + (to + 1 to to + 1)) {
            if (a - 1 - at > best.second - best.first) best = at to a - 1
            at = max(at, b + 1)
        }
        if (best.second - best.first < (to - from) * SHORTEST) return null
        val (low, high) = best
        val back = if (vertical) line.start.y > line.end.y else line.start.x > line.end.x
        val (s, e) = if (back) high to low else low to high
        return if (vertical) Swipe(Point(line.start.x, s), Point(line.start.x, e)) else Swipe(Point(s, line.start.y), Point(e, line.start.y))
    }

    private fun travelled(s: Swipe) = kotlin.math.abs(s.start.x - s.end.x) + kotlin.math.abs(s.start.y - s.end.y)

    /** A free part shorter than this share of the wanted path is not worth a gesture. */
    private const val SHORTEST = 0.25f

    /** Middle first, then towards the sides, never on the edge gestures. */
    private val LINES = listOf(0.5f, 0.15f, 0.85f, 0.3f, 0.7f)

    private fun crosses(s: Swipe, box: Bounds): Boolean =
        max(s.start.x, s.end.x) >= box.left && min(s.start.x, s.end.x) <= box.right &&
            max(s.start.y, s.end.y) >= box.top && min(s.start.y, s.end.y) <= box.bottom

    private fun swipe(area: Bounds, direction: ScrollDirection, length: ScrollLength, cx: Int, cy: Int): Swipe {
        return if (direction.vertical) {
            val half = travel(area.height, length) / 2
            // Device finding (27.12.2026, One UI Settings): a search bar floats over the bottom of the list; a finger
            // put down on it moves nothing.
            val low = min(cy + half, area.top + (area.height * (1 - BOTTOM_MARGIN)).roundToInt())
            val (from, to) = if (direction == ScrollDirection.DOWN) low to cy - half else cy - half to low
            Swipe(Point(cx, from), Point(cx, to))
        } else {
            val half = travel(area.width, length) / 2
            val (from, to) = if (direction == ScrollDirection.RIGHT) cx + half to cx - half else cx - half to cx + half
            Swipe(Point(from, cy), Point(to, cy))
        }
    }

    private fun travel(extent: Int, length: ScrollLength): Int {
        val usable = (extent * (1 - 2 * EDGE_MARGIN)).roundToInt()
        return min((extent * length.fraction).roundToInt(), usable).coerceAtLeast(0)
    }

    /**
     * Splits [swipe] into [count] equal pieces, so a "Dur" can stop between pieces (FG-23).
     * Returns count + 1 points from start to end.
     */
    fun points(swipe: Swipe, count: Int): List<Point> {
        require(count >= 1)
        return (0..count).map { i ->
            Point(
                swipe.start.x + ((swipe.end.x - swipe.start.x) * i.toFloat() / count).roundToInt(),
                swipe.start.y + ((swipe.end.y - swipe.start.y) * i.toFloat() / count).roundToInt(),
            )
        }
    }

    /**
     * Where a finger touches [area]: its middle, or another part of it when the assistant's own buttons ([avoid])
     * lie over the middle; null = covered altogether (27.12.2026: a tap on a page title pressed our own "Dur").
     */
    fun touchPoint(area: Bounds, avoid: List<Bounds>): Point? {
        if (area.isEmpty) return null
        fun free(p: Point) = avoid.none { p.x in it.left..it.right && p.y in it.top..it.bottom }
        val shares = listOf(0.5f, 0.2f, 0.8f, 0.08f, 0.92f)
        return shares.flatMap { x -> shares.map { y -> Point(area.left + (area.width * x).roundToInt(), area.top + (area.height * y).roundToInt()) } }
            .sortedBy { kotlin.math.abs(it.x - area.centerX) + kotlin.math.abs(it.y - area.centerY) }.firstOrNull(::free)
    }

    /** Part of [a] that is on [screen]; empty when they do not overlap. */
    fun visible(a: Bounds, screen: Bounds): Bounds {
        val r = Bounds(max(a.left, screen.left), max(a.top, screen.top), min(a.right, screen.right), min(a.bottom, screen.bottom))
        return if (r.isEmpty) Bounds.EMPTY else r
    }
}
