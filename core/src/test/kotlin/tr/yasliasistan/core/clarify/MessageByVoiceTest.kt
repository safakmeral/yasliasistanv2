package tr.yasliasistan.core.clarify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.contacts.ContactBook
import tr.yasliasistan.core.contacts.ContactFinder
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.DecisionCoordinator
import tr.yasliasistan.core.decision.DecisionEngine
import tr.yasliasistan.core.decision.MessageChannel
import tr.yasliasistan.core.decision.RuleLayer
import tr.yasliasistan.core.decision.rules.OpenAppRule
import tr.yasliasistan.core.dialog.DialogEvent
import tr.yasliasistan.core.contacts.ContactName

/** The user never has to type or start over: whatever is missing is asked for (user test, 26.12.2026). */
class MessageByVoiceTest {
    private val helenim = ContactName("3", "Helenim")
    private val ozan = ContactName("1", "Ozan")
    private val people = listOf(ozan, ContactName("2", "Ozan Site"), helenim, ContactName("5", "Zeynep Örnek"))
    private var now = 0L
    private val apps = listOf(Apps.settings, Apps.whatsapp)
    private val engine = ClarificationEngine(ContactFinder(FakeAccess(true, ContactBook.of(people))), { apps }, TestClarifyPhrases, askText = true, clock = { now })
    private val c = DecisionCoordinator(DecisionEngine(RuleLayer(listOf(ClarificationRule(engine), OpenAppRule { apps }))), TestDecisionPhrases)
    private val wa = MessageChannel.WhatsApp(Apps.whatsapp)
    private var id = 0

    private fun say(text: String): DialogEvent = c.decide(++id, text)
    private fun asked(e: DialogEvent) = (e as DialogEvent.Replied).also { assertTrue(it.text, it.expectsAnswer) }.text
    private fun ready(e: DialogEvent, a: Action) {
        assertTrue(e.toString(), e is DialogEvent.Understood) // always read back first
        assertEquals(a, c.takeAction(id))
    }

    @Test
    fun saidInOneSentence() {
        for (s in listOf("WhatsApp'tan Helenim'e merhaba yaz", "whatsapptan helenime merhaba yaz", "whatsapp'tan helenime merhaba", "helenime whatsapp'tan merhaba yaz", "Helenim'e WhatsApp'tan merhaba de yaz")) {
            val e = say(s)
            assertTrue("$s -> $e", e is DialogEvent.Understood)
            val a = c.takeAction(id) as Action.MessageContact
            assertEquals(s, helenim, a.contact)
            assertEquals(s, wa, a.channel)
            assertTrue(s, a.text!!.startsWith("Merhaba"))
        }
    }

    @Test
    fun withoutTheAppItIsAsked() {
        assertEquals("WHICH_APP:Mesajlar|WhatsApp", asked(say("helenime merhaba yaz")))
        ready(say("WhatsApp"), Action.MessageContact(helenim, wa, "Merhaba"))
        assertEquals("WHICH_APP:Mesajlar|WhatsApp", asked(say("helenibe merhaba")))
    }

    @Test
    fun theMissingTextIsAskedAndNeverLeftToTheUser() {
        for (s in listOf("helenime whatsapp'tan mesaj yaz", "helenime whatsapp'tan", "whatsapp'tan helenime")) {
            assertEquals(s, DailyTexts.askMessageText(), asked(say(s)))
            ready(say("akşam geliyorum"), Action.MessageContact(helenim, wa, "Akşam geliyorum"))
        }
    }

    @Test
    fun everythingAskedOneByOne() {
        assertEquals("WHOM_MSG?", asked(say("whatsapp'tan mesaj yaz")))
        assertEquals(DailyTexts.askMessageText(), asked(say("Helenim'e")))
        ready(say("merhaba yaz"), Action.MessageContact(helenim, wa, "Merhaba"))
    }

    @Test
    fun theExactNameIsCalledWithoutAQuestion() = ready(say("Ozan'ı ara"), Action.CallContact(ozan))

    @Test
    fun aBareNameGoesOnWithTheUnfinishedJobOrIsAsked() {
        asked(say("birini ara"))
        c.reset() // the question was not heard; "Hey yardımcı" again
        ready(say("Ozan"), Action.CallContact(ozan))

        now += 10 * 60_000L
        assertEquals(DailyTexts.callOrMessage("Ozan"), asked(say("Ozan")))
        ready(say("ara"), Action.CallContact(ozan))
        asked(say("Ozan"))
        assertEquals("WHICH_APP:Mesajlar|WhatsApp", asked(say("mesaj yaz")))
    }

    @Test
    fun otherSentencesAreNotTakenForMessages() {
        for (s in listOf("Zeynep saat kaçta gelecek", "ayarları aç", "Ozan nerede")) {
            val e = say(s)
            assertTrue("$s -> $e", c.takeAction(id) !is Action.MessageContact && "WHICH_APP" !in e.toString())
        }
    }
}
