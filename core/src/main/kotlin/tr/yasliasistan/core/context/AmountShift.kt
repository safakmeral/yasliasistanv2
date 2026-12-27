package tr.yasliasistan.core.context

import tr.yasliasistan.core.clarify.CommandWords
import tr.yasliasistan.core.clarify.Daily
import tr.yasliasistan.core.clarify.DailyTexts
import tr.yasliasistan.core.clarify.TurkishTime
import tr.yasliasistan.core.decision.Action
import tr.yasliasistan.core.decision.Command
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.decision.Decision
import kotlin.math.abs
import kotlin.math.sign

/**
 * "Bi tık daha", "biraz uzat", "beş dakika daha", "azıcık erkene al" after a timer, a reminder or an alarm. How
 * much "a little" is depends on the job: a minute for a short timer, five for a longer one, ten for an alarm.
 */
internal object AmountShift {
    private val more = setOf("uzasin", "ileri", "ileriye", "gec", "gece", "sonra", "sonraya", "fazla")
    private val less = setOf("kisalsin", "erken", "erkene", "one", "once", "onceye", "geri", "geriye", "az")
    private val glue = setOf("sure", "sureyi", "suresi", "suresini", "zaman", "zamani", "zamanlayici", "zamanlayiciyi", "alarm", "alarmi", "hatirlatma", "hatirlatmayi", "dakika", "saat", "al", "cek", "olsun", "cok", "calsin", "caldir")

    private fun isMore(w: String) = w in more || CommandWords.isVerbOf(w, "uzat", "ertele", "ekle", "artir", "arttir")
    private fun isLess(w: String) = w in less || CommandWords.isVerbOf(w, "kisalt", "azalt", "eksilt", "dusur")

    /** A length already set and the one to go on with, for a [Relation] without any words of its own. */
    fun step(last: Action?, up: Boolean): Decision.Act? = when (last) {
        is DailyAction.StartTimer -> timer(if (up) little(last.seconds) else -little(last.seconds))
        is DailyAction.ExtendTimer -> timer(if (up) abs(last.by) else -abs(last.by))
        is DailyAction.SetAlarm -> alarm(last, if (up) ALARM_STEP else -ALARM_STEP)
        is DailyAction.MoveAlarm -> alarm(last.to, if (up) ALARM_STEP else -ALARM_STEP)
        else -> null
    }

    fun direction(last: Action?): Boolean? = when (last) {
        is DailyAction.StartTimer, is DailyAction.SetAlarm -> true
        is DailyAction.ExtendTimer -> last.by > 0
        is DailyAction.MoveAlarm -> shift(last.from, last.to) > 0
        else -> null
    }

    fun of(command: Command, last: Action?, soft: Set<String>): Decision.Act? {
        val direction = direction(last) ?: return null
        val t = Daily.joined(command).tokens
        if (t.size > MAX_WORDS) return null
        // "Bir beş dakika daha": this "bir" is no number.
        val spoken = t.mapIndexed { i, w -> if ((w == "bir" || w == "bi") && t.getOrNull(i + 1)?.let { it != "saat" && it != "dakika" && it != "bucuk" } == true) "" else w }
        val time = TurkishTime.parse(spoken)
        if (time != null && time.seconds == null) return null
        val used = time?.used.orEmpty()
        val words = spoken.filterIndexed { i, w -> i !in used && w.isNotEmpty() }
        val up = words.any { isMore(it) && it != "fazla" }
        val down = words.any { isLess(it) && it != "az" }
        val amount = spoken.any { it == "daha" || it == "tik" || it == "biraz" || it in soft || it in FollowUpCommands.amounts }
        if (words.any { !isMore(it) && !isLess(it) && it !in glue && it !in soft && it !in FollowUpCommands.amounts && it != "daha" && !Daily.isPolite(it) }) return null
        if (up && down) return null
        val by = time?.seconds
        return when {
            // "Beş dakika daha", "on dakika uzat". A bare "beş dakika" is no wish to change anything.
            by != null && by != 0 && (up || down || amount) -> if (last is DailyAction.StartTimer || last is DailyAction.ExtendTimer) timer(if (down) -by else by) else alarm(of(last) ?: return null, if (down) -by else by)
            time != null -> null
            up || down -> step(last, up)
            // "Bi tık daha": on in the same direction.
            amount && (spoken.any { it == "daha" || it == "tik" || it in soft }) -> step(last, direction)
            else -> null
        }
    }

    private fun of(last: Action?): DailyAction.SetAlarm? = last as? DailyAction.SetAlarm ?: (last as? DailyAction.MoveAlarm)?.to

    private fun little(seconds: Int) = when {
        seconds < 60 -> 10
        seconds < 10 * 60 -> 60
        seconds < 60 * 60 -> 5 * 60
        else -> 10 * 60
    }

    private fun timer(by: Int): Decision.Act? = if (by == 0 || abs(by) > DailyAction.StartTimer.MAX_SECONDS) null else DailyAction.ExtendTimer(by).let {
        Decision.Act(it, certain = true, readback = DailyTexts.confirmExtending(it), announcement = DailyTexts.extending(it))
    }

    private fun alarm(a: DailyAction.SetAlarm, seconds: Int): Decision.Act? {
        val minutes = (abs(seconds) / 60).coerceAtLeast(1) * seconds.sign
        val m = Math.floorMod(a.hour * 60 + a.minute + minutes, DAY)
        val next = a.copy(hour = m / 60, minute = m % 60)
        return if (next == a) null else AlarmShift.move(a, next)
    }

    /** Minutes from one alarm to the other, the shorter way round the clock. */
    private fun shift(from: DailyAction.SetAlarm, to: DailyAction.SetAlarm): Int {
        val d = Math.floorMod(to.hour * 60 + to.minute - from.hour * 60 - from.minute, DAY)
        return if (d > DAY / 2) d - DAY else d
    }

    private const val ALARM_STEP = 10 * 60
    private const val MAX_WORDS = 8
    private const val DAY = 24 * 60
}
