package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Test
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.screen.Bounds

class ResultPickTest {
    private fun title(id: Int, label: String, top: Int, clickable: Boolean = true) = el(id, label, Bounds(45, top, 1035, top + 160), pkg = "c", clickable = clickable).copy(heading = true)

    @Test
    fun advertisementsAreNoResults() {
        val page = screen(
            el(1, "Ad", Bounds(45, 738, 123, 814), pkg = "c", clickable = false).copy(heading = true),
            title(2, "2025 Yılının Teknoloji Trendleri | Reklam veren", 1019),
            el(3, "Why this ad?", Bounds(990, 868, 1080, 997), pkg = "c"),
            el(4, "Hide ad", Bounds(0, 1343, 1080, 1523), pkg = "c"),
            title(5, "Teknoloji Haberleri 2026", 1745),
            el(6, "About this result", Bounds(939, 1565, 1080, 1703), pkg = "c"),
            // A title inside the thing to touch.
            el(7, "NTV Haber, Dünyadan Teknoloji Haberleri", Bounds(0, 2000, 1080, 2300), pkg = "c"),
            title(8, "Dünyadan Teknoloji Haberleri", 2100, clickable = false),
            el(10, "Bu sonuç hakkında", Bounds(939, 2310, 1080, 2400), pkg = "c"),
            title(9, "Kullanıcılar bunları da sordu", 2400, clickable = false),
            pkg = "c",
        )
        assertEquals(listOf(5, 7), ResultPick(0).results(page).map { it.id })
    }

    @Test
    fun theFrontPageOfAPaper() {
        val page = screen(
            el(1, "son dakika haberler", Bounds(194, 238, 565, 398), pkg = "c").copy(heading = true),
            el(2, "GÜNDEM", Bounds(337, 451, 534, 499), pkg = "c"),
            el(3, "Virüs sarmalı ağırlaşıyor, yeniden hastalanan çok", Bounds(0, 1256, 1080, 2068), pkg = "c"),
            el(4, "Virüs sarmalı ağırlaşıyor, yeniden hastalanan", Bounds(20, 1900, 1060, 2060), pkg = "c").copy(heading = true),
            el(5, "Çerez Aydınlatma Metni ve tercihleriniz için", Bounds(25, 1978, 869, 2100), pkg = "c"),
            pkg = "c",
        )
        assertEquals(listOf(3), ResultPick(0).results(page).map { it.id })
    }
}
