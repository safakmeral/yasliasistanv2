package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.guide.GuideFixtures.el
import tr.yasliasistan.core.guide.GuideFixtures.screen
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ElementRole

class PlayBarTest {
    private fun times(label: String) = PlayBar.read(label)?.let { it.now to it.all }
    private fun page(label: String) = screen(el("Beğen", Bounds(0, 900, 200, 1000)), el(label, Bounds(0, 635, 1080, 736), role = ElementRole.SLIDER))

    @Test
    fun bothWaysOfWritingAreRead() {
        assertEquals(29 to 274, times("0 dakika 29 saniye / 4 dakika 34 saniye"))
        assertEquals(29 to 274, times("0:29 / 4:34"))
        assertEquals(3661 to 7200, times("1 saat 1 dakika 1 saniye / 2 saat 0 dakika 0 saniye"))
        assertEquals(3661 to 7200, times("1:01:01 / 2:00:00"))
        assertNull(times("Parlaklık, yüzde 40"))
        assertNull(times("4:34"))
    }

    private fun PlayBar.Seek.start(label: String) = first.plan(page(label)) as ScreenAction.SetSlider

    @Test
    fun aLongWayIsDraggedAndLookedAtAgain() {
        val seek = PlayBar.Seek(60)
        assertEquals(90f / 240, seek.start("0:30 / 4:00").to!!, 0.001f)
        assertNull("it only went on playing", seek.check.plan(page("0:34 / 4:00")))
        assertNotNull(seek.check.plan(page("1:31 / 4:00")))
        assertEquals(0f, PlayBar.Seek(null).start("2:30 / 4:00").to!!, 0f)
        assertNull(PlayBar.Seek(10).first.plan(screen(el("Oynat", Bounds(0, 0, 100, 100)))))
    }

    @Test
    fun onlyAVideoAloneOnTheScreenIsTouchedForItsBar() {
        assertNotNull(PlayBar.show.plan(screen(el("Video oynatıcı", Bounds(0, 0, 2340, 1080)))))
        assertNull(PlayBar.show.plan(page("0:30 / 4:00")))
    }

    @Test
    fun aShortWayTakesANotchOrGoesAwayAndBack() {
        val notch = PlayBar.Seek(-10).start("2:30 / 4:00")
        assertNull(notch.to)
        assertEquals(-0.05f, notch.by, 0f)
        val film = PlayBar.Seek(10)
        assertEquals(0.7f, film.start("1:00:00 / 1:07:00").to!!, 0.01f)
        assertEquals(3610f / 4020, (film.second.plan(page("47:00 / 1:07:00")) as ScreenAction.SetSlider).to!!, 0.001f)
        assertNotNull(film.check.plan(page("1:00:12 / 1:07:00")))
    }
}
