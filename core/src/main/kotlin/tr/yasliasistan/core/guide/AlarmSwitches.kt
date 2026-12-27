package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/**
 * The switches of the clock app's alarm list, each with the hour of its row. Samsung's clock does not turn an
 * alarm off when asked by the standard call (it only opens the list), so the switch itself is touched. A row
 * is known by the hour written in it, never by its place.
 */
object AlarmSwitches {
    class Row(val switch: ScreenElement, val times: List<Pair<Int, Int>>) {
        val on: Boolean get() = switch.checked
        fun rings(hour: Int, minute: Int) = (hour to minute) in times
    }

    fun rows(screen: ScreenSnapshot): List<Row> {
        val switches = screen.elements.filter { it.enabled && it.checkable && (it.role == ElementRole.SWITCH || it.role == ElementRole.CHECKBOX) }
        return switches.map { s ->
            val own = timesIn(s.label)
            Row(s, own.ifEmpty { beside(s, screen).flatMap { timesIn(it.label) } })
        }
    }

    /** What stands in the same row: its middle is inside the row's, or the row's middle is inside it. */
    private fun beside(s: ScreenElement, screen: ScreenSnapshot): List<ScreenElement> {
        val near = screen.elements.filter { e ->
            e.id != s.id && e.windowId == s.windowId && e.label != null && e.bounds.height < s.bounds.height * MAX_ROW &&
                (s.bounds.centerY in e.bounds.top..e.bounds.bottom || e.bounds.centerY in s.bounds.top..s.bounds.bottom)
        }
        return near.sortedBy { kotlin.math.abs(it.bounds.centerY - s.bounds.centerY) }.take(MAX_BESIDE)
    }

    private val clock = Regex("(?<!\\d)(\\d{1,2})[:.](\\d{2})(?!\\d)")
    private val afternoon = setOf("os", "pm", "ogleden", "aksam")
    private val morning = setOf("oo", "am")

    /** "20:00", "ÖS 8:00", "8:00 PM". A 12-hour clock without a mark is taken as it stands. */
    internal fun timesIn(label: String?): List<Pair<Int, Int>> {
        if (label == null) return emptyList()
        val words = TurkishText.tokens(label)
        return clock.findAll(label).mapNotNull { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            val hour = when {
                h !in 1..12 -> h
                words.any { it in afternoon } -> h % 12 + 12
                words.any { it in morning } -> h % 12
                else -> h
            }
            if (hour in 0..23 && min in 0..59) hour to min else null
        }.toList()
    }

    private const val MAX_ROW = 9
    private const val MAX_BESIDE = 3
}

/**
 * Turns the alarm of [hour]:[minute] off; [hour] null = whichever alarm is on. Only a switch that is on is
 * touched: many old, switched-off alarms may stand above the wanted one, so the list is searched to its end.
 */
class AlarmOff(private val hour: Int?, private val minute: Int) : StepPlanner {
    /** An alarm of this hour was seen, but it is off already. */
    @Volatile
    var seenOff = false
        private set

    override fun plan(screen: ScreenSnapshot): ScreenAction? {
        val mine = AlarmSwitches.rows(screen).filter { r -> hour == null || r.rings(hour, minute) }
        mine.firstOrNull { it.on }?.let { return ScreenAction.Tap(ElementRef.of(it.switch)) }
        if (mine.isNotEmpty()) seenOff = true
        return null
    }
}
