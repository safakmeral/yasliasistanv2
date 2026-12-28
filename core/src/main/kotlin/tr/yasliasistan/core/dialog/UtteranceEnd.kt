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
    const val MESSAGE_MS = 1_500L

    private val answers = setOf("evet", "hayir", "olur", "olmaz", "tamam", "tesekkurler", "ederim", "sagol", "kapat", "istemiyorum", "ac", "yap", "gonder", "aynen", "tabii", "tabi", "elbette", "olsun", "hadi")

    /** Last words that make a command whole. */
    private val verbs = setOf(
        "ac", "acar", "acsana", "kapat", "kapatir", "ara", "arar", "arasana", "yaz", "yazar", "gonder", "gonderir", "at", "atar", "soyle", "soyler",
        "goster", "gosterir", "ogret", "ogretir", "anlat", "cal", "calar", "oku", "okur", "buyut", "buyutur", "kucult", "kucultur", "kur", "kurar",
        "hatirlat", "hatirlatir", "arttir", "artir", "azalt", "yukselt", "kis", "bul", "cek", "sil", "ekle", "baslat", "durdur", "git", "getir",
        "indir", "ayarla", "yap", "yapar", "misin", "musun", "misiniz", "musunuz", "istiyorum", "lazim", "nedir", "kac", "nasil", "var",
        // Questions and answers that end on another word.
        "mi", "mu", "ne", "neler", "nerede", "nerde", "neresi", "kim", "kimdir", "kimin", "hangisi", "neden", "niye", "kaca", "kacta", "kacti", "yok", "bak", "bakar", "kapa", "gec", "degistir", "temizle", "iptal", "olacak", "oldu", "konus", "cevir", "hesapla",
    )
    private val openWords = setOf("ve", "ile", "bir", "bana", "icin", "diye", "su", "bu", "o", "en", "daha", "cok", "sonra", "ama", "de", "da", "sey", "yani")
    private val openEndings = listOf("dan", "den", "tan", "ten", "a", "e", "yi", "yu", "ni", "nu", "mi", "mu", "zi", "ri", "li")

    fun waitMs(text: String): Long {
        val words = TurkishText.tokens(text)
        val last = words.lastOrNull() ?: return UNFINISHED_MS
        return when {
            VoiceCommands.match(text) != null || (words.size <= 2 && last in answers) -> COMPLETE_MS
            // "Helenim'e WhatsApp'tan mesaj gönder ... merhaba de": the text often comes after a breath.
            last in sendVerbs && isMessage(words) -> MESSAGE_MS
            words.size >= 2 && last in verbs -> COMPLETE_MS
            last in openWords -> UNFINISHED_MS
            // "Helenim'e", "WhatsApp'tan", "Ozan'ı": the verb is still to come.
            '\'' in lastRaw(text) || '’' in lastRaw(text) -> UNFINISHED_MS
            last.length > 4 && last != "merhaba" && openEndings.any(last::endsWith) -> UNFINISHED_MS
            else -> UNSURE_MS
        }
    }

    private val sendVerbs = setOf("gonder", "gonderir", "at", "atar", "yaz", "yazar", "yolla")

    /** A message is wanted and no words for it were said yet. */
    private fun isMessage(words: List<String>) =
        words.size in 2..6 && words[words.size - 2].let { it == "mesaj" || it == "sms" || it.startsWith("whatsap") } && "diye" !in words

    private fun lastRaw(text: String) = text.trim().substringAfterLast(' ')
}
