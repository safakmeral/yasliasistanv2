package tr.yasliasistan.core.clarify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import tr.yasliasistan.core.contacts.ContactBook
import tr.yasliasistan.core.contacts.ContactFinder
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.decision.InstalledApp
import java.io.File
import java.time.LocalDateTime
import javax.xml.parsers.DocumentBuilderFactory

/** B6: the text on an example or lesson card is the command it gives, so the rules must know every one. */
class ScreenSentencesTest {
    private val apps = listOf(Apps.settings, InstalledApp("Kamera", "cam", "C"), InstalledApp("Saat", "clk", "K"))
    private val facts = object : PhoneFacts {
        override fun now() = LocalDateTime.of(2026, 12, 25, 14, 20)
        override fun battery() = PhoneFacts.Battery(50, false)
    }
    private val jobs = listOf(
        DailyRule(facts) { apps },
        ClarificationRule(ClarificationEngine(ContactFinder(FakeAccess(true, ContactBook.of(People.all))), { apps }, TestClarifyPhrases)),
    )

    private fun sentences(prefix: String): List<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("../app/src/main/res/values/strings_ui.xml"))
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) as Element }.filter { it.getAttribute("name").startsWith(prefix) }.map { it.textContent }
    }

    @Test
    fun everyExampleCardIsAKnownJob() {
        val cards = sentences("example_")
        assertEquals(6, cards.size)
        cards.forEach { text ->
            val answer = jobs.firstNotNullOfOrNull { it.apply(Command(text)) }
            assertTrue("$text -> $answer", answer is Decision.Say || (answer is Decision.Act && answer.certain))
        }
    }

    @Test
    fun everyLessonCardOpensALesson() {
        val cards = sentences("lesson_")
        assertEquals(11, cards.size)
        cards.forEach { text ->
            val answer = TeachRule(jobs).apply(Command(text))
            val known = when (val action = (answer as? Decision.Act)?.action) {
                is DailyAction.Teach -> action.task != null || action.topic != null
                is Action.OpenSystemScreen -> action.guide // these pages have had their own guide since G-42
                else -> false
            }
            assertTrue("$text -> $answer", known)
        }
    }
}
