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
        override fun nextAlarm() = LocalDateTime.of(2026, 12, 26, 7, 30)
        override fun sound() = PhoneFacts.Sound(PhoneFacts.Ringer.NORMAL, mediaPlaying = false)
        override fun isOn(toggle: tr.yasliasistan.core.decision.PhoneToggle) = toggle == tr.yasliasistan.core.decision.PhoneToggle.WIFI
        override fun runningMinutes() = 3L * 1440 + 245
        override fun notes() = listOf("gözlüğümü çekmeceye koydum")
        override fun home() = "Yukarı Zaferiye Mahallesi, Keşan"
    }
    private val rules: List<Rule> = listOf(
        DailyRule(facts) { apps },
        ClarificationRule(ClarificationEngine(ContactFinder(FakeAccess(true, ContactBook.of(People.all))), { apps }, TestClarifyPhrases)),
        OpenAppRule { apps },
    )

    /** Hundreds of ways to say things, gathered 28.12.2026; each line is a sentence and what must come of it. */
    @Test
    fun otherWords() {
        val wrong = javaClass.getResource("/islemler/soyleyisler.txt")!!.readText().lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val (said, expected) = line.split('\t')
            val got = Command(said).let { c -> rules.firstNotNullOfOrNull { it.apply(c) } }.let(::code)
            if (got == expected.trim()) null else "\"$said\" -> $got, expected $expected"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

    /** Every few hours cannot be set on the clock: it says so, and the hour given in answer is set. */
    @Test
    fun everyFewHours() {
        val ask = Command("her iki saatte bir su içmemi hatırlat").let { c -> rules.firstNotNullOf { it.apply(c) } } as tr.yasliasistan.core.decision.Decision.Ask
        val set = code(ask.pending.answer(Command("sabah dokuzda")))
        assertTrue(set, set.startsWith("ALARM 09:00") && "su içmemi" in set)
        org.junit.Assert.assertNull(ask.pending.answer(Command("bana bir fıkra anlat")))
        org.junit.Assert.assertEquals("SAY Tamam, yapmıyorum.", code(ask.pending.answer(Command("vazgeç"))))
    }

    /** The page "Neler söyleyebilirim" never offers a sentence that is not understood; questions of knowledge are the cloud's. */
    @Test
    fun theOfferedSentencesAreUnderstood() {
        val cloud = setOf("Mercimek çorbası nasıl yapılır?", "Bana bir fıkra anlat")
        val all = listOf(TeachRule(rules)) + rules // as in the app
        val wrong = Topics.all.flatMap { it.says + it.withName }.filter { it !in cloud }.map { it to code(Command(it).let { c -> all.firstNotNullOfOrNull { r -> r.apply(c) } }) }
            .filter { (_, got) -> got == "-" }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
        assertTrue(cloud.all { tr.yasliasistan.core.llm.Asking.aboutTheWorld(it) })
        // What runs on a tap asks nothing back.
        val asks = Topics.all.flatMap { it.says }.filter { s -> code(Command(s).let { c -> all.firstNotNullOfOrNull { r -> r.apply(c) } }).startsWith("ASK") }
        assertTrue(asks.joinToString("\n"), asks.isEmpty())
    }

    /** Two jobs in one breath: "sentence<TAB>first | then" ("-" = stays one sentence). */
    @Test
    fun twoJobs() {
        val judge = { s: String -> Command(s).let { c -> rules.firstNotNullOfOrNull { it.apply(c) } } }
        val wrong = javaClass.getResource("/islemler/ikiis.txt")!!.readText().lines().map { it.trim() }.filter { it.isNotEmpty() }.mapNotNull { line ->
            val (said, expected) = line.split('\t')
            val got = TwoJobs.of(said, judge)?.let { it.first + (it.then?.let { t -> " | $t" } ?: "") } ?: "-"
            if (got == expected) null else "\"$said\" -> $got, expected $expected"
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }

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
