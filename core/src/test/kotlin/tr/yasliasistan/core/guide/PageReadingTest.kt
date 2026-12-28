package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageReadingTest {
    @Test
    fun aPageIsReadWithoutRepeatsAndSigns() {
        assertEquals("Haberler. Yarın kar geliyor! Okullar tatil mi?", PageReading.aloud(listOf("Haberler Haberler", "•", "7", "Yarın kar geliyor!", "Yarın kar geliyor!", "Okullar tatil mi?")))
        assertNull(PageReading.aloud(listOf("", "12", "|")))
    }

    @Test
    fun theUsersAccountIsNoPartOfAQuestion() {
        val sent = PageReading.toAsk(listOf("Google Hesabı: Ayşe Yılmaz (ayse@ornek.com)", "ayse@ornek.com", "Oturum açıldı", "Tümü", "Görseller", "1 ABD doları", "51,65 Türk lirası", "Ev adresiniz: Çiçek Sokak 5", "51,65 Türk lirası"))
        assertEquals(listOf("1 ABD doları", "51,65 Türk lirası"), sent)
        assertFalse(sent.any { "Ayşe" in it })
    }

    @Test
    fun aLongPageIsCut() = assertTrue(PageReading.toAsk(List(500) { "satır numarası $it burada" }).sumOf { it.length } <= 4_500)

    private fun p(text: String, parent: Int, top: Int, bottom: Int = top + 50, heading: Boolean = false) = PageReading.Piece(text, parent, top, bottom, heading)

    @Test
    fun aSentenceCutByLinksIsPutTogether() {
        val page = listOf(
            p("Çanakkale", 1, 0, heading = true), p("PDF'yi indir", 2, 60),
            p("Bu madde şehri anlatır. İl için Çanakkale (il) sayfasına bakınız.", 3, 120),
            p("Çanakkale", 4, 200), p(", ", 4, 200), p("Türkiye", 4, 200), p("'nin", 4, 200), p("Çanakkale ilinin", 4, 200), p("merkezi olan şehirdir.", 4, 200, 310),
            p("[1]", 4, 260), p("Anadolu", 4, 260), p("'nun kuzeybatısında, ", 4, 260), p("Çanakkale Boğazı", 4, 320), p("'nın güneydoğusunda yer alır.", 4, 320),
            p("Nüfus", 5, 500), p("Türkiye üzerinde Çanakkale Çanakkale Türkiye içindeki konumu", 6, 600), p("Aksi belirtilmedikçe içerik CC lisansı altında kullanılabilir.", 7, 650), p("Dil", 5, 700),
        )
        assertEquals(
            listOf("Çanakkale, Türkiye'nin Çanakkale ilinin merkezi olan şehirdir. Anadolu'nun kuzeybatısında, Çanakkale Boğazı'nın güneydoğusunda yer alır."),
            PageReading.worth(page),
        )
        assertEquals(listOf("Ayarlar.", "Ses.", "Ekran."), PageReading.worth(listOf(p("Ayarlar", 1, 0), p("Ses", 2, 100), p("Ekran", 3, 200))))
    }

    @Test
    fun aLongTextIsReadPartByPart() {
        var now = 0L
        val reader = PageReader { now }
        val lines = List(40) { "Bu cümle $it numaralı cümledir ve biraz uzundur." }
        val first = reader.begin(lines)!!
        assertTrue(first, first.endsWith(PageReader.ASK) && first.length < 700)
        now += 120_000
        assertTrue(reader.open())
        assertTrue(reader.more()!!.startsWith("Bu cümle 12"))
        // Broken off after a few seconds: taken up near there, nothing is skipped.
        now += 8_000
        assertTrue(reader.more()!!.startsWith("Bu cümle 14"))
        repeat(5) { now += 120_000; reader.more() }
        assertFalse(reader.open())
        assertNull(reader.more())
    }
}
