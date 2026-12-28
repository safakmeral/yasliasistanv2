package tr.yasliasistan.core.guide

import tr.yasliasistan.core.text.TurkishText

/** What of a page's texts is worth saying, or worth asking about. */
object PageReading {

    /**
     * The page read aloud: its texts in order, without repeats, symbols and lone button names, short enough to listen to.
     * Nothing of it leaves the phone.
     */
    fun aloud(texts: List<String>): String? {
        val said = LinkedHashSet<String>()
        var left = MAX_ALOUD
        for (raw in texts) {
            val s = raw.replace(Regex("[\\u200e\\u200f\\u00a0\\s]+"), " ").trim().let { half(it) }
            if (s.count(Char::isLetter) < 2 || machine.containsMatchIn(s) || !said.add(s) || said.any { it !== s && it.length > s.length && s in it }) continue
            left -= s.length
            if (left < 0) break
        }
        val lines = said.filterNot { s -> said.any { it !== s && it.length > s.length && s in it } }
        return lines.joinToString(" ") { if (it.last() in ".!?:…") it else "$it." }.takeIf { it.isNotBlank() }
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

    private const val MAX_ALOUD = 1_200
    private const val MAX_ASKED = 4_500
    private const val MAX_LINE = 400
}
