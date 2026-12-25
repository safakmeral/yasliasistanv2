package tr.yasliasistan.core.dialog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.dialog.DialogEffect.CancelWork
import tr.yasliasistan.core.dialog.DialogEffect.Decide
import tr.yasliasistan.core.dialog.DialogEffect.ScheduleTimer
import tr.yasliasistan.core.dialog.DialogEffect.SessionEnded
import tr.yasliasistan.core.dialog.DialogEffect.Speak
import tr.yasliasistan.core.dialog.DialogEffect.StartListening
import tr.yasliasistan.core.dialog.DialogEffect.StopListening
import tr.yasliasistan.core.dialog.DialogEvent.*

/** B4: after an answer the next command is waited for, only in a spoken session, and closed silently. */
class DialogFollowUpTest {
    private var machine = DialogMachine(DialogTimings(followUpMs = 8_000))
    private val log = mutableListOf<DialogEffect>()

    private fun send(e: DialogEvent): List<DialogEffect> = machine.handle(e).also { log += it }
    private inline fun <reified T : DialogEffect> last(): T = log.filterIsInstance<T>().last()
    private fun said() = last<Speak>().utterance

    private fun work(text: String = "feneri aç"): Int {
        send(Heard(text))
        val id = last<Decide>().requestId
        send(Proceeding(id, "Açıyorum."))
        return id
    }

    private fun followUp() {
        send(BubbleTapped)
        send(ExecutionSucceeded(work(), "Fener yanıyor."))
        send(SpeechFinished(last<Speak>().utteranceId))
        assertEquals(DialogState.FollowUp, machine.state)
    }

    @Test
    fun theMicrophoneOpensAgainAfterTheAnswer() {
        send(BubbleTapped)
        val id = work()
        val done = send(ExecutionSucceeded(id, "Fener yanıyor."))
        assertFalse("not while speaking", done.contains(StartListening))
        val after = send(SpeechFinished(last<Speak>().utteranceId))
        assertTrue(after.contains(StartListening))
        assertEquals(8_000L, after.filterIsInstance<ScheduleTimer>().single().delayMs)
    }

    @Test
    fun silenceClosesWithoutAWord() {
        followUp()
        assertEquals(listOf<DialogEffect>(StartListening), send(ListenFailed)) // the recognizer's own limit
        val end = send(TimerFired(last<ScheduleTimer>().token))
        assertEquals(DialogState.Idle, machine.state)
        assertTrue(end.contains(StopListening) && end.contains(SessionEnded))
        assertTrue(end.none { it is Speak })
    }

    @Test
    fun aSecondCommandNeedsNoTap() {
        followUp()
        send(ExecutionSucceeded(work("feneri kapat"), "Fener söndü."))
        send(SpeechFinished(last<Speak>().utteranceId))
        assertEquals(DialogState.FollowUp, machine.state)
    }

    @Test
    fun farewellEndsIt() {
        for (text in listOf("teşekkürler", "Tamam, bu kadar.", "sağ ol evladım", "dur", "hayır", "gerek yok", "tamam")) {
            machine = DialogMachine(DialogTimings(followUpMs = 8_000))
            followUp()
            send(Heard(text))
            assertEquals(text, DialogState.Idle, machine.state)
            assertEquals(Utterance.Template(Phrase.CLOSING), said())
        }
    }

    @Test
    fun talkingExtendsTheWaitAndHalfWordsAreIgnored() {
        followUp()
        assertEquals(12_000L, send(UserSpeaking).filterIsInstance<ScheduleTimer>().single().delayMs)
        assertTrue(send(Heard("bir de", partialOnly = true)).none { it is Decide })
        assertEquals(DialogState.FollowUp, machine.state)
    }

    @Test
    fun repeatSaysTheAnswerAgain() {
        followUp()
        send(Heard("tekrar söyle"))
        assertEquals(Utterance.Text("Fener yanıyor."), said())
        send(SpeechFinished(last<Speak>().utteranceId))
        assertEquals(DialogState.FollowUp, machine.state)
    }

    @Test
    fun noFollowUpWhereItMustNotBe() {
        fun end(before: () -> Unit) {
            machine = DialogMachine(DialogTimings(followUpMs = 8_000))
            before()
            send(SpeechFinished(last<Speak>().utteranceId))
            assertEquals(DialogState.Idle, machine.state)
        }
        end { send(BubbleTapped); send(ExecutionSucceeded(work(), "Arıyorum.", followUp = false)) } // call, camera, message
        end { send(BubbleTapped); send(ListenFailed) } // nothing heard
        end { send(TextEntered("feneri aç")); val id = last<Decide>().requestId; send(Proceeding(id, "x")); send(ExecutionSucceeded(id, "y")) } // typed
        end { send(BubbleTapped); send(Heard("mırıltı")); send(Replied(last<Decide>().requestId, "Yapamıyorum.", false, followUp = false)) }
        end { machine = DialogMachine(); send(BubbleTapped); send(ExecutionSucceeded(work(), "y")) } // switched off
    }

    @Test
    fun noMicrophoneClosesSilently() {
        followUp()
        assertTrue(send(CannotListen("mikrofon dolu")).none { it is Speak })
        assertEquals(DialogState.Idle, machine.state)
    }

    @Test
    fun aKnownCommandReplacesTheRunningJob() {
        send(BubbleTapped)
        val old = work("bluetooth'u aç")
        val out = send(NewCommand("feneri aç"))
        assertTrue(out.contains(CancelWork(old)))
        assertEquals("feneri aç", out.filterIsInstance<Decide>().single().transcript)
        send(ExecutionSucceeded(old, "Bluetooth'u açtım.")) // too late: ignored
        assertTrue(machine.state is DialogState.Processing)
        // Other words heard meanwhile change nothing.
        send(Proceeding(last<Decide>().requestId, "Açıyorum."))
        send(Heard("bugün pazara gittim"))
        assertTrue(machine.state is DialogState.Working)
    }
}
