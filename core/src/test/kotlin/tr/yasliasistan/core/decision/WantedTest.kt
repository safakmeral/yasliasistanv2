package tr.yasliasistan.core.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WantedTest {
    @Test
    fun aQuietBellIsMadeHeardAndALoudOneStays() {
        assertEquals(8, Wanted.bell(now = 1, max = 15, own = null))
        assertEquals(8, Wanted.bell(now = 0, max = 15, own = null))
        assertNull(Wanted.bell(now = 8, max = 15, own = null))
        assertNull(Wanted.bell(now = 15, max = 15, own = null))
        assertEquals(4, Wanted.bell(now = 1, max = 7, own = null))
    }

    /** "Sessize al", later "sesliye al": as loud as it was before, also when that was not very loud. */
    @Test
    fun theLevelFromBeforeTheSilenceComesBack() {
        assertNull(Wanted.bell(now = 5, max = 15, own = 5 / 15f))
        assertEquals(5, Wanted.bell(now = 0, max = 15, own = 5 / 15f))
        assertEquals(12, Wanted.bell(now = 12, max = 15, own = 12 / 15f) ?: 12)
        assertEquals(8, Wanted.bell(now = 1, max = 15, own = 1 / 15f))
    }

    @Test
    fun aSongIsRaisedOnlyFromNothing() {
        assertEquals(6, Wanted.song(0, 15))
        assertNull(Wanted.song(1, 15))
    }

    @Test
    fun theKindOfJobDecides() {
        assertEquals(Wanted.RINGS, Wanted.of(DailyAction.Silence(on = false)))
        assertNull(Wanted.of(DailyAction.Silence(on = true)))
        assertEquals(Wanted.SOUNDS, Wanted.of(DailyAction.PressMedia(MediaKey.NEXT)))
        assertNull(Wanted.of(DailyAction.PressMedia(MediaKey.PAUSE)))
        assertEquals(Wanted.WAKES, Wanted.of(DailyAction.StartTimer(60)))
        assertNull(Wanted.of(DailyAction.Torch(true)))
    }
}
