package tr.yasliasistan.core.clarify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tr.yasliasistan.core.decision.InstalledApp

class InAppSearchTest {
    private val apps = listOf(InstalledApp("Play Store", "com.android.vending", "M"), InstalledApp("Trendyol", "trendyol.com", "M"), InstalledApp("WhatsApp", "com.whatsapp", "M"))

    private fun parsed(said: String) = InAppSearch.parse(said, apps)?.let { "${it.app.label}/${it.query}" }

    @Test
    fun appAndWordsAreFound() {
        assertEquals("Play Store/sudoku", parsed("Play Store'da sudoku ara"))
        assertEquals("Play Store/sudoku", parsed("lütfen play storeda sudoku arar mısın"))
        assertEquals("Trendyol/kışlık terlik", parsed("Trendyol uygulamasında kışlık terlik bul"))
        for (said in listOf("WhatsApp'ta Ayşe'yi ara", "Trendyol'u aç", "Trendyol'da ara", "sudoku ara", "Trendyol'da siparişimi iptal et")) assertNull(said, parsed(said))
    }
}
