package tr.yasliasistan.core.guide

import tr.yasliasistan.core.action.ElementRef
import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.StepPlanner
import tr.yasliasistan.core.llm.NoteTarget
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/**
 * The channel called [name] in a list of channels. Each entry shows the name and then its "@address"; of several with
 * the same name the one most people follow is the real one.
 */
class ChannelPick(name: String) : StepPlanner {
    private val wanted = TurkishText.tokens(name).joinToString("")

    override fun plan(screen: ScreenSnapshot): ScreenAction? = pick(screen)?.let { ScreenAction.Tap(ElementRef.of(it)) }

    fun pick(screen: ScreenSnapshot): ScreenElement? {
        val all = screen.elements.filter { it.clickable && !it.editable && HANDLE.containsMatchIn(it.label.orEmpty()) && !NoteTarget.isAdvert(it.label.orEmpty()) }
        fun best(fits: (String) -> Boolean) = all.filter { fits(TurkishText.tokens(it.label!!.substringBefore('@')).joinToString("")) }.maxByOrNull { followers(it.label!!) }
        return best { it == wanted } ?: best { it.startsWith(wanted) || (it.length > 3 && wanted.startsWith(it)) } ?: best { wanted in it }
    }

    private fun followers(label: String): Double {
        val m = FOLLOWERS.find(label) ?: return 0.0
        val n = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return 0.0
        return n * when (m.groupValues[2].lowercase().take(1)) { "b", "k" -> 1e3; "m" -> 1e6; else -> 1.0 }
    }

    private companion object {
        val HANDLE = Regex("(^|[\\s,])@\\S")
        val FOLLOWERS = Regex("(\\d+(?:[.,]\\d+)?)\\s?(bin|B|K|mn|milyon|million|M)?\\s?(?:abone|subscriber)", RegexOption.IGNORE_CASE)
    }
}
