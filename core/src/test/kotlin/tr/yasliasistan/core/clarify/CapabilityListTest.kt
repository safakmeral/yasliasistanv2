package tr.yasliasistan.core.clarify

import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.contacts.ContactBook
import tr.yasliasistan.core.contacts.ContactFinder
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.decision.Rule
import tr.yasliasistan.core.decision.rules.OpenAppRule
import java.io.File
import java.time.LocalDateTime

/** The most common phone jobs, one sentence each, and what the phone's own rules make of them ("-" = the cloud's turn). */
class CapabilityListTest {
    private val apps = listOf(
        "Ayarlar", "WhatsApp", "Kamera", "Galeri", "Saat", "YouTube", "Haritalar", "Hesap Makinesi", "Chrome", "Google", "Gmail", "Takvim", "Telefon", "Mesajlar", "Kişiler",
        "Samsung Notes", "Dosyalarım", "Play Store", "Instagram", "Ses Kaydedici", "Radyo",
    ).map { InstalledApp(it, if (it == "WhatsApp") "com.whatsapp" else "p." + it.lowercase().replace(' ', '.'), "A") }
    private val facts = object : PhoneFacts {
        override fun now() = LocalDateTime.of(2026, 12, 25, 14, 20)
        override fun battery() = PhoneFacts.Battery(64, false)
        override fun district() = "Keşan"
        override fun storage() = PhoneFacts.Storage(40_000_000_000, 128_000_000_000)
        override fun model() = "Samsung Galaxy A15"
        override fun system() = "Android 16"
        override fun home() = "Yukarı Zaferiye Mahallesi, Keşan"
    }
    private val rules: List<Rule> = listOf(
        DailyRule(facts) { apps },
        ClarificationRule(ClarificationEngine(ContactFinder(FakeAccess(true, ContactBook.of(People.all))), { apps }, TestClarifyPhrases)),
        OpenAppRule { apps },
    )

    @Test
    fun list() {
        val out = StringBuilder()
        val wrong = ArrayList<String>()
        for (line in javaClass.getResource("/islemler/cumleler.txt")!!.readText().lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            if (line.startsWith("#")) { out.append(line).append('\n'); continue }
            val (said, expected) = line.split('\t').let { it[0] to it.getOrNull(1) }
            val d = Command(said).let { c -> rules.firstNotNullOfOrNull { it.apply(c) } }
            out.append(said).append("\t").append(code(d)).append('\n')
            if (expected != null && expected != code(d)) wrong += "\"$said\" -> ${code(d)}, expected $expected"
        }
        File("build/islemler.txt").apply { parentFile.mkdirs() }.writeText(out.toString())
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }
}
