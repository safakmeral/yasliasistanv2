package tr.yasliasistan.core.decision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
import tr.yasliasistan.core.context.PhraseBook
import tr.yasliasistan.core.dialog.DialogEvent
import tr.yasliasistan.core.llm.NoteStore
import tr.yasliasistan.core.llm.PlannedTask
import java.time.LocalDateTime

/** 27.12.2026: rules, talk and cloud together. The cloud is a script here; what it is asked is written down. */
class UnderstandingTest {
    private val apps = listOf(InstalledApp("YouTube", "com.google.android.youtube", "Main"))
    private val facts = object : PhoneFacts {
        override fun now(): LocalDateTime = LocalDateTime.of(2026, 12, 27, 15, 0)
        override fun battery(): PhoneFacts.Battery? = null
    }

    private class Store : NoteStore {
        var text: String? = null
        override fun load() = text
        override fun save(text: String) { this.text = text }
    }

    private val store = Store()
    private val asked = mutableListOf<String>()
    private var says: (String) -> Decision? = { null }
    private val planned = mutableListOf<String>()
    private var plan: Decision? = null
    private var answers: Decision? = null

    private val cloud = object : Interpreter {
        override fun answer(answer: Command, question: String): Decision? = answers.also { asked += question }
        override fun plan(command: Command): Decision? = plan.also { planned += command.raw }
    }
    private val none = object : ContactAccess {
        override fun isGranted() = true
        override fun book() = tr.yasliasistan.core.contacts.ContactBook.EMPTY
    }
    private val rules = RuleLayer(listOf(DailyRule(facts) { apps }, ClarificationRule(ClarificationEngine(ContactFinder(none), { apps }, TestClarifyPhrases))))
    private val context = ConversationContext(BothPhrases, clock = { 0L }, book = PhraseBook(store))
    private val c = DecisionCoordinator(DecisionEngine(rules, languageModel = { cmd -> asked += cmd.raw; says(cmd.raw) }), BothPhrases, context = context, cloud = cloud)
    private var id = 0

    private fun say(text: String, vararg others: String): DialogEvent = c.decideTraced(++id, text, alternatives = others.toList()).event

    /** Says it, and the job is started. */
    private fun does(text: String, vararg others: String): Action? = say(text, *others).let { c.takeAction(id) }

    private val runPlan = Decision.Act(Action.RunPlan(PlannedTask("Yapıyorum.", true, emptyList()), "x"), certain = true, readback = "?", announcement = "!")

    /** The user's own example: learned for the text size, used for the volume. */
    @Test
    fun whatTheCloudExplainedOnceIsKnownEverywhere() {
        says = { if ("fiske" in it) Decision.Means(null, Meant.AGAIN, learnable = true) else null }
        assertEquals(Action.OpenSystemScreen(SystemScreen.TEXT_SIZE, true), does("yazıları büyüt"))
        assertEquals(Action.OpenSystemScreen(SystemScreen.TEXT_SIZE, true), does("bi fiske daha"))
        assertEquals(listOf("bi fiske daha"), asked)
        assertEquals(Action.AdjustVolume(VolumeChange.DOWN, SoundTarget.MEDIA), does("medya sesini kıs"))
        assertEquals(Action.AdjustVolume(VolumeChange.DOWN, SoundTarget.MEDIA), does("bi fiske daha"))
        assertEquals("not asked again", 1, asked.size)
    }

    @Test
    fun anotherWayToSayACommandIsDoneAndLearned() {
        says = { Decision.Means("feneri aç", null, learnable = true) }
        assertEquals(DailyAction.Torch(true), does("şurayı bir aydınlatıver"))
        assertEquals(DailyAction.Torch(true), does("şurayı bir aydınlatıver"))
        assertEquals(1, asked.size)
        // "Yanlış anladın": it is not believed any longer.
        assertTrue((say("yanlış anladın") as DialogEvent.Replied).expectsAnswer)
        does("şurayı bir aydınlatıver")
        assertEquals(2, asked.size)
    }

