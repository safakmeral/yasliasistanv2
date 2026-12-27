package tr.yasliasistan.core.context

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.decision.MediaKey
import tr.yasliasistan.core.decision.MessageChannel
import tr.yasliasistan.core.decision.PhoneToggle
import tr.yasliasistan.core.decision.SoundTarget
import tr.yasliasistan.core.decision.SystemScreen
import tr.yasliasistan.core.decision.VolumeChange
import tr.yasliasistan.core.llm.NoteStore
import tr.yasliasistan.core.masking.ContactName

/** 27.12.2026: short sentences that only make sense after the job before them. */
class FollowUpCommandsTest {
    private val louder = Action.AdjustVolume(VolumeChange.UP, SoundTarget.MEDIA)
    private val quieter = louder.copy(change = VolumeChange.DOWN)
    private val bigger = Action.OpenSystemScreen(SystemScreen.TEXT_SIZE, raise = true)
    private val smaller = bigger.copy(raise = false)

    private fun after(last: Action, said: String, soft: Set<String> = emptySet()) = FollowUpCommands.of(Command(said), last, soft)?.action

    @Test
    fun onceMoreGoesTheSameWayWhateverTheJobWas() {
        for (more in listOf("bi tık daha", "bir tık daha", "biraz daha", "azıcık daha", "biraz daha yap", "yetmedi", "yetmedi biraz daha", "daha", "devam et", "hala duyamıyorum")) {
            assertEquals(more, louder, after(louder, more))
            assertEquals(more, quieter, after(quieter, more))
            assertEquals(more, bigger, after(bigger, more))
            assertEquals(more, smaller, after(smaller, more))
        }
    }

    @Test
    fun aDirectionIsAboutTheThingChangedLast() {
        assertEquals(bigger, after(smaller, "bi tık büyüt"))
        assertEquals(bigger, after(bigger, "biraz daha büyüt"))
        assertEquals(smaller, after(bigger, "biraz küçült"))
        assertEquals(louder, after(louder, "bi tık daha yükselt"))
        assertEquals(quieter, after(louder, "biraz kıs"))
        assertEquals(louder, after(DailyAction.SetVolumeLevel(40), "biraz daha aç"))
        val alarmSound = Action.AdjustVolume(VolumeChange.UP, SoundTarget.ALARM)
        assertEquals(alarmSound, after(alarmSound, "bir tık daha aç"))
        val light = Action.OpenSystemScreen(SystemScreen.BRIGHTNESS, raise = false)
        assertEquals(light.copy(raise = true), after(light, "biraz aç"))
        // A song was started: it is about how loud it is.
        assertEquals(louder, after(DailyAction.Play("neşet ertaş"), "biraz daha aç"))
    }

    @Test
    fun complaintsTurnItRound() {
        assertEquals(smaller, after(bigger, "çok oldu"))
        assertEquals(smaller, after(bigger, "çok büyük oldu"))
        assertEquals(bigger, after(bigger, "hala küçük"))
        assertEquals(louder, after(quieter, "çok kısık oldu"))
        assertEquals(quieter, after(louder, "fazla oldu"))
    }

    @Test
    fun takingBack() {
        for (stop in listOf("iptal et", "iptal", "kapat", "onu iptal et", "vazgeçtim", "onu sil")) {
            assertEquals(stop, DailyAction.CancelAlarm(20, 0), after(DailyAction.SetAlarm(20, 0), stop))
            assertEquals(stop, DailyAction.CancelTimer, after(DailyAction.StartTimer(720), stop))
        }
        assertEquals(DailyAction.Torch(false), after(DailyAction.Torch(true), "kapat"))
        assertEquals(DailyAction.Torch(true), after(DailyAction.Torch(false), "tekrar aç"))
        assertEquals(DailyAction.PressMedia(MediaKey.PAUSE), after(DailyAction.Play("neşet ertaş"), "kapat"))
        assertEquals(DailyAction.SetSwitch(PhoneToggle.LOCATION, false), after(DailyAction.SetSwitch(PhoneToggle.LOCATION, true), "geri al"))
        assertEquals(DailyAction.Restore(tr.yasliasistan.core.decision.Restorable.TEXT_SIZE), after(bigger, "eski haline getir"))
        assertEquals(smaller, after(bigger, "geri al"))
    }

    @Test
    fun onlyAJobThatCanBeTakenBackGetsTheStopWords() {
        assertTrue(FollowUpCommands.takesBack(Command("iptal et"), DailyAction.StartTimer(720)))
        assertTrue(FollowUpCommands.takesBack(Command("durdur"), DailyAction.Play("neşet ertaş")))
        assertFalse(FollowUpCommands.takesBack(Command("dur"), DailyAction.StartTimer(720)))
        assertFalse(FollowUpCommands.takesBack(Command("kapat"), louder))
        assertFalse(FollowUpCommands.takesBack(Command("kapat"), null))
        assertFalse(FollowUpCommands.takesBack(Command("alarmı kapat"), DailyAction.StartTimer(720)))
    }

