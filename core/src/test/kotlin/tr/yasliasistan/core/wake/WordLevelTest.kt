package tr.yasliasistan.core.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordLevelTest {
    /** 2.1 s of a room; from the 1.5th second on a word, [db] louder. */
    private fun sound(db: Int, room: Int = 40): ShortArray {
        val r = java.util.Random(3)
        val up = Math.pow(10.0, db / 20.0)
        return ShortArray(33_600) { (r.nextGaussian() * room * if (it in 24_000 until 31_200) up else 1.0).toInt().toShort() }
    }

    @Test
    fun aWordSaidToThePhoneStandsAboveTheRoom() {
        // Also in a loud room: it is the difference that counts.
        for (room in listOf(40, 400)) for (db in listOf(13, 20)) assertEquals(db.toFloat(), WordLevel.above(sound(db, room))!!, 1.5f)
        assertTrue(WordLevel.above(sound(13))!! >= WordLevel.LEAST)
    }

    @Test
    fun aMurmurDoesNot() {
        assertTrue(WordLevel.above(sound(7))!! < WordLevel.LEAST)
        assertTrue(WordLevel.above(ShortArray(33_600))!! < WordLevel.LEAST)
    }

    @Test
    fun rightAfterTheMicrophoneOpenedNothingIsSaid() = assertNull(WordLevel.above(sound(20).copyOf(16_000)))
}
