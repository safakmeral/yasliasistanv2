package tr.yasliasistan.core.context

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision

/** What is read aloud or written down for the user never goes along with the next question. */
class TalkLogTest {
    private fun after(said: String, action: DailyAction, answer: String): TalkLog.Exchange {
        val log = TalkLog({ 0L }, 1_000)
        log.said(said)
        log.reword(Decision.Act(action, certain = true, readback = "?", announcement = "!"))
        log.done(answer)
        log.said("sonraki soru")
        return log.before().single()
    }

    @Test
    fun privateAnswersStayOnThePhone() {
        val secret = "tahlil sonucum"
        listOf(
            after("bildirimlerimi oku", DailyAction.ReadScreen(notifications = true), "Ayşe: $secret"),
            after("not al $secret", DailyAction.Note(DailyAction.Note.Deed.ADD, false, listOf(secret)), "Yazdım: $secret"),
            after("notlarımı oku", DailyAction.Note(DailyAction.Note.Deed.READ, false), secret),
            after("$secret sokak 5", DailyAction.GoHome("$secret sokak 5", remember = true), "$secret yolu ekranda."),
        ).forEach { assertFalse(it.said + it.done, secret in it.said || secret in it.done.orEmpty()) }
    }

    @Test
    fun otherAnswersAreRemembered() =
        assertEquals("Dolar 51 lira.", after("dolar kaç lira", DailyAction.LookUp("dolar kaç lira"), "Dolar 51 lira.").done)
}
