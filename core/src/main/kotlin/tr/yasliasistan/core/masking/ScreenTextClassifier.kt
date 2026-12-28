package tr.yasliasistan.core.masking

import tr.yasliasistan.core.screen.ElementRole
import tr.yasliasistan.core.screen.LabelSource
import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.TextKind

/**
 * Masking policy of one piece of screen text (docs/MASKELEME.md §6):
 * - UI: the app's own label; kept, but numbers, addresses, contact names and special terms are masked (ARAYUZ).
 * - CONTENT: list items, notifications, settings summaries, titles; whole-text rule with the status exception (LISTE/BILDIRIM/OZET).
 * - INPUT: what someone typed into a field; whole-text rule without the status exception (DUZENLENEBILIR).
 * - SECRET: password field; its content never leaves the device (PAROLA).
 */
internal enum class ScreenTextClass { UI, CONTENT, INPUT, SECRET }

internal data class ScreenPart(val cls: ScreenTextClass, val text: String)

/**
 * Maps a [ScreenElement] to policy classes. Only text known to be interface text is UI; everything
 * whose author is unknown is CONTENT (default deny, §1.3).
 */
internal object ScreenTextClassifier {

    /** Separator the screen compressor uses when it merges child texts into one row label. */
    private const val MERGE_SEPARATOR = ", "

    private val TOGGLE_ROLES = setOf(
        ElementRole.SWITCH, ElementRole.CHECKBOX, ElementRole.RADIO, ElementRole.TAB, ElementRole.SLIDER,
    )

    /** [publicPage]: the browser shows a page that is the same for everybody ([PublicPages]). */
    fun parts(e: ScreenElement, lexicon: ScreenUiLexicon, said: SaidWords? = null, publicPage: Boolean = false, makers: (String, String) -> Boolean = { _, _ -> false }): List<ScreenPart> {
        if (e.secret || e.role == ElementRole.PASSWORD_FIELD) return listOf(ScreenPart(ScreenTextClass.SECRET, ""))
        val label = e.label ?: return emptyList()
        if (e.labelSource == LabelSource.HINT) return listOf(ScreenPart(ScreenTextClass.UI, label))
        if (e.editable || e.textKind == TextKind.USER_INPUT) {
            // The search words typed for the user: seen as typed, or the model asks to type them again.
            val own = said != null && said.coversAll(label)
            return listOf(ScreenPart(if (own) ScreenTextClass.UI else ScreenTextClass.INPUT, label))
        }
        if (e.textKind == TextKind.UI_LABEL && e.labelSource != LabelSource.CHILD_TEXT &&
            (e.packageName in lexicon.trustedUiPackages || e.role in TOGGLE_ROLES || lexicon.isUiPhrase(label, e.packageName) ||
                    (e.role in BUTTON_ROLES && isButtonText(label) && !PersonalApps.holdsPeople(e.packageName)))
        ) {
            return listOf(ScreenPart(ScreenTextClass.UI, label))
        }
        // Where people write (chats, contacts, mail), a row may hold somebody's "Tamam": only labels outside lists are asked about.
        val asked = e.packageName?.takeIf { !PersonalApps.holdsPeople(it) || (e.textKind == TextKind.UI_LABEL && !e.inListItem) }
        fun made(text: String) = asked != null && makers(asked, text)
        if (made(label)) return listOf(ScreenPart(ScreenTextClass.UI, label))
        // Video titles: public words. Numbers, addresses and saved names in them are still hidden (UI rule).
        if (tr.yasliasistan.core.risk.OpenApps.isPublic(e.packageName) || publicPage && PublicPages.opens(e)) return listOf(ScreenPart(ScreenTextClass.UI, label))
        // Merged row texts ("Wi-Fi, Ev ağı") are judged part by part; other texts as a whole.
        val pieces = if (e.labelSource == LabelSource.CHILD_TEXT) label.split(MERGE_SEPARATOR) else listOf(label)
        return pieces.map { p ->
            val open = lexicon.isUiPhrase(p, e.packageName) || made(p) || said?.coversAll(p) == true || (Figures.only(p) && !PersonalApps.holdsPeople(e.packageName))
            ScreenPart(if (open) ScreenTextClass.UI else ScreenTextClass.CONTENT, p)
        }
    }

    private val BUTTON_ROLES = setOf(ElementRole.BUTTON, ElementRole.ICON_BUTTON)
    private const val MAX_BUTTON_WORDS = 4
    private const val MAX_BUTTON_CHARS = 32

    /** A short caption without numbers, as buttons have ("Abone ol", "Yeni klasör"). */
    private fun isButtonText(label: String) =
        label.length <= MAX_BUTTON_CHARS && label.none(Char::isDigit) && label.trim().split(' ').size <= MAX_BUTTON_WORDS

    /** Joins masked parts back the way the compressor joined them. */
    fun join(parts: List<String>) = parts.joinToString(MERGE_SEPARATOR)
}

/**
 * Apps whose buttons may carry a person's name or words (chat titles are clickable there). Elsewhere a
 * short button caption outside a list is written by the app's maker, and the model needs it to find its way.
 */
internal object PersonalApps {
    private val PARTS = listOf(
        "whatsapp", "messag", "mms", "sms", "dialer", "phone", "incall", "contact", "mail", ".gm", "outlook", "instagram", "facebook", "orca", "katana",
        "telegram", "viber", "signal", "turkcell.bip", "skype", "discord", "twitter", "linkedin", "snapchat", "tiktok", "musically", "threads",
        "note", "keep", "calendar", "health", "saglik", "enabiz", "gallery", "photos", "reminder", "diary", "journal", "tachyon", "meet", "zoom", "teams",
        "edevlet", "turkiye.gov", "launcher", "systemui", "dating", "tinder", "family", "life360",
    )

    /** Personal, but nothing written or touched there reaches another person. */
    private val OWN_THINGS = listOf("gallery", "photos", "calendar", "note", "keep", "reminder", "health")

    /** Something written or touched there may go to somebody. */
    fun reachesPeople(packageName: String?): Boolean = packageName == null || holdsPeople(packageName) && OWN_THINGS.none { it in packageName.lowercase() }

    /** An unknown app counts as personal. */
    fun holdsPeople(packageName: String?): Boolean {
        val p = packageName?.lowercase() ?: return true
        return PARTS.any { it in p }
    }
}
