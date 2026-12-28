package tr.yasliasistan.core.clarify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.core.contacts.ContactMatch
import tr.yasliasistan.core.contacts.ContactMatcher
import tr.yasliasistan.core.contacts.ContactName

/** What was really said to the phone on 26.12.2026 (names changed where needed). */
class PersonByVoiceTest {
    private val ozan = ContactName("1", "Ozan")
    private val site = ContactName("2", "Ozan Site")
    private val helenim = ContactName("3", "Helenim")
    private val matcher = ContactMatcher.build(listOf(ozan, site, helenim, ContactName("4", "Ayşe"), ContactName("5", "Mustafa")))

    @Test
    fun theNameSavedExactlyAsSaidWins() {
        assertEquals(ContactMatch.One(ozan, true), matcher.match("Ozan"))
        assertEquals(ContactMatch.One(ozan, true), matcher.match("Ozan'ı ara"))
        assertEquals(ContactMatch.One(site, true), matcher.match("Ozan Site'yi"))
        assertEquals(ContactMatch.One(ozan, true), matcher.match("sadece Ozan diye kayıtlı olan"))
    }

    @Test
    fun aNameWithMyIsFoundInEveryForm() {
        for (said in listOf("Helenim'e", "helenime", "helenimi")) assertEquals(said, ContactMatch.One(helenim, true), matcher.match(said))
        for (said in listOf("Helen'e", "helene", "helenibe")) assertEquals(said, ContactMatch.One(helenim, false), matcher.match(said))
    }

    private fun bare(text: String) = MessageWords.splitBare(text, matcher::isNameWord) { matcher.match(it.joinToString(" ")) != ContactMatch.None }

    @Test
    fun aMessageWithoutItsVerbIsStillAMessage() {
        assertEquals("Merhaba", bare("helenibe merhaba")!!.text)
        assertEquals("Yarın geliyorum", bare("whatsapp'tan Helenim'e yarın geliyorum")!!.text)
        assertEquals(null, bare("Ayşe bugün çok güzeldi"))
        assertEquals(null, bare("Mustafa geldi"))
        assertEquals(null, bare("helenime whatsapp'tan"))
    }

    @Test
    fun theAnswerIsTheTextWithoutTheOrder() {
        assertEquals("Merhaba", MessageWords.answerText("merhaba yaz"))
        assertEquals("Geç kalacağım", MessageWords.answerText("geç kalacağım diye yaz"))
        assertEquals("İyi geceler", MessageWords.answerText("iyi geceler"))
        assertTrue(MessageWords.answerText("yaz").isNotEmpty())
    }
}
