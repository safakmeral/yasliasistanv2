package tr.yasliasistan.core.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tr.yasliasistan.core.action.ActionFixtures.el
import tr.yasliasistan.core.action.ActionFixtures.screen
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ElementRole

class InAppSearchTest {
    private val store = "com.android.vending"
    private val apps = listOf(InstalledApp("Play Store", store, "M"), InstalledApp("Trendyol", "trendyol.com", "M"), InstalledApp("WhatsApp", "com.whatsapp", "M"))

    private fun parsed(said: String) = InAppSearch.parse(said, apps)?.let { "${it.app.label}/${it.query}" }

    @Test
    fun appAndWordsAreFound() {
        assertEquals("Play Store/sudoku", parsed("Play Store'da sudoku ara"))
        assertEquals("Play Store/sudoku", parsed("lütfen play storeda sudoku arar mısın"))
        assertEquals("Trendyol/kışlık terlik", parsed("Trendyol uygulamasında kışlık terlik bul"))
        for (said in listOf("WhatsApp'ta Ayşe'yi ara", "Trendyol'u aç", "Trendyol'da ara", "sudoku ara", "Trendyol'da siparişimi iptal et")) assertNull(said, parsed(said))
    }

    private fun press(vararg e: tr.yasliasistan.core.screen.ScreenElement) = (InAppSearch.Opener(store).plan(screen(*e, pkg = store)) as? ScreenAction.Tap)?.target?.id

    @Test
    fun theSearchIsFoundInAnyLayout() {
        val tab = el(1, "Ara", Bounds(430, 2000, 650, 2200), role = ElementRole.TAB, pkg = store)
        val account = el(2, null, Bounds(900, 100, 1040, 240), pkg = store)
        assertEquals(1, press(account, tab))
        val bar = el(3, "Uygulama ve oyun arayın", Bounds(40, 100, 900, 240), pkg = store)
        val voice = el(4, "Sesli arama", Bounds(900, 100, 1040, 240), pkg = store)
        assertEquals(3, press(voice, bar, tab.copy(selected = true)))
        assertNull(press(account, voice))
    }
}
