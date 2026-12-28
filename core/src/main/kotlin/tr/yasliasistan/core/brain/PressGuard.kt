package tr.yasliasistan.core.brain

import tr.yasliasistan.core.screen.ScreenElement
import tr.yasliasistan.core.screen.ScreenSnapshot
import tr.yasliasistan.core.text.TurkishText

/**
 * The few buttons that reach another person, cost money or cannot be undone: only these need the user's yes. It
 * holds whatever the model thinks, also when a page tries to talk the model into something.
 */
class PressGuard {
    fun needsYes(e: ScreenElement, screen: ScreenSnapshot): Boolean {
        if (e.editable) return false
        val words = TurkishText.tokens(e.label.orEmpty())
        if (words.isEmpty() || words.size > MAX_WORDS) return false
        val phrase = words.joinToString(" ")
        // "SMS gönder" on a page that asks for one's own number only sends the code to the user.
        val ownCode = "kod" in phrase || "code" in phrase
        return PHRASES.any { " $it " in " $phrase " } || (!ownCode && words.any { it in WORDS }) ||
            (words.singleOrNull() == "ara" && CALLS.any { it in e.packageName.orEmpty().lowercase() })
    }

    private companion object {
        /** A longer text is a row or a message, not a button. */
        const val MAX_WORDS = 5
        val WORDS = setOf(
            "gonder", "gonderin", "send", "yayinla", "paylas", "share", "ode", "odeme", "satin", "sil", "silin", "delete", "havale", "transfer", "sifirla", "bicimlendir",
        )
        val PHRASES = setOf("siparisi tamamla", "siparis ver", "siparisi onayla", "para gonder", "hesabi kapat", "hesabi sil", "simdi al", "hemen al", "sesli arama", "goruntulu arama", "yorum yap")
        val CALLS = listOf("dialer", "contact", "incall", "phone")
    }
}
