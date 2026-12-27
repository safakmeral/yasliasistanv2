package tr.yasliasistan.core.context

import tr.yasliasistan.core.clarify.CommandWords
import tr.yasliasistan.core.clarify.Daily
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.clarify.TurkishTime
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision

/**
 * B4: "bir saat sonraya al", "yarım saat öne çek", "sekize al" right after an alarm was set. The
 * clock app cannot change an alarm from outside, so a new one is set and the old one is switched off.
 */
internal object AlarmShift {
    private val verbs = listOf("al", "cek", "ertele", "kaydir", "degistir", "yap", "olsun", "ayarla")
    private val glue = setOf("onu", "alarmi", "alarm", "bir", "saat", "dakika", "yarim", "sonraya", "sonra", "once", "onceye", "oncesine", "one", "ileri", "geri", "geriye", "ileriye", "lutfen", "bunu", "o", "zaman", "misin", "daha", "erkene", "gece")

    fun of(command: Command, before: Action?): Decision.Act? {
        // An alarm moved, a timer made longer: what holds now is meant.
        val last = when (before) {
            is DailyAction.MoveAlarm -> before.to
            is DailyAction.ExtendTimer -> DailyAction.StartTimer(kotlin.math.abs(before.by))
            else -> before
        }
        cancel(command, last)?.let { return it }
        another(command, last)?.let { return it }
        val alarm = last as? DailyAction.SetAlarm ?: return null
        val t = Daily.joined(command).tokens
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
        return if (next == alarm) null else move(alarm, next)
    }

    fun move(from: DailyAction.SetAlarm, to: DailyAction.SetAlarm) =
        DailyAction.MoveAlarm(from, to).let { Decision.Act(it, certain = true, readback = DailyTexts.confirmMoving(it), announcement = DailyTexts.moving(it)) }

    /** "Bir tane de dokuza kur", "dokuza da kur", "bir de beş dakikalık": one more of the same kind; the first stays. */
    private fun another(command: Command, last: Action?): Decision.Act? {
        if (last !is DailyAction.SetAlarm && last !is DailyAction.StartTimer) return null
        val t = Daily.joined(command).tokens
        val one = t.any { it == "bir" || it == "bi" } && t.any { it == "de" || it == "da" || it == "tane" || it == "daha" }
        val too = t.zipWithNext().any { (a, b) -> (b == "da" || b == "de") && a != "bir" && a != "bi" } && t.any { CommandWords.isVerbOf(it, "kur", "ekle", "koy", "ayarla") }
        if (t.size > MAX_WORDS || !(one || too)) return null
        // "Bir tane de dokuza": this "bir" is no hour.
        val spoken = t.mapIndexed { i, w -> if ((w == "bir" || w == "bi") && t.getOrNull(i + 1) in setOf("tane", "de", "da", "daha")) "" else w }
        val time = TurkishTime.parse(spoken, bareHour = true) ?: return null
        if (spoken.withIndex().any { (i, w) -> w.isNotEmpty() && i !in time.used && w !in anotherWords && !w.startsWith("alarm") && !w.startsWith("zamanlayici") && !CommandWords.isVerbOf(w, "kur", "ekle", "koy", "ayarla", "yap") }) return null
        val seconds = time.seconds
        if (seconds != null) {
            if (last !is DailyAction.StartTimer || seconds !in 1..DailyAction.StartTimer.MAX_SECONDS) return null
            return DailyAction.StartTimer(seconds).let { Decision.Act(it, certain = true, readback = DailyTexts.confirmTimer(it), announcement = DailyTexts.timer(it)) }
        }
        if (last !is DailyAction.SetAlarm) return null
        val said = time.hour ?: return null
        val hour = if (time.ambiguous) listOf(said % 12, said % 12 + 12).minBy { kotlin.math.abs(it - last.hour) } else said
        return last.copy(hour = hour, minute = time.minute, label = null).let { Decision.Act(it, certain = true, readback = DailyTexts.confirmAlarm(it), announcement = DailyTexts.alarm(it)) }
    }

    private val anotherWords = setOf("bir", "bi", "de", "da", "tane", "daha", "saat", "lutfen", "sunu", "onu", "icin", "ayrica", "misin", "bana", "olsun")

    /** "Onu iptal et", "alarmı kapat", "vazgeçtim kapat" right after it was set: that one is meant, no hour is needed. */
    private fun cancel(command: Command, last: Action?): Decision.Act? {
        val t = Daily.joined(command).tokens
        if (t.size > MAX_WORDS || t.none { CommandWords.isVerbOf(it, "kapat", "iptal", "sil") || it == "kapa" }) return null
        // "8'e kurduğun alarmı kapat": the hour of the alarm just set tells which eight is meant.
        val time = TurkishTime.parse(t, bareHour = true)?.takeIf { it.hour != null }
        if (time != null) {
            val same = last is DailyAction.SetAlarm && time.minute == last.minute && (if (time.ambiguous) time.hour!! % 12 == last.hour % 12 else time.hour == last.hour)
            if (!same) return null
        }
        if (t.withIndex().any { (i, w) -> i !in time?.used.orEmpty() && w !in cancelWords && !CommandWords.isVerbOf(w, "kapat", "iptal", "sil", "et") }) return null
        return when (last) {
            is DailyAction.SetAlarm -> if (t.any { it.startsWith("zaman") }) null else DailyAction.CancelAlarm(last.hour, last.minute).let {
                Decision.Act(it, certain = true, readback = DailyTexts.confirmCancelAlarm(it), announcement = DailyTexts.cancelAlarm(it))
            }
            is DailyAction.StartTimer -> Decision.Act(DailyAction.CancelTimer, certain = true, readback = DailyTexts.confirmCancelTimer(), announcement = DailyTexts.cancelTimer())
            else -> null
        }
    }

    private val cancelWords = setOf(
        "onu", "bunu", "o", "bu", "son", "simdi", "az", "once", "demin", "kurdugun", "kurdugum", "alarmi", "alarm", "hatirlatmayi", "hatirlaticiyi", "zamanlayiciyi", "zamanlayici",
        "saat", "saati", "olan", "lutfen", "geri", "vazgectim", "kapa", "misin", "misiniz", "tamam", "sen", "bana",
    )

    private const val MAX_WORDS = 7
    private const val DAY = 24 * 60
}
