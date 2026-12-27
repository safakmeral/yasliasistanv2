package tr.yasliasistan.core.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmSwitchesTest {
    @Test
    fun hoursAreReadInEveryForm() {
        assertEquals(listOf(20 to 0), AlarmSwitches.timesIn("20:00, Paz, 27 Ara"))
        assertEquals(listOf(20 to 0), AlarmSwitches.timesIn("ÖS 8:00"))
        assertEquals(listOf(20 to 0), AlarmSwitches.timesIn("8:00 PM"))
        assertEquals(listOf(0 to 15), AlarmSwitches.timesIn("12:15 AM"))
        assertEquals(listOf(11 to 7), AlarmSwitches.timesIn("ilacımı, 11:07"))
        assertTrue(AlarmSwitches.timesIn("27 Ara").isEmpty())
        assertTrue(AlarmSwitches.timesIn(null).isEmpty())
    }
}
