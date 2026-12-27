package tr.yasliasistan.core.dialog

import java.util.Locale
import tr.yasliasistan.core.clarify.CommandWords

/**
 * Classifies a spoken or typed answer to a yes/no question (FG-07, V-12; widened 27.12.2026: people answer
 * with whatever fits the question, not only with "evet").
 *
 * - [Answer.NO]: any "no" or negation word, wherever it is ("tamam ama hayır", "evet değil"),
 *   because the safe choice is not to act (NFG-07).
 * - [Answer.YES]: "evet", "onaylıyorum" with no "but"; or the question's own verb said back as an order
 *   ("Açayım mı?" "aç", "açabilirsin", "hadi aç bakalım").
 * - [Answer.SOFT_YES]: a natural assent and nothing else ("tamam", "olur", "aynen öyle", "tabii ki"). It counts
 *   as a yes everywhere except for the most serious steps (payment, deleting, sending a photo).
 * - [Answer.UNCLEAR]: everything else; the dialog then tries to understand the words before asking again.
 *
 * Drawn-out words count like the word itself ("heeee", "tamaaam", "hayııır"), and so do the sounds people answer
 * with instead of a word: "hı hı", "ı-hı", "mhm" are a yes, "cık", "ı ıh", "yoo" a no.
 */
object ConfirmationParser {

    enum class Answer { YES, SOFT_YES, NO, UNCLEAR }

    private val turkish: Locale = Locale.forLanguageTag("tr")

    // All sets are stored in ASCII-folded form, so both "hayır" and the recognizer's "hayir" match.
    private val yesWords = setOf("evet", "onayliyorum", "onayla", "eminim", "evett", "eveet")
    private val softYesWords = setOf(
        "tamam", "tamamdir", "olur", "peki", "tabii", "tabi", "tabiki", "elbette", "aynen", "kesinlikle", "dogru", "dogrudur", "oyle", "he", "hee", "hehe", "heya", "hi",
        "hadi", "haydi", "olsun", "uygun", "uygundur", "isterim", "istiyorum", "istedim", "iyi", "iyidir", "super", "harika", "guzel", "buyur", "buyurun", "yap", "yapin", "yapabilirsin",
        "yapabilirsiniz", "yapsana", "yapar", "kabul", "ok", "okey", "okay", "eyvallah", "memnuniyetle", "zahmet", "ayni", "bu", "budur", "o", "odur", "iste", "baslat", "basla", "devam", "hayhay", "hay", "yes", "yep", "oki", "okeydir", "sahane", "tabikide", "valla", "vallahi", "zevkle",
    )

    /** Whole answers whose single words would say something else ("olmaz mı" is a yes). */
    private val yesPhrases = setOf(
        "olmaz mi", "hic olmaz mi", "olmaz olur mu", "neden olmasin", "niye olmasin", "niye olmasin ki", "neden olmasin ki", "ona ne suphe", "sorman hata", "e herhalde", "herhalde yani",
        "bir zahmet", "bi zahmet", "zahmet olmazsa", "ne guzel olur", "hay hay", "seve seve", "seve seve olur", "memnun olurum", "cok makbule gecer",
    )
    private val noPhrases = setOf("sonra", "daha sonra", "sonra bakariz", "sonra yapariz", "simdi degil", "baska zaman", "ne munasebet", "ne gerek var", "gerek var mi")

    /** Of the soft words, these say nothing alone ("o", "bu", "iyi günler"); they only may stand next to another. */
    private val onlyBeside = setOf("bu", "o", "iste", "hi", "hay", "zahmet", "ayni", "valla", "vallahi")

    /** Polite words that may accompany a yes without making it unclear. */
    private val fillers = setOf(
        "lutfen", "efendim", "ki", "canim", "yavrum", "evladim", "kizim", "oglum", "bakalim", "hemen", "simdi", "artik", "ya", "yav", "be", "sen", "siz", "onu", "bunu", "bana", "bi", "bir",
        "misin", "misiniz", "musun", "olmazsa", "zaten", "da", "de", "liva", "levi", "cok", "gayet", "e", "ee", "a", "aa", "ha", "hah", "ah", "o", "oo", "zaman", "diyorum", "derim", "abi", "abla", "hocam",
    )
    private val contrastWords = setOf("ama", "fakat", "ancak", "lakin", "yalniz")
    private val noWords = setOf(
        "hayir", "vazgec", "vazgectim", "vazgecin", "istemiyorum", "istemem", "istemez", "iptal",
        "yapma", "yapmayin", "yapmasin", "yapmayalim", "acma", "acmayin", "yok", "dur", "durdur",
        "degil", "olmaz", "yanlis", "hayirr", "yoo", "yo", "yoh", "hayr", "asla", "katiyen", "istemiyom", "bosver", "bos", "kalsin", "gerek", "sakin",
    )

