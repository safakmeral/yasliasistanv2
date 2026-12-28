package tr.yasliasistan.speech.whisper

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CallTailTest {
    private fun frame(from: Int, n: Int = 480) = ShortArray(n) { (from + it).toShort() }

    @Test
    fun givesWhatWasHeardSinceTheCallBegan() {
        val t = CallTail(1)
        repeat(3) { t.append(frame(it * 480), 480) }
        assertArrayEquals(ShortArray(960) { (480 + it).toShort() }, t.since(480))
        assertEquals(1440, t.since(-5).size)
    }

    @Test
    fun keepsOnlyTheLastSeconds() {
        val t = CallTail(1)
        repeat(40) { t.append(frame(it * 480), 480) }
        val kept = t.since(0)
        assertEquals(16_000, kept.size)
        assertEquals((40 * 480 - 1).toShort(), kept.last())
        t.wipe()
        assertEquals(0, t.since(0).size)
    }

    @Test
    fun isHandedOverOnceAndOnlyFresh() {
        CallTail.offer(shortArrayOf(1, 2), 1_000)
        assertArrayEquals(shortArrayOf(1, 2), CallTail.take(1_500))
        assertNull(CallTail.take(1_500))
        CallTail.offer(shortArrayOf(1, 2), 1_000)
        assertNull(CallTail.take(9_000))
    }

    @Test
    fun ourOwnVoiceIsNotHandedOver() {
        val t = CallTail(1)
        var closed = 0
        t.append(frame(0), 480)
        val live = CallTail.Live(t, 0) { closed++ }
        CallTail.offerLive(live, 1_000)
        CallTail.ourVoiceStarted()
        t.append(frame(480), 480)
        CallTail.ourVoiceStarted()
        val got = CallTail.takeLive(1_100)
        assertArrayEquals(frame(0), got!!.take())
        assertEquals(1, closed)
        assertNull(CallTail.takeLive(1_100))
    }

    @Test
    fun aGivenUpTurnHandsNothingOver() {
        var closed = 0
        val live = CallTail.Live(CallTail(1), 0) { closed++ }
        CallTail.offerLive(live, 1_000)
        CallTail.withdraw(live)
        assertNull(CallTail.takeLive(1_100))
        assertEquals(1, closed)
    }
}
