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

    private fun to(hour: Int, minute: Int, from: DailyAction.SetAlarm = DailyAction.SetAlarm(7, 30)) = DailyAction.MoveAlarm(from, DailyAction.SetAlarm(hour, minute))

    @Test
    fun movesTheAlarmJustSet() {
        assertEquals(to(8, 30), shift("bir saat sonraya al"))
        assertEquals(to(8, 0), shift("yarım saat sonraya al"))
        assertEquals(to(7, 20), shift("10 dakika önceye al"))
        assertEquals(to(8, 0), shift("onu sekize al"))
        assertEquals(to(0, 30, DailyAction.SetAlarm(23, 30)), shift("bir saat sonraya al", DailyAction.SetAlarm(23, 30)))
        // Moved once, it is the new hour that is moved again.
        assertEquals(to(9, 0, DailyAction.SetAlarm(8, 30)), shift("yarım saat sonraya al", to(8, 30)))
        assertEquals(DailyAction.CancelAlarm(8, 30), shift("iptal et", to(8, 30)))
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
