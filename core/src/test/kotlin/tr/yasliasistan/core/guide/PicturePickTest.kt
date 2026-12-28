package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Test
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.screen.Bounds

class PicturePickTest {
    @Test
    fun tilesAreCountedRowByRow() {
        val page = screen(
            el(1, "Images", Bounds(371, 536, 596, 676), pkg = "c"), // a chip
            el(6, "Go to Google Home", Bounds(407, 238, 672, 437), pkg = "c"),
            el(2, "7'li Buket", Bounds(542, 845, 1071, 1419), pkg = "c"),
            el(3, "13'lü Buket", Bounds(8, 839, 537, 1419), pkg = "c"),
            el(4, "13'lü Buket Çiçeksepeti", Bounds(19, 1419, 447, 1537), pkg = "c"), // the line under it
            el(5, "20'li Buket", Bounds(8, 1557, 537, 2136), pkg = "c"),
            pkg = "c",
        )
        assertEquals(listOf(3, 2, 5), PicturePick(0).pictures(page).map { it.id })
    }
}
