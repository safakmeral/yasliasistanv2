package tr.yasliasistan.core.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AskingTest {
    @Test
    fun questionsAboutTheWorldNeedNoPage() {
        for (q in listOf("mercimek köftesi nasıl yapılır", "karnıyarık tarifi ver", "güller ne zaman budanır", "rüyada yılan görmek ne demek", "osmanlı ne zaman kuruldu", "telefonu kim icat etti".replace("telefonu", "ampulü"), "atatürk kimdir", "gökyüzü neden mavi", "bayat ekmek nasıl değerlendirilir", "dünyanın en uzun nehri hangisi", "bugün ne pişirsem", "bana bir fıkra anlat", "evde yumurta ve ıspanak var ne yapabilirim", "ingilizce teşekkür ederim nasıl denir", "eşime ne hediye alsam", "güzel bir film öner")) {
            assertTrue(q, Asking.aboutTheWorld(q))
        }
        for (q in listOf("bu ne demek", "fiyatı ne kadar", "telefonum neden yavaş", "ekranda yazan ne demek", "köfte tarifi ara", "youtube'da köfte nasıl yapılır aç", "ayşe'yi ara", "videonun sesi neden yok", "saat kaç", "bununla ne yapabilirim", "mesajımı oku")) {
            assertFalse(q, Asking.aboutTheWorld(q))
        }
    }

    @Test
    fun aSearchInsteadOfAnAnswerIsReadAndTold() {
        assertEquals("internetten bak: köfte nasıl yapılır", Asking.told("internette köfte nasıl yapılır ara", "köfte nasıl yapılır?"))
        assertEquals("internette köfte ara", Asking.told("internette köfte ara", "köfteye bir bak"))
        assertEquals("feneri aç", Asking.told("feneri aç", "köfte nasıl yapılır"))
        assertEquals(null, Asking.told(null, "köfte nasıl yapılır"))
    }
}
