package tr.yasliasistan.core.screen

import tr.yasliasistan.core.masking.PersonalApps
import tr.yasliasistan.core.text.TurkishText

/**
 * Tells a search box from any other text field, on every phone and in every app: by the developer's own
 * view name ("search_edit_text", "url_bar") or by the field's placeholder ("YouTube'da arayın"). Typing
 * there changes nothing, so it needs no yes, and what was typed is always sent off with the keyboard's
 * search key.
 */
object SearchField {
    private val ID_PARTS = listOf("search", "query", "url_bar", "location_bar", "omnibox", "arama")
    private val WORDS = setOf(
        "ara", "arayin", "arama", "aramak", "arat", "aratin", "bul", "sorgu", "search", "find", "query", "url",
    )
    private const val MAX_WORDS = 8

    /** Newer apps draw the placeholder as a text inside the field (typed text is the field's own). */
    private val PLACEHOLDERS = setOf(LabelSource.HINT, LabelSource.DESCRIPTION, LabelSource.CHILD_TEXT)

    /** A box to type a search into. */
    fun isField(e: ScreenElement): Boolean = e.editable && !e.secret && names(e)

    /**
     * As above, on its page: some apps (Play Store) give their search box no name at all. A nameless box that is the only
     * one on the page and sits in the bar at the top is the search, except in apps that hold people ("Kime:").
     */
    fun isField(e: ScreenElement, on: ScreenSnapshot): Boolean = isField(e) || (
        e.editable && !e.secret && e.label.isNullOrBlank() && e.viewId == null && !PersonalApps.holdsPeople(e.packageName) &&
            on.elements.count { it.editable && it.packageName == e.packageName } == 1 &&
            e.bounds.bottom <= on.elements.maxOf { it.bounds.bottom } / 6
        )

    /** A search button, magnifier or box that opens the search (not a "call" button, which shares the word "Ara"). */
    fun isOpener(e: ScreenElement): Boolean = isField(e) || (!e.secret && idSaysSearch(e))

    private fun names(e: ScreenElement): Boolean {
        if (idSaysSearch(e)) return true
        // The label of a filled field is the typed text; only the placeholder says what the field is for.
        if (e.labelSource !in PLACEHOLDERS) {
            val own = TurkishText.tokens(e.label.orEmpty())
            return own.size in 1..2 && own.all { it in WORDS }
        }
        val words = TurkishText.tokens(e.label.orEmpty())
        return words.size <= MAX_WORDS && words.any { it in WORDS }
    }

    private fun idSaysSearch(e: ScreenElement): Boolean {
        val id = e.viewId?.substringAfterLast('/')?.lowercase() ?: return false
        return ID_PARTS.any { it in id }
    }
}
