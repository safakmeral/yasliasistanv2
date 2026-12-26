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

    private companion object {
        const val STEM = 6
        val LENGTH = Regex("\\b\\d+ (saat|dakika|saniye|hours?|minutes?|seconds?)\\b")
        val SMALL = setOf("ve", "ile", "bir", "sarkisi", "sarkisini", "sarkilari", "turkusu", "turkusunu", "turkuleri", "videosu", "videosunu", "videolari", "klibi", "klibini")
        val NOT_A_VIDEO = setOf("mix", "oynatma", "album", "abone", "oynatici", "oynaticiyi", "playlist", "subscribe", "shorts")
    }
}
