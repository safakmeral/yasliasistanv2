package tr.yasliasistan.speech.recognition

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.dialog.UtteranceEnd

/** The order of events is the one recorded on the Galaxy A15 (26.12.2026). */
class PipedTurnTest {
    private val clock = FakeScheduler()
    private val outcomes = mutableListOf<SpeechOutcome>()
    private val live = mutableListOf<String>()
    private var ends = 0
    private var closes = 0
    private val turn = PipedTurn(
        ListenConfig(), clock, UtteranceEnd::waitMs,
        object : PipedTurn.Control {
            override fun endOfSound() { ends++ }
            override fun close() { closes++ }
        },
        object : SpeechListener {
            override fun onListening() = Unit
            override fun onPartialText(text: String) { live += text }
            override fun onOutcome(outcome: SpeechOutcome) { outcomes += outcome }
        },
    )

    @Test
    fun whenOurVoiceIsOverTheWaitingTimeStartsAgain() {
        turn.onOpen()
        clock.advanceBy(7_000)
        turn.speechOver()
        clock.advanceBy(7_000)
        assertTrue(outcomes.isEmpty())
        clock.advanceBy(1_100)
        assertEquals(listOf<SpeechOutcome>(SpeechOutcome.NothingHeard), outcomes)
    }

    @Test
    fun whenTheOtherEarsAreSureTheSlowOneIsNotWaitedFor() {
        turn.onOpen()
        turn.onPieceBegin()
        turn.onPartial("feneri")
        assertEquals("feneri", turn.words)
        turn.settle(SpeechOutcome.Heard("Feneri aç."))
        turn.onPartial("feneri aç")
        clock.advanceBy(5_000)
        assertEquals(listOf<SpeechOutcome>(SpeechOutcome.Heard("Feneri aç.")), outcomes)
        assertEquals(1, closes)
    }

    @Test
    fun aPauseInTheMiddleDoesNotCutTheSentence() {
        turn.onOpen()
        turn.onPieceBegin()
        turn.onPartial("whatsapp'tan")
        turn.onPartial("whatsapp'tan helenime")
        turn.onPieceEnd()
        turn.onPartial(" whatsapp'tan helenime")
        turn.onPieceBegin()
        clock.advanceBy(1_300)
        turn.onPartial("merhaba")
        clock.advanceBy(400)
        turn.onPartial("merhaba yaz")
        turn.onPieceEnd()
        assertTrue(outcomes.isEmpty())
        clock.advanceBy(UtteranceEnd.COMPLETE_MS)
        assertEquals(listOf<SpeechOutcome>(SpeechOutcome.Heard("whatsapp'tan helenime merhaba yaz")), outcomes)
        assertEquals("whatsapp'tan helenime merhaba yaz", live.last())
        assertEquals(1, closes)
    }

    @Test
    fun aReplayedSoundEndsBeforeItsWordsCome() {
        turn.onOpen()
        turn.onPieceBegin()
        turn.onPieceEnd()
        turn.onPartial("feneri")
        turn.onPartial("feneri aç")
        turn.onPartial(" feneri aç")
        turn.onPieceBegin()
        clock.advanceBy(UtteranceEnd.COMPLETE_MS)
        assertEquals(listOf<SpeechOutcome>(SpeechOutcome.Heard("feneri aç")), outcomes)
    }

    @Test
    fun silenceIsNothingHeardButAVoiceKeepsTheTurnOpen() {
        turn.onOpen()
        clock.advanceBy(7_000)
        turn.onVoice()
        clock.advanceBy(7_000)
        assertTrue(outcomes.isEmpty())
        clock.advanceBy(1_000)
        assertEquals(listOf<SpeechOutcome>(SpeechOutcome.NothingHeard), outcomes)
    }

    @Test
    fun wordsTheRecognizerNeverClosedAreAskedBack() {
        turn.onOpen()
        turn.onPartial("feneri aç")
        clock.advanceBy(ListenConfig().silenceMs)
        assertEquals(1, ends)
        clock.advanceBy(ListenConfig().finalResultGraceMs)
        assertEquals(listOf<SpeechOutcome>(SpeechOutcome.Heard("feneri aç", partialOnly = true)), outcomes)
    }

    @Test
    fun oneOutcomeOnlyWhateverComesLater() {
        turn.onOpen()
        turn.cancelRequested()
        turn.onPartial("dur")
        turn.onResult("dur")
        turn.fail(FailureReason.OTHER)
        clock.advanceBy(60_000)
        assertEquals(listOf<SpeechOutcome>(SpeechOutcome.Cancelled), outcomes)
        assertEquals(0, clock.pendingCount)
    }

    @Test
    fun theSmallModelsWordsAreNeverTakenForSure() {
        turn.onOpen()
        turn.onWeakText("feneri aç")
        assertEquals(listOf<SpeechOutcome>(SpeechOutcome.Heard("feneri aç", partialOnly = true)), outcomes)
    }

    @Test
    fun theSoundCanBeReadAgainFromTheStartUntilItIsWiped() {
        val feed = AudioFeed(maxSamples = 6)
        feed.append(shortArrayOf(1, 2, 300), 3)
        feed.append(shortArrayOf(4, 5, 6, 7), 4) // one too many: dropped
        repeat(2) {
            val out = ByteArray(8)
            assertEquals(8, feed.read(0, out))
            assertArrayEquals(byteArrayOf(1, 0, 2, 0, 44, 1, 4, 0), out)
            assertEquals(4, feed.read(4, out))
        }
        assertEquals(0, feed.read(6, ByteArray(8), waitMs = 1))
        feed.wipe()
        assertEquals(-1, feed.read(0, ByteArray(8)))
    }

    @Test
    fun theOtherGuessesComeWithTheWords() {
        turn.onOpen()
        turn.onPieceBegin()
        turn.onPartial("akşam 800'e")
        turn.onPieceEnd()
        turn.onPartial(" akşam 800'e", listOf(" akşam 8'e", " akşam 800'e"))
        turn.onPieceBegin()
        turn.onPartial("alarm kur")
        turn.onPieceEnd()
        turn.onPartial(" alarm kur")
        clock.advanceBy(UtteranceEnd.COMPLETE_MS)
        assertEquals(listOf<SpeechOutcome>(SpeechOutcome.Heard("akşam 800'e alarm kur", alternatives = listOf("akşam 8'e alarm kur"))), outcomes)
    }
}