    @Test
    fun sentencesWithASubjectOfTheirOwnAreLeftAlone() {
        for (said in listOf("feneri aç", "müslüm gürses aç", "biraz daha anlat", "annemi ara", "saat kaç", "teşekkürler", "tamam", "evet", "ses tellerim ağrıyor", "bir daha ara")) {
            assertNull(said, after(bigger, said))
        }
        assertNull(FollowUpCommands.of(Command("bir tık daha"), null))
    }

    @Test
    fun aLittleMoreTime() {
        val twelve = DailyAction.StartTimer(720)
        for ((said, by) in listOf(
            "bi tık daha" to 300, "biraz daha" to 300, "biraz uzat" to 300, "bi gıdım daha" to 300, "süreyi biraz uzat" to 300, "beş dakika daha" to 300, "bir beş dakika daha" to 300, "on dakika uzat" to 600,
            "iki dakika daha ekle" to 120, "biraz kısalt" to -300, "3 dakika azalt" to -180, "çok oldu" to -300,
        )) assertEquals(said, DailyAction.ExtendTimer(by), after(twelve, said))
        assertEquals(DailyAction.ExtendTimer(60), after(DailyAction.StartTimer(180), "bi tık daha"))
        assertEquals(DailyAction.ExtendTimer(-120), after(DailyAction.ExtendTimer(-120), "biraz daha"))
        assertEquals(DailyAction.CancelTimer, after(DailyAction.ExtendTimer(300), "iptal et"))
        val seven = DailyAction.SetAlarm(7, 0)
        fun moved(h: Int, m: Int) = DailyAction.MoveAlarm(seven, DailyAction.SetAlarm(h, m))
        assertEquals(moved(7, 10), after(seven, "bir tık daha"))
        assertEquals(moved(7, 10), after(seven, "biraz daha geç olsun"))
        assertEquals(moved(6, 50), after(seven, "azıcık erkene al"))
        assertEquals(moved(7, 5), after(seven, "beş dakika daha ileri al"))
        assertEquals(DailyAction.MoveAlarm(DailyAction.SetAlarm(6, 50), DailyAction.SetAlarm(6, 40)), after(moved(6, 50), "biraz daha"))
        // Words for other things, and words that change nothing.
        for (said in listOf("tamam", "olsun", "devam et", "yap", "beş dakika", "biraz kıs", "saat kaç", "bir alarm daha kur", "teşekkürler", "sesi biraz aç")) assertNull(said, after(seven, said))
        for (said in listOf("tamam", "devam", "biraz büyüt", "bir de beş dakikalık kur")) assertNull(said, after(twelve, said))
    }

    @Test
    fun aPageGoesOnTheSameWay() {
        val down = DailyAction.ScrollPage(true)
        for (said in listOf("biraz daha", "bi tık daha", "daha aşağı", "devam et", "biraz daha aşağı")) assertEquals(said, down, after(down, said))
        assertEquals(DailyAction.ScrollPage(false), after(down, "biraz yukarı"))
        assertEquals(DailyAction.ScrollPage(false), after(DailyAction.ScrollPage(false), "bir tık daha"))
        assertNull(after(down, "biraz büyüt"))
        assertNull(after(down, "sesi biraz aç"))
    }

    @Test
    fun anUnknownWordOfAmountIsKnownByItsPlace() {
        assertEquals(bigger, after(smaller, "bi zerre daha büyüt"))
        assertEquals(quieter, after(louder, "bir fiske daha kıs"))
        assertNull(after(louder, "bir şarkı daha aç"))
        assertNull(after(louder, "bir zerre daha"))
    }

    @Test
    fun stopIsForWhateverPlays() {
        var plays = true
        val c = ConversationContext(TestExplainPhrases, soundOn = { plays })
        for (said in listOf("durdur", "dur", "kapat", "sus", "kapatır mısın", "durdur şunu")) assertTrue(said, c.stopsSound(Command(said)))
        for (said in listOf("kapan", "vazgeç", "tamam teşekkürler", "feneri kapat", "alarmı durdur")) assertFalse(said, c.stopsSound(Command(said)))
        plays = false
        assertFalse(c.stopsSound(Command("durdur")))
    }

    @Test
    fun oddAnswersAreRememberedOnlyWhenTheyMeanOneThing() {
        val store = Store()
        val book = PhraseBook(store)
        assertTrue(book.learnAnswer(Command("fıstık gibi"), yes = true))
        book.learn(Command("telefon çok bağırıyor"), Meaning.Same("sesi kıs"))
        assertEquals(true, PhraseBook(store).answer(Command("Fıstık gibi!")))
        assertFalse(book.learnAnswer(Command("fıstık gibi"), yes = false)) // once so, once so: nothing is certain
        assertNull(book.answer(Command("fıstık gibi")))
        for (said in listOf("kapalı kalsın", "annemi ara", "evet", "onu", "saat 5", "biraz daha", "ben şimdi ne diyeyim sana")) assertFalse(said, book.learnAnswer(Command(said), yes = true))
    }

