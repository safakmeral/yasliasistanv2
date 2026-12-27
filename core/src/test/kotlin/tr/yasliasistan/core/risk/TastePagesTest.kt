package tr.yasliasistan.core.risk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 27.12.2026: nobody's wallpaper is changed without asking which one. */
class TastePagesTest {
    private fun tap(label: String, app: String) = RiskClassifier.DEFAULT.classify(RiskInput(StepKind.TOUCH, targetLabel = label, packageName = app)).level

    @Test
    fun theLastButtonOfAChoiceIsAlwaysAskedAbout() {
        for (b in listOf("Bitti", "Uygula", "Duvar kâğıdı olarak ayarla".substringAfterLast(' '), "Tamam")) assertEquals(b, Risk.MEDIUM, tap(b, "com.samsung.android.app.dressroom"))
        assertEquals(Risk.LOW, tap("Galeri", "com.samsung.android.app.dressroom"))
        assertEquals("elsewhere as before", Risk.LOW, tap("Bitti", "com.android.settings"))
    }

    /** A comment typed in YouTube must never go out with the keyboard's key alone. */
    @Test
    fun theKeyboardsSendKeyIsAskedAboutInEasyAppsToo() {
        fun enter(search: Boolean, app: String) = RiskClassifier.DEFAULT.classify(RiskInput(StepKind.TYPE, targetLabel = "Yorum ekleyin", targetEditable = true, targetSearch = search, submits = true, packageName = app)).level
        assertEquals(Risk.MEDIUM, enter(false, "com.google.android.youtube"))
        assertEquals(Risk.LOW, enter(true, "com.google.android.youtube"))
    }

    @Test
    fun onlyPagesOfTaste() {
        assertTrue(TastePages.contains("com.samsung.android.app.dressroom"))
        assertFalse(TastePages.contains("com.android.settings"))
        assertFalse(TastePages.contains(null))
    }
}