    @Test
    fun withHiddenWordsNothingIsLearned() {
        says = { Decision.Means("feneri aç", null, learnable = false) }
        does("Ayşe gibi aydınlat")
        assertNull(store.text)
    }

    @Test
    fun aCommandThePhoneDoesNotKnowAfterAllGetsSteps() {
        says = { Decision.Means("duvar kağıdını değiştir", null, learnable = true) }
        plan = runPlan
        assertTrue(say("duvar kağıdını değiştir") is DialogEvent.Proceeding)
        assertEquals(listOf("duvar kağıdını değiştir"), planned)
    }

    /** Device, 27.12.2026: "klavye ayarlarının olduğu sayfayı aç" became "ayarları aç" and was even learned. */
    @Test
    fun aPageInsideTheSettingsIsNotTheirFrontPage() {
        says = { Decision.Means("ayarları aç", null, learnable = true) }
        plan = runPlan
        val settings = tr.yasliasistan.core.decision.InstalledApp("Ayarlar", "com.android.settings", "S")
        val withApps = RuleLayer(listOf(DailyRule(facts) { listOf(settings) }, tr.yasliasistan.core.decision.rules.OpenAppRule { listOf(settings) }))
        val d = DecisionCoordinator(DecisionEngine(withApps, languageModel = { cmd -> says(cmd.raw) }), BothPhrases, context = context, cloud = cloud)
        d.decideTraced(1, "klavye ayarlarının olduğu sayfayı aç")
        assertEquals(runPlan.action, d.takeAction(1))
        assertNull(store.text)
        // Learned by an earlier version: not believed either.
        val book = PhraseBook(store)
        assertTrue(book.learn(Command("klavye ayarlarının olduğu sayfayı aç"), tr.yasliasistan.core.context.Meaning.Same("Ayarlar uygulamasını aç")))
        assertNull(book.find(Command("klavye ayarlarının olduğu sayfayı aç")))
        store.text = null
        d.decideTraced(2, "şu ayarları bir açıver bakalım")
        assertEquals(Action.OpenApp(settings), d.takeAction(2))
    }

