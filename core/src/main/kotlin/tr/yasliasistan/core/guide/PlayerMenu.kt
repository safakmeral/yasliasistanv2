package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.decision.DailyAction
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/**
 * The speed and the picture quality of the video in front, by its player's own menu: the buttons are brought out, the
 * menu on the picture is opened, then the row and the value. Everything is found by its name, in Turkish or English.
 */
class PlayerMenu(private val wish: DailyAction.SetPlayer) {
    /** On the picture itself: the page under it has a "Diğer işlemler" of its own. */
    val menu = StepPlanner { s ->
        val bar = PlayBar.find(s)?.first?.bounds
        s.elements.filter { e -> e.clickable && e.packageName != SYSTEM && MENU.containsMatchIn(name(e)) && (bar == null || e.bounds.centerY in bar.top - bar.width..bar.bottom) }
            .minByOrNull { it.bounds.top }?.let(::tap)
    }

    val row = StepPlanner { s ->
        val want = if (wish.speed != null) SPEED else QUALITY
        s.elements.firstOrNull { it.clickable && want.containsMatchIn(name(it)) }?.let(::tap)
    }

    /** Planned [turns] times: a value without a button of its own is reached with the small steps beside the bar. */
    val value = StepPlanner { s -> if (wish.speed != null) speed(s, wish.speed) else s.elements.firstOrNull { it.clickable && (if (wish.sharper == true) SHARPER else LIGHTER).containsMatchIn(name(it)) }?.let(::tap) }

    val turns = if (wish.speed == null || wish.speed >= 100) 1 else 12

    /** Some players leave their menu open over the video. */
    val close = StepPlanner { s -> if (wish.speed != null && s.elements.any { it.clickable && LESS.containsMatchIn(name(it)) }) ScreenAction.Back else ScreenAction.Wait(1) }

    private fun speed(s: ScreenSnapshot, percent: Int): ScreenAction? {
        val now = s.elements.firstOrNull { it.role == ElementRole.SLIDER && PlayBar.read(it.label) == null }?.let { read(it.label) }
        if (now == percent) return ScreenAction.Wait(1)
        s.elements.firstOrNull { it.clickable && it.role != ElementRole.SLIDER && (read(it.label) == percent || percent == 100 && name(it) == "normal") }?.let { return tap(it) }
        if (now == null) return null
        return s.elements.firstOrNull { it.clickable && (if (percent < now) LESS else MORE).containsMatchIn(name(it)) }?.let(::tap)
    }

    private fun tap(e: ScreenElement) = ScreenAction.Tap(ElementRef.of(e))
    private fun name(e: ScreenElement) = TurkishText.normalize(e.label.orEmpty()).trim()

    companion object {
        private const val SYSTEM = "com.android.systemui"
        private val MENU = Regex("^(diger|daha fazla) secenek\\w*|^more options|^(video |oynatici )?ayarlar\\w*$|^settings$|^player settings")
        private val SPEED = Regex("^(oynatma |video )?hiz\\w*|^(playback )?speed")
        private val QUALITY = Regex("^(goruntu |video )?kalite\\w*|^(video |picture )?quality")
        private val SHARPER = Regex("(daha )?yuksek (goruntu|resim|video)? ?kalite\\w*|^higher (picture|video)? ?quality")
        private val LIGHTER = Regex("^veri tasarrufu|^data saver")
        private val LESS = Regex("hiz\\w* (azalt|dusur)|(decrease|reduce)\\w* .*speed")
        private val MORE = Regex("hiz\\w* artir|increase\\w* .*speed")
        private val number = Regex("^(\\d)(?:[.,](\\d{1,2}))?(?=x|$|[ ,])")

        /** "1,5," / "1.00x" -> percent. */
        fun read(label: String?): Int? = number.find(label?.trim().orEmpty())?.let { m -> m.groupValues[1].toInt() * 100 + m.groupValues[2].padEnd(2, '0').toInt() }
    }
}
