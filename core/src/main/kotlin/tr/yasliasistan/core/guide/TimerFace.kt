package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText
import kotlin.math.abs

/**
 * What a clock app's timer page shows (28.12.2026). "5 dakika ekledim" was said while the old timer went on counting:
 * some clock apps swallow a cancel that a new timer follows at once, and some keep several timers side by side. So the
 * time that is left is read from the page itself, before and after.
 */
object TimerFace {
    private val words = Regex("(?:(\\d{1,2}) ?(?:saat|sa|hours?|hr?)\\b ?,?)? ?(?:(\\d{1,3}) ?(?:dakika|dk|minutes?|min)\\b ?,?)? ?(?:(\\d{1,2}) ?(?:saniye|sn|seconds?|sec)\\b)")
    private val digits = Regex("(?<![\\d:.])(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})(?![\\d:.])")

    /** The lengths [label] tells, in seconds. Words first: next to them "02:34" is the hour it rings at. */
    fun lengths(label: String): List<Int> {
        val text = TurkishText.normalize(label)
        val spoken = words.findAll(text).map { sum(it.groupValues) }.toList()
        return spoken.ifEmpty { digits.findAll(label).map { sum(it.groupValues) }.toList() }
    }

    private fun sum(g: List<String>) = (g[1].toIntOrNull() ?: 0) * 3600 + (g[2].toIntOrNull() ?: 0) * 60 + (g[3].toIntOrNull() ?: 0)

    /** The element that shows about [left] seconds. */
    fun find(screen: ScreenSnapshot, left: Int): ScreenElement? =
        shown(screen).filter { (_, s) -> abs(s - left) <= SLACK_S }.minByOrNull { (_, s) -> abs(s - left) }?.first

    /**
     * Every running time on the page. The clock of the status bar does not belong to the app, and the wheels of the
     * page where a timer is set show a length too: what runs has a button to end it.
     */
    private fun shown(screen: ScreenSnapshot): List<Pair<ScreenElement, Int>> =
        if (CancelTimer.buttons(screen).isEmpty()) emptyList() else screen.elements.filter { it.packageName != SYSTEM }.flatMap { e -> e.label?.let(::lengths).orEmpty().map { e to it } }

    /** The one timer that runs, when it is the only one; null = none or several. */
    fun only(screen: ScreenSnapshot): Int? {
        if (CancelTimer.buttons(screen).size != 1) return null
        return shown(screen).map { it.second }.distinct().singleOrNull()
    }

    private const val SYSTEM = "com.android.systemui"
    const val SLACK_S = 4
}

/** Presses the cancel button of the timer with [left] seconds to go; null [left] = of the timer that is shown. */
class CancelTimer(private val left: () -> Int?) : StepPlanner {
    override fun plan(screen: ScreenSnapshot): ScreenAction? {
        val buttons = buttons(screen)
        val wanted = left() ?: return buttons.firstOrNull()?.let { ScreenAction.Tap(ElementRef.of(it)) }
        val face = TimerFace.find(screen, wanted) ?: return null
        val middle = (face.bounds.top + face.bounds.bottom) / 2
        return buttons.minByOrNull { abs((it.bounds.top + it.bounds.bottom) / 2 - middle) }?.let { ScreenAction.Tap(ElementRef.of(it)) }
    }

    companion object {
        private val names = LabelTap(listOf("İptal et", "İptal", "Sıfırla", "Sil", "Kapat", "Cancel", "Reset", "Dismiss", "Delete"))

        fun buttons(screen: ScreenSnapshot): List<ScreenElement> = screen.elements.filter(names::tappable)
    }
}

/**
 * Is satisfied when the page [holds]; until then the step waits. [steadyMs]: it has to stay so for that long, because
 * between two pages there is a moment that shows nothing at all.
 */
class SeenOnPage(private val steadyMs: Long = 0, private val clock: () -> Long = { System.nanoTime() / 1_000_000 }, private val holds: (ScreenSnapshot) -> Boolean) : StepPlanner {
    private var since: Long? = null

    override fun plan(screen: ScreenSnapshot): ScreenAction? {
        if (!holds(screen)) { since = null; return null }
        val from = since ?: clock().also { since = it }
        return if (clock() - from >= steadyMs) ScreenAction.Wait(1) else null
    }
}
