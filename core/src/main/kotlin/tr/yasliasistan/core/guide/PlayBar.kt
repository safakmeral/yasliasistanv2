package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.screen.Bounds
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import kotlin.math.abs

/**
 * The bar under a video or a song ("0 dakika 29 saniye / 4 dakika 34 saniye", "0:29 / 4:34"): many players, YouTube
 * among them, do not listen to the phone's forward key, but their bar can be moved.
 */
object PlayBar {
    /** Seconds played and seconds in all. */
    class At(val now: Int, val all: Int)

    private val clock = Regex("(?<![\\d:])(?:(\\d{1,2}):)?(\\d{1,3}):(\\d{2})(?![\\d:])")
    private val words = Regex("(?:(\\d+) (?:saat|hours?)[ ,]*)?(?:(\\d+) (?:dakika|dk|minutes?)[ ,]*)?(?:(\\d+) (?:saniye|sn|seconds?))?", RegexOption.IGNORE_CASE)

    fun read(label: String?): At? {
        if (label == null) return null
        val times = (clock.findAll(label).ifNone { words.findAll(label).filter { it.value.isNotBlank() } }).map { m ->
            val (h, min, s) = m.destructured
            (h.toIntOrNull() ?: 0) * 3600 + (min.toIntOrNull() ?: 0) * 60 + (s.toIntOrNull() ?: 0)
        }.toList()
        if (times.size < 2 || times[1] <= 0 || times[0] > times[1]) return null
        return At(times[0], times[1])
    }

    private fun Sequence<MatchResult>.ifNone(other: () -> Sequence<MatchResult>) = if (any()) this else other()

    fun find(screen: ScreenSnapshot): Pair<ScreenElement, At>? = screen.elements.firstNotNullOfOrNull { e ->
        if (e.role != ElementRole.SLIDER) null else read(e.label)?.let { e to it }
    }

    /** A video over the whole screen hides its bar; one touch on it brings the bar out. */
    val show = StepPlanner { screen ->
        val biggest = screen.elements.maxByOrNull { it.bounds.width.toLong() * it.bounds.height }
        when {
            find(screen) != null || biggest == null || screen.elements.size > ALONE -> null
            else -> ScreenAction.Tap(ElementRef.of(biggest).copy(rowName = "video"), touch = true)
        }
    }

    private val button = Regex("duraklat|oynat(in|ma)?\\b|\\bpause|\\bplay\\b|tam ekran|full ?screen")

    /** The edge of the picture over the bar [bar], clear of the buttons in its middle. */
    fun pictureOver(bar: Bounds): Bounds {
        val up = bar.width * 9 / 16
        return Bounds(bar.left + bar.width / 20, maxOf(0, bar.top - up / 2), bar.left + bar.width * 3 / 20, maxOf(1, bar.top - up / 3))
    }

    /** Its buttons are out: one of them lies on the picture. */
    fun showsButtons(screen: ScreenSnapshot): Boolean {
        val bar = find(screen)?.first?.bounds
        return screen.elements.any { e ->
            e.clickable && e.role != ElementRole.SLIDER && e.packageName != "com.android.systemui" && button.containsMatchIn(tr.yasliasistan.core.text.TurkishText.normalize(e.label.orEmpty())) &&
                (bar == null || e.bounds.centerY in bar.top - bar.width..bar.bottom)
        }
    }

    /** Brings a player's buttons out, wherever its picture is; nothing is touched when they are there. */
    val buttons = StepPlanner { screen ->
        val bottom = screen.elements.maxOfOrNull { it.bounds.bottom } ?: 0
        val bar = find(screen)?.first
        when {
            showsButtons(screen) -> ScreenAction.Wait(1)
            bar != null && bar.bounds.top > bar.bounds.width / 4 -> ScreenAction.Tap(ElementRef.of(bar).copy(rowName = "video"), above = true)
            else -> show.plan(screen)
                ?: screen.elements.filter { it.clickable && it.packageName != "com.android.systemui" && it.bounds.top < bottom / 3 && it.bounds.height > bottom / 8 }
                    .maxByOrNull { it.bounds.width.toLong() * it.bounds.height }?.let { ScreenAction.Tap(ElementRef.of(it)) }
        }
    }

    private const val ALONE = 3

    /**
     * Moves the bar by [seconds] (null: to the beginning) and then looks whether it is there. A short way cannot be
     * dragged: the phone waits for a longer one, and YouTube takes a drag that ends near its start as "never mind".
     * There one of the bar's own notches is taken when it is about as long, else a longer way and back.
     */
    class Seek(private val seconds: Int?) {
        private enum class Way { DRAG, NOTCH, AWAY_AND_BACK }

        private var way = Way.DRAG
        private var wanted = 0

        val first = StepPlanner { screen ->
            find(screen)?.let { (bar, at) ->
                wanted = if (seconds == null) 0 else (at.now + seconds).coerceIn(0, at.all - 1)
                val go = wanted - at.now
                val share = abs(go).toFloat() / at.all
                way = when {
                    share >= DRAGGABLE || at.now.toFloat() / at.all < DRAGGABLE && seconds == null -> Way.DRAG
                    NOTCH / share in 0.6f..1.6f -> Way.NOTCH
                    else -> Way.AWAY_AND_BACK
                }
                when (way) {
                    Way.DRAG -> drag(bar, wanted.toFloat() / at.all)
                    Way.NOTCH -> ScreenAction.SetSlider(ref(bar), null, if (go > 0) NOTCH else -NOTCH)
                    Way.AWAY_AND_BACK -> drag(bar, (wanted.toFloat() / at.all).let { if (it < 0.5f) it + AWAY else it - AWAY })
                }
            }
        }

        val second = StepPlanner { screen ->
            find(screen)?.let { (bar, at) -> if (way == Way.AWAY_AND_BACK) drag(bar, wanted.toFloat() / at.all) else ScreenAction.Wait(1) }
        }

        val check = StepPlanner { screen -> find(screen)?.takeIf { (_, at) -> way == Way.NOTCH || there(at) }?.let { ScreenAction.Wait(1) } }

        /** Near enough, and not only because the video went on playing meanwhile. */
        private fun there(at: At): Boolean {
            val far = abs(seconds ?: 30)
            val off = maxOf(minOf(3, far / 3), minOf(at.all / 300, far * 6 / 10))
            return at.now in wanted - off..wanted + off + 3
        }

        private fun ref(bar: ScreenElement) = ElementRef.of(bar).copy(rowName = "çubuk")
        private fun drag(bar: ScreenElement, to: Float) = ScreenAction.SetSlider(ref(bar), to)
    }

    private const val DRAGGABLE = 0.1f
    private const val NOTCH = 0.05f
    private const val AWAY = 0.2f
}
