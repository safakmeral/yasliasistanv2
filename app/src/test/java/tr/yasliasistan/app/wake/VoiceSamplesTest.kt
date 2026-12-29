package tr.yasliasistan.app.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VoiceSamplesTest {
    @get:Rule val temp = TemporaryFolder()

    /** The far ones and those with a television are taken again; the sentences after them stay as they are. */
    @Test
    fun aGapIsFilledAndNothingAfterItIsTouched() {
        val dir = temp.newFolder("liva")
        val kept = (1..8).map { "yakin-%02d.wav".format(it) } + (1..6).map { "baska-%02d.wav".format(it) }
        kept.forEach { dir.resolve(it).writeText(it) }
        VoiceSamples.open(dir)
        assertEquals(VoiceSamples.State(14, 8), VoiceSamples.state.value)
        repeat(16) { assertTrue(VoiceSamples.add(shortArrayOf(1))) }
        assertEquals(VoiceSamples.State(30, null, 23), VoiceSamples.state.value)
        assertFalse(VoiceSamples.add(shortArrayOf(1)))
        kept.forEach { assertEquals(it, dir.resolve(it).readText()) }
        assertTrue(dir.resolve("uzak-01.wav").isFile && dir.resolve("tv-08.wav").isFile)
    }

    @Test
    fun onlyTheOneTakenJustNowIsTakenAgain() {
        val dir = temp.newFolder("liva")
        dir.resolve("baska-06.wav").writeText("x")
        VoiceSamples.open(dir)
        VoiceSamples.removeLast()
        assertEquals(1, VoiceSamples.state.value.count)
        VoiceSamples.add(shortArrayOf(1))
        VoiceSamples.add(shortArrayOf(1))
        VoiceSamples.removeLast()
        assertEquals(1, VoiceSamples.state.value.next)
        assertNull(VoiceSamples.state.value.last)
    }
}
