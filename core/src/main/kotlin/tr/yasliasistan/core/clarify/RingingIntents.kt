package tr.yasliasistan.core.clarify

import tr.yasliasistan.core.asr.TurkishNumbers
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision

/**
 * What is said to an alarm or a timer that is ringing right now. "Alarmı kapat" then means this ringing; without this
 * the switch of the next alarm would be turned off and tomorrow nobody would be woken.
 */
internal object RingingIntents {
    private val filler = setOf("alarmi", "alarm", "alarmin", "zamanlayiciyi", "zamanlayici", "sayaci", "saati", "calar", "sesi", "sesini", "ses", "su", "sunu", "bunu", "bu", "o", "artik", "calan", "et", "yeter", "hemen", "lutfen", "tamam", "beni")
    private val stops = Regex("^(kapat|kapa|sustur|durdur|dur|sus|kes|sussun|dursun|kapansin|calmasin|tamam|yeter|uyandim|kalktim|uyanigim|kapatir|susturur|durdurur|kapatsana)$")
    private val later = Regex("\\bertele\\w*|\\bsonra (yine |tekrar )?(cal|uyandir|kaldir)\\w*|^(biraz|\\d+|az)( dakika| dk)? daha( uyu\\w*| yat\\w*| uyandir\\w*)?$|\\bdaha (uyuyacagim|uyuyayim|yatacagim|yatayim)")

    fun decide(tokens: List<String>, ringing: Boolean): Decision? {
        val t = tokens.filterNot(Daily::isPolite)
        if (t.isEmpty() || t.size > MAX_WORDS) return null
        val text = TurkishNumbers.toDigits(tokens).joinToString(" ")
        if (!ringing) return if (NOTHING.matches(t.joinToString(" "))) Decision.Say(DailyTexts.nothingRings()) else null
        if (later.containsMatchIn(text)) {
            val minutes = Regex("\\d+").find(text)?.value?.toIntOrNull()?.takeIf { it in 1..60 }
            return act(DailyAction.Ringing(snooze = minutes ?: 0))
        }
        return if (t.all { it in filler || stops.matches(it) } && t.any(stops::matches)) act(DailyAction.Ringing(snooze = null)) else null
    }

    private fun act(a: DailyAction.Ringing) = Daily.act(a, DailyTexts.ringing(a), DailyTexts.confirmRinging(a))

    private val NOTHING = Regex("^(calan )?alarmi (sustur|ertele)\\w*$|^(calan )?alarmi (ertele|sustur)$")
    private const val MAX_WORDS = 6
}
