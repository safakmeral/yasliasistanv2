package tr.yasliasistan.app.wake

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import tr.yasliasistan.speech.whisper.CallSounds

class WakeSoundsTest {
    @get:Rule val temp = TemporaryFolder()
    private val dir by lazy { temp.root.resolve("acilis") }
    private fun names() = dir.list().orEmpty().sorted()

    @After fun off() = WakeSounds.set(false)

    @Test
    fun offKeepsNothing() {
        WakeSounds.open(dir, Runnable::run, on = false)
        assertNull(CallSounds.keep)
        WakeSounds.opened("kabarcik")
        assertEquals(emptyList<String>(), names())
    }

    @Test
    fun theSoundSaysWhatCameOfIt() {
        WakeSounds.open(dir, Runnable::run, on = true)
        CallSounds.keep!!("model", 85, ShortArray(1600))
        WakeSounds.cameOf(spoken = false)
        WakeSounds.cameOf(spoken = true) // a turn nobody called for
        assertTrue(names().single().endsWith("_model_85_bos.wav"))
        assertEquals(1, WakeSounds.count.value)
    }

    @Test
    fun onlyTheLastOnesStayAndOffDeletesThem() {
        WakeSounds.open(dir, Runnable::run, on = true)
        dir.mkdirs()
        // Those nobody spoke after are the ones looked for: they do not give way to everyday calls.
        repeat(45) { dir.resolve("20260102-0000%02d-000_model_90_konusuldu.wav".format(it)).writeText("x") }
        repeat(205) { dir.resolve("20260101-%06d-000_model_90_bos.wav".format(it)).writeText("x") }
        CallSounds.keep!!("kulak", 0, ShortArray(16))
        assertEquals(40, names().count { "konusuldu" in it })
        assertEquals(200, names().count { "konusuldu" !in it })
        assertTrue(names().last().contains("kulak"))
        WakeSounds.set(false)
        assertFalse(dir.exists())
        assertEquals(0, WakeSounds.count.value)
    }
}
