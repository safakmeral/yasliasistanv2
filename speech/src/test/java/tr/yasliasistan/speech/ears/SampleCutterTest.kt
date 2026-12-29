package tr.yasliasistan.speech.ears

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SampleCutterTest {
    private val cutter = SampleCutter().apply { ask(sentence = false) }

    private fun feed(loud: Double, frames: Int): SampleCutter.Result? {
        val frame = ShortArray(SampleCutter.FRAME) { (loud * sin(2 * PI * 200 * it / 16_000)).coerceIn(-32_768.0, 32_767.0).toInt().toShort() }
        return (1..frames).firstNotNullOfOrNull { cutter.hear(frame, frame.size) }
    }

    @Test
    fun aWordIsTakenWithTheRoomAroundIt() {
        assertNull(feed(30.0, 60))
        assertNull(feed(3_000.0, 20))
        val take = feed(30.0, 40) as SampleCutter.Take
        assertEquals(SampleCutter.LEAD + 20 * SampleCutter.FRAME + SampleCutter.TAIL, take.sound.size)
    }

    @Test
    fun aTelevisionIsNoWordButAVoiceOverItIs() {
        assertNull(feed(1_000.0, 60))
        repeat(6) { assertNull(feed(300.0, 4)); assertNull(feed(1_200.0, 10)) }
        assertNull(feed(4_000.0, 20))
        assertTrue(feed(1_000.0, 40) is SampleCutter.Take)
    }

    @Test
    fun whatIsNoGoodIsAskedForAgain() {
        assertEquals(SampleCutter.Again.NOTHING, feed(30.0, 300))
        cutter.ask(sentence = false)
        assertNull(feed(30.0, 60))
        assertEquals(SampleCutter.Again.TOO_LONG, feed(3_000.0, 90))
        cutter.ask(sentence = false)
        assertNull(feed(30.0, 60))
        assertNull(feed(60_000.0, 20))
        assertEquals(SampleCutter.Again.TOO_LOUD, feed(30.0, 40))
        cutter.ask(sentence = false)
        assertNull(feed(30.0, 60))
        assertNull(feed(8_000.0, 4)) // a knock
        assertEquals(SampleCutter.Again.NOTHING, feed(30.0, 300))
    }
}
