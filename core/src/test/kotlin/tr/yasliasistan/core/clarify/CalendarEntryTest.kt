package tr.yasliasistan.core.clarify

import org.junit.Assert.assertEquals
import org.junit.Test
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import java.time.LocalDateTime

class CalendarEntryTest {
    /** Saturday. */
    private val now = LocalDateTime.of(2026, 12, 26, 14, 0)
    private val facts = java.lang.reflect.Proxy.newProxyInstance(PhoneFacts::class.java.classLoader, arrayOf(PhoneFacts::class.java)) { _, m, _ ->
        if (m.name == "now") now else error(m.name)
    } as PhoneFacts

    private fun entry(said: String) = ((TimeIntents.decide(Command(said), facts) as? Decision.Act)?.action as? DailyAction.AddEvent)
        ?.let { "${it.title}|${it.start}|${it.allDay}" }

    @Test
    fun theFormIsFilledIn() {
        assertEquals("doktor randevusu|2026-12-27T00:00|true", entry("takvime yarın doktor randevusu ekle"))
        assertEquals("doktor randevusu|2026-12-27T15:00|false", entry("takvime yarın saat 3'e doktor randevusu ekle"))
        assertEquals("diş hekimi|2027-01-03T10:30|false", entry("Takvime 3 Ocak saat 10.30'a diş hekimi yaz"))
        assertEquals("pazar kahvaltısı|2026-12-28T00:00|true".substringAfter('|'), entry("takvimime pazartesi toplantı ekle")?.substringAfter('|'))
        assertEquals("null|null|false", entry("takvime ekle"))
        assertEquals(null, entry("takvimi aç"))
    }
}
