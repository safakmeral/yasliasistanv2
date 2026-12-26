package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/**
 * A step about a value the user sets by hand: the field is marked and the value on the screen is
 * watched; the guide goes on by itself once it is right, and comes back when it is wrong again.
 */
interface ValueStep : StepPlanner {
    fun find(screen: ScreenSnapshot): ScreenElement?
    fun reached(screen: ScreenSnapshot): Boolean
    fun sentence(screen: ScreenSnapshot): String

    override fun plan(screen: ScreenSnapshot): ScreenAction? = null
}

/** Hour, minute and (on 12-hour phones) the half of the day in the alarm page of any clock app. */
class TimeField(private val part: Part, private val hour: Int, private val minute: Int) : ValueStep {
    enum class Part { HALF, HOUR, MINUTE }

    override fun find(screen: ScreenSnapshot): ScreenElement? = when (part) {
        Part.HALF -> halfNow(screen)
        Part.HOUR -> fields(screen)?.first
        Part.MINUTE -> fields(screen)?.second
    }

    override fun reached(screen: ScreenSnapshot): Boolean {
        val e = find(screen) ?: return false
        return when (part) {
            Part.HALF -> isAfternoon(e) == (hour >= 12)
            Part.HOUR -> number(e) == wantedHour(screen)
            Part.MINUTE -> number(e) == minute
        }
    }

    override fun sentence(screen: ScreenSnapshot): String {
        if (part == Part.HALF) return if (hour >= 12) "Bu kutuyu ÖS, yani öğleden sonra yapın." else "Bu kutuyu ÖÖ, yani öğleden önce yapın."
        val wanted = "%02d".format(if (part == Part.HOUR) wantedHour(screen) else minute)
        val typed = find(screen)?.editable == true
        val name = if (part == Part.HOUR) "Saat" else "Dakika"
        return if (typed) "$name kutusuna dokunun ve $wanted yazın." else "$name kutusunu $wanted yapın."
    }

    private fun wantedHour(screen: ScreenSnapshot): Int = if (halfNow(screen) == null) hour else if (hour % 12 == 0) 12 else hour % 12

    /** The two number boxes side by side: by the developer's names, else the first two number fields of one row. */
    private fun fields(screen: ScreenSnapshot): Pair<ScreenElement, ScreenElement>? {
        fun byId(vararg parts: String) = screen.elements.firstOrNull { e -> number(e) != null && parts.any { p -> e.viewId?.substringAfterLast('/')?.contains(p) == true } }
        val h = byId("material_hour_tv", "hour_input", "hours")
        val m = byId("material_minute_tv", "minute_input", "minutes")
        if (h != null && m != null && h !== m) return h to m
        val numbers = screen.elements.filter { it.editable && number(it) != null }.sortedBy { it.bounds.left }
        for (a in numbers) {
            val b = numbers.firstOrNull { it !== a && it.bounds.left >= a.bounds.right - SLACK && it.bounds.top < a.bounds.bottom && a.bounds.top < it.bounds.bottom }
            if (b != null) return a to b
        }
        return null
    }

    private fun number(e: ScreenElement): Int? = NUMBER.find(e.label.orEmpty().trim())?.groupValues?.get(1)?.toIntOrNull()

    private fun halfOf(e: ScreenElement): Boolean? = when (e.label?.substringBefore(',')?.let { TurkishText.normalize(it).trim() }) {
        "oo", "am" -> false
        "os", "pm" -> true
        else -> null
    }

    private fun isAfternoon(e: ScreenElement) = halfOf(e) == true

    /** The half chosen now: the checked one, or the middle one of a wheel (its box can be typed into). */
    private fun halfNow(screen: ScreenSnapshot): ScreenElement? {
        val all = screen.elements.filter { halfOf(it) != null }
        return all.firstOrNull { it.checked || it.selected } ?: all.firstOrNull { it.editable } ?: all.singleOrNull()
    }

    private companion object {
        val NUMBER = Regex("^(\\d{1,2})(?!\\d)")
        const val SLACK = 40
    }
}
