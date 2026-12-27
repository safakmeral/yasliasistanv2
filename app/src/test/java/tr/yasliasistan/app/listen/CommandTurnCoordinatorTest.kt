package tr.yasliasistan.app.listen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.speech.recognition.EngineAvailability
import tr.yasliasistan.speech.recognition.FailureReason
import tr.yasliasistan.speech.recognition.ListenConfig
import tr.yasliasistan.speech.recognition.SpeechEngine
import tr.yasliasistan.speech.recognition.SpeechListener
import tr.yasliasistan.speech.recognition.SpeechOutcome

/** G-17: command-only listening while the assistant works or says an information sentence. */
class CommandTurnCoordinatorTest {

    private val said = "Ayarlar uygulamasını açıyorum."
    private val engine = FakeEngine()
    private val ui = RecordingUi()
    private var permission = true
    private val coordinator = VoiceInputCoordinator(engine, { permission }, ui, { headphones }, { now })
    private var now = 0L
    private var headphones = false

    private fun startQuestion(sentence: String) {
        coordinator.startBargeInTurn { sentence }
        engine.listener!!.onListening()
    }

    private fun ready() {
        coordinator.prepare()
        engine.answerCheck(EngineAvailability.AVAILABLE)
    }

    private fun startCommands(): Boolean = coordinator.startCommandTurn { said }.also {
        if (it) engine.listener!!.onListening()
    }

    @Test
    fun opensSilentlyWithEchoConfigAndVisibleIndicator() {
        ready()
        assertTrue(startCommands())
        assertTrue(engine.configs.last().duringSpeech)
        assertEquals(MicIndicator.OPEN, ui.mic.last())
        assertTrue("already listening for commands", coordinator.startCommandTurn { said })
        assertEquals(1, engine.starts)
    }

    @Test
    fun neverOpensWithoutPermissionOrModel() {
        assertFalse(coordinator.startCommandTurn { said })
        permission = false
        ready()
        assertFalse(coordinator.startCommandTurn { said })
        assertEquals(0, engine.starts)
        assertTrue(ui.notices.isEmpty())
    }

    @Test
    fun stopActsOnTheLiveTextAtOnce() {
        ready()
        startCommands()
        engine.listener!!.onPartialText("dur")
        assertEquals(listOf("dur"), ui.heard)
        assertEquals(1, engine.cancels)
        assertEquals(MicIndicator.CLOSED, ui.mic.last())
        engine.finish(SpeechOutcome.Heard("dur")) // late outcome of the dropped turn
        assertEquals(1, ui.heard.size)
    }

    /** 27.12.2026: "biraz daha büyüt" said over "Yazıları bir boy büyüttüm." was thrown away when the sentence ended. */
    @Test
    fun wordsSaidOverOurLastSentenceAreKeptForTheNextTurn() {
        ready()
        startCommands()
        engine.listener!!.onPartialText("feneri yak")
        coordinator.startTurn()
        assertEquals("the same turn goes on", 1, engine.starts)
        assertEquals(0, engine.cancels)
        engine.finish(SpeechOutcome.Heard("feneri yak"))
        assertEquals(listOf("feneri yak"), ui.heard)
    }

    /** "İptal" with leftovers of our own sentence before it stays "iptal" (it may mean the alarm just set). */
    @Test
    fun aStopWordKeepsItsOwnName() {
        ready()
        startCommands()
        engine.listener!!.onPartialText(said.split(' ').takeLast(2).joinToString(" ") + " iptal")
        assertEquals(listOf("iptal"), ui.heard)
    }

    @Test
    fun ownVoiceAndOtherWordsNeverReachTheDialog() {
        ready()
        startCommands()
        engine.listener!!.onPartialText("ayarlar uygulamasını")
        engine.listener!!.onUserVoice()
        assertEquals(0, ui.interruptions)
        engine.finish(SpeechOutcome.Heard("ayarlar uygulamasını açıyorum"))
        assertTrue(ui.heard.isEmpty())
        assertEquals(1, ui.nothingHeard)

        startCommands()
        engine.finish(SpeechOutcome.Heard("bugün hava çok güzel"))
        assertTrue(ui.heard.isEmpty())
        assertEquals(2, ui.nothingHeard)
    }

    @Test
    fun commandInTheFinalTextIsPassedOn() {
        ready()
        startCommands()
        engine.listener!!.onPartialText("tekrar") // not "dur": waits for the final text
        assertTrue(ui.heard.isEmpty())
        engine.finish(SpeechOutcome.Heard("ayarlar uygulamasını tekrar söyle")) // echo, then the user
        assertEquals(listOf("tekrar söyle"), ui.heard)
    }

    @Test
    fun aQuestionOrANormalTurnReplacesTheCommandTurn() {
        ready()
        startCommands()
        engine.listener!!.onPartialText("bakalım")
        assertTrue(coordinator.startBargeInTurn { "Hangisini açayım?" })
        assertEquals(1, engine.cancels)
        assertEquals(2, engine.starts)

        coordinator.stop()
        startCommands()
        coordinator.startTurn()
        assertEquals(4, engine.starts)
        assertFalse(engine.configs.last().duringSpeech)
    }

