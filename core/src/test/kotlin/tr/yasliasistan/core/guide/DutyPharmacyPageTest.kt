package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DutyPharmacyPageTest {
    @Test
    fun aResultPageIsNotReadBecauseItListsPharmaciesThatAreOnlyNearby() {
        assertEquals("google.com", DutyPharmacies.hostOf("google.com/search?q=Keşan%20nöbetçi%20eczane"))
        assertEquals("eczaneler.gen.tr", DutyPharmacies.hostOf("eczaneler.gen.tr/nobetci-edirne-kesan"))
        assertNull(DutyPharmacies.hostOf("Keşan nöbetçi eczane"))
        for (h in listOf("google.com", "www.google.com.tr", "yandex.com.tr")) assertTrue(h, DutyPharmacies.isSearchPage(h))
        for (h in listOf("eczaneler.gen.tr", "www.edirneeo.org.tr", "nobetcieczane-google.org")) assertFalse(h, DutyPharmacies.isSearchPage(h))
    }

    @Test
    fun aHeadingBeforeTheNameIsNoPartOfIt() {
        val p = DutyPharmacies.read(listOf("Keşan Bugün Nöbetçi Eczaneler. Serap Eczanesi", "Büyükcami Mah. Paşayiğit Cad. No:12", "0284 714 00 00")).single()
        assertEquals("Serap Eczanesi", p.name)
    }
}
