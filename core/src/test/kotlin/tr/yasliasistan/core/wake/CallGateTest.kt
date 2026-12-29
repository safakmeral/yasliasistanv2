package tr.yasliasistan.core.wake

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallGateTest {
    private val gate = CallGate()
    private fun heard(score: Float, at: Long): Boolean {
        gate.reset()
        gate.isCall(score, at)
        return gate.isCall(score, at + 80)
    }

    @Test
    fun oneHighReadingAloneIsNoCall() {
        assertFalse(gate.isCall(0.99f, 0))
        assertTrue(gate.isCall(0.99f, 80))
    }

    @Test
    fun aWordIsOneCall() {
        assertTrue(heard(0.95f, 0))
        assertFalse(heard(0.95f, 400))
        assertTrue(heard(0.95f, 3_000))
    }

    /** Someone who called and then thought for a while is still heard the next time. */
    @Test
    fun onlyRepeatedMistakesMakeItMuchHarder() {
        gate.wasNoCall(0)
        assertFalse(heard(0.89f, 10_000))
        assertTrue(heard(0.92f, 20_000))
        gate.wasNoCall(30_000)
        assertFalse(heard(0.92f, 40_000))
        assertTrue(heard(0.95f, 50_000))
        assertTrue(heard(0.89f, 30_000 + 6 * 60_000))
    }

    @Test
    fun aRealCallMakesItEasyAgain() {
        gate.wasNoCall(0)
        gate.wasNoCall(1_000)
        gate.wasCall()
        assertTrue(heard(0.89f, 5_000))
    }
}
