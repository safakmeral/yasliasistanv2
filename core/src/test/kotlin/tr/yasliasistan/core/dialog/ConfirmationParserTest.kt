package tr.yasliasistan.core.dialog

import org.junit.Assert.assertEquals
import org.junit.Test
import tr.yasliasistan.core.dialog.ConfirmationParser.Answer

class ConfirmationParserTest {

    private fun check(expected: Answer, vararg inputs: String) {
        for (input in inputs) assertEquals("input='$input'", expected, ConfirmationParser.parse(input))
    }

    /** V-12: only the explicit words "evet" / "onaylıyorum" (and "onayla") are a full yes. */
    @Test
    fun yesWords() = check(
        Answer.YES,
        "evet", "Evet.", "EVET", "evet evet", "onaylıyorum", "Onaylıyorum!", "onayla",
        "evet lütfen", "İyi, evet",
    )

    /** Natural assents; a yes everywhere except for the most serious steps. */
    @Test
    fun softYesWords() = check(
        Answer.SOFT_YES, "tamam", "olur", "peki", "Tamam.", "olur olur", "tamam lütfen", "tabii", "tabii ki", "aynen öyle", "elbette", "hadi yap", "yap", "olsun bakalım", "iyi olur", "kesinlikle", "he", "doğru",
    )

    @Test
    fun noWords() = check(
        Answer.NO,
        "hayır", "Hayır.", "HAYIR", "hayir", "vazgeç", "vazgec", "Vazgeçtim", "istemiyorum",
        "iptal", "yapma", "yok", "dur", "olmaz", "değil", "yanlış", "yapmayın", "yapmasın", "açma", "boş ver", "gerek yok", "kalsın",
    )

    /** 27.12.2026: people drag their words out and answer with a sound. */
    @Test
    fun soundsAndDrawnOutWords() {
        check(Answer.YES, "evettt", "eveeet", "eeeveeet")
        check(
            Answer.SOFT_YES, "heeee", "hee", "hee hee", "he he", "hı hı", "hıhı", "hıı hıı", "Hı-hı.", "ı-hı", "ıhı", "ıhıhı", "mhm", "hım hım", "tamaaam", "oluuur", "tabiii", "he ya", "he valla",
            "hay hay", "niye olmasın", "olmaz mı", "ha tamam", "aa olur", "he canım", "peekii", "elbette",
        )
        check(Answer.NO, "cık", "cık cık", "cıkcık", "Cık cık cık.", "ı ıh", "ıh ıh", "ııh", "ı-ıh", "yooo", "yoo", "hayıııır", "yook", "cık istemem", "asla", "sonra", "şimdi değil")
        check(Answer.UNCLEAR, "hı", "hımm", "hmm", "ı", "ııı", "ee", "ha", "haha", "valla")
        ask("Uygulamadan çıkayım mı?", Answer.YES, "çık")
    }

    @Test
    fun noWinsOverYes() = check(
        Answer.NO,
        "evet, yok hayır", "tamam vazgeç", "hayır evet", "tamam ama hayır", "evet değil", "olur mu hiç, olmaz",
    )

    /** A yes with a "but" or with other words is not an explicit answer. */
    @Test
    fun unclear() = check(
        Answer.UNCLEAR,
        "", "   ", "bilmiyorum", "ne dedin", "evetten önce", "peki nasıl", "tamam ama", "evet ama bekle ki",
        "onay", "peki ne yapıyorsun", "tamam hatırladım", "o", "bu", "aç", "feneri aç",
    )

    private fun ask(question: String, expected: Answer, vararg answers: String) {
        for (a in answers) assertEquals("$question / $a", expected, ConfirmationParser.parse(a, question))
    }

    /** 27.12.2026: "Kurtlar Vadisi açayım mı?" was answered with "aç" and asked again. */
    @Test
    fun theQuestionsOwnVerbIsAYes() {
        ask("YouTube'da kurtlar vadisi açayım mı?", Answer.YES, "aç", "Aç.", "hadi aç", "aç lütfen", "açabilirsin", "aç bakalım", "tamam aç", "açar mısın")
        ask("Ayşe kişisini arayayım mı?", Answer.YES, "ara", "ara hadi", "arayabilirsin")
        ask("Ayşe kişisine WhatsApp ile şunu göndereyim mi: \"Geliyorum\"?", Answer.YES, "gönder")
        ask("Alarmı kapatayım mı?", Answer.YES, "kapat")
        ask("YouTube'da kurtlar vadisi açayım mı?", Answer.NO, "açma", "açmasın", "hayır açma")
        ask("Ayşe kişisini arayayım mı?", Answer.NO, "arama")
        // Another job, or our own words coming back: no answer.
        ask("YouTube'da kurtlar vadisi açayım mı?", Answer.UNCLEAR, "feneri aç", "açayım", "müslüm gürses aç", "kapat")
    }

    @Test
    fun whatIsWantedInsteadIsFound() {
        assertEquals("feneri aç", ConfirmationParser.insteadOf("hayır feneri aç"))
        assertEquals("müslüm gürses aç", ConfirmationParser.insteadOf("yok onun yerine müslüm gürses aç"))
        assertEquals(null, ConfirmationParser.insteadOf("hayır"))
        assertEquals(null, ConfirmationParser.insteadOf("hayır istemiyorum"))
    }
}