    @Test
    fun failuresAreSilentAndSwitchItOff() {
        ready()
        repeat(VoiceInputCoordinator.MAX_BARGE_IN_FAILURES) {
            coordinator.startCommandTurn { said }
            engine.finish(SpeechOutcome.Failed(FailureReason.AUDIO))
        }
        assertFalse(coordinator.startCommandTurn { said })
        assertTrue(ui.notices.isEmpty())
        assertEquals(0, ui.nothingHeard) // no loop of retries
    }

    @Test
    fun wordsBegunBeforeOurSentenceEndedAreNotLost() {
        val coordinator = VoiceInputCoordinator(engine, { true }, ui, headphones = { true })
        coordinator.prepare()
        engine.answerCheck(EngineAvailability.AVAILABLE)
        coordinator.startCommandTurn { said }
        engine.listener!!.onListening()
        engine.listener!!.onPartialText("helenime merhaba")
        coordinator.startTurn() // the sentence is over
        assertEquals("the same turn goes on", 1, engine.starts)
        assertTrue(coordinator.finishTurn())
        engine.finish(SpeechOutcome.Heard("helenime merhaba yaz"))
        assertEquals(listOf("helenime merhaba yaz"), ui.heard)
    }

    @Test
    fun onTheLoudspeakerAMisheardOwnVoiceIsDropped() {
        ready()
        startCommands()
        engine.listener!!.onPartialText("ayalar uykusunu")
        coordinator.startTurn()
        assertEquals(2, engine.starts)
    }

    @Test
    fun stopIsHeardOverOurOwnWords() {
        ready()
        startCommands()
        engine.listener!!.onPartialText("ayarlar uygulamasını dur")
        assertEquals(listOf("dur"), ui.heard)
    }

    @Test
    fun tapDoesNotEndACommandTurn() {
        ready()
        startCommands()
        assertFalse(coordinator.finishTurn())
    }

    // --- G-26: spoken answer to a "Sen yap" step question ---

    @Test
    fun answerTurnPassesTheWholeAnswerWithItsPartialFlag() {
        ready()
        assertTrue(coordinator.startAnswerTurn())
        assertFalse(engine.configs.last().duringSpeech) // opened after the question was said
        engine.listener!!.onListening()
        engine.listener!!.onPartialText("evet") // live text is not an answer and interrupts nothing
        engine.listener!!.onUserVoice()
        assertTrue(ui.heard.isEmpty())
        assertEquals(0, ui.interruptions)
        engine.finish(SpeechOutcome.Heard("evet", partialOnly = true))
        assertEquals(listOf("evet"), ui.heard)
        assertEquals(listOf(true), ui.partial) // judged by StepConfirmFlow: a partial yes never confirms
    }

    @Test
    fun answerTurnIsSilentOnProblemsAndCanBeClosed() {
        ready()
        assertTrue(coordinator.startAnswerTurn())
        engine.finish(SpeechOutcome.Failed(FailureReason.AUDIO))
        assertEquals(1, ui.nothingHeard)
        assertTrue(ui.notices.isEmpty())
        assertTrue(coordinator.startAnswerTurn())
        coordinator.stopAnswerTurn()
        assertEquals(1, engine.cancels)
        assertEquals(MicIndicator.CLOSED, ui.mic.last())
        assertTrue(ui.heard.isEmpty())
    }

    @Test
    fun anAnswerThatBeginsWithOurLastSyllableIsKept() {
        ready()
        engine.goesOn = true
        startQuestion("Helenim. Arayayım mı, mesaj mı yazayım?")
        now = 3_000
        coordinator.startTurn()
        assertEquals("the same turn goes on", 1, engine.starts)
        engine.listener!!.onPartialText("mesaj")
        engine.finish(SpeechOutcome.Heard("mesaj")) // a word of our own question
        assertEquals(listOf("mesaj"), ui.heard)
    }

    @Test
    fun anAnswerBegunJustBeforeTheEndIsKeptToo() {
        ready()
        engine.goesOn = true
        startQuestion("Helenim. Arayayım mı, mesaj mı yazayım?")
        now = 2_800
        engine.listener!!.onPartialText("mesaj")
        now = 3_000
        coordinator.startTurn()
        assertEquals(1, engine.starts)
        engine.finish(SpeechOutcome.Heard("mesaj yaz"))
        assertEquals(listOf("mesaj yaz"), ui.heard)
    }

    @Test
    fun theMicrophoneStaysOpenFromTheJobToTheAnswer() {
        ready()
        engine.goesOn = true
        startCommands()
        now = 4_000
        coordinator.startBargeInTurn { "Helenim. Arayayım mı, mesaj mı yazayım?" }
        now = 7_000
        coordinator.startTurn()
        engine.finish(SpeechOutcome.Heard("mesaj yaz"))
        assertEquals(1, engine.starts)
        assertEquals(listOf("mesaj yaz"), ui.heard)
    }

