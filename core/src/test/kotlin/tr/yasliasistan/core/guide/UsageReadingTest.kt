package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsageReadingTest {
    @Test
    fun samsungBatteryPage() {
        val page = listOf(
            "Pil aktivitesi", "28 Ara Bugün", "22", "Pil seviyesi", "%100", "%0", "Günlük kullanım: %9", "Ekranın açık kalma süresi: 1 sa 4 dk",
            "Uygulamalar ve özelliklere göre kullanım", "One UI Ana Ekranı", "Ekranda 31 dk", "%2,3", "YouTube", "Ekranda 33 dk", "%4,1", "Levi", "Ekranda 1 dakikadan az süre", "%0,3",
        )
        assertEquals("En çok pili YouTube kullanmış: yüzde 4,1. Sonra One UI Ana Ekranı geliyor: yüzde 2,3.", UsageReading.batterySaid(UsageReading.battery(page.drop(8))))
        assertEquals("YouTube", UsageReading.battery(page).first { it.percent < 50 }.name)
    }

    @Test
    fun otherMakersWriteTheShareBehindTheNumber() {
        assertEquals(listOf("Chrome", "Haritalar"), UsageReading.battery(listOf("Haritalar", "Screen time: 5 min", "3%", "Chrome", "41%")).map { it.name })
        assertNull(UsageReading.batterySaid(UsageReading.battery(listOf("Pil", "Ayarlar"))))
    }

    @Test
    fun mobileInternet() {
        assertEquals("16,69 GB", UsageReading.dataUsed(listOf("Veri kullanımı", "SIM 1", "16,69 GB kullnlmş", "0 B", "2,00 GB")))
        assertEquals("5,4 GB", UsageReading.dataUsed(listOf("5,4 GB mobil veri kullanıldı")))
        assertNull(UsageReading.dataUsed(listOf("2,00 GB", "Veri uyarısı")))
    }
}
