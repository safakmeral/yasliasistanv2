package tr.yasliasistan.core.brain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EchoAndLessonsTest {
    private fun frame(loud: Int) = ShortArray(480) { if (it % 2 == 0) loud.toShort() else (-loud).toShort() }

    @Test
    fun `our own echo does not pass and the user talking over it does`() {
        val gate = EchoGate()
        repeat(60) { assertFalse(gate.passes(frame(900 + it % 5 * 40))) }
        assertTrue(gate.passes(frame(4_000)))
        // The end of the word is quieter and still belongs to it.
        assertTrue(gate.passes(frame(700)))
        repeat(40) { gate.passes(frame(900)) }
        assertFalse(gate.passes(frame(900)))
    }

    private val kept = HashMap<String, String>()
    private val lessons get() = Lessons(kept::get) { k, v -> kept[k] = v }

    @Test
    fun `a way that worked is offered for a similar goal only`() {
        lessons.worked("Kart uygulamasında bakiyeyi göster", listOf("uygulama_ac Kart", "dokun Kartlarım"))
        assertEquals(1, lessons.notesFor("kart uygulamasındaki bakiyemi göster").lines.size)
        assertTrue(lessons.notesFor("yarın için otobüs bileti bul").lines.isEmpty())
    }

    /** A goal that is only like it is told the way, but nothing is pressed because of it. */
    @Test
    fun `only the way to the same goal is followed by itself`() {
        lessons.worked("Bu sayfada devam düğmesine bas", listOf("dokun Devam et"))
        assertTrue(lessons.notesFor("bu sayfada devam düğmesine bas").lines.isEmpty())
        lessons.worked("Kart uygulamasında hesabımı açıp bakiyemi göster", listOf("uygulama_ac Kart", "dokun Hesabım"))
        assertEquals("Hesabım", lessons.notesFor("kart uygulamasında hesabımı açıp bakiyeyi göster").after(listOf("uygulama_ac Kart"))?.text)
        val other = lessons.notesFor("kart hesabımı aç")
        assertEquals(1, other.lines.size)
        assertEquals(null, other.after(listOf("uygulama_ac Kart")))
    }

    @Test
    fun `the last way to the same goal replaces the one before`() {
        lessons.worked("Kart bakiyesi", listOf("uygulama_ac eski yol"))
        lessons.worked("Kart bakiyesi", listOf("uygulama_ac yeni yol"))
        assertTrue(lessons.notesFor("Kart bakiyesi").lines.single().endsWith("yeni yol"))
    }

    @Test
    fun `a way that led nowhere is forgotten and what is said later counts`() {
        lessons.worked("Örnek uygulamasında dili değiştir", listOf("uygulama_ac Örnek"))
        lessons.wrong("Kart bakiyesini göster")
        assertEquals(1, lessons.notesFor("örnek uygulamasında dili değiştir").lines.size)
        lessons.wrong("örnek uygulamasının dilini değiştir")
        assertTrue(lessons.notesFor("örnek uygulamasında dili değiştir").lines.isEmpty())
        lessons.remember("Haritada hep yürüyüş yolunu göster")
        lessons.remember("Haritada hep araba yolunu göster", instead = "Haritada hep yürüyüş yolunu göster")
        assertEquals("Kullanıcının söylediği: Haritada hep araba yolunu göster", lessons.notesFor("haritada eve giden yolu göster").lines.single())
    }

    /** Phone, 29.12.2026: asked for the plain calculator, it was still shown the way to the converter. */
    @Test
    fun `a longer job with the same app is not the way to open it`() {
        lessons.worked("Hesap makinesinde uzunluk birimi dönüştürme sayfasını aç", listOf("uygulama_ac Hesap Makinesi", "dokun Birim dönüştürücü"))
        assertTrue(lessons.notesFor("Hesap makinesini aç").lines.isEmpty())
        assertFalse(lessons.about("Hesap Makinesi"))
        lessons.remember("Hesap makinesi istendiğinde normal hesap makinesini aç")
        assertTrue(lessons.about("Hesap Makinesi"))
        assertFalse(lessons.about("Saat"))
        lessons.worked("Asistanın sesini yükselt", listOf("ayar_ac Sistem sesi", "dokun (uygun olan)"))
        assertTrue(lessons.notesFor("Asistanın sesini yükselt").lines.isEmpty())
    }

    @Test
    fun `the way to the opposite is only a note`() {
        lessons.worked("Barış Özcan kanalının aboneliğinden çık", listOf("uygulama_ac YouTube", "dokun Abonelikten çık"))
        val notes = lessons.notesFor("Barış Özcan kanalına abone ol")
        assertEquals(null, notes.after(listOf("uygulama_ac YouTube")))
        assertEquals("Abonelikten çık", lessons.notesFor("Barış Özcan kanalının aboneliğinden çık").after(listOf("uygulama_ac YouTube"))?.text)
    }

    @Test
    fun `lessons are told without phone numbers and a broken store is empty`() {
        assertEquals("", lessons.told())
        lessons.remember("Ayşe derse kardeşidir, numarası 0555 111 22 33")
        assertTrue("Ayşe" in lessons.told())
        assertFalse("111 22 33" in lessons.told())
        lessons.worked("Kart bakiyesi", listOf("uygulama_ac Ayarlar", "dokun 15 \"Ekran\""))
        assertTrue(lessons.notesFor("Kart bakiyesi").lines.isEmpty())
        kept["plan_notes_brain_ways"] = "{bozuk"
        assertTrue(lessons.notesFor("Kart bakiyesi").lines.isEmpty())
    }
}
