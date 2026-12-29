package tr.yasliasistan.speech.ears

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WordWindowTest {
    private val window = WordWindow()

    private fun feed(value: Int, frames: Int): WordWindow.Result? =
        (1..frames).firstNotNullOfOrNull { window.hear(ShortArray(FRAME) { value.toShort() }, FRAME) }

    /** The quietest voice counts as much as a loud one: nothing is judged by how loud it is. */
    @Test
    fun theSecondsAreTakenAsTheyAre() {
        assertNull(feed(5, 200))
        window.ask(sentence = false)
        assertNull(feed(7, WordWindow.WORD_FRAMES - 1))
        val sound = (feed(7, 1) as WordWindow.Take).sound
        assertEquals((WordWindow.BEFORE_FRAMES + WordWindow.WORD_FRAMES) * FRAME, sound.size)
        assertEquals(5, sound.first().toInt())
        assertEquals(7, sound[WordWindow.BEFORE_FRAMES * FRAME].toInt())
    }

    @Test
    fun aSentenceGetsMoreTime() {
        window.ask(sentence = true)
        assertNull(feed(7, WordWindow.SENTENCE_FRAMES - 1))
        assertTrue(feed(7, 1) is WordWindow.Take)
    }

    @Test
    fun aBrokenSoundIsAskedForAgain() {
        window.ask(sentence = false)
        assertEquals(WordWindow.Again.TOO_LOUD, feed(32_767, 200))
        window.ask(sentence = false)
        assertEquals(WordWindow.Again.NO_SOUND, feed(0, 200))
        window.ask(sentence = false)
        assertTrue(feed(9, 200) is WordWindow.Take)
    }

    private companion object {
        const val FRAME = 480
    }
}
