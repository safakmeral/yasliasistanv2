package tr.yasliasistan.core.masking

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MakerWordsTest {
    @Test
    fun onlyTheMakersOwnTextsCount() {
        val words = MakerWords(sequenceOf("Toplam kullanma süresi", "Son %1\$d gün", "%1\$s ile paylaş", "%%%d dolu", "2", "%s"))
        for (t in listOf("Toplam kullanma süresi", "toplam kullanma süresi:", "Son 7 gün", "%85 dolu")) assertTrue(t, words.has(t))
        for (t in listOf("Ayşe ile paylaş", "Ayşe", "2", "1234", "")) assertFalse(t, words.has(t))
    }
}
