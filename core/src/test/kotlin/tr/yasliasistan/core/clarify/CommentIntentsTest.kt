package tr.yasliasistan.core.clarify

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import tr.yasliasistan.core.risk.Risk
import tr.yasliasistan.core.risk.RiskClassifier

class CommentIntentsTest {
    private fun text(said: String): String? = when (val d = CommentIntents.decide(Command(said))) {
        is Decision.Act -> (d.action as DailyAction.WriteComment).text
        is Decision.Ask -> "?"
        else -> null
    }

    @Test
    fun `the words of the comment are taken out of the sentence`() {
        val want = "Çok güzel olmuş"
        for (s in listOf(
            "bu videoya yorum yaz: çok güzel olmuş", "Bu videoya yorum yaz çok güzel olmuş", "bu videoya çok güzel olmuş diye yorum yaz", "videoya çok güzel olmuş diye bir yorum yap",
            "yorumlara çok güzel olmuş yaz", "yoruma çok güzel olmuş yazar mısın", "yorum olarak çok güzel olmuş yaz", "çok güzel olmuş diye yorum at", "bu videonun altına çok güzel olmuş diye yorum bırak",
            "youtube'da bu videoya yorum yazar mısın çok güzel olmuş",
        )) assertEquals(s, want, text(s))
        assertEquals("Eline sağlık, harika!".trimEnd('!'), text("yorum yaz: eline sağlık, harika!"))
    }

    @Test
    fun `without words it is asked what to write`() {
        for (s in listOf("bu videoya yorum yaz", "yorum yapmak istiyorum", "yorum yazar mısın", "videoya bir yorum yaz lütfen")) assertEquals(s, "?", text(s))
        val ask = CommentIntents.decide(Command("yorum yaz")) as Decision.Ask
        assertEquals("Maşallah", ((ask.pending.answer(Command("maşallah yaz")) as Decision.Act).action as DailyAction.WriteComment).text)
        assertEquals(Daily.CANCELLED, ask.pending.answer(Command("vazgeçtim")))
    }

    @Test
    fun `other sentences with comments are not this`() {
        for (s in listOf("yorumları aç", "yorumları oku", "nasıl yorum yazılır", "yorum yazma", "Ayşe'ye mesaj yaz yorum yapma", "bu konuda yorumun ne", "yorumları göster")) assertNull(s, text(s))
    }

    @Test
    fun `it is public, so it is asked first`() {
        assertEquals(Risk.MEDIUM, RiskClassifier.DEFAULT.assess(DailyAction.WriteComment("x")))
        assertFalse("güzel" in DailyAction.WriteComment("güzel").toString())
    }
}
