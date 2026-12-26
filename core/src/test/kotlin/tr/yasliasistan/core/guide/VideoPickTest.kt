package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Test
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.screen.Bounds

class VideoPickTest {
    private fun card(id: Int, label: String, height: Int = 500) = el(id, label, Bounds(0, id * 600, 1080, id * 600 + height), pkg = "yt")
    private fun pick(query: String, vararg cards: tr.yasliasistan.core.screen.ScreenElement) = VideoPick(query).pick(screen(*cards, pkg = "yt"))?.id

    @Test
    fun theFirstRealVideoIsChosen() {
        assertEquals(
            6,
            pick(
                "müslüm gürses",
                card(1, "Müslüm Gürses", 90), // suggestion chip
                card(2, "Reklam - Müslüm Gürses konseri - 30 saniye"),
                card(3, "Müslüm Gürses kanalına git"),
                card(4, "Mix - Müslüm Gürses"),
                card(5, "Bambaşka bir video - 3 dakika 2 saniye"),
                card(6, "Müslüm Gürses - Affet - 6 dakika 44 saniye - 12 Mn görüntüleme"),
                card(7, "Müslüm Gürses - Nilüfer - 4 dakika"),
            ),
        )
    }

    @Test
    fun nothingFittingIsNothing() {
        assertEquals(null, pick("müslüm gürses", card(1, "Haberler - 3 dakika"), card(2, "Yemek tarifi - 10 dakika")))
    }

    @Test
    fun smallWordsAndEndingsDoNotMatter() {
        assertEquals(1, pick("Zeki Müren şarkıları", card(1, "Zeki Müren'den Gitme - 5 dakika")))
    }
}
