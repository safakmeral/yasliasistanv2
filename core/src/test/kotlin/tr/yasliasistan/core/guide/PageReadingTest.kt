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
}
