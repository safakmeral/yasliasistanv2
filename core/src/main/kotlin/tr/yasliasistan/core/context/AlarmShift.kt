package tr.yasliasistan.core.context

import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.clarify.TurkishTime
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision

/**
 * B4: "bir saat sonraya al", "yarım saat öne çek", "sekize al" right after an alarm was set. The
 * clock app cannot change an alarm from outside, so a new one is set and the user is told that the
 * old one stays.
 */
internal object AlarmShift {
    private val verbs = listOf("al", "cek", "ertele", "kaydir", "degistir", "yap", "olsun", "ayarla")
    private val glue = setOf("onu", "alarmi", "alarm", "bir", "saat", "dakika", "yarim", "sonraya", "sonra", "once", "onceye", "oncesine", "one", "ileri", "geri", "geriye", "ileriye", "lutfen", "bunu", "o", "zaman", "misin", "daha", "erkene", "gece")

    fun of(command: Command, last: Action?): Decision.Act? {
        val alarm = last as? DailyAction.SetAlarm ?: return null
        val t = command.tokens
        if (t.size > MAX_WORDS || t.none { w -> verbs.any { w == it || w.startsWith(it) && w.length <= it.length + 4 } }) return null
        val time = TurkishTime.parse(t, bareHour = true) ?: return null
        if (t.withIndex().any { (i, w) -> i !in time.used && w !in glue && verbs.none(w::startsWith) }) return null
        val seconds = time.seconds
        val minutes = when {
            seconds != null -> {
                val earlier = t.any { it.startsWith("once") || it == "one" || it.startsWith("geri") || it == "erkene" }
                alarm.hour * 60 + alarm.minute + (if (earlier) -seconds else seconds) / 60
            }
            time.hour != null -> {
                // "Sekize al": the part of the day of the alarm just set.
                val hour = if (time.ambiguous) listOf(time.hour % 12, time.hour % 12 + 12).minBy { kotlin.math.abs(it - alarm.hour) } else time.hour
                hour * 60 + time.minute
            }
            else -> return null
        }
        val m = Math.floorMod(minutes, DAY)
        val next = alarm.copy(hour = m / 60, minute = m % 60)
        return Decision.Act(next, certain = true, readback = DailyTexts.confirmAlarm(next), announcement = DailyTexts.shifted(next))
    }

    private const val MAX_WORDS = 7
    private const val DAY = 24 * 60
}
