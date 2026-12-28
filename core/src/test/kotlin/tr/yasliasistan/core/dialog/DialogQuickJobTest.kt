package tr.yasliasistan.core.dialog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.dialog.DialogEffect.*
import tr.yasliasistan.core.dialog.DialogEvent.*

/** A quick job only says its result; "dur" and the next command count while the result is being said. */
class DialogQuickJobTest {
    private val machine = DialogMachine(DialogTimings(followUpMs = 8_000, announceAfterMs = 1_500))
    private val log = mutableListOf<DialogEffect>()
    private fun send(e: DialogEvent) = machine.handle(e).also { log += it }
    private fun said() = log.filterIsInstance<Speak>().map { (it.utterance as? Utterance.Text)?.text ?: it.utterance.toString() }

    private fun work(): Int {
        send(BubbleTapped)
        send(Heard("feneri aç"))
        val id = log.filterIsInstance<Decide>().last().requestId
        send(Proceeding(id, "Feneri yakıyorum."))
        return id
    }

    @Test
    fun aQuickJobIsNotAnnounced() {
        val id = work()
        send(ExecutionSucceeded(id, "Fener yanıyor.", followUp = true))
        assertEquals(listOf("Fener yanıyor."), said())
    }

    @Test
    fun aLongJobIsAnnouncedOnce() {
        work()
        val timer = log.filterIsInstance<ScheduleTimer>().last()
        assertEquals(1_500L, timer.delayMs)
        send(TimerFired(timer.token))
        assertEquals(listOf("Feneri yakıyorum."), said())
        send(TimerFired(log.filterIsInstance<ScheduleTimer>().last().token))
        assertEquals(2, said().size) // then the ordinary "Bakıyorum"
    }

    @Test
    fun stopDuringTheResultIsQuietAtOnce() {
        send(ExecutionSucceeded(work(), "Fener yanıyor.", followUp = true))
        assertTrue(log.last() == ListenForCommands)
        val out = send(Heard("dur"))
        assertTrue(out.contains(CancelSpeech) && out.contains(StopListening))
        assertFalse(out.any { it is Speak })
        assertEquals(DialogState.Idle, machine.state)
    }

    @Test
    fun theNextCommandNeedNotWaitForTheEndOfTheResult() {
        send(ExecutionSucceeded(work(), "Fener yanıyor.", followUp = true))
        val out = send(NewCommand("feneri kapat"))
        assertTrue(out.contains(CancelSpeech) && out.contains(SessionStarted))
        assertTrue(machine.state is DialogState.Processing)
    }

    @Test
    fun twoJobsOfOneSentenceAreToldTogether() {
        send(BubbleTapped)
        val first = (send(Heard("feneri aç ve pil kaç")).first { it is DialogEffect.Decide } as DialogEffect.Decide).requestId
        send(DialogEvent.Proceeding(first, "Feneri açıyorum.", DialogEvent.More(then = "pil kaç")))
        val out = send(ExecutionSucceeded(first, "Fener yanıyor.", followUp = true))
        val second = out.first { it is DialogEffect.Decide } as DialogEffect.Decide
        assertEquals("pil kaç", second.transcript)
        assertFalse(out.any { it is Speak })
        send(DialogEvent.Replied(second.requestId, "Pil yüzde altmış.", expectsAnswer = false))
        assertEquals(listOf("Fener yanıyor. Pil yüzde altmış."), said())
    }

    @Test
    fun theStopButtonClosesTheMicrophoneToo() {
        send(ExecutionSucceeded(work(), "Fener yanıyor.", followUp = true))
        assertTrue(send(StopPressed).contains(StopListening))
    }

    @Test
    fun withoutAFollowUpNothingIsHeardAfterTheJob() {
        val out = send(ExecutionSucceeded(work(), "Arıyorum.", followUp = false))
        assertFalse(out.contains(ListenForCommands))
    }

    @Test
    fun calledAgainInAnOpenSessionItJustListens() {
        send(BubbleTapped)
        assertEquals(listOf(StartListening), send(Heard("liva")))
        send(Heard("Liva feneri aç"))
        assertEquals("feneri aç", log.filterIsInstance<Decide>().single().transcript)
        val id = log.filterIsInstance<Decide>().last().requestId
        assertFalse(send(NewCommand("liva")).any { it is CancelWork })
        send(Proceeding(id, "Feneri yakıyorum."))
        send(ExecutionSucceeded(id, "Fener yanıyor.", followUp = true))
        assertTrue(send(Heard("liva")).contains(StartListening))
        assertEquals(DialogState.FollowUp, machine.state)
        assertTrue(send(Heard("liva")).contains(StartListening))
        assertEquals(DialogState.FollowUp, machine.state)
    }

    @Test
    fun aCommandTakenBackInTheSameBreathIsNotDone() {
        send(BubbleTapped)
        send(Heard("yazı boyutunu büyüt dur"))
        assertFalse(log.any { it is Decide })
        assertEquals(DialogState.Idle, machine.state)
    }

    @Test
    fun aMessageTextMayEndWithDur() {
        send(BubbleTapped)
        send(Heard("ozan'a mesaj yaz"))
        val id = log.filterIsInstance<Decide>().last().requestId
        send(Replied(id, "Ne yazmamı istersiniz?", expectsAnswer = true))
        send(SpeechFinished(log.filterIsInstance<Speak>().last().utteranceId))
        send(Heard("sen orada dur"))
        assertEquals("sen orada dur", log.filterIsInstance<Decide>().last().transcript)
    }

    @Test
    fun calledDuringAQuestionTheQuestionComesAgain() {
        send(BubbleTapped)
        send(Heard("ozan'ı ara"))
        send(Understood(log.filterIsInstance<Decide>().last().requestId, "Ozan aransın mı?", lowRisk = false))
        send(Heard("liva"))
        assertEquals(listOf("Ozan aransın mı?", "Ozan aransın mı?"), said())
        assertFalse(log.any { it is Execute })
    }
}
