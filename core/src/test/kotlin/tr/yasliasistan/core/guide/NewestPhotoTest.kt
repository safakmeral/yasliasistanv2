package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tr.yasliasistan.core.guide.GuideFixtures.el
import tr.yasliasistan.core.guide.GuideFixtures.screen
import tr.yasliasistan.core.screen.Bounds

class NewestPhotoTest {
    @Test
    fun theFirstPictureOfTheGridIsTaken() {
        // As read from a gallery with a notice above the pictures.
        val s = screen(
            el("OneDrive ile eşitleyin", Bounds(705, 91, 819, 260)), el("Ara", Bounds(819, 91, 933, 260)), el("Diğer seçenekler", Bounds(933, 91, 1035, 260)),
            el("Şimdi değil", Bounds(473, 746, 779, 839)), el("Bağla", Bounds(796, 746, 990, 839)),
            el(null, Bounds(1, 1300, 270, 1569)),
            el(null, Bounds(270, 1031, 539, 1300)), el(null, Bounds(1, 1031, 270, 1300)), el(null, Bounds(540, 1031, 809, 1300)), el(null, Bounds(809, 1031, 1078, 1300)),
        )
        assertEquals(Bounds(1, 1031, 270, 1300), NewestPhoto.first(s)?.bounds)
    }

    @Test
    fun aPageWithoutAGridHasNone() =
        assertNull(NewestPhoto.first(screen(el("Ara", Bounds(0, 100, 1080, 260)), el("Albümler", Bounds(0, 300, 540, 840)), el("Paylaşılan", Bounds(540, 300, 1080, 840)))))
}
