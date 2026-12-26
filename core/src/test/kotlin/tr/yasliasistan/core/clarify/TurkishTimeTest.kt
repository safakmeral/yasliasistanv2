package tr.yasliasistan.core.clarify

import org.junit.Assert.assertEquals
import org.junit.Test
import tr.yasliasistan.core.text.TurkishText

/** Hours as the phone's recognizer writes them. */
class TurkishTimeTest {
    @Test
    fun aNumberWithTheLastLetterOfItsWord() {
        for (said in listOf("akşam 5şe alarm kur", "akşam 5'e alarm kur", "akşam beşe alarm kur", "akşam 5te alarm kur")) {
            assertEquals(said, 17, TurkishTime.parse(TurkishText.tokens(said))?.hour)
        }
        assertEquals(20, TurkishTime.parse(TurkishText.tokens("akşam 8ze alarm kur"))?.hour)
        assertEquals(16, TurkishTime.parse(TurkishText.tokens("öğleden sonra 4te alarm kur"))?.hour)
    }
}
