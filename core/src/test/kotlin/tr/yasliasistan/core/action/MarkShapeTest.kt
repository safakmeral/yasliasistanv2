package tr.yasliasistan.core.action

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.guide.GuideGeometry
import tr.yasliasistan.core.screen.Bounds

class MarkShapeTest {
    private val area = Bounds(8, 8, 1072, 2197)
    private fun of(b: Bounds) = MarkShape.of(b, area, pad = 16, corner = 50, minSize = 150)

    @Test
    fun anIconGetsACircleAndARowAFrame() {
        val icon = of(Bounds(100, 500, 260, 660))!!
        assertEquals(icon.box.width, icon.box.height)
        assertEquals(icon.box.width / 2, icon.radius)
        val row = of(Bounds(0, 800, 1080, 950))!!
        assertEquals(Bounds(8, 784, 1072, 966), row.box)
        assertEquals(50, row.radius)
    }

    @Test
    fun theMarkNeverReachesTheNavigationButtons() {
        assertEquals(2197, of(Bounds(0, 2100, 1080, 2200))!!.box.bottom)
        assertNull(of(Bounds(0, 2260, 1080, 2300)))
    }

    /** Device finding: Samsung's floating "Kaydet" lies over the alarm's name field; it is not hidden. */
    @Test
    fun aFloatingButtonIsNotHiddenByThePageBeneathIt() {
        val name = ActionFixtures.el(1, "Alarm adı", Bounds(80, 1330, 1000, 1450), editable = true)
        val save = ActionFixtures.el(2, "Kaydet", Bounds(540, 1298, 812, 1410))
        val row = ActionFixtures.el(3, "Pil", Bounds(0, 1300, 1080, 1440))
        val s = ActionFixtures.screen(name, save)
        assertNull(GuideGeometry.hiddenUnder(save.bounds, save.windowId, s, 2340))
        val under = ActionFixtures.screen(row.copy(id = 1), ActionFixtures.el(2, "Ara", Bounds(197, 1310, 883, 1460)))
        assertEquals(ScrollDirection.DOWN, GuideGeometry.hiddenUnder(row.bounds, row.windowId, under, 2340))
    }

    @Test
    fun aButtonWithWordsOnItIsCalledByItsWords() {
        val save = ActionFixtures.el(1, "Kaydet", Bounds(540, 1298, 812, 1410)).copy(viewId = "clock:id/menu_done")
        assertEquals(tr.yasliasistan.core.guide.IconWords.Words.Named("Kaydet"), tr.yasliasistan.core.guide.IconWords.of(save, 1080, 2340))
    }

    /** A row just above the buttons of the phone: "aşağı kaydırın" comes first, when the list goes on. */
    @Test
    fun aRowNextToTheBarIsScrolledUpFirst() {
        fun page(more: Boolean) = ActionFixtures.screen(
            ActionFixtures.el(1, "Liste", Bounds(0, 200, 1080, 2205)).copy(moreBelow = more),
            ActionFixtures.el(2, "Pil", Bounds(0, 2060, 1080, 2200)),
        )
        val pil = Bounds(0, 2060, 1080, 2200)
        val window = page(true).elements[0].windowId
        assertEquals(ScrollDirection.DOWN, GuideGeometry.hiddenUnder(pil, window, page(true), 2340, 135))
        assertNull(GuideGeometry.hiddenUnder(pil, window, page(false), 2340, 135)) // the end of the list
        assertNull(GuideGeometry.hiddenUnder(Bounds(0, 900, 1080, 1040), window, page(true), 2340, 135))
        assertTrue(GuideGeometry.hiddenUnder(pil, window, page(true), 2340, 0) == null)
    }
}
