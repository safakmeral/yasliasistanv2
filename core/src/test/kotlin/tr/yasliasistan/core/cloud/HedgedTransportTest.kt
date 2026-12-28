package tr.yasliasistan.core.cloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class HedgedTransportTest {
    private val calls = AtomicInteger()
    private val good = TransportResult.Response(200, "tamam")
    private val bad = TransportResult.Response(503, "dolu")

    /** (wait, answer) of the first and the second request. */
    /** A new command must not wait until the internet has answered the old one. */
    @org.junit.Test(timeout = 3_000)
    fun givingUpEndsTheWaitingAtOnce() {
        val t = HedgedTransport({ _, _, _ -> Thread.sleep(10_000); TransportResult.NetworkError }, afterMs = 200)
        for (wait in listOf(50L, 400L)) {
            Thread { Thread.sleep(wait); t.giveUp() }.start()
            org.junit.Assert.assertEquals(TransportResult.NetworkError, t.post("u", "b", "{}"))
        }
    }

    private fun ask(vararg plan: Pair<Long, TransportResult>): TransportResult = HedgedTransport({ _, _, _ ->
        val (wait, answer) = plan[calls.getAndIncrement()]
        Thread.sleep(wait)
        answer
    }, afterMs = 60).post("u", "b", "{}")

    @Test
    fun aQuickAnswerIsAskedForOnce() {
        assertEquals(good, ask(0L to good))
        assertEquals(1, calls.get())
    }

    @Test
    fun aQuickFailureGoesToTheCaller() {
        assertEquals(bad, ask(0L to bad))
        assertEquals(1, calls.get())
    }

    @Test
    fun aSlowOneIsOvertaken() {
        val began = System.nanoTime()
        assertEquals(good, ask(3_000L to bad, 20L to good))
        assertTrue((System.nanoTime() - began) / 1_000_000 < 1_500)
        assertEquals(2, calls.get())
    }

    @Test
    fun theSlowAnswerStillCountsWhenTheSecondFails() = assertEquals(good, ask(250L to good, 10L to TransportResult.NetworkError))

    @Test
    fun bothFailing() = assertEquals(bad, ask(120L to bad, 200L to TransportResult.Timeout))
}
