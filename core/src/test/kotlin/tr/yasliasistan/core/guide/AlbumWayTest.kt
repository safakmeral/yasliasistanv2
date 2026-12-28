package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.decision.PhotoAlbum
import tr.yasliasistan.core.guide.GuideFixtures.el
import tr.yasliasistan.core.guide.GuideFixtures.screen
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ScreenSnapshot

class AlbumWayTest {
    private fun page(vararg names: String) = screen(*names.mapIndexed { i, n -> el(n, Bounds(0, i * 100, 500, i * 100 + 90)) }.toTypedArray())
    private fun touched(p: StepPlanner, s: ScreenSnapshot) = (p.plan(s) as? ScreenAction.Tap)?.target?.label

    @Test
    fun theFolderIsReachedWhateverTabIsOpen() {
        val shots = AlbumWay(PhotoAlbum.SCREENSHOTS)
        assertEquals("Albümler", touched(shots.page, page("Resimler", "Albümler", "Koleksiyonlar", "Menü")))
        assertTrue(shots.page.plan(page("Ekran görüntüleri, 5", "Resimler", "Koleksiyonlar")) is ScreenAction.Wait)
        assertEquals("Ekran görüntüleri, 5", touched(shots.folder, page("Favoriler, 2", "Ekran görüntüleri, 5")))
        val bin = AlbumWay(PhotoAlbum.TRASH)
        assertEquals("Menü", touched(bin.page, page("Resimler", "Albümler", "Koleksiyonlar", "Menü")))
        assertEquals("Çöp Kutusu", touched(bin.folder, page("Videolar", "Çöp Kutusu", "Ayarlar")))
        assertEquals("WhatsApp Images, Yeni, 694", touched(AlbumWay(PhotoAlbum.WHATSAPP).folder, page("WhatsApp, 1", "WhatsApp Images, Yeni, 694")))
    }
}