    @Test
    fun oneMoreAlarmBesideTheFirst() {
        val eight = DailyAction.SetAlarm(20, 0)
        fun next(said: String, last: Action = eight) = AlarmShift.of(Command(said), last)?.action
        assertEquals(DailyAction.SetAlarm(21, 0), next("bir tane de dokuza kur"))
        assertEquals(DailyAction.SetAlarm(21, 0), next("dokuza da kur"))
        assertEquals(DailyAction.StartTimer(300), next("bir de beş dakikalık kur", DailyAction.StartTimer(720)))
        assertEquals(DailyAction.MoveAlarm(eight, DailyAction.SetAlarm(21, 0)), next("bir saat sonraya al"))
    }

    // --- Messages --------------------------------------------------------------------------------

    private val ayse = ContactName("1", "Ayşe Yılmaz")
    private val whatsApp = MessageChannel.WhatsApp(InstalledApp("WhatsApp", "com.whatsapp", "Main"))
    private val sent = Action.MessageContact(ayse, whatsApp, "Yola çıktım")

    @Test
    fun oneMoreMessageGoesToTheSamePerson() {
        for ((said, text) in listOf(
            "şunu da yaz yarın geliyorum" to "Yarın geliyorum", "bir de yarın geliyorum yaz" to "Yarın geliyorum",
            "bunu da yaz: Ekmek al" to "Ekmek al", "ayrıca seni seviyorum diye yaz" to "Seni seviyorum",
        )) {
            val d = MessageFollowUp.of(Command(said), sent) as Decision.Act
            assertEquals(said, sent.copy(text = text), d.action)
            assertTrue(d.readback!!, d.readback!!.contains("Ayşe Yılmaz") && d.readback!!.contains(text))
        }
        assertTrue(MessageFollowUp.of(Command("bir şey daha yaz"), sent) is Decision.Ask)
        assertNull(MessageFollowUp.of(Command("bir de Mehmet'e selam yaz"), sent))
        assertNull(MessageFollowUp.of(Command("bir de feneri aç"), sent))
        assertNull(MessageFollowUp.of(Command("şunu da yaz yarın geliyorum"), louder))
    }

    @Test
    fun theSameWordsToSomebodyElse() {
        assertEquals("Mehmet'e WhatsApp'tan Yola çıktım diye mesaj yaz", MessageFollowUp.toAnother(Command("aynısını Mehmet'e de gönder"), sent)?.raw)
        assertNull(MessageFollowUp.toAnother(Command("aynısını gönder"), sent))
    }

    // --- Learning --------------------------------------------------------------------------------

    private class Store : NoteStore {
        var text: String? = null
        override fun load() = text
        override fun save(text: String) { this.text = text }
    }

    @Test
    fun aWordOfAmountLearnedForTheTextIsKnownForTheSoundToo() {
        val store = Store()
        val book = PhraseBook(store)
        assertNull(after(bigger, "fiske daha büyüt", book.softWords()))
        assertTrue(book.learn(Command("fiske daha büyüt"), Meaning.Related(Relation.AGAIN)))
        val later = PhraseBook(store) // the app was closed meanwhile
        assertEquals(louder, after(quieter, "bi fiske aç", later.softWords()))
        assertEquals(quieter, after(quieter, "bi fiske daha", later.softWords()))
    }

    @Test
    fun aWholePhraseIsLearnedAndForgottenAgain() {
        val book = PhraseBook(Store())
        book.learn(Command("şöyle bir coştur bakalım"), Meaning.Related(Relation.AGAIN))
        book.learn(Command("telefon çok bağırıyor"), Meaning.Same("sesi kıs"))
        assertEquals(Meaning.Related(Relation.AGAIN), book.find(Command("bakalım bir coştur şöyle")))
        assertEquals(Meaning.Same("sesi kıs"), book.find(Command("Telefon çok bağırıyor ya")))
        assertTrue(book.forgetLast())
        assertNull(book.find(Command("telefon çok bağırıyor")))
        assertFalse(book.forgetLast())
    }

    @Test
    fun whatIsTrueOnlyTodayIsNotLearned() {
        val book = PhraseBook(Store())
        assertFalse(book.learn(Command("onu da büyüt"), Meaning.Same("yazıları büyüt")))
        assertFalse(book.learn(Command("evet"), Meaning.Related(Relation.AGAIN)))
        assertFalse(book.learn(Command("saat 5'e bişi yap"), Meaning.Same("saat 5'e alarm kur")))
    }

    @Test
    fun theTalkKeepsNoMessageTexts() {
        val log = TalkLog({ 0L }, 1000)
        log.said("Ayşe'ye annem hastanede diye yaz")
        log.reword(Decision.Act(sent, true, "?", "!"))
        log.done("Mesajı gönderdim.")
        log.said("şunu da yaz")
        assertEquals(listOf(TalkLog.Exchange("Ayşe Yılmaz kişisine WhatsApp mesajı yaz", "Mesajı gönderdim.")), log.before())
    }
}
