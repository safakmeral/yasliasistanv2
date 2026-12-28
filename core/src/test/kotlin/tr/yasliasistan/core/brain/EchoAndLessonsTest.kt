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
        assertEquals(1, lessons.waysTo("kart uygulamasındaki bakiyemi göster").size)
        assertTrue(lessons.waysTo("yarın için otobüs bileti bul").isEmpty())
    }

    @Test
    fun `the last way to the same goal replaces the one before`() {
        lessons.worked("Kart bakiyesi", listOf("eski yol"))
        lessons.worked("Kart bakiyesi", listOf("yeni yol"))
        assertTrue(lessons.waysTo("Kart bakiyesi").single().endsWith("yeni yol"))
    }

    @Test
    fun `lessons are told without phone numbers and a broken store is empty`() {
        assertEquals("", lessons.told())
        lessons.remember("Ayşe derse kardeşidir, numarası 0555 111 22 33")
        assertTrue("Ayşe" in lessons.told())
        assertFalse("111 22 33" in lessons.told())
        kept["plan_notes_brain_ways"] = "{bozuk"
        assertTrue(lessons.waysTo("Kart bakiyesi").isEmpty())
    }
}
