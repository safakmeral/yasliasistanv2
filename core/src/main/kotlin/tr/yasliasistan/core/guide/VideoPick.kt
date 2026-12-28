package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.llm.NoteTarget
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/**
 * The first video of a result page that is really about [query]: never an advert, a channel, a mix, a
 * suggestion chip or the small player of an earlier video. A card is told by its size and by what
 * its name says ("... - 6 dakika 4 saniye - ..."), not by a place on the screen.
 */
class VideoPick(query: String) : StepPlanner {
    private val query = TurkishText.normalize(query).trim()
    private val words = TurkishText.tokens(query).filterNot { it in SMALL || it.length < 2 }.map { it.take(STEM) }

    override fun plan(screen: ScreenSnapshot): ScreenAction? = pick(screen)?.let { ScreenAction.Tap(ElementRef.of(it)) }

    fun pick(screen: ScreenSnapshot): ScreenElement? {
        val width = screen.elements.maxOfOrNull { it.bounds.right } ?: return null
        val cards = screen.elements.filter { e -> isCard(e, width) }.sortedBy { it.bounds.top }
        return cards.firstOrNull { share(it) == 1f && isTimed(it) }
            ?: cards.firstOrNull { share(it) == 1f }
            ?: cards.firstOrNull { isTimed(it) && share(it) >= 0.5f }
    }

    /** "İkinci videoyu aç": the [n]th (from 0) video of the page, adverts and the player left out; counted on while the page is scrolled. */
    class Nth(private val n: Int) : StepPlanner {
        private val seen = LinkedHashSet<String>()

        override fun plan(screen: ScreenSnapshot): ScreenAction? {
            for (e in VideoPick("").videos(screen)) {
                seen += e.label.orEmpty()
                if (seen.size == n + 1) return ScreenAction.Tap(ElementRef.of(e))
            }
            return null
        }
    }

    private fun videos(screen: ScreenSnapshot): List<ScreenElement> {
        val width = screen.elements.maxOfOrNull { it.bounds.right } ?: return emptyList()
        return screen.elements.filter { it.clickable && !it.editable && it.role != ElementRole.SLIDER && it.bounds.height >= width / 8 && !NoteTarget.isAdvert(it.label.orEmpty()) && PlayBar.read(it.label) == null && (isTimed(it) && isCard(it, width) || PLAYS.containsMatchIn(TurkishText.normalize(it.label.orEmpty()))) }.sortedWith(compareBy({ it.bounds.top }, { it.bounds.left })).distinctBy { it.label }
    }

    private fun isCard(e: ScreenElement, width: Int): Boolean {
        val label = e.label ?: return false
        if (!e.clickable || e.editable || e.secret || e.role == ElementRole.SLIDER || e.bounds.height < width / 8) return false
        val t = TurkishText.tokens(label)
        return TurkishText.normalize(label).trim() != query && !NoteTarget.isAdvert(label) && t.none { it in NOT_A_VIDEO || it.startsWith("kanal") && !isTimed(e) }
    }

    private fun isTimed(e: ScreenElement) = LENGTH.containsMatchIn(TurkishText.normalize(e.label.orEmpty()))

    private fun share(e: ScreenElement): Float {
        if (words.isEmpty()) return 1f
        val have = TurkishText.tokens(e.label.orEmpty())
        return words.count { w -> have.any { it.startsWith(w) } }.toFloat() / words.size
    }

    companion object {
        /** A video's name as a list shows it, with its length. */
        fun isVideoName(label: String) = LENGTH.containsMatchIn(TurkishText.normalize(label)) && PlayBar.read(label) == null

        private const val STEM = 6
        private val LENGTH = Regex("\\b\\d+ (saat|dakika|saniye|hours?|minutes?|seconds?)\\b")
        private val PLAYS = Regex("videoyu oynat$|\\bplay (video|short)$")
        private val SMALL = setOf("ve", "ile", "bir", "sarkisi", "sarkisini", "sarkilari", "turkusu", "turkusunu", "turkuleri", "videosu", "videosunu", "videolari", "klibi", "klibini")
        private val NOT_A_VIDEO = setOf("mix", "oynatma", "album", "abone", "oynatici", "oynaticiyi", "playlist", "subscribe", "shorts")
    }
}
