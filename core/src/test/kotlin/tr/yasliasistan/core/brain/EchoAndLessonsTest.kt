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
        lessons.worked("Kart uygulamasında bakiyeyi göster", listOf("uygulamayı aç", "\"Kartlarım\" düğmesine dokun"))
        assertEquals(1, lessons.notesFor("kart uygulamasındaki bakiyemi göster").lines.size)
        assertTrue(lessons.notesFor("yarın için otobüs bileti bul").lines.isEmpty())
    }

    @Test
    fun `the last way to the same goal replaces the one before`() {
        lessons.worked("Kart bakiyesi", listOf("eski yol"))
        lessons.worked("Kart bakiyesi", listOf("yeni yol"))
        assertTrue(lessons.notesFor("Kart bakiyesi").lines.single().endsWith("yeni yol"))
    }

    @Test
    fun `a way that led nowhere is forgotten and what is said later counts`() {
        lessons.worked("Örnek uygulamasında dili değiştir", listOf("yol"))
        lessons.wrong("Kart bakiyesini göster")
        assertEquals(1, lessons.notesFor("örnek uygulamasında dili değiştir").lines.size)
        lessons.wrong("örnek uygulamasının dilini değiştir")
        assertTrue(lessons.notesFor("örnek uygulamasında dili değiştir").lines.isEmpty())
        lessons.remember("Haritada hep yürüyüş yolunu göster")
        lessons.remember("Haritada hep araba yolunu göster", instead = "Haritada hep yürüyüş yolunu göster")
        assertEquals("Kullanıcının söylediği: Haritada hep araba yolunu göster", lessons.notesFor("haritada eve giden yolu göster").lines.single())
    }

    @Test
    fun `lessons are told without phone numbers and a broken store is empty`() {
        assertEquals("", lessons.told())
        lessons.remember("Ayşe derse kardeşidir, numarası 0555 111 22 33")
        assertTrue("Ayşe" in lessons.told())
        assertFalse("111 22 33" in lessons.told())
        lessons.worked("Kart bakiyesi", listOf("dokun 15 \"Ekran\""))
        assertTrue(lessons.notesFor("Kart bakiyesi").lines.isEmpty())
        kept["plan_notes_brain_ways"] = "{bozuk"
        assertTrue(lessons.notesFor("Kart bakiyesi").lines.isEmpty())
    }
}
