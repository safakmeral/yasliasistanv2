package tr.yasliasistan.core.masking

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The name of an installed app in a command is not a person's name. */
class AppNamesInCommandTest {
    private val apps = listOf("Play Store", "Trendyol", "İstanbulkart")

    private fun masked(text: String, source: InputSource, contacts: ContactIndex = ContactIndex.EMPTY) =
        (MaskingSession(contacts).maskCommand(text, source, apps) as CommandMaskResult.Masked).text.text

    @Test
    fun appNamesStayReadable() {
        for (source in InputSource.entries) {
            assertTrue(masked("Play Store'da sudoku ara", source).startsWith("Play Store'da"))
            assertTrue(masked("play storeda sudoku ara", source).startsWith("play store"))
            assertTrue("Trendyol" in masked("bana Trendyol'da ayakkabı bul", source))
        }
    }

    @Test
    fun namesOfPeopleAreStillHidden() {
        assertFalse("Gülten" in masked("bana Gülten Testoğlu'nu bul", InputSource.TYPED))
    }
}
