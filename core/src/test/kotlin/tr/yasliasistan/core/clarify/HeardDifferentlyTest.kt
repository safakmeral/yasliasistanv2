package tr.yasliasistan.core.clarify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tr.yasliasistan.core.contacts.ContactBook
import tr.yasliasistan.core.contacts.ContactFinder
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.DecisionCoordinator
import tr.yasliasistan.core.decision.DecisionEngine
import tr.yasliasistan.core.decision.DecisionLayer
import tr.yasliasistan.core.decision.RuleLayer
import tr.yasliasistan.core.dialog.DialogEvent
import java.time.LocalDateTime

/** The recognizer's other guesses and misheard command words, before anything is asked of the cloud. */
class HeardDifferentlyTest {
    private val facts = object : PhoneFacts {
        override fun now() = LocalDateTime.of(2026, 12, 26, 14, 20)
        override fun battery(): PhoneFacts.Battery? = null
    }
    private var cloud = 0
    private val finder = ContactFinder(FakeAccess(true, ContactBook.of(People.all)))
    private val apps = listOf(Apps.settings, Apps.whatsapp)
    private val rules = RuleLayer(listOf(DailyRule(facts) { apps }, ClarificationRule(ClarificationEngine(finder, { apps }, TestClarifyPhrases, askText = true))))
    private val c = DecisionCoordinator(
        DecisionEngine(rules, languageModel = DecisionLayer { cloud++; Decision.CannotDo }), tr.yasliasistan.core.context.BothPhrases,
        context = tr.yasliasistan.core.context.ConversationContext(tr.yasliasistan.core.context.BothPhrases), repair = CommandRepair(finder::isNameWord),
    )
    private var id = 0

    private fun say(text: String, vararg others: String): Pair<Action?, DialogEvent> {
        val e = c.decideTraced(++id, text, alternatives = others.toList()).event
        return c.takeAction(id) to e
    }

    @Test
    fun theSecondGuessIsTakenWhenTheFirstMakesNoSense() {
        // Measured on the A15, 26.12.2026.
        assertEquals(DailyAction.CancelAlarm(20, 0), say("akşam 800'e kurduğun alarmı kapat", "akşam 8'e kurduğun alarmı kapat").first)
        assertEquals(DailyAction.SetAlarm(20, 0), say("akşam 8ize alarm kur", "akşam 8'e alarm kur").first)
        // A sure first guess is never given up for another one.
        assertEquals(DailyAction.Torch(true), say("feneri aç", "feneri kapat").first)
        assertEquals(0, cloud)
    }

    @Test
    fun aMisheardWordIsPutRight() {
        assertEquals(DailyAction.Torch(true), say("fenrei aç".replace("fenrei", "fenari")).first)
        assertEquals(DailyAction.Silence(true, vibrate = true), say("telefonu titreşme al").first)
        assertEquals(DailyAction.SetAlarm(20, 0), say("akşam 8'e alerm kur").first)
        assertEquals(0, cloud)
    }

    @Test
    fun namesNumbersAndOrdinarySentencesAreLeftAlone() {
        val repair = CommandRepair { it == "sema" }
        for (s in listOf("Ayşe", "televizyonu aç", "kapıyı kapat", "komşu geldi", "bugün çok yoruldum", "sema geldi", "torunum yarın geliyor", "20 lira ver"))
            assertNull(s, repair.repair(Command(s)))
    }

    @Test
    fun theAlarmJustSetIsTurnedOffWithoutItsHour() {
        say("akşam 8'e alarm kur")
        assertEquals(DailyAction.CancelAlarm(20, 0), say("onu iptal et").first)
        say("akşam 8'e alarm kur")
        assertEquals(DailyAction.CancelAlarm(20, 0), say("8 e kurduğun alarmı kapat").first)
        say("akşam 8'e alarm kur")
        assertEquals(DailyAction.CancelAlarm(7, 0), say("sabah 7 alarmını kapat").first)
        say("2 dakika sonra ilacımı hatırlat")
        assertEquals(DailyAction.CancelTimer, say("iptal et").first)
    }

    @Test
    fun aNewCommandIsNotTakenForTheAnswer() {
        // Heard on the A15: the first syllable was lost, then the next command answered the open question.
        assertEquals(DailyAction.SetAlarm(20, 0), say("şam 8'e alarm kur").first)
        say("saat 8'e alarm kur")
        assertEquals(DailyAction.CancelAlarm(20, 0), say("akşam 800'e kurduğun alarmı kapat", "akşam 8'e kurduğun alarmı kapat").first)
        assertEquals(0, cloud)
    }

    @Test
    fun theMessageMayComeAfterTheVerb() {
        val e = say("zeynep'e whatsapp'tan mesaj gönder merhaba de").second as DialogEvent.Understood
        assertEquals("Zeynep Örnek kişisine WhatsApp ile şunu göndereyim mi: \"Merhaba\"?", e.readback)
        assertEquals(0, cloud)
    }
}