    /** [question]: the sentence being answered; its verb said back is a yes, and said in the negative a no. */
    fun parse(text: String, question: String? = null): Answer {
        val words = wordsOf(text).map(::shortened)
        val asked = question?.let(::askedVerbs).orEmpty()
        val whole = words.joinToString(" ")
        return when {
            words.isEmpty() -> Answer.UNCLEAR
            whole in yesPhrases -> Answer.SOFT_YES
            whole in noPhrases -> Answer.NO
            // "Çık" is an order when leaving was asked about; else it is the "cık" that means no.
            words.none { it == "cik" && orders(it, asked) } && soundsNo(words) -> Answer.NO
            soundsYes(words) -> Answer.SOFT_YES
            words.any { it in noWords || refuses(it, asked) } -> Answer.NO
            words.any { it in contrastWords } -> Answer.UNCLEAR
            words.any { it in yesWords } -> Answer.YES
            asked.isNotEmpty() && words.any { orders(it, asked) } && words.all { orders(it, asked) || it in softYesWords || it in fillers } -> Answer.YES
            words.any { it in softYesWords && it !in onlyBeside } && words.all { it in softYesWords || it in fillers } -> Answer.SOFT_YES
            else -> Answer.UNCLEAR
        }
    }

    /**
     * "Heeee", "tamaaam", "evettt": a word nobody knows is tried with its drawn-out letters said once. Known words
     * keep their double letters ("elbette").
     */
    private fun shortened(word: String): String {
        if (word in known || !DRAWN.containsMatchIn(word)) return word
        val once = DRAWN.replace(word) { it.groupValues[1] }
        val twice = LONG_DRAWN.replace(word) { it.groupValues[1].repeat(2) }
        return if (once in known) once else if (twice in known) twice else word
    }

    private val known: Set<String> by lazy { yesWords + softYesWords + noWords + fillers + contrastWords }
    private val DRAWN = Regex("(\\p{L})\\1+")
    private val LONG_DRAWN = Regex("(\\p{L})\\1{2,}")

    private fun grunt(words: List<String>) = words.filterNot { it in setOf("e", "ya", "be", "yok", "canim") }.joinToString("").let { DRAWN.replace(it) { m -> m.groupValues[1] } }

    /** "Hı hı", "ıhı", "hıhıı", "mhm", "hım hım". A lone "hı" asks back and a lone "hımm" is thinking: neither. */
    private fun soundsYes(words: List<String>) = YES_SOUND.matches(grunt(words)) && words.none { it == "yok" }

    /** "Cık", "cık cık", "ı ıh", "ıh ıh", "ııh", "nıh". */
    private fun soundsNo(words: List<String>): Boolean = NO_SOUND.matches(grunt(words)) && (words.size > 1 || grunt(words) != "i")

    private val YES_SOUND = Regex("(hi){2,}h?|ihi(hi)*|mhm(hm)*|(hm){2,}|(him){2,}|imhim|(ehe)+")
    private val NO_SOUND = Regex("(cik)+s?|(ih)+|i|(nih)+|(tsk)+|(nck)+")

    /** "Hayır, feneri aç": what is wanted instead; null when nothing else was said. */
    fun insteadOf(text: String): String? {
        val raw = text.trim().split(Regex("\\s+"))
        val at = raw.indexOfLast { w -> wordsOf(w).any { it in setOf("hayir", "vazgectim", "vazgec", "yok", "istemiyorum", "iptal", "bosver") } }
        if (at < 0 || at == raw.lastIndex) return null
        val rest = raw.drop(at + 1).dropWhile { w -> wordsOf(w).all { it in setOf("onun", "yerine", "sen", "bana", "onu", "et", "ama", "da", "de") } }
        return rest.takeIf { it.size >= 2 }?.joinToString(" ")
    }

    /** Verb stems of a question in the "shall I" form: "açayım mı?" gives "ac", "göndereyim mi?" gives "gonder". */
    internal fun askedVerbs(question: String): Set<String> {
        val words = wordsOf(question)
        val out = HashSet<String>()
        words.forEachIndexed { i, w ->
            if (words.getOrNull(i + 1) !in setOf("mi", "mu")) return@forEachIndexed
            val stem = SHALL_I.matchEntire(w)?.groupValues?.get(1) ?: return@forEachIndexed
            out += if (stem == "ed") "et" else stem
        }
        // "... Evet derseniz başlarım / yaparım."
        if (words.any { it == "derseniz" }) out += setOf("yap", "basla", "baslat")
        return out
    }

    /** "açayım", "arayayım", "edeyim", "başlayayım": the stem without its joining letter. */
    private val SHALL_I = Regex("(.{2,}?)(?:y?ayim|y?eyim)")

    private fun orders(word: String, stems: Set<String>) = !SHALL_I.matches(word) &&
        stems.any { CommandWords.isVerbOf(word, it) || (word.startsWith(it) && CAN_YOU.matches(word.substring(it.length))) }

    /** "açabilirsin", "arayabilirsiniz", "açıver", "yapacaksın". */
    private val CAN_YOU = Regex("y?[ae]bilir(sin|siniz)?|[iu]ver(in)?|y?[ae]caksin")

    /** "Açma", "aramasın", "göndermeyin". */
    private fun refuses(word: String, stems: Set<String>) = stems.any { s -> Regex(Regex.escape(s) + "m[ae](y[iu]n|yiniz|sin|yelim|yalim|sene|sana)?").matches(word) }

    private fun wordsOf(text: String) = text.lowercase(turkish).split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }.map(::foldAscii)

    private fun foldAscii(word: String): String = buildString(word.length) {
        for (c in word) {
            append(
                when (c) {
                    'ı' -> 'i'; 'ş' -> 's'; 'ç' -> 'c'; 'ğ' -> 'g'; 'ö' -> 'o'; 'ü' -> 'u'
                    'â' -> 'a'; 'î' -> 'i'; 'û' -> 'u'
                    else -> c
                },
            )
        }
    }
}
