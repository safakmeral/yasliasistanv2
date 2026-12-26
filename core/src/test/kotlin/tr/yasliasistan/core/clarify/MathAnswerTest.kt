package tr.yasliasistan.core.clarify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MathAnswerTest {
    @Test
    fun sumsAreAnswered() {
        for ((said, answer) in listOf(
            "12 kere 5 kaç eder?" to "12 çarpı 5, 60 eder.", "12x5" to "12 çarpı 5, 60 eder.", "yüz bölü dört" to "100 bölü 4, 25 eder.",
            "15 artı 20 kaç yapar" to "15 artı 20, 35 eder.", "100'den 35 çıkar" to "100 eksi 35, 65 eder.", "3 - 8 kaç eder" to "3 eksi 8, eksi 5 eder.",
            "1000'in yüzde 20'si ne kadar" to "1000 sayısının yüzde 20 kadarı, 200 eder.", "10 bölü 3" to "10 bölü 3, yaklaşık 3,33 eder.",
            "iki bin beş yüz artı yetmiş beş" to "2500 artı 75, 2575 eder.", "2,5 çarpı 4" to "2,5 çarpı 4, 10 eder.", "1.250 artı 750" to "1250 artı 750, 2000 eder.",
            "5 bölü 0" to "Sıfıra bölünmez.",
        )) assertEquals(said, answer, MathAnswer.of(said))
    }

    @Test
    fun otherCommandsAreLeftAlone() {
        for (said in listOf(
            "saat 5'e alarm kur", "saat kaç", "sesi yüzde 20 yap", "parlaklığı yüzde 50 yap", "0555 111 22 33'ü ara", "5 dakika sonra haber ver", "iki kere Ayşe'yi ara",
            "hesap makinesinde 12 kere 5 yap", "şarjım yüzde kaç", "10 dakika ekle", "günde iki kere ilaç hatırlat", "pil yüzde kaç", "bir dakika", "",
        )) assertNull(said, MathAnswer.of(said))
    }
}