    @Test
    fun theEchoOfAShortResultIsNoCommand() {
        ready()
        engine.goesOn = true
        startCommands()
        now = 6_000
        coordinator.ourVoiceStarted()
        now = 6_900
        engine.listener!!.onPartialText("ayarlar uygulamasını")
        now = 7_200
        coordinator.startTurn()
        assertEquals("a fresh turn", 2, engine.starts)
        assertTrue(ui.heard.isEmpty())
    }

    @Test
    fun aLateEchoIsNeverTheYes() {
        ready()
        engine.goesOn = true
        startQuestion("Bunu yapacağım. Evet derseniz başlarım.")
        now = 3_000
        coordinator.startTurn()
        assertEquals("a fresh turn without our voice", 2, engine.starts)
        engine.finish(SpeechOutcome.Heard("evet"))
        assertEquals(listOf("evet"), ui.heard)
    }

    @Test
    fun theNextCommandRightAfterAShortResultIsKept() {
        ready()
        engine.goesOn = true
        startCommands()
        coordinator.ourVoiceStarted()
        now = 1_100
        coordinator.startTurn()
        now = 1_400
        engine.listener!!.onPartialText("feneri")
        engine.finish(SpeechOutcome.Heard("feneri kapat"))
        assertEquals(1, engine.starts)
        assertEquals(listOf("feneri kapat"), ui.heard)
    }

    @Test
    fun aLateEchoOfAShortResultIsDroppedAndListeningGoesOn() {
        ready()
        engine.goesOn = true
        startCommands()
        coordinator.ourVoiceStarted()
        now = 900
        coordinator.startTurn()
        now = 1_100
        engine.listener!!.onPartialText("ayarlar uygulamasını")
        engine.finish(SpeechOutcome.Heard("ayarlar uygulamasını"))
        assertTrue(ui.heard.isEmpty())
        assertEquals(2, engine.starts)
    }

    @Test
    fun withHeadphonesEverythingHeardIsTheUser() {
        ready()
        engine.goesOn = true
        headphones = true
        startQuestion("Evet mi, hayır mı?")
        now = 700
        engine.listener!!.onPartialText("evet")
        coordinator.startTurn()
        engine.finish(SpeechOutcome.Heard("evet"))
        assertEquals(listOf("evet"), ui.heard)
        assertEquals(1, engine.starts)
    }

    @Test
    fun aShortQuestionOrAHeardEchoOpensAFreshTurn() {
        ready()
        engine.goesOn = true
        startQuestion("Evet mi, hayır mı?")
        now = 1_000
        coordinator.startTurn()
        assertEquals(2, engine.starts)
        engine.finish(SpeechOutcome.NothingHeard)
        startQuestion("Ozan kişisini arayayım mı?")
        engine.listener!!.onPartialText("ozan kişisini")
        now = 9_000
        coordinator.startTurn()
        assertEquals(4, engine.starts)
    }

    @Test
    fun answerTurnNeverOpensWithoutPermission() {
        permission = false
        ready()
        assertFalse(coordinator.startAnswerTurn())
        assertEquals(0, engine.starts)
    }

    private class FakeEngine : SpeechEngine {
        var starts = 0
        var cancels = 0
        var listener: SpeechListener? = null
        val configs = mutableListOf<ListenConfig>()
        private val pendingChecks = ArrayDeque<(EngineAvailability) -> Unit>()

        override fun checkAvailability(onResult: (EngineAvailability) -> Unit) {
            pendingChecks += onResult
        }

        fun answerCheck(availability: EngineAvailability) = pendingChecks.removeFirst()(availability)

        override fun startListening(listener: SpeechListener, config: ListenConfig) {
            starts++
            configs += config
            this.listener = listener
        }

        fun finish(outcome: SpeechOutcome) = listener!!.onOutcome(outcome)

        var goesOn = false
        override fun speechOver() = goesOn

        override fun finishListening() = Unit

        override fun cancel() {
            cancels++
            listener?.onOutcome(SpeechOutcome.Cancelled)
        }

        override fun release() = Unit
    }

    private class RecordingUi : VoiceInputUi {
        val mic = mutableListOf<MicIndicator>()
        val heard = mutableListOf<String>()
        val partial = mutableListOf<Boolean>()
        val notices = mutableListOf<VoiceNotice>()
        var nothingHeard = 0
        var interruptions = 0
        override fun showMic(state: MicIndicator) { mic += state }
        override fun onHeard(text: String, partialOnly: Boolean) { heard += text; partial += partialOnly }
        override fun onNothingHeard() { nothingHeard++ }
        override fun onUserInterrupted() { interruptions++ }
        override fun showNotice(notice: VoiceNotice) { notices += notice }
        override fun openVoiceSetup() = Unit
    }
}
