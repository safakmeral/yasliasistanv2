package tr.yasliasistan.core.dialog

import org.junit.Assert.assertEquals
import org.junit.Test

class UtteranceEndTest {
    private fun all(ms: Long, vararg texts: String) = texts.forEach { assertEquals(it, ms, UtteranceEnd.waitMs(it)) }

    @Test
    fun aWholeCommandOrAnswerIsTakenAtOnce() =
        all(UtteranceEnd.COMPLETE_MS, "feneri aç", "evet", "hayır", "dur", "WhatsApp'tan Helenim'e merhaba yaz", "Ozan'ı ara", "yazı boyutunu büyüt")

    @Test
    fun anOpenSentenceGetsTime() =
        all(UtteranceEnd.UNFINISHED_MS, "WhatsApp'tan Helenim'e", "whatsapp'tan helenime ve", "annemi ara ve", "ayşeden", "Ozan'ı")

    @Test
    fun anythingElseWaitsALittle() = all(UtteranceEnd.UNSURE_MS, "ozan", "akşam geliyorum")

    @Test
    fun aMessageWithoutItsWordsWaitsForThem() =
        all(UtteranceEnd.MESSAGE_MS, "helenime whatsapp'tan mesaj gönder", "Ayşe'ye mesaj at", "Ali'ye WhatsApp'tan yaz")
}
