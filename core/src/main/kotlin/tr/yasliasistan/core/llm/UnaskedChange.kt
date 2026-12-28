package tr.yasliasistan.core.llm

import tr.yasliasistan.core.action.ScreenAction
import tr.yasliasistan.core.action.frontPackage
import tr.yasliasistan.core.clarify.CommandWords
import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/**
 * A plan that is about to turn a switch or pick an option of the phone's settings which the user never named
 * (28.12.2026: "tam ekran yap", said where no video was, ended with the phone's three buttons gone). Such a touch is
 * asked about first; one whose name or page the command mentions is what the user wanted and is simply made.
 */
internal object UnaskedChange {
    private val MARKS = setOf(ElementRole.RADIO, ElementRole.SWITCH, ElementRole.CHECKBOX)

    /** What would be changed, in words ("Navigasyon çubuğu, Tuşlar"); null = nothing is changed, or it was asked for. */
    fun of(tap: ScreenAction.Tap, screen: ScreenSnapshot, command: String): String? =
        screen.element(tap.target.id)?.takeIf { it.windowId == tap.target.windowId }?.let { of(it, screen, command) }

    fun of(row: ScreenElement, screen: ScreenSnapshot, command: String): String? {
        // In the phone's settings every switch and option counts; in other apps an option may be part of the way ("1080p"), a switch is a setting.
        val marks = if (screen.frontPackage()?.contains("settings") == true) MARKS else setOf(ElementRole.SWITCH)
        if (row.role !in marks && screen.elements.none { it.role in marks && !it.clickable && it.windowId == row.windowId && it.bounds.centerY in row.bounds.top..row.bounds.bottom && it.bounds.centerX in row.bounds.left..row.bounds.right }) return null
        // (A row whose switch is a button of its own only opens its page.)
        val page = screen.elements.filter { it.windowId == row.windowId && !it.clickable && !it.label.isNullOrBlank() }.minByOrNull { it.bounds.top }?.label.orEmpty()
        val name = row.label ?: beside(row, screen)
        val asked = TurkishText.tokens(command.substringBefore('\n')).filterNot { it.length < 3 || CommandWords.isVerbOf(it, "ac", "kapat", "yap", "et", "degistir", "ayarla", "getir", "bak") }
        val there = TurkishText.tokens("$page ${name.orEmpty()}")
        val joined = TurkishText.normalize(page).replace(" ", "")
        if (asked.any { a -> there.any { PlanNotes.sameWord(a, it) } || (a.length >= 4 && a in joined) }) return null
        return listOf(page, name.orEmpty()).filter(String::isNotBlank).distinct().joinToString(", ") { short(it) }.ifEmpty { "bir seçenek" }
    }

    /** A switch without a name of its own belongs to the words left of it. */
    private fun beside(mark: ScreenElement, screen: ScreenSnapshot): String? =
        screen.elements.firstOrNull { it.id != mark.id && it.windowId == mark.windowId && !it.label.isNullOrBlank() && mark.bounds.centerY in it.bounds.top..it.bounds.bottom }?.label

    private fun short(s: String) = if (s.length <= MAX) s else s.take(MAX).substringBeforeLast(' ')
    private const val MAX = 40
}
