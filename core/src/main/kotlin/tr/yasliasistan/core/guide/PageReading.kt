package tr.yasliasistan.core.guide

import tr.yasliasistan.core.text.TurkishText

/** What of a page's texts is worth saying, or worth asking about. */
object PageReading {

    /** One text of a web page as it stands in its tree; [parent] tells which texts stand side by side in one paragraph. */
    class Piece(val text: String, val parent: Int, val top: Int, val bottom: Int, val heading: Boolean = false)

    /** A link in the middle of a sentence is a text of its own: the sentence is put together again. */
    fun paragraphs(pieces: List<Piece>): List<String> = joined(pieces).map { it.first }

    private fun joined(pieces: List<Piece>): List<Pair<String, Boolean>> {
        val out = ArrayList<Pair<String, Boolean>>()
        val now = StringBuilder()
        var last: Piece? = null
        fun close() {
            now.toString().replace(Regex("[\\u200e\\u200f\\u00a0\\s]+"), " ").trim().takeIf { it.isNotEmpty() }?.let { out += it to (last?.heading == true) }
            now.clear()
        }
        for (p in pieces) {
            if (p.text.isBlank() || FOOTNOTE.matches(p.text.trim())) continue
            val before = last
            val goesOn = before != null && before.parent == p.parent && !before.heading && !p.heading &&
                p.top < before.bottom + minOf(before.bottom - before.top, p.bottom - p.top) / 2 + 1
            if (!goesOn) close() else if (p.text.first().let { it.isLetterOrDigit() || it in "(“«" } && !now.last().isWhitespace() && now.last() !in "(“«'’") now.append(' ')
            now.append(p.text)
            last = p
        }
        close()
        return out
    }

    /** What of a page is worth hearing: of an article its headings and sentences, of any other page what is written there. */
    fun worth(pieces: List<Piece>): List<String> {
        val all = joined(pieces).filterNot { about.containsMatchIn(TurkishText.normalize(it.first)) }
        if (all.none { it.first.length >= LONG && it.first.count { c -> c == ' ' } >= LONG_WORDS }) return clean(all.map { it.first })
        return clean(all.filter { (text, heading) -> heading || (text.count { it == ' ' } >= SENTENCE_WORDS && (text.length >= LONG || (text.length >= SENTENCE && text.last() in ".!?:…”\""))) }.map { it.first })
            // A heading with nothing under it is the name of a list that was left out.
            .let { lines -> lines.filterIndexed { i, s -> s.length >= SENTENCE || i == 0 || (lines.getOrNull(i + 1)?.length ?: 0) >= SENTENCE } }
    }

    /** Little to read and a question about cookies: it stands before the page. */
    fun behindCookies(pieces: List<Piece>, worth: List<String>): Boolean =
        worth.sumOf { it.length } < 2 * LONG && pieces.any { COOKIES.containsMatchIn(TurkishText.normalize(it.text)) }

    private val COOKIES = Regex("\\bcerez|\\bcookie")
    private val FOOTNOTE = Regex("^\\[[^\\]]{1,14}]$")
    private val about = Regex("sayfasina bakiniz$|bekleyen degisiklik|inceleme bekliyor|kararli surum|\\bcerez(ler)?\\b|\\bcookie|lisansi altinda|copyright|kullanim kosullari|(tum|her) hakki?(lari)? sakli|^kaynakca$|^dis baglantilar$|^ayrica bakiniz$")
    private const val LONG = 90
    private const val LONG_WORDS = 11
    private const val SENTENCE = 40
    private const val SENTENCE_WORDS = 5

    /**
     * The page read aloud: its texts in order, without repeats, symbols and lone button names, short enough to listen to.
     * Nothing of it leaves the phone.
     */
    fun aloud(texts: List<String>): String? = clean(texts, MAX_ALOUD).joinToString(" ").takeIf { it.isNotBlank() }

    /** Every line ends like a sentence. */
    private fun clean(texts: List<String>, most: Int = Int.MAX_VALUE): List<String> {
        val said = LinkedHashSet<String>()
        var left = most
        for (raw in texts) {
            val s = raw.replace(Regex("[\\u200e\\u200f\\u00a0\\s]+"), " ").trim().let { half(it) }
            if (s.count(Char::isLetter) < 2 || machine.containsMatchIn(s) || !said.add(s)) continue
            left -= s.length
            if (left < 0) break
        }
        val all = said.toList()
        // The same words again within a longer text close by; far away they are a text of their own.
        val lines = all.filterIndexed { i, s -> s.length >= SENTENCE || (maxOf(0, i - NEAR)..minOf(all.lastIndex, i + NEAR)).none { it != i && all[it].length > s.length && s in all[it] } }
        return lines.map { if (it.last() in ".!?:…") it else "$it." }
    }

    /** Some pages give a heading twice in one text ("Haberler Haberler"). */
    private fun half(s: String): String {
        val mid = s.length / 2
        return if (s.length > 5 && s.length % 2 == 1 && s[mid] == ' ' && s.substring(0, mid) == s.substring(mid + 1)) s.substring(0, mid) else s
    }

    /** File names and data of pictures without a name of their own. */
    private val machine = Regex("^\\S{0,30};base64,|^\\d+x\\d+\\S*$|^[a-z0-9_.%=&/:-]{9,}$|%3A%2F")

    /** The user's own account shows in the head of a result page; such lines are never part of a question about the page. */
    fun isOwn(line: String): Boolean = own.containsMatchIn(tr.yasliasistan.core.text.TurkishText.tokens(line).joinToString(" ")) || '@' in line
    private val own = Regex("\\bhesab|\\bhesap|\\boturum|\\bkonum|\\bev adres|\\bis adres|@|\\baccount|\\bsign", RegexOption.IGNORE_CASE)
    private val noise = Regex("^(tumu|gorseller|resimler|haberler|videolar|haritalar|kitaplar|alisveris|daha fazla|araclar|geri bildirim|paylas|kaydet|menu|google|arama|ara|sesle ara|temizle|web|forumlar|kisa videolar|yapay zeka modu)$")

    /** The part of a public result page an answer may be found in. */
    fun toAsk(texts: List<String>): List<String> {
        val out = ArrayList<String>()
        val seen = HashSet<String>()
        var left = MAX_ASKED
        for (raw in texts) {
            val s = raw.replace(Regex("\\s+"), " ").trim().take(MAX_LINE)
            val norm = TurkishText.normalize(s)
            if (norm.isEmpty() || own.containsMatchIn(norm) || '@' in s || noise.matches(norm) || s.startsWith("http") || !seen.add(norm)) continue
            left -= s.length + 1
            if (left < 0) break
            out += s
        }
        return out
    }

    private const val NEAR = 6
    private const val MAX_ALOUD = 1_200
    private const val MAX_ASKED = 4_500
    private const val MAX_LINE = 400
}