    /** Phone, 28.12.2026: "galeride en son çektiğim fotoğrafı aç" was once explained as "galeriyi aç"; the later rule knows it better. */
    @Test
    fun aLaterRuleGoesBeforeAnOldExplanation() {
        PhraseBook(store).learn(Command("galeride en son çektiğim fotoğrafı aç"), tr.yasliasistan.core.context.Meaning.Same("galeriyi aç"))
        assertEquals(DailyAction.ShowPhotos(latest = true), does("galeride en son çektiğim fotoğrafı aç"))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun oneMisunderstandingDoesNotEndTheTalkButATelevisionDoes() {
        assertTrue((say("abuk sabuk bir laf") as DialogEvent.Replied).followUp)
        assertTrue((say("başka abuk bir laf") as DialogEvent.Replied).followUp)
        assertFalse((say("yine abuk bir laf") as DialogEvent.Replied).followUp)
        say("feneri aç")
        assertTrue((say("abuk sabuk bir laf") as DialogEvent.Replied).followUp)
        says = { Decision.Means(null, Meant.NOT_FOR_ME, false) }
        assertTrue(say("ağlama değmez hayat bu gözyaşlarına") is DialogEvent.NotForMe)
    }

    @Test
    fun anAnswerNobodyExpectedIsReadByTheCloud() {
        assertTrue(c.decideTraced(++id, "kurtlar vadisi aç").event is DialogEvent.Proceeding)
        answers = Decision.Means(null, Meant.YES, false)
        assertEquals(DialogEvent.AnswerRead(7, true), c.decideAnswer(7, "ha gayret gari", "YouTube'da kurtlar vadisi açayım mı?").event)
        assertEquals(DailyAction.Play("kurtlar vadisi"), c.takeAction(id))
        // Reaching a person needs the user's own yes: the cloud's is not enough.
        c.decideTraced(++id, "0532 111 22 33 numarasını ara")
        assertEquals(DialogEvent.AnswerRead(8, null), c.decideAnswer(8, "ha gayret gari", "Arayayım mı?").event)
        answers = Decision.Means(null, Meant.NO, false)
        assertEquals(DialogEvent.AnswerRead(9, false), c.decideAnswer(9, "ne gerek var ya", "Arayayım mı?").event)
    }

    @Test
    fun aNewCommandInsteadOfAnAnswerIsDone() {
        c.decideTraced(++id, "kurtlar vadisi aç")
        assertTrue(c.decideAnswer(5, "hayır feneri aç", "Açayım mı?").event is DialogEvent.Proceeding)
        assertEquals(DailyAction.Torch(true), c.takeAction(5))
        assertTrue("the cloud was not needed", asked.isEmpty())
        // Another guess of the recognizer is a clear answer.
        assertEquals(DialogEvent.AnswerRead(6, true), c.decideAnswer(6, "ağaç", "Açayım mı?", listOf("aç")).event)
    }

    @Test
    fun whenTheOwnWayFailsTheCloudIsAskedButNeverForPeople() {
        plan = runPlan
        assertEquals(runPlan.action, c.rescue(DailyAction.SetSwitch(PhoneToggle.BLUETOOTH, true), "bluetooth aç"))
        assertNull(c.rescue(DailyAction.CallNumber("05321112233"), "ara"))
        // A button of the page in front: only looked for there, never by opening another app.
        assertEquals(true, c.rescue(DailyAction.Press(tr.yasliasistan.core.decision.ScreenDeed.FULL_SCREEN), "tam ekran yap")?.stays)
        val away = runPlan.action as Action.RunPlan
        plan = runPlan.copy(action = away.copy(plan = away.plan.copy(steps = listOf(tr.yasliasistan.core.llm.PlannedStep(tr.yasliasistan.core.action.ScreenAction.Home, "")))))
        assertNull(c.rescue(DailyAction.Press(tr.yasliasistan.core.decision.ScreenDeed.FULL_SCREEN), "tam ekran yap"))
        plan = runPlan
        assertNull(c.rescue(DailyAction.SetSwitch(PhoneToggle.AIRPLANE, true), "uçak modunu aç"))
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
        says = { Decision.Means("$it aç", null, false) }
        assertTrue(say("ağlama değmez hayat bu gözyaşlarına") is DialogEvent.NotForMe)
        assertTrue(say("müslüm gürses aç") is DialogEvent.Proceeding)
    }

    @Test
    fun aComplaintGetsAKindWordAndStaysOnThePhone() {
        for (s in listOf("ses tellerim ağrıyor", "başım çok ağrıyor", "başım dönüyor", "hastayım", "belim yine tutuldu", "kendimi iyi hissetmiyorum")) {
            assertTrue(s, (say(s) as DialogEvent.Replied).text.startsWith("Geçmiş olsun"))
        }
        assertTrue(asked.isEmpty())
        for (s in listOf("doktorumu ara", "ekranım dönüyor")) assertFalse(s, (say(s) as? DialogEvent.Replied)?.text.orEmpty().startsWith("Geçmiş"))
    }

    @Test
    fun whatItCanDoIsAnsweredHoweverItIsAsked() {
        for (q in listOf("bana neler yapabildiği söyle", "bana neler yapabildiğini söyle", "neler yapabilirsin", "ne yapabiliyorsun", "neler yaparsın")) {
            assertTrue(q, (say(q) as DialogEvent.Replied).text.contains("alarm", ignoreCase = true))
        }
        assertTrue((say("sen kimsin") as DialogEvent.Replied).text.contains("Levi"))
        assertTrue(asked.isEmpty())
    }
}
