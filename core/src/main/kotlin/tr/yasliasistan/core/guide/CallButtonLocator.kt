package tr.yasliasistan.core.guide

import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/**
 * The green call button of the phone app's dial pad (B2). It is pressed only after the user said
 * "evet" to this very call, and only while the dialled number is on the screen ([showsNumber]).
 */
object CallButtonLocator {
    private val IDS = listOf("dialbutton", "dialpad_floating_action_button", "dialpad_voice_call_button", "call_button", "dial_button", "voice_call_button", "dialpad_call_button", "single_call_button")
    private val LABELS = setOf("ara", "arama", "arama yap", "sesli arama", "call", "dial", "voice call", "cevir", "arama dugmesi")

    fun find(screen: ScreenSnapshot, pkg: String): ScreenElement? {
        val all = screen.elements.filter { it.packageName == pkg && it.clickable && it.enabled && !it.secret && !it.editable }
        val height = screen.elements.maxOfOrNull { it.bounds.bottom } ?: return null
        return all.filter { e -> e.viewId?.substringAfterLast('/')?.lowercase()?.let { id -> IDS.any { it == id || id.startsWith(it) } } == true }.maxByOrNull { it.bounds.bottom }
            // By name only in the lower half: the top of the page has a search field called "Ara".
            ?: all.filter { it.bounds.centerY > height / 2 && TurkishText.normalize(it.label.orEmpty().substringBefore(',')) in LABELS }.maxByOrNull { it.bounds.bottom }
    }

    /** The dial pad shows this number (compared without spaces and country code). */
    fun showsNumber(screen: ScreenSnapshot, pkg: String, number: String): Boolean {
        val want = number.filter(Char::isDigit).takeLast(COMPARE_DIGITS)
        return want.isNotEmpty() && screen.elements.any { e -> e.packageName == pkg && e.label?.filter(Char::isDigit)?.endsWith(want) == true }
    }

    private const val COMPARE_DIGITS = 10
}
