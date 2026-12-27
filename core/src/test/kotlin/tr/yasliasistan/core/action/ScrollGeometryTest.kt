package tr.yasliasistan.core.action

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.screen.Bounds

class ScrollGeometryTest {

    private val area = Bounds(0, 200, 1000, 2200) // 1000 x 2000

    @Test
    fun scrollingDownMovesTheFingerUp() {
        val s = ScrollGeometry.swipe(area, ScrollDirection.DOWN, ScrollLength.MEDIUM)
        assertEquals(Point(500, 1700), s.start)
        assertEquals(Point(500, 700), s.end)
    }

    @Test
    fun scrollingUpMovesTheFingerDown() {
        val s = ScrollGeometry.swipe(area, ScrollDirection.UP, ScrollLength.SHORT)
        assertEquals(Point(500, 900), s.start)
        assertEquals(Point(500, 1500), s.end)
    }

    @Test
    fun horizontalDirections() {
        val right = ScrollGeometry.swipe(area, ScrollDirection.RIGHT, ScrollLength.MEDIUM)
        assertEquals(Point(750, 1200), right.start)
        assertEquals(Point(250, 1200), right.end)
        val left = ScrollGeometry.swipe(area, ScrollDirection.LEFT, ScrollLength.MEDIUM)
        assertEquals(Point(250, 1200), left.start)
    }

    @Test
    fun longSwipeStaysAwayFromTheEdges() {
        for (direction in ScrollDirection.entries) {
            val s = ScrollGeometry.swipe(area, direction, ScrollLength.LONG)
            for (p in listOf(s.start, s.end)) {
                assertTrue(p.y >= area.top + 200 && p.y <= area.bottom - 200)
                assertTrue(p.x >= area.left + 100 && p.x <= area.right - 100)
            }
        }
    }

    @Test
    fun lengthsGrow() {
        val travel = ScrollLength.entries.map {
            val s = ScrollGeometry.swipe(area, ScrollDirection.DOWN, it)
            s.start.y - s.end.y
        }
        assertEquals(travel.sorted(), travel)
        assertEquals(travel.size, travel.toSet().size)
    }

    @Test
    fun pointsSplitTheSwipeEvenly() {
        val pts = ScrollGeometry.points(Swipe(Point(0, 1000), Point(0, 0)), 4)
        assertEquals(listOf(1000, 750, 500, 250, 0), pts.map { it.y })
    }

    @Test
    fun visiblePartIsClippedToTheScreen() {
        val screen = Bounds(0, 0, 1080, 2340)
        assertEquals(Bounds(0, 2000, 1080, 2340), ScrollGeometry.visible(Bounds(0, 2000, 1080, 3000), screen))
        assertEquals(Bounds.EMPTY, ScrollGeometry.visible(Bounds(0, 2400, 1080, 3000), screen))
    }

    /** A15: "Dur" lies at the bottom middle, the bubble at an edge; a long scroll must miss both. */
    @Test
    fun theFingerKeepsClearOfOurOwnButtons() {
        val stop = Bounds(250, 1750, 750, 2000)
        val s = ScrollGeometry.swipe(area, ScrollDirection.DOWN, ScrollLength.LONG, listOf(stop))
        assertEquals(150, s.start.x)
        val bubbleLeft = Bounds(0, 1200, 260, 1460)
        assertEquals(850, ScrollGeometry.swipe(area, ScrollDirection.DOWN, ScrollLength.LONG, listOf(stop, bubbleLeft)).start.x)
        assertEquals(500, ScrollGeometry.swipe(area, ScrollDirection.DOWN, ScrollLength.MEDIUM, listOf(stop)).start.x)
        assertEquals(500, ScrollGeometry.swipe(area, ScrollDirection.DOWN, ScrollLength.LONG, listOf(area)).start.x)
    }

    @Test
    fun aTouchKeepsClearOfOurOwnButtons() {
        val title = Bounds(84, 100, 996, 220)
        val pill = Bounds(309, 91, 771, 215)
        assertEquals(Point(540, 160), ScrollGeometry.touchPoint(title, emptyList()))
        val p = ScrollGeometry.touchPoint(title, listOf(pill))!!
        assertTrue("$p", (p.x < pill.left || p.x > pill.right || p.y > pill.bottom) && p.x in 84..996 && p.y in 100..220)
        assertEquals(null, ScrollGeometry.touchPoint(Bounds(400, 120, 600, 200), listOf(pill)))
    }

    /** 27.12.2026: One UI's floating search bar at the bottom of the Settings list held the finger. */
    @Test
    fun aLongScrollDoesNotBeginOnABarAtTheBottom() {
        val list = Bounds(0, 0, 1080, 2340)
        val down = ScrollGeometry.swipe(list, ScrollDirection.DOWN, ScrollLength.LONG)
        assertTrue("${down.start.y}", down.start.y < 2030 && down.start.y - down.end.y > 1500)
        assertTrue(ScrollGeometry.swipe(list, ScrollDirection.UP, ScrollLength.LONG).end.y < 2030)
    }

    /** Device finding (720 px wide): "Dur" took nearly the whole width and the list did not move. */
    @Test
    fun aWideStopButtonShortensThePathInsteadOfBeingTouched() {
        val list = Bounds(0, 190, 720, 1520)
        val stop = Bounds(50, 1090, 669, 1338)
        val down = ScrollGeometry.swipe(list, ScrollDirection.DOWN, ScrollLength.LONG, listOf(stop))
        assertTrue(down.start.y < stop.top && down.start.y > down.end.y)
        assertTrue(down.start.y - down.end.y > 500)
        val up = ScrollGeometry.swipe(list, ScrollDirection.UP, ScrollLength.LONG, listOf(stop))
        assertTrue(up.end.y < stop.top && up.end.y > up.start.y)
        // Everything covered: the middle, as before.
        assertEquals(
            ScrollGeometry.swipe(list, ScrollDirection.DOWN, ScrollLength.LONG),
            ScrollGeometry.swipe(list, ScrollDirection.DOWN, ScrollLength.LONG, listOf(list)),
        )
    }
}
