package tr.yasliasistan.core.clarify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.contacts.ContactBook
import tr.yasliasistan.core.contacts.ContactFinder
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.InstalledApp
import tr.yasliasistan.core.decision.PhoneMove
import tr.yasliasistan.core.decision.PhoneToggle
import tr.yasliasistan.core.decision.SystemScreen
import tr.yasliasistan.core.decision.TeachTopic
import tr.yasliasistan.core.decision.rules.OpenAppRule
import java.time.LocalDateTime

/** B3: which sentences open the teaching mode, and for what. */
class TeachRuleTest {
    private val apps = listOf(Apps.settings, Apps.whatsapp, InstalledApp("Kamera", "cam", "C"), InstalledApp("Saat", "clk", "K"))
    private val facts = object : PhoneFacts {
        override fun now() = LocalDateTime.of(2026, 12, 25, 14, 20)
        override fun battery(): PhoneFacts.Battery? = null
    }
    private val jobs = listOf(
        DailyRule(facts) { apps },
        ClarificationRule(ClarificationEngine(ContactFinder(FakeAccess(true, ContactBook.of(People.all))), { apps }, TestClarifyPhrases)),
        OpenAppRule { apps },
    )
    private val rule = TeachRule(jobs)

    private fun teach(text: String): DailyAction.Teach {
        val d = rule.apply(Command(text))
        assertTrue("$text -> $d", d is Decision.Act && d.certain && d.action is DailyAction.Teach)
        return (d as Decision.Act).action as DailyAction.Teach
    }

    /** B5: "öğret" right after the assistant got stuck means that job; without one it asks. */
    @Test
    fun ogretAloneTakesTheJobThatGotStuck() {
        val after = TeachRule(jobs) { "ekran koruyucuyu değiştir" }.apply(Command("öğret")) as Decision.Act
        assertEquals(DailyAction.Teach(goal = "ekran koruyucuyu değiştir"), after.action)
        assertTrue(rule.apply(Command("öğret")) is Decision.Ask)
    }

    @Test
    fun jobsAreTaughtNotDone() {
        val wanted = mapOf(
            "alarm kurmayı öğret" to DailyAction.SetAlarm(7, 0),
            "Bana alarm kurmayı öğretir misin" to DailyAction.SetAlarm(7, 0),
            "alarm nasıl kurulur öğret" to DailyAction.SetAlarm(7, 0),
            "alarmın nasıl kurulduğunu öğret" to DailyAction.SetAlarm(7, 0),
            "alarm kurmayı öğrenmek istiyorum" to DailyAction.SetAlarm(7, 0),
            "alarm kurmayı öyret" to DailyAction.SetAlarm(7, 0),
            "sabah sekize alarm kurmayı öğret" to DailyAction.SetAlarm(8, 0),
            "alarmlarımı görmeyi öğret" to DailyAction.ShowAlarms,
            "10 dakikalık zamanlayıcı kurmayı öğret" to DailyAction.StartTimer(600),
            "zamanlayıcı kurmayı öğret" to DailyAction.StartTimer(600),
            "feneri açmayı öğret" to DailyAction.Torch(true),
            "fener kapatmayı öğretir misiniz" to DailyAction.Torch(false),
            "bluetooth açmayı öğret" to DailyAction.SetSwitch(PhoneToggle.BLUETOOTH, true),
            "wifi nasıl açılır öğret" to DailyAction.SetSwitch(PhoneToggle.WIFI, true),
            "interneti açmayı öğret" to DailyAction.SetSwitch(PhoneToggle.WIFI, true),
            "karanlık modu ben yapayım açmayı öğret" to DailyAction.SetSwitch(PhoneToggle.DARK_MODE, true),
            "bluetooth öğret" to DailyAction.SetSwitch(PhoneToggle.BLUETOOTH, true),
            "ekran döndürmeyi öğret" to DailyAction.SetSwitch(PhoneToggle.ROTATION, true),
            "telefonu sessize almayı öğret" to DailyAction.Silence(true),
            "ekran görüntüsü almayı öğret" to DailyAction.Move(PhoneMove.SCREENSHOT),
            "kamerayı açmayı öğret" to DailyAction.OpenCamera(),
            "rehbere kişi eklemeyi öğret" to DailyAction.AddContact(null, null),
            "cevapsız aramalarıma bakmayı öğret" to DailyAction.ShowCalls,
        )
        val wrong = wanted.mapNotNull { (text, action) -> teach(text).let { if (it.task == action) null else "$text -> $it" } }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun generalLessons() {
        val wanted = mapOf(
            "arama yapmayı öğret" to TeachTopic.CALL,
            "Ayşe'yi aramayı öğret" to TeachTopic.CALL,
            "telefon etmeyi öğret" to TeachTopic.CALL,
            "mesaj yazmayı öğret" to TeachTopic.MESSAGE,
            "Ayşe'ye mesaj göndermeyi öğret" to TeachTopic.MESSAGE,
            "whatsapptan mesaj atmayı öğret" to TeachTopic.WHATSAPP,
            "internette arama yapmayı öğret" to TeachTopic.WEB_SEARCH,
            "youtubeda video aramayı öğret" to TeachTopic.YOUTUBE_SEARCH,
            "haritada yer bulmayı öğret" to TeachTopic.MAP_SEARCH,
        )
        val wrong = wanted.mapNotNull { (text, topic) -> teach(text).let { if (it.topic == topic) null else "$text -> $it" } }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun settingsScreensKeepTheirOwnGuide() {
        for (text in listOf("yazıyı büyütmeyi öğret", "yazı boyutunu büyütmeyi bana öğretir misin")) {
            val a = (rule.apply(Command(text)) as Decision.Act).action
            assertEquals(text, Action.OpenSystemScreen(SystemScreen.TEXT_SIZE, true, guide = true), a)
        }
    }

    @Test
    fun aloneItAsksWhat() {
        for (text in listOf("öğret", "Bana öğret", "öğretir misin", "ben yapayım")) {
            val ask = rule.apply(Command(text)) as Decision.Ask
            assertEquals("Neyi öğretmemi istersiniz?", ask.text)
            assertEquals(DailyAction.SetAlarm(7, 0), ((ask.pending.answer(Command("alarm kurmayı")) as Decision.Act).action as DailyAction.Teach).task)
            assertEquals(Daily.CANCELLED, ask.pending.answer(Command("hayır")))
        }
    }

    @Test
    fun unknownJobKeepsTheUsersWords() {
        assertEquals("klavye dilini değiştir", teach("klavye dilini değiştirmeyi öğret").goal)
    }

    @Test
    fun otherSentencesDoNotOpenTheMode() {
        for (text in listOf(
            "hava nasıl", "saat kaç", "alarm kur", "öğretmenimi ara", "öğretmeni ara", "nasılsın", "bildirimleri göster", "fotoğrafları göster",
            "ne yapayım", "Ayşe'ye yaz bana örgü öğret", "yazı boyutunu göster", "bluetooth nasıl açılır", "bana yolu göster",
        )) assertNull(text, rule.apply(Command(text)))
    }
}
