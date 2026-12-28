package tr.yasliasistan.core.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.clarify.ClarificationEngine
import tr.yasliasistan.core.clarify.ClarificationRule
import tr.yasliasistan.core.clarify.DailyRule
import tr.yasliasistan.core.clarify.PhoneFacts
import tr.yasliasistan.core.clarify.TestClarifyPhrases
import tr.yasliasistan.core.contacts.ContactAccess
import tr.yasliasistan.core.contacts.ContactFinder
import tr.yasliasistan.core.context.BothPhrases
import tr.yasliasistan.core.context.ConversationContext
import tr.yasliasistan.core.dialog.DialogEvent
import java.time.LocalDateTime

/** 27.12.2026: rules and talk together, without the internet. */
class UnderstandingTest {
    private val apps = listOf(InstalledApp("YouTube", "com.google.android.youtube", "Main"))
    private val facts = object : PhoneFacts {
        override fun now(): LocalDateTime = LocalDateTime.of(2026, 12, 27, 15, 0)
        override fun battery(): PhoneFacts.Battery? = null
    }

    private val none = object : ContactAccess {
        override fun isGranted() = true
        override fun book() = tr.yasliasistan.core.contacts.ContactBook.EMPTY
    }
    private val rules = RuleLayer(listOf(DailyRule(facts) { apps }, ClarificationRule(ClarificationEngine(ContactFinder(none), { apps }, TestClarifyPhrases))))
    private val context = ConversationContext(BothPhrases, clock = { 0L })
    private val c = DecisionCoordinator(DecisionEngine(rules), BothPhrases, context = context)
    private var id = 0

    private fun say(text: String, vararg others: String): DialogEvent = c.decideTraced(++id, text, alternatives = others.toList()).event

    /** Says it, and the job is started. */
    private fun does(text: String, vararg others: String): Action? = say(text, *others).let { c.takeAction(id) }

    @Test
    fun oneMisunderstandingDoesNotEndTheTalkButATelevisionDoes() {
        assertTrue((say("abuk sabuk bir laf") as DialogEvent.Replied).followUp)
        assertTrue((say("başka abuk bir laf") as DialogEvent.Replied).followUp)
        assertFalse((say("yine abuk bir laf") as DialogEvent.Replied).followUp)
        say("feneri aç")
        assertTrue((say("abuk sabuk bir laf") as DialogEvent.Replied).followUp)
    }

    @Test
    fun anAnswerNobodyExpectedStaysOpen() {
        assertTrue(c.decideTraced(++id, "kurtlar vadisi aç").event is DialogEvent.Proceeding)
        assertEquals(DialogEvent.AnswerRead(7, null), c.decideAnswer(7, "ha gayret gari", "YouTube'da kurtlar vadisi açayım mı?").event)
        assertEquals(DailyAction.Play("kurtlar vadisi"), c.takeAction(id))
    }

    @Test
    fun aNewCommandInsteadOfAnAnswerIsDone() {
        c.decideTraced(++id, "kurtlar vadisi aç")
        assertTrue(c.decideAnswer(5, "hayır feneri aç", "Açayım mı?").event is DialogEvent.Proceeding)
        assertEquals(DailyAction.Torch(true), c.takeAction(5))
        // Another guess of the recognizer is a clear answer.
        assertEquals(DialogEvent.AnswerRead(6, true), c.decideAnswer(6, "ağaç", "Açayım mı?", listOf("aç")).event)
    }

    /** A3: "ilacımı" came as "şey yap elizcimi" in the first guess. */
    @Test
    fun theReminderIsNamedByTheGuessThatMakesSense() {
        assertEquals(DailyAction.StartTimer(120, "ilacımı"), does("iki dakika sonra şey yap elizcimi hatırlat", "iki dakika sonra ilacımı hatırlat"))
        assertEquals(DailyAction.StartTimer(120, "elizcimi"), does("iki dakika sonra şey yap elizcimi hatırlat"))
        assertEquals(DailyAction.StartTimer(120, "Selma'ya uğramayı"), does("iki dakika sonra Selma'ya uğramayı hatırlat"))
    }

    @Test
    fun playingIsStoppedAndSkipped() {
        assertEquals(DailyAction.PressMedia(MediaKey.PAUSE), does("şarkıyı durdur"))
        assertEquals(DailyAction.PressMedia(MediaKey.PAUSE), does("müziği kapat"))
        assertEquals(DailyAction.PressMedia(MediaKey.NEXT), does("sıradaki şarkıya geç"))
        assertEquals(DailyAction.PressMedia(MediaKey.PLAY), does("video devam etsin"))
        assertEquals(Action.AdjustVolume(VolumeChange.DOWN, SoundTarget.MEDIA), does("müziğin sesini kıs"))
    }

    @Test
    fun whatPlaysIsStoppedAlsoAfterAnotherJob() {
        does("neşet ertaş çal")
        assertEquals(Action.AdjustVolume(VolumeChange.DOWN, SoundTarget.MEDIA), does("bi tık kıs"))
        assertTrue(c.takesBack("durdur"))
        assertEquals(DailyAction.PressMedia(MediaKey.PAUSE), does("durdur"))
        assertFalse("nothing plays any more", c.takesBack("durdur"))
    }

    @Test
    fun aLineOfTheSongStartsNoOtherSong() {
        assertEquals(DailyAction.Play("neşet ertaş"), does("neşet ertaş çal"))
        assertTrue(say("müslüm gürses aç") is DialogEvent.Proceeding)
    }

    @Test
    fun aComplaintGetsAKindWordAndStaysOnThePhone() {
        for (s in listOf("ses tellerim ağrıyor", "başım çok ağrıyor", "başım dönüyor", "hastayım", "belim yine tutuldu", "kendimi iyi hissetmiyorum")) {
            assertTrue(s, (say(s) as DialogEvent.Replied).text.startsWith("Geçmiş olsun"))
        }
        for (s in listOf("doktorumu ara", "ekranım dönüyor")) assertFalse(s, (say(s) as? DialogEvent.Replied)?.text.orEmpty().startsWith("Geçmiş"))
    }

    @Test
    fun whatItCanDoIsAnsweredHoweverItIsAsked() {
        for (q in listOf("bana neler yapabildiği söyle", "bana neler yapabildiğini söyle", "neler yapabilirsin", "ne yapabiliyorsun", "neler yaparsın")) {
            assertTrue(q, (say(q) as DialogEvent.Replied).text.contains("alarm", ignoreCase = true))
        }
        assertTrue((say("sen kimsin") as DialogEvent.Replied).text.contains("Levi"))
    }
}
