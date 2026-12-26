package tr.yasliasistan.core.dialog

import tr.yasliasistan.core.text.TurkishText

/**
 * How long to wait for more words after a pause. A sentence that is clearly complete ("feneri aç",
 * "evet") is taken at once; one that clearly goes on ("WhatsApp'tan Helenim'e ...") gets time.
 * Pure; never logs the text.
 */
object UtteranceEnd {

    const val COMPLETE_MS = 250L
    const val UNSURE_MS = 900L
    const val UNFINISHED_MS = 1_800L

    private val answers = setOf("evet", "hayir", "olur", "olmaz", "tamam", "tesekkurler", "ederim", "sagol", "kapat", "istemiyorum")

    /** Last words that make a command whole. */
    private val verbs = setOf(
        "ac", "acar", "acsana", "kapat", "kapatir", "ara", "arar", "arasana", "yaz", "yazar", "gonder", "gonderir", "at", "atar", "soyle", "soyler",
        "goster", "gosterir", "ogret", "ogretir", "anlat", "cal", "calar", "oku", "okur", "buyut", "buyutur", "kucult", "kucultur", "kur", "kurar",
        "hatirlat", "hatirlatir", "arttir", "artir", "azalt", "yukselt", "kis", "bul", "cek", "sil", "ekle", "baslat", "durdur", "git", "getir",
        "indir", "ayarla", "yap", "yapar", "misin", "musun", "misiniz", "musunuz", "istiyorum", "lazim", "nedir", "kac", "nasil", "var",
    )
    private val openWords = setOf("ve", "ile", "bir", "bana", "icin", "diye", "su", "bu", "o", "en", "daha", "cok", "sonra", "ama", "de", "da", "sey", "yani")
    private val openEndings = listOf("dan", "den", "tan", "ten", "a", "e", "yi", "yu", "ni", "nu", "mi", "mu", "zi", "ri", "li")

    fun waitMs(text: String): Long {
        val words = TurkishText.tokens(text)
        val last = words.lastOrNull() ?: return UNFINISHED_MS
        return when {
            VoiceCommands.match(text) != null || (words.size <= 2 && last in answers) -> COMPLETE_MS
            words.size >= 2 && last in verbs -> COMPLETE_MS
            last in openWords -> UNFINISHED_MS
            // "Helenim'e", "WhatsApp'tan", "Ozan'ı": the verb is still to come.
            '\'' in lastRaw(text) || '’' in lastRaw(text) -> UNFINISHED_MS
            last.length > 4 && last != "merhaba" && openEndings.any(last::endsWith) -> UNFINISHED_MS
            else -> UNSURE_MS
        }
    }

    private fun lastRaw(text: String) = text.trim().substringAfterLast(' ')
}
