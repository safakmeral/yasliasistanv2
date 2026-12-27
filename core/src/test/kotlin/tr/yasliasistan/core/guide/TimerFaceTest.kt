package tr.yasliasistan.core.guide

import org.junit.Test
import org.junit.Assert.assertEquals

/** The labels are those of the Samsung and Google clock apps. */
class TimerFaceTest {
    @Test
    fun theTimeLeftIsReadAndTheHourItRingsAtIsNot() {
        assertEquals(listOf(14 * 60 + 45), TimerFace.lengths("15 d, 14 Dakika 45 Saniye, 02:34"))
        assertEquals(listOf(45), TimerFace.lengths("1 d, 45 Saniye, 02:34"))
        assertEquals(listOf(3600 + 2 * 60 + 5), TimerFace.lengths("1 Saat 2 Dakika 5 Saniye"))
        assertEquals(listOf(9 * 60 + 15), TimerFace.lengths("9:15"))
        assertEquals(listOf(3600 + 9 * 60 + 15), TimerFace.lengths("1:09:15"))
        assertEquals(listOf(9 * 60 + 15), TimerFace.lengths("9 minutes 15 seconds"))
        assertEquals(emptyList<Int>(), TimerFace.lengths("Zamanlayıcı"))
        assertEquals(emptyList<Int>(), TimerFace.lengths("Pzt 28.12.2026"))
    }
}
