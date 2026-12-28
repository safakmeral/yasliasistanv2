package tr.yasliasistan.core.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ElementRole

/** 28.12.2026, on the phone: "tam ekran yap" on the home screen ended with the three buttons turned into gestures. */
class UnaskedChangeTest {
    private val settings = "com.android.settings"
    private val page = screen(
        el(1, "Navigasyon çubuğu", Bounds(169, 130, 763, 220), role = ElementRole.TEXT, pkg = settings, clickable = false),
        el(2, "Tuşlar", Bounds(62, 742, 534, 1223), pkg = settings),
        el(3, null, Bounds(253, 1133, 343, 1223), role = ElementRole.RADIO, pkg = settings, clickable = false),
        el(4, "Kaydırma hareketleri", Bounds(546, 742, 1018, 1223), pkg = settings),
        el(5, null, Bounds(737, 1133, 827, 1223), role = ElementRole.RADIO, pkg = settings, clickable = false),
        el(6, "Daha fazla seçenek", Bounds(28, 1246, 1052, 1392), role = ElementRole.LIST_ITEM, pkg = settings),
        pkg = settings,
    )
    private fun change(id: Int, said: String) = UnaskedChange.of(page.elements.first { it.id == id }, page, said)

    @Test
    fun aSettingNobodyNamedIsAskedAbout() {
        assertEquals("Navigasyon çubuğu, Kaydırma hareketleri", change(4, "tam ekran yap"))
        assertNotNull(change(2, "videoyu büyüt"))
        assertNull("opens a page, changes nothing", change(6, "tam ekran yap"))
    }

    @Test
    fun whatTheUserNamedIsJustDone() {
        assertNull(change(4, "alttaki tuşlar yerine kaydırma hareketlerini kullan"))
        assertNull(change(2, "navigasyon çubuğunu tuşlara çevir"))
        val wifi = screen(
            el(1, "Wi-Fi", Bounds(169, 130, 763, 220), role = ElementRole.TEXT, pkg = settings, clickable = false),
            el(2, "Kapalı", Bounds(28, 300, 1052, 420), role = ElementRole.SWITCH, pkg = settings), pkg = settings,
        )
        assertNull(UnaskedChange.of(wifi.elements[1], wifi, "wifi aç"))
        assertNotNull("a verb alone names nothing", UnaskedChange.of(wifi.elements[1], wifi, "ekranı kapat"))
    }

    @Test
    fun inOtherAppsOnlySwitchesCount() {
        val app = screen(el(1, "Bildirimler", Bounds(28, 300, 1052, 420), role = ElementRole.SWITCH, pkg = "org.example.game"),
            el(2, "1080p", Bounds(28, 500, 1052, 620), role = ElementRole.RADIO, pkg = "org.example.game"), pkg = "org.example.game")
        assertNotNull(UnaskedChange.of(app.elements[0], app, "yazı tipi sayfasını aç"))
        assertNull(UnaskedChange.of(app.elements[0], app, "oyunun bildirimlerini kapat"))
        assertNull(UnaskedChange.of(app.elements[1], app, "en net görüntüyü seç"))
    }
}
