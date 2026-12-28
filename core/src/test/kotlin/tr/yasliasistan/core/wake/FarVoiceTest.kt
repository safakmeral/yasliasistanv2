package tr.yasliasistan.core.wake

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.sin
import kotlin.math.sqrt

class FarVoiceTest {
    private val level = FarVoice()
    private val random = Random(3)

    private fun noise() = ShortArray(480) { (random.nextGaussian() * 12).toInt().toShort() }
    private fun voice(strength: Int) = ShortArray(480) { (sin(it * 0.12) * strength + random.nextGaussian() * 12).toInt().toShort() }
    private fun rms(f: ShortArray) = sqrt(f.sumOf { it.toDouble() * it } / f.size)
    private fun raised(f: ShortArray) = f.also { level.raise(it, it.size) }

    @Test
    fun aFarVoiceBecomesAsLoudAsANearOne() {
        repeat(20) { raised(noise()) }
        val before = rms(voice(250))
        val after = (1..20).map { rms(raised(voice(250))) }.last()
        assertTrue("$before -> $after", after > before * 10)
        assertTrue(after < 32768 * 0.1)
    }

    @Test
    fun aNearVoiceIsLeftAsItIs() {
        repeat(20) { raised(noise()) }
        repeat(5) { raised(voice(9_000)) }
        val f = voice(9_000)
        assertEquals(rms(f.copyOf()), rms(raised(f)), 1.0)
    }

    @Test
    fun aQuietRoomIsNotTurnedIntoNoise() {
        val loudest = (1..200).maxOf { rms(raised(noise())) }
        assertTrue("$loudest", loudest < 25)
    }

    @Test
    fun aNearVoiceAfterAFarOneIsNotCutOff() {
        repeat(10) { raised(voice(250)) }
        raised(voice(9_000))
        assertTrue(level.gain < 1.05f)
    }
}
