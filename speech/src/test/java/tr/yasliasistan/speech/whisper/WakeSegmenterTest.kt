package tr.yasliasistan.speech.whisper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class WakeSegmenterTest {
    private val frame = WavAudio.WHISPER_RATE * 30 / 1000

    private fun tone(amplitude: Double) = ShortArray(frame) { (amplitude * sin(2 * PI * 220 * it / WavAudio.WHISPER_RATE)).toInt().toShort() }

    private fun WakeSegmenter.feed(amplitude: Double, frames: Int) = (1..frames).mapNotNull { onFrame(tone(amplitude), frame) }

    @Test
    fun silenceGivesNothingToRecognize() {
        assertTrue(WakeSegmenter().feed(5.0, 500).isEmpty())
    }

    @Test
    fun oneShortCallGivesOneClip() {
        val s = WakeSegmenter()
        val clips = s.feed(5.0, 20) + s.feed(6000.0, 30) + s.feed(5.0, 30)
        assertEquals(1, clips.size)
        assertTrue(clips[0].any { it > 0.1f })
    }

    @Test
    fun ofALongSentenceOnlyTheBeginningIsTaken() {
        val s = WakeSegmenter()
        val clips = s.feed(5.0, 20) + s.feed(6000.0, 260) + s.feed(5.0, 30)
        assertEquals(1, clips.size)
        assertTrue(clips[0].size <= WakeSegmenter.MAX_SAMPLES + WakeSegmenter.LEAD_SAMPLES)
        // And the next sentence is looked at again.
        assertEquals(1, (s.feed(6000.0, 30) + s.feed(5.0, 30)).size)
    }
}
