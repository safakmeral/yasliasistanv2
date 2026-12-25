package tr.yasliasistan.core.context

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.VolumeChange

/** B4: "bir saat sonraya al" after an alarm. */
class AlarmShiftTest {
    private fun shift(text: String, last: Action? = DailyAction.SetAlarm(7, 30)) = AlarmShift.of(Command(text), last)?.action

    @Test
    fun movesTheAlarmJustSet() {
        assertEquals(DailyAction.SetAlarm(8, 30), shift("bir saat sonraya al"))
        assertEquals(DailyAction.SetAlarm(8, 0), shift("yarım saat sonraya al"))
        assertEquals(DailyAction.SetAlarm(7, 20), shift("10 dakika önceye al"))
        assertEquals(DailyAction.SetAlarm(8, 0), shift("onu sekize al"))
        assertEquals(DailyAction.SetAlarm(0, 30), shift("bir saat sonraya al", DailyAction.SetAlarm(23, 30)))
    }

    @Test
    fun nothingElseIsMoved() {
        assertNull(shift("bir saat sonraya al", null))
        assertNull(shift("bir saat sonraya al", Action.AdjustVolume(VolumeChange.UP)))
        assertNull(shift("feneri aç"))
        assertNull(shift("ekmek al"))
        assertNull(shift("Ayşe'yi saat sekizde ara"))
    }
}
